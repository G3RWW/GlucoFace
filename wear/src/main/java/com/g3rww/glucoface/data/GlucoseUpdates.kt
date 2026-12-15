package com.g3rww.glucoface.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.g3rww.glucoface.alert.GlucoseAlerts
import com.g3rww.glucoface.complication.GlucoseComplicationService
import com.g3rww.glucoface.complication.PhotoComplicationService
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.GlucosePoint
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.tile.Tiles
import com.g3rww.glucoface.work.NightscoutFallbackWorker
import java.util.concurrent.TimeUnit

/** Single entry point for anything that changes what the complication shows. */
object GlucoseUpdates {

    private const val FALLBACK_WORK = "nightscout-fallback"

    fun onNewReading(context: Context, reading: GlucoseReading) {
        val store = PrefsStore(context)
        val current = store.latestReading()
        // Don't store duplicates/out-of-order deliveries (phone + watch fallback can overlap),
        // but still redraw: a manual sync from the phone re-sends the same reading.
        if (current != null && reading.timestamp <= current.timestamp) {
            refreshComplications(context)
            return
        }
        store.saveReading(reading) // also adds it to the graph history
        refreshComplications(context)
        scheduleStaleCheck(context, reading)
        GlucoseAlerts.onReading(context, reading, store.settings())
        BatteryTracker.sample(context)
    }

    /** Graph history sent by the phone (after "Sync now" or a reinstall). */
    fun onHistory(context: Context, points: List<GlucosePoint>) {
        val store = PrefsStore(context)
        store.saveHistory(GlucoseHistory.merge(store.history(), points))
    }

    fun onSettings(context: Context, settings: GlucoseSettings) {
        val store = PrefsStore(context)
        val wasFallback = store.settings().watchStandaloneFallback
        store.saveSettings(settings)
        refreshComplications(context)
        GlucoseAlerts.onSettings(context, settings)
        // Only touch WorkManager when the fallback is or was on, so it never starts otherwise.
        if (wasFallback || settings.watchStandaloneFallback) updateFallbackSchedule(context, settings)
    }

    /** Redraws the glucose complication and the tiles (they show the same reading). */
    fun refreshComplications(context: Context) {
        ComplicationDataSourceUpdateRequester
            .create(context, ComponentName(context, GlucoseComplicationService::class.java))
            .requestUpdateAll()
        ComplicationDataSourceUpdateRequester
            .create(context, ComponentName(context, PhotoComplicationService::class.java))
            .requestUpdateAll()
        Tiles.refresh(context)
    }

    /**
     * One alarm that turns the number grey if no newer reading arrives. Every new reading
     * replaces it, so while data flows it never fires. It is a non-wakeup alarm: it never
     * wakes the watch on its own and is delivered the next time the watch is awake anyway
     * (screen on, or the once-a-minute always-on update), which is all a colour change needs.
     */
    private fun scheduleStaleCheck(context: Context, reading: GlucoseReading) {
        val delay = (reading.timestamp + GlucoseReading.STALE_AFTER_MS + 30_000L - System.currentTimeMillis())
            .coerceAtLeast(30_000L)
        val intent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, StaleCheckReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        context.getSystemService(AlarmManager::class.java)
            .set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + delay, intent)
    }

    /**
     * Optional standalone mode: every 15 min (WorkManager minimum) the watch checks
     * Nightscout itself, but only hits the network if the phone has not delivered
     * anything recently. Off by default - the phone path is cheaper for the watch.
     */
    fun updateFallbackSchedule(context: Context, settings: GlucoseSettings) {
        val wm = WorkManager.getInstance(context)
        if (!settings.watchStandaloneFallback || settings.nightscoutUrl.isBlank()) {
            wm.cancelUniqueWork(FALLBACK_WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<NightscoutFallbackWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(FALLBACK_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
