package com.g3rww.glucoface.shared

/**
 * Glucose colours of the phone app, its widgets and the watch app (3.3, design "Glucose colours in
 * the app"). Stored in [GlucoseSettings.zoneColors]. The watch face has its own
 * ([FaceStyle.GLUCOSE_COLORS], where the dark sets come from). Light themes use darker versions:
 * 4.5:1 or better on their cards.
 */
object GlucoseColors {
    /** [on] is the text on them. */
    class Range(val low: Int, val inRange: Int, val high: Int, val on: Int)

    const val COSMIC_FOX = 0

    /** Names in stored order: the position is the stored value, so only add at the end. */
    val NAMES = listOf("Cosmic fox", "Classic", "Colour-blind", "Soft")
    val ALL = NAMES.indices

    private val DARK = listOf(
        dark(0xFFFF3B5C, 0xFF5CE1FF, 0xFFFFD43B),
        dark(0xFFFF5C5C, 0xFF6EF0A0, 0xFFFFC14D),
        dark(0xFFFF7A3D, 0xFF56B4E9, 0xFFF0E442),
        dark(0xFFFF8FA3, 0xFF8EE6C9, 0xFFFFD38A),
    )
    private val LIGHT = listOf(
        light(0xFF8E0F2F, 0xFF00708F, 0xFFA56200),
        light(0xFF8E0F2F, 0xFF1B7A3D, 0xFFA56200),
        light(0xFF7A2600, 0xFF0B5C94, 0xFF8A6D00),
        light(0xFF7E2440, 0xFF1F7564, 0xFF966010),
    )

    fun of(set: Int, light: Boolean): Range = (if (light) LIGHT else DARK).let { it.getOrElse(set) { _ -> it[COSMIC_FOX] } }

    private fun dark(low: Long, inRange: Long, high: Long) = Range(low.toInt(), inRange.toInt(), high.toInt(), 0xFF12041C.toInt())
    private fun light(low: Long, inRange: Long, high: Long) = Range(low.toInt(), inRange.toInt(), high.toInt(), 0xFFFFFFFF.toInt())
}
