package com.g3rww.glucoface.shared

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object GlucoseFormat {
    const val MGDL_PER_MMOL = 18.0182

    fun toUnit(mgdl: Double, unit: GlucoseUnit): Double =
        if (unit == GlucoseUnit.MMOL) mgdl / MGDL_PER_MMOL else mgdl

    fun fromUnit(value: Double, unit: GlucoseUnit): Double =
        if (unit == GlucoseUnit.MMOL) value * MGDL_PER_MMOL else value

    fun value(mgdl: Double, unit: GlucoseUnit): String = when (unit) {
        GlucoseUnit.MMOL -> String.format(Locale.US, "%.1f", mgdl / MGDL_PER_MMOL)
        GlucoseUnit.MGDL -> mgdl.roundToInt().toString()
    }

    fun delta(deltaMgdl: Double?, unit: GlucoseUnit): String {
        if (deltaMgdl == null) return ""
        val sign = if (deltaMgdl < 0) "-" else "+"
        return when (unit) {
            GlucoseUnit.MMOL -> sign + String.format(Locale.US, "%.1f", abs(deltaMgdl) / MGDL_PER_MMOL)
            GlucoseUnit.MGDL -> sign + abs(deltaMgdl).roundToInt()
        }
    }

    fun unitLabel(unit: GlucoseUnit): String = if (unit == GlucoseUnit.MMOL) "mmol/L" else "mg/dL"

    /** Arrows chosen to exist in the default Wear OS / One UI Watch fonts. */
    fun arrow(direction: String?): String = when (direction) {
        "DoubleUp" -> "↑↑"
        "SingleUp" -> "↑"
        "FortyFiveUp" -> "↗"
        "Flat" -> "→"
        "FortyFiveDown" -> "↘"
        "SingleDown" -> "↓"
        "DoubleDown" -> "↓↓"
        else -> ""
    }

    /**
     * Direction name from a slope in mg/dL per minute, using the same cut-offs as
     * xDrip / Nightscout. Used when a source gives a slope but no trend name.
     */
    fun directionFromSlope(mgdlPerMin: Double): String = when {
        mgdlPerMin <= -3.5 -> "DoubleDown"
        mgdlPerMin <= -2.0 -> "SingleDown"
        mgdlPerMin <= -1.0 -> "FortyFiveDown"
        mgdlPerMin < 1.0 -> "Flat"
        mgdlPerMin < 2.0 -> "FortyFiveUp"
        mgdlPerMin < 3.5 -> "SingleUp"
        else -> "DoubleUp"
    }
}
