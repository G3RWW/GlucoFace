package com.g3rww.glucoface.shared

/**
 * Converts readings/settings to and from a simple key/value view so both apps encode
 * Data Layer items the same way. Kept free of Play Services types so :shared stays light.
 */
interface KeyValueWriter {
    fun putDouble(key: String, value: Double)
    fun putLong(key: String, value: Long)
    fun putString(key: String, value: String)
    fun putBoolean(key: String, value: Boolean)
}

interface KeyValueReader {
    fun getDouble(key: String, default: Double): Double
    fun getLong(key: String, default: Long): Long
    fun getString(key: String, default: String): String
    fun getBoolean(key: String, default: Boolean): Boolean
}

object DataMapCodec {

    fun writeReading(r: GlucoseReading, w: KeyValueWriter) {
        w.putDouble(DataPaths.KEY_MGDL, r.mgdl)
        w.putLong(DataPaths.KEY_TIMESTAMP, r.timestamp)
        w.putString(DataPaths.KEY_DIRECTION, r.direction ?: "")
        w.putBoolean(DataPaths.KEY_HAS_DELTA, r.deltaMgdl != null)
        w.putDouble(DataPaths.KEY_DELTA, r.deltaMgdl ?: 0.0)
        w.putString(DataPaths.KEY_SOURCE, r.source)
    }

    fun readReading(r: KeyValueReader): GlucoseReading? {
        val ts = r.getLong(DataPaths.KEY_TIMESTAMP, 0L)
        if (ts == 0L) return null
        return GlucoseReading(
            mgdl = r.getDouble(DataPaths.KEY_MGDL, 0.0),
            timestamp = ts,
            direction = r.getString(DataPaths.KEY_DIRECTION, "").ifBlank { null },
            deltaMgdl = if (r.getBoolean(DataPaths.KEY_HAS_DELTA, false)) r.getDouble(DataPaths.KEY_DELTA, 0.0) else null,
            source = r.getString(DataPaths.KEY_SOURCE, ""),
        )
    }

    fun writeSettings(s: GlucoseSettings, w: KeyValueWriter) {
        w.putString(DataPaths.KEY_DATA_SOURCE, s.source.name)
        w.putString(DataPaths.KEY_UNIT, s.unit.name)
        w.putDouble(DataPaths.KEY_LOW, s.lowMgdl)
        w.putDouble(DataPaths.KEY_HIGH, s.highMgdl)
        w.putString(DataPaths.KEY_NS_URL, s.nightscoutUrl)
        w.putString(DataPaths.KEY_NS_TOKEN, s.nightscoutToken)
        w.putBoolean(DataPaths.KEY_WATCH_FALLBACK, s.watchStandaloneFallback)
        w.putBoolean(DataPaths.KEY_ALERTS, s.alertsEnabled)
        w.putDouble(DataPaths.KEY_ALERT_LOW, s.alertLowMgdl)
        w.putDouble(DataPaths.KEY_ALERT_HIGH, s.alertHighMgdl)
        w.putLong(DataPaths.KEY_ALERT_NO_DATA, s.alertNoDataMin.toLong())
        w.putString(DataPaths.KEY_VIB_URGENT_LOW, s.vibUrgentLow.encode())
        w.putString(DataPaths.KEY_VIB_LOW, s.vibLow.encode())
        w.putString(DataPaths.KEY_VIB_HIGH, s.vibHigh.encode())
        w.putString(DataPaths.KEY_VIB_NO_DATA, s.vibNoData.encode())
        w.putString(DataPaths.KEY_CUSTOM_PATTERN, VibrationPattern.encode(s.customPattern))
        w.putBoolean(DataPaths.KEY_QUIET_CHARGING, s.quietCharging)
        w.putBoolean(DataPaths.KEY_URGENT_CHARGING, s.urgentWhileCharging)
        w.putLong(DataPaths.KEY_ALERT_SCREEN_SEC, s.alertScreenSec.toLong())
        w.putLong(DataPaths.KEY_THEME, s.theme.toLong())
        w.putLong(DataPaths.KEY_ZONE_COLORS, s.zoneColors.toLong())
    }

    fun readSettings(r: KeyValueReader): GlucoseSettings {
        val d = GlucoseSettings()
        return GlucoseSettings(
            source = runCatching { DataSource.valueOf(r.getString(DataPaths.KEY_DATA_SOURCE, d.source.name)) }.getOrDefault(d.source),
            unit = runCatching { GlucoseUnit.valueOf(r.getString(DataPaths.KEY_UNIT, d.unit.name)) }.getOrDefault(d.unit),
            lowMgdl = r.getDouble(DataPaths.KEY_LOW, d.lowMgdl),
            highMgdl = r.getDouble(DataPaths.KEY_HIGH, d.highMgdl),
            nightscoutUrl = r.getString(DataPaths.KEY_NS_URL, d.nightscoutUrl),
            nightscoutToken = r.getString(DataPaths.KEY_NS_TOKEN, d.nightscoutToken),
            watchStandaloneFallback = r.getBoolean(DataPaths.KEY_WATCH_FALLBACK, d.watchStandaloneFallback),
            alertsEnabled = r.getBoolean(DataPaths.KEY_ALERTS, d.alertsEnabled),
            alertLowMgdl = r.getDouble(DataPaths.KEY_ALERT_LOW, d.alertLowMgdl),
            alertHighMgdl = r.getDouble(DataPaths.KEY_ALERT_HIGH, d.alertHighMgdl),
            alertNoDataMin = r.getLong(DataPaths.KEY_ALERT_NO_DATA, d.alertNoDataMin.toLong()).toInt(),
            vibUrgentLow = AlertVibration.decode(r.getString(DataPaths.KEY_VIB_URGENT_LOW, ""), d.vibUrgentLow),
            vibLow = AlertVibration.decode(r.getString(DataPaths.KEY_VIB_LOW, ""), d.vibLow),
            vibHigh = AlertVibration.decode(r.getString(DataPaths.KEY_VIB_HIGH, ""), d.vibHigh),
            vibNoData = AlertVibration.decode(r.getString(DataPaths.KEY_VIB_NO_DATA, ""), d.vibNoData),
            customPattern = VibrationPattern.decode(r.getString(DataPaths.KEY_CUSTOM_PATTERN, "")),
            quietCharging = r.getBoolean(DataPaths.KEY_QUIET_CHARGING, d.quietCharging),
            urgentWhileCharging = r.getBoolean(DataPaths.KEY_URGENT_CHARGING, d.urgentWhileCharging),
            alertScreenSec = r.getLong(DataPaths.KEY_ALERT_SCREEN_SEC, d.alertScreenSec.toLong()).toInt().coerceIn(15, 600),
            theme = r.getLong(DataPaths.KEY_THEME, d.theme.toLong()).toInt().takeIf { it in AppTheme.ALL } ?: d.theme,
            zoneColors = r.getLong(DataPaths.KEY_ZONE_COLORS, d.zoneColors.toLong()).toInt().takeIf { it in GlucoseColors.ALL } ?: d.zoneColors,
        )
    }
}
