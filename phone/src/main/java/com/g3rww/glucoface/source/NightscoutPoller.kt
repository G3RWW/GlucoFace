package com.g3rww.glucoface.source

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.NightscoutClient
import com.g3rww.glucoface.shared.PrefsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Nightscout polling on the phone, timed to the CGM rhythm: after each fetch the next
 * alarm is set for just after the next expected reading (last reading + 5 min + 20 s),
 * so there is roughly one small HTTP request per reading and none in between.
 * Uses inexact allow-while-idle alarms: no exact-alarm permission, Doze friendly.
 */
object NightscoutPoller {

    private const val CGM_INTERVAL_MS = 5 * 60 * 1000L
    private const val GRACE_MS = 20_000L
    private const val RETRY_MS = 2 * 60 * 1000L
    private const val MAX_BACKOFF_MS = 15 * 60 * 1000L

    suspend fun pollNow(context: Context): Boolean {
        val store = PrefsStore(context)
        val settings = store.settings()
        if (settings.source != DataSource.NIGHTSCOUT || settings.nightscoutUrl.isBlank()) {
            cancel(context)
            return false
        }
        val reading = try {
            NightscoutClient.fetchLatest(settings.nightscoutUrl, settings.nightscoutToken)
        } catch (e: Exception) {
            Log.w("GlucoFace", "Nightscout fetch failed", e)
            null
        }
        val now = System.currentTimeMillis()
        val fresh = reading != null && ReadingPipeline.publish(context, reading)

        val latestTs = store.latestReading()?.timestamp ?: 0L
        val next = if (fresh || now - latestTs < CGM_INTERVAL_MS) {
            latestTs + CGM_INTERVAL_MS + GRACE_MS
        } else {
            // Nothing new (sensor warm-up, uploader offline): back off gently.
            now + (now - latestTs).coerceIn(RETRY_MS, MAX_BACKOFF_MS)
        }
        schedule(context, next.coerceAtLeast(now + 60_000L))
        return fresh
    }

    fun schedule(context: Context, atMillis: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent(context))
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, NightscoutAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

class NightscoutAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NightscoutPoller.pollNow(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (PrefsStore(context).settings().source == DataSource.NIGHTSCOUT) {
            NightscoutPoller.schedule(context, System.currentTimeMillis() + 30_000L)
        }
    }
}
