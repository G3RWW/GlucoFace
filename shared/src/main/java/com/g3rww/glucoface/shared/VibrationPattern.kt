package com.g3rww.glucoface.shared

/**
 * Alert vibration patterns: a list of buzzes, each with a strength level and a length, played
 * with a fixed gap in between. Presets come with the app; "My pattern" is recorded on the phone
 * by tapping the soft / medium / strong zones.
 *
 * A pattern is kept battery-safe by two limits: its total length, and an energy budget where a
 * strong buzz costs more than a soft one.
 */
data class Buzz(val level: Int, val ms: Int) {
    init {
        require(level in 0..2) { "level must be 0 (soft), 1 (medium) or 2 (strong)" }
    }
}

/** What an alert plays: a preset (or the custom pattern) and, for presets, a strength. */
data class AlertVibration(val preset: VibrationPattern.Preset, val strength: Int = 1) {
    fun encode(): String = "${preset.id}:$strength"

    companion object {
        fun decode(s: String, default: AlertVibration): AlertVibration {
            val parts = s.split(':')
            val preset = VibrationPattern.Preset.entries.firstOrNull { it.id == parts.getOrNull(0) } ?: return default
            val strength = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 2) ?: default.strength
            return AlertVibration(preset, strength)
        }
    }
}

object VibrationPattern {
    /** Gap between buzzes, ms. */
    const val GAP_MS = 150
    /** Longest pattern, ms (decided: 4 s). */
    const val MAX_MS = 4000
    /** Energy budget: about 1.8 s of buzzing at full strength. Tune on the watch. */
    const val BUDGET = 1800.0
    /** Shortest buzz a watch motor makes clearly felt, and the longest single buzz. */
    const val MIN_BUZZ_MS = 80
    const val MAX_BUZZ_MS = 1000
    /** Length of one buzz added by a plain tap on a zone. */
    const val TAP_MS = 250

    /** Energy cost per ms of buzzing, by level. */
    private val WEIGHT = doubleArrayOf(0.4, 0.7, 1.0)
    /** Motor amplitude (1..255) by level. */
    private val AMPLITUDE = intArrayOf(90, 170, 255)

    enum class Preset(val id: String, val label: String) {
        LONG("long", "Long pulses"),
        HEARTBEAT("heartbeat", "Heartbeat"),
        RISING("rising", "Rising"),
        DOUBLE("double", "Double tap"),
        SOS("sos", "SOS pulses"),
        FLUTTER("flutter", "Flutter"),
        CUSTOM("custom", "My pattern"),
    }

    /** A preset's buzzes at the given strength (Rising keeps its own soft-to-strong levels). */
    fun buzzes(preset: Preset, strength: Int, custom: List<Buzz>): List<Buzz> {
        val s = strength.coerceIn(0, 2)
        return when (preset) {
            Preset.LONG -> List(3) { Buzz(s, 700) }
            Preset.HEARTBEAT -> listOf(Buzz(s, 120), Buzz(s, 220), Buzz(s, 120), Buzz(s, 220))
            Preset.RISING -> listOf(Buzz(0, 300), Buzz(1, 300), Buzz(2, 500))
            Preset.DOUBLE -> List(2) { Buzz(s, 250) }
            Preset.SOS -> List(3) { Buzz(s, 150) } + List(3) { Buzz(s, 450) } + List(3) { Buzz(s, 150) }
            Preset.FLUTTER -> List(3) { Buzz(s, 120) }
            Preset.CUSTOM -> custom.ifEmpty { List(3) { Buzz(s, 700) } }
        }
    }

    fun lengthMs(buzzes: List<Buzz>): Int =
        buzzes.sumOf { it.ms } + GAP_MS * (buzzes.size - 1).coerceAtLeast(0)

    fun energy(buzzes: List<Buzz>): Double = buzzes.sumOf { it.ms * WEIGHT[it.level] }

    /** Share of the energy budget used, 0..1+. */
    fun budgetUsed(buzzes: List<Buzz>): Double = energy(buzzes) / BUDGET

    /** Whether one more buzz of this level and length still fits both limits. */
    fun canAdd(buzzes: List<Buzz>, level: Int, ms: Int = TAP_MS): Boolean {
        val next = buzzes + Buzz(level, ms.coerceIn(MIN_BUZZ_MS, MAX_BUZZ_MS))
        return lengthMs(next) <= MAX_MS && energy(next) <= BUDGET
    }

    /** Adds a buzz, shortened if needed so it still fits; returns the list unchanged when full. */
    fun add(buzzes: List<Buzz>, level: Int, ms: Int): List<Buzz> {
        var len = ms.coerceIn(MIN_BUZZ_MS, MAX_BUZZ_MS)
        while (len >= MIN_BUZZ_MS) {
            if (canAdd(buzzes, level, len)) return buzzes + Buzz(level, len)
            len -= 20
        }
        return buzzes
    }

    /** "2:300,0:200,..." */
    fun encode(buzzes: List<Buzz>): String = buzzes.joinToString(",") { "${it.level}:${it.ms}" }

    /** Parses and re-applies the limits, so a bad or old value can't make a long, strong pattern. */
    fun decode(s: String): List<Buzz> {
        var out = emptyList<Buzz>()
        for (part in s.split(',')) {
            val (l, ms) = part.split(':').takeIf { it.size == 2 } ?: continue
            val level = l.toIntOrNull()?.takeIf { it in 0..2 } ?: continue
            val len = ms.toIntOrNull() ?: continue
            val next = add(out, level, len)
            if (next.size == out.size) break
            out = next
        }
        return out
    }

    /**
     * Waveform for VibrationEffect.createWaveform(timings, amplitudes, -1): alternating off/on
     * segments starting with a 0 ms "off". Amplitudes are 0 for gaps.
     */
    fun waveform(buzzes: List<Buzz>): Pair<LongArray, IntArray> {
        val timings = ArrayList<Long>()
        val amps = ArrayList<Int>()
        buzzes.forEachIndexed { i, b ->
            timings += if (i == 0) 0L else GAP_MS.toLong()
            amps += 0
            timings += b.ms.toLong()
            amps += AMPLITUDE[b.level]
        }
        return timings.toLongArray() to amps.toIntArray()
    }

    /** On/off timings only, for motors without amplitude control. */
    fun timingsOnly(buzzes: List<Buzz>): LongArray = waveform(buzzes).first
}
