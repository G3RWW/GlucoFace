package com.g3rww.glucoface.shared

/**
 * One CGM reading. Glucose is always stored in mg/dL and converted only for display.
 *
 * @param mgdl glucose in mg/dL
 * @param timestamp sensor reading time, epoch millis
 * @param direction Nightscout/xDrip trend name ("Flat", "SingleUp", ...)
 * @param deltaMgdl change versus the previous reading (~5 min earlier), null when unknown
 * @param source where the reading came from, for the status screens
 */
data class GlucoseReading(
    val mgdl: Double,
    val timestamp: Long,
    val direction: String?,
    val deltaMgdl: Double?,
    val source: String,
) {
    fun ageMillis(now: Long = System.currentTimeMillis()): Long = now - timestamp

    fun isStale(now: Long = System.currentTimeMillis()): Boolean = ageMillis(now) > STALE_AFTER_MS

    companion object {
        /** CGMs report every 5 min; after 11 min we have missed two readings. */
        const val STALE_AFTER_MS = 11 * 60 * 1000L
    }
}
