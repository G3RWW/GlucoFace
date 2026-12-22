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
    /** 3.2: Orrery black when the phone is dark, Orrery white when light. */
    const val ORRERY_AUTO = 8
    val ALL = listOf(AUTO, COSMIC, DAWN, ORRERY_BLACK, ORRERY_WHITE, SIMPLE_AUTO, SIMPLE_DARK, SIMPLE_LIGHT, ORRERY_AUTO)

    /** The look, picked first (3.2); [Mode] is picked separately and kept when the look changes. */
    enum class Family { SIMPLE, COSMIC, ORRERY }
    enum class Mode { AUTO, DARK, LIGHT }

    /** The stored value for a look and mode. */
    fun of(family: Family, mode: Mode): Int = when (family) {
        Family.SIMPLE -> when (mode) { Mode.AUTO -> SIMPLE_AUTO; Mode.DARK -> SIMPLE_DARK; Mode.LIGHT -> SIMPLE_LIGHT }
        Family.COSMIC -> when (mode) { Mode.AUTO -> AUTO; Mode.DARK -> COSMIC; Mode.LIGHT -> DAWN }
        Family.ORRERY -> when (mode) { Mode.AUTO -> ORRERY_AUTO; Mode.DARK -> ORRERY_BLACK; Mode.LIGHT -> ORRERY_WHITE }
    }

    fun family(theme: Int): Family = when (theme) {
        SIMPLE_AUTO, SIMPLE_DARK, SIMPLE_LIGHT -> Family.SIMPLE
        ORRERY_AUTO, ORRERY_BLACK, ORRERY_WHITE -> Family.ORRERY
        else -> Family.COSMIC
    }

    fun mode(theme: Int): Mode = when (theme) {
        COSMIC, SIMPLE_DARK, ORRERY_BLACK -> Mode.DARK
        DAWN, SIMPLE_LIGHT, ORRERY_WHITE -> Mode.LIGHT
        else -> Mode.AUTO
    }

    /** The theme to draw: the auto ones resolved by the system's dark mode. */
    fun resolve(theme: Int, systemDark: Boolean): Int = when (theme) {
        AUTO -> if (systemDark) COSMIC else DAWN
        SIMPLE_AUTO -> if (systemDark) SIMPLE_DARK else SIMPLE_LIGHT
        ORRERY_AUTO -> if (systemDark) ORRERY_BLACK else ORRERY_WHITE
        in ALL -> theme
        else -> COSMIC
    }

    /** Light page, cards, graphs and widget, with darker range colours (3.2). */
    fun isLight(resolved: Int) = resolved == DAWN || resolved == ORRERY_WHITE || resolved == SIMPLE_LIGHT

    fun isOrrery(resolved: Int) = resolved == ORRERY_BLACK || resolved == ORRERY_WHITE

    /** No decoration: plain background, plain sans numbers, no dot grids or hard shadows. */
    fun isSimple(resolved: Int) = resolved == SIMPLE_DARK || resolved == SIMPLE_LIGHT
}
