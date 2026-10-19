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

    fun saveReading(reading: GlucoseReading) {
        prefs.edit().also { DataMapCodec.writeReading(reading, writer(it, "r_")) }.apply()
    }

    fun settings(): GlucoseSettings = DataMapCodec.readSettings(reader("s_"))

    fun saveSettings(settings: GlucoseSettings) {
        prefs.edit().also { DataMapCodec.writeSettings(settings, writer(it, "s_")) }.apply()
    }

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
