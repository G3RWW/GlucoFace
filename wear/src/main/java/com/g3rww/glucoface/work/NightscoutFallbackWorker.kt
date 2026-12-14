package com.g3rww.glucoface.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.g3rww.glucoface.data.GlucoseUpdates
import com.g3rww.glucoface.shared.NightscoutClient
import com.g3rww.glucoface.shared.PrefsStore

/** Fetches from Nightscout on the watch, only when the phone has gone quiet. */
class NightscoutFallbackWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val store = PrefsStore(applicationContext)
        val settings = store.settings()
        if (!settings.watchStandaloneFallback || settings.nightscoutUrl.isBlank()) return Result.success()

        com.g3rww.glucoface.data.BatteryTracker.countWake(applicationContext)
        val latest = store.latestReading()
        if (latest != null && latest.ageMillis() < PHONE_FRESH_MS) return Result.success()

        return try {
            NightscoutClient.fetchLatest(settings.nightscoutUrl, settings.nightscoutToken)
                ?.let { GlucoseUpdates.onNewReading(applicationContext, it.copy(source = "Nightscout (watch)")) }
            Result.success()
        } catch (e: Exception) {
            // Next periodic run will try again; no tight retry loop on the watch.
            Result.success()
        }
    }

    private companion object {
        const val PHONE_FRESH_MS = 6 * 60 * 1000L
    }
}
