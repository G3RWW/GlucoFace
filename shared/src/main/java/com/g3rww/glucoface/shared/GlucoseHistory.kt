package com.g3rww.glucoface.shared

import java.util.Locale

/** One point of the glucose graph. */
data class GlucosePoint(val timestamp: Long, val mgdl: Double)

/**
 * Recent readings for the graph, kept as a compact "ts,mgdl;ts,mgdl" string so it fits in
 * SharedPreferences and a single Data Layer item (24 h ≈ 288 points ≈ 6 KB).
 */
object GlucoseHistory {
    const val KEEP_MS = 24 * 60 * 60 * 1000L

    fun encode(points: List<GlucosePoint>): String =
        points.joinToString(";") { "${it.timestamp},${String.format(Locale.US, "%.1f", it.mgdl)}" }

    fun decode(text: String): List<GlucosePoint> =
        text.split(';').mapNotNull { part ->
            val (ts, v) = part.split(',').takeIf { it.size == 2 } ?: return@mapNotNull null
            val t = ts.toLongOrNull() ?: return@mapNotNull null
            val g = v.toDoubleOrNull() ?: return@mapNotNull null
            GlucosePoint(t, g)
        }

    /** Adds points, drops duplicates (same minute) and anything older than [keepMs]. Sorted by time. */
    fun merge(
        existing: List<GlucosePoint>,
        added: List<GlucosePoint>,
        now: Long = System.currentTimeMillis(),
        keepMs: Long = KEEP_MS,
    ): List<GlucosePoint> =
        (existing + added)
            .filter { now - it.timestamp in -60_000L..keepMs }
            .sortedBy { it.timestamp }
            .fold(mutableListOf()) { acc, p ->
                // CGM readings are 5 min apart; two within 2 min are the same reading seen twice.
                if (acc.isNotEmpty() && p.timestamp - acc.last().timestamp < 120_000L) acc[acc.lastIndex] = p else acc += p
                acc
            }

    /** Share of points inside [low, high] (inclusive), or null with no data. */
    fun timeInRange(points: List<GlucosePoint>, lowMgdl: Double, highMgdl: Double): Double? =
        if (points.isEmpty()) null else points.count { it.mgdl in lowMgdl..highMgdl }.toDouble() / points.size
}
