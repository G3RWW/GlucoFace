package com.g3rww.glucoface.shared

enum class GlucoseUnit { MMOL, MGDL }

enum class DataSource { XDRIP, NIGHTSCOUT }

/**
 * User settings, edited on the phone and mirrored to the watch over the Data Layer.
 * Defaults follow Lithuanian / European convention (mmol/L, 3.9-10.0 target range).
 */
data class GlucoseSettings(
    val source: DataSource = DataSource.XDRIP,
    val unit: GlucoseUnit = GlucoseUnit.MMOL,
    val lowMgdl: Double = 70.0,   // 3.9 mmol/L
    val highMgdl: Double = 180.0, // 10.0 mmol/L
    val nightscoutUrl: String = "",
    val nightscoutToken: String = "",
    /** Let the watch call Nightscout itself (Wi-Fi/LTE) when the phone has gone quiet. */
    val watchStandaloneFallback: Boolean = false,
    /** Vibrate on the watch when glucose goes below / above these limits. */
    val alertsEnabled: Boolean = false,
    val alertLowMgdl: Double = 70.0,   // 3.9 mmol/L
    val alertHighMgdl: Double = 250.0, // 13.9 mmol/L
    /** Alert when no reading has arrived for this many minutes (0 = off). */
    val alertNoDataMin: Int = 20,
    /** Vibration per alert; urgent low always plays at full strength. */
    val vibUrgentLow: AlertVibration = AlertVibration(VibrationPattern.Preset.SOS, 2),
    val vibLow: AlertVibration = AlertVibration(VibrationPattern.Preset.LONG, 1),
    val vibHigh: AlertVibration = AlertVibration(VibrationPattern.Preset.DOUBLE, 1),
    val vibNoData: AlertVibration = AlertVibration(VibrationPattern.Preset.FLUTTER, 1),
    /** "My pattern", recorded on the phone. */
    val customPattern: List<Buzz> = emptyList(),
    /** No watch vibration while the watch charges (alerts still show; the phone keeps alerting). */
    val quietCharging: Boolean = true,
    /** Urgent low still vibrates on the charger. */
    val urgentWhileCharging: Boolean = false,
    /** The alert screen gives the watch face back after this many seconds without a touch. */
    val alertScreenSec: Int = 60,
    /** App theme, [AppTheme] (3.0). The watch app follows it on a black background. */
    val theme: Int = AppTheme.AUTO,
    /** Glucose colours of the apps and widgets, [GlucoseColors] (3.3). */
    val zoneColors: Int = GlucoseColors.COSMIC_FOX,
)
