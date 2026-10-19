package com.g3rww.glucoface.source

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.PrefsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives xDrip+ "Broadcast locally" readings (action com.eveningoutpost.dexdrip.BgEstimate).
 * Push-based: no polling at all, the phone only wakes when xDrip+ has a new value.
 */
class XDripReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val store = PrefsStore(context)
        if (store.settings().source != DataSource.XDRIP) return

        val mgdl = intent.getDoubleExtra(EXTRA_BG, Double.NaN)
        if (mgdl.isNaN() || mgdl <= 0) return
        val timestamp = intent.getLongExtra(EXTRA_TIME, System.currentTimeMillis())
        // xDrip+ reports slope in mg/dL per millisecond.
        val slopePerMs = intent.getDoubleExtra(EXTRA_SLOPE, Double.NaN)
        val slopeName = intent.getStringExtra(EXTRA_SLOPE_NAME)?.takeIf { it.isNotBlank() && it != "NONE" }

        val previous = store.latestReading()
        val delta = when {
            previous != null && (timestamp - previous.timestamp) in 120_000L..720_000L ->
                (mgdl - previous.mgdl) * 300_000.0 / (timestamp - previous.timestamp)
            !slopePerMs.isNaN() -> slopePerMs * 300_000.0
            else -> null
        }
        val direction = slopeName
            ?: if (!slopePerMs.isNaN()) GlucoseFormat.directionFromSlope(slopePerMs * 60_000.0) else null

        val reading = GlucoseReading(mgdl, timestamp, direction, delta, source = "xDrip+")
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReadingPipeline.publish(context.applicationContext, reading)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val ACTION = "com.eveningoutpost.dexdrip.BgEstimate"
        const val EXTRA_BG = "com.eveningoutpost.dexdrip.Extras.BgEstimate"
        const val EXTRA_SLOPE = "com.eveningoutpost.dexdrip.Extras.BgSlope"
        const val EXTRA_SLOPE_NAME = "com.eveningoutpost.dexdrip.Extras.BgSlopeName"
        const val EXTRA_TIME = "com.eveningoutpost.dexdrip.Extras.Time"
    }
}
