package com.g3rww.glucoface.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.g3rww.glucoface.data.GlucoseUpdates

/** Re-renders the complication so an old reading is shown greyed out. */
class StaleCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        GlucoseUpdates.refreshComplications(applicationContext)
        return Result.success()
    }
}
