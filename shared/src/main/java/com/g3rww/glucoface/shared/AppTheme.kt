package com.g3rww.glucoface.shared

/**
 * App theme (3.0, design board "Themes: same layout, four looks"). Only colours and background
 * art change, never the layout. Stored in [GlucoseSettings.theme], so it is backed up and reaches
 * the watch app, which keeps a black background in every theme.
 */
object AppTheme {
    const val AUTO = 0          // follows the phone: Cosmic when dark, Dawn when light
    const val COSMIC = 1
    const val DAWN = 2
    const val ORRERY_BLACK = 3
    const val ORRERY_WHITE = 4
    /** 3.1 "Simple": the same layout without decoration (no art, dot grids or hard shadows, plain numbers). */
    const val SIMPLE_AUTO = 5   // Simple dark when the phone is dark, Simple light when light
    const val SIMPLE_DARK = 6
    const val SIMPLE_LIGHT = 7
    val ALL = listOf(AUTO, COSMIC, DAWN, ORRERY_BLACK, ORRERY_WHITE, SIMPLE_AUTO, SIMPLE_DARK, SIMPLE_LIGHT)

    /** The theme to draw: [AUTO] resolved by the system's dark mode. */
    fun resolve(theme: Int, systemDark: Boolean): Int = when (theme) {
        AUTO -> if (systemDark) COSMIC else DAWN
        SIMPLE_AUTO -> if (systemDark) SIMPLE_DARK else SIMPLE_LIGHT
        in ALL -> theme
        else -> COSMIC
    }

    /** Light page background (dark "windows" for the glucose card, graphs and widget). */
    fun isLight(resolved: Int) = resolved == DAWN || resolved == ORRERY_WHITE || resolved == SIMPLE_LIGHT

    fun isOrrery(resolved: Int) = resolved == ORRERY_BLACK || resolved == ORRERY_WHITE

    /** No decoration: plain background, plain sans numbers, no dot grids or hard shadows. */
    fun isSimple(resolved: Int) = resolved == SIMPLE_DARK || resolved == SIMPLE_LIGHT
}
