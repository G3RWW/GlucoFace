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
    val ALL = listOf(AUTO, COSMIC, DAWN, ORRERY_BLACK, ORRERY_WHITE)

    /** The theme to draw: [AUTO] resolved by the system's dark mode. */
    fun resolve(theme: Int, systemDark: Boolean): Int = when (theme) {
        AUTO -> if (systemDark) COSMIC else DAWN
        in ALL -> theme
        else -> COSMIC
    }

    /** Light page background (dark "windows" for the glucose card, graphs and widget). */
    fun isLight(resolved: Int) = resolved == DAWN || resolved == ORRERY_WHITE

    fun isOrrery(resolved: Int) = resolved == ORRERY_BLACK || resolved == ORRERY_WHITE
}
