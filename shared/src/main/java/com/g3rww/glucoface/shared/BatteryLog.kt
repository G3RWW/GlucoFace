package com.g3rww.glucoface.shared

/**
 * Watch battery level over time, sampled by the watch app whenever it is awake anyway
 * (a new reading, every ~5 min) and on charger plug/unplug, so tracking costs no extra wakeups.
 *
 * @param level 0..100 %
 * @param charging true while on the charger
 */
data class BatterySample(val timestamp: Long, val level: Int, val charging: Boolean)

/** Summary shown on the watch and the phone. Rates are % per hour of discharge. */
data class BatterySummary(
    val level: Int,
    val charging: Boolean,
    val drainLastHour: Double?,
    val drainSinceCharge: Double?,
    val hoursSinceCharge: Double?,
    /** Estimated hours left at the since-charge rate. */
    val hoursLeft: Double?,
)

object BatteryLog {
    const val KEEP_MS = 3 * 24 * 60 * 60 * 1000L

    fun encode(samples: List<BatterySample>): String =
        samples.joinToString(";") { "${it.timestamp},${it.level},${if (it.charging) 1 else 0}" }

    fun decode(text: String): List<BatterySample> =
        text.split(';').mapNotNull { part ->
            val f = part.split(',')
            if (f.size != 3) return@mapNotNull null
            val ts = f[0].toLongOrNull() ?: return@mapNotNull null
            val level = f[1].toIntOrNull() ?: return@mapNotNull null
            BatterySample(ts, level, f[2] == "1")
        }

    /**
     * Appends a sample unless it adds nothing (same level and charge state less than 10 min
     * after the previous one), and drops samples older than [KEEP_MS].
     */
    fun append(samples: List<BatterySample>, s: BatterySample): List<BatterySample> {
        val last = samples.lastOrNull()
        val kept = samples.filter { s.timestamp - it.timestamp <= KEEP_MS }
        if (last != null && last.level == s.level && last.charging == s.charging &&
            s.timestamp - last.timestamp < 10 * 60_000L
        ) return kept
        return kept + s
    }

    fun summarize(samples: List<BatterySample>, now: Long = System.currentTimeMillis()): BatterySummary? {
        val last = samples.lastOrNull() ?: return null
        // Discharge segment: everything after the last sample taken on the charger.
        val unplugIndex = samples.indexOfLast { it.charging } + 1
        val segment = samples.drop(unplugIndex)
        val sinceCharge = rate(segment)
        val lastHour = rate(segment.filter { now - it.timestamp <= 75 * 60_000L })
        val hours = segment.firstOrNull()?.let { (now - it.timestamp) / 3_600_000.0 }
        return BatterySummary(
            level = last.level,
            charging = last.charging,
            drainLastHour = lastHour,
            drainSinceCharge = sinceCharge,
            hoursSinceCharge = if (last.charging) null else hours,
            hoursLeft = if (last.charging || sinceCharge == null || sinceCharge <= 0.05) null else last.level / sinceCharge,
        )
    }

    /** % per hour between the first and last sample, if they are at least 30 min apart. */
    private fun rate(seg: List<BatterySample>): Double? {
        if (seg.size < 2) return null
        val hours = (seg.last().timestamp - seg.first().timestamp) / 3_600_000.0
        if (hours < 0.5) return null
        return ((seg.first().level - seg.last().level) / hours).coerceAtLeast(0.0)
    }
}
