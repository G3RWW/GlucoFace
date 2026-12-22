package com.g3rww.glucoface.shared

import android.content.Context
import android.content.SharedPreferences

/**
 * SharedPreferences-backed store for the latest reading and settings.
 * Plain prefs are enough here: a handful of values, written at most every 5 minutes.
 */
class PrefsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("glucoface", Context.MODE_PRIVATE)

    fun latestReading(): GlucoseReading? = DataMapCodec.readReading(reader("r_"))

    /** Saves the latest reading and adds it to the graph history. */
    fun saveReading(reading: GlucoseReading) {
        prefs.edit().also { DataMapCodec.writeReading(reading, writer(it, "r_")) }.apply()
        addToHistory(GlucosePoint(reading.timestamp, reading.mgdl))
    }

    fun settings(): GlucoseSettings = DataMapCodec.readSettings(reader("s_"))

    fun saveSettings(settings: GlucoseSettings) {
        prefs.edit().also { DataMapCodec.writeSettings(settings, writer(it, "s_")) }.apply()
    }

    /**
     * Calls [onChange] on the main thread when the app theme or the glucose colours change, also from another component
     * of the app. Android keeps only a weak reference: hold on to the result, and pass it to
     * [stopObserving] when done.
     */
    fun observeTheme(onChange: () -> Unit): SharedPreferences.OnSharedPreferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "s_" + DataPaths.KEY_THEME || key == "s_" + DataPaths.KEY_ZONE_COLORS) onChange()
        }
            .also { prefs.registerOnSharedPreferenceChangeListener(it) }

    fun stopObserving(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    fun history(): List<GlucosePoint> = GlucoseHistory.decode(prefs.getString("history", "") ?: "")

    fun saveHistory(points: List<GlucosePoint>) {
        prefs.edit().putString("history", GlucoseHistory.encode(points)).apply()
    }

    /** Adds readings to the graph history (keeps 24 h). */
    fun addToHistory(vararg added: GlucosePoint) {
        saveHistory(GlucoseHistory.merge(history(), added.toList()))
    }

    fun faceStyle(): FaceStyle =
        FaceStyle.fromCodes(prefs.getInt("style1", 0), prefs.getInt("style2", 0), prefs.getInt("styleLayout", 1))
            .copy(colors = FaceStyle.parseColors(prefs.getString("styleColors", "")))

    fun saveFaceStyle(style: FaceStyle) {
        prefs.edit().putInt("style1", style.code1()).putInt("style2", style.code2())
            .putInt("styleLayout", FaceStyle.LAYOUT)
            .putString("styleColors", FaceStyle.colorsText(style.colors)).apply()
    }

    fun batterySamples(): List<BatterySample> = BatteryLog.decode(prefs.getString("battery", "") ?: "")

    fun saveBatterySamples(samples: List<BatterySample>) {
        prefs.edit().putString("battery", BatteryLog.encode(samples)).apply()
    }

    fun alertLog(): List<AlertEntry> = AlertLog.decode(prefs.getString("alertLog", "") ?: "")

    fun saveAlertLog(entries: List<AlertEntry>) {
        prefs.edit().putString("alertLog", AlertLog.encode(entries)).apply()
    }

    /** Free-form small values (alert state, counters). */
    fun getLong(key: String, default: Long = 0L): Long = prefs.getLong("x_$key", default)
    fun putLong(key: String, value: Long) { prefs.edit().putLong("x_$key", value).apply() }
    fun getString(key: String): String = prefs.getString("x_$key", "") ?: ""
    fun putString(key: String, value: String) { prefs.edit().putString("x_$key", value).apply() }

    private fun reader(prefix: String) = object : KeyValueReader {
        // Doubles are stored as raw long bits; SharedPreferences has no double type.
        override fun getDouble(key: String, default: Double) =
            if (prefs.contains(prefix + key)) Double.fromBits(prefs.getLong(prefix + key, 0L)) else default
        override fun getLong(key: String, default: Long) = prefs.getLong(prefix + key, default)
        override fun getString(key: String, default: String) = prefs.getString(prefix + key, default) ?: default
        override fun getBoolean(key: String, default: Boolean) = prefs.getBoolean(prefix + key, default)
    }

    private fun writer(editor: SharedPreferences.Editor, prefix: String) = object : KeyValueWriter {
        override fun putDouble(key: String, value: Double) { editor.putLong(prefix + key, value.toRawBits()) }
        override fun putLong(key: String, value: Long) { editor.putLong(prefix + key, value) }
        override fun putString(key: String, value: String) { editor.putString(prefix + key, value) }
        override fun putBoolean(key: String, value: Boolean) { editor.putBoolean(prefix + key, value) }
    }
}
