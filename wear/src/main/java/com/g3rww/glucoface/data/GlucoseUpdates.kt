package com.g3rww.glucoface.data

import android.content.ComponentName
import android.content.Context
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.g3rww.glucoface.complication.GlucoseComplicationService
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.work.NightscoutFallbackWorker
import com.g3rww.glucoface.work.StaleCheckWorker
import java.util.concurrent.TimeUnit

/** Single entry point for anything that changes what the complication shows. */
object GlucoseUpdates {

    private const val STALE_WORK = "stale-check"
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
        store.saveReading(reading)
        refreshComplications(context)
        scheduleStaleCheck(context, reading)
    }

    fun onSettings(context: Context, settings: GlucoseSettings) {
        PrefsStore(context).saveSettings(settings)
        refreshComplications(context)
        updateFallbackSchedule(context, settings)
    }

    fun refreshComplications(context: Context) {
        ComplicationDataSourceUpdateRequester
            .create(context, ComponentName(context, GlucoseComplicationService::class.java))
            .requestUpdateAll()
    }

    /**
     * One deferred job that turns the number grey if no newer reading arrives.
     * Every new reading replaces it, so while data flows it never actually runs.
     */
    private fun scheduleStaleCheck(context: Context, reading: GlucoseReading) {
        val delay = (reading.timestamp + GlucoseReading.STALE_AFTER_MS + 30_000L - System.currentTimeMillis())
            .coerceAtLeast(30_000L)
        val request = OneTimeWorkRequestBuilder<StaleCheckWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(STALE_WORK, ExistingWorkPolicy.REPLACE, request)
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
