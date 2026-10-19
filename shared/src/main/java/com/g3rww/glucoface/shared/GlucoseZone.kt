package com.g3rww.glucoface.shared

/**
 * Maps a reading onto a fixed 0..4 scale that the watch face uses to pick colours,
 * so the face needs no knowledge of units or the user's thresholds:
 *
 *   0..1  below range (red)       - 40 mg/dL -> 0, low threshold -> 1
 *   1..2  in range (green)        - low -> 1, high -> 2
 *   2..3  above range (amber)     - high -> 2, 400 mg/dL -> 3
 *   3.5   stale / no recent data (grey)
 *
 * Sent as the RANGED_VALUE complication value (min 0, max 4).
 */
object GlucoseZone {
    const val MIN = 0f
    const val MAX = 4f
    const val STALE = 3.5f

    private const val FLOOR_MGDL = 40.0
    private const val CEILING_MGDL = 400.0

    fun of(reading: GlucoseReading, settings: GlucoseSettings, now: Long = System.currentTimeMillis()): Float {
        if (reading.isStale(now)) return STALE
        val g = reading.mgdl
        val low = settings.lowMgdl
        val high = settings.highMgdl
        val zone = when {
            g < low -> (g - FLOOR_MGDL) / (low - FLOOR_MGDL)
            g <= high -> 1 + (g - low) / (high - low)
            else -> 2 + (g - high) / (CEILING_MGDL - high)
        }
        // Keep strictly inside each band so the face's "< 1" / "> 2" tests are unambiguous.
        return when {
            g < low -> zone.coerceIn(0.0, 0.99)
            g <= high -> zone.coerceIn(1.0, 2.0)
            else -> zone.coerceIn(2.01, 3.0)
        }.toFloat()
    }
}
