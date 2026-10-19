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
)
