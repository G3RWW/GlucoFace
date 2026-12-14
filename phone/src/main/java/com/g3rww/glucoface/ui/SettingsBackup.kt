package com.g3rww.glucoface.ui

import com.g3rww.glucoface.shared.DataMapCodec
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.KeyValueReader
import com.g3rww.glucoface.shared.KeyValueWriter
import org.json.JSONObject

/**
 * Settings backup as a small JSON file (saved/opened with the system file picker), so a
 * reinstall or a new phone takes one tap to set up. Uses the same keys as the Data Layer.
 * Note: the Nightscout token is included - keep the file private.
 */
object SettingsBackup {
    private const val FORMAT = "glucoface-settings"
    private const val VERSION = 1

    fun toJson(settings: GlucoseSettings): String {
        val values = JSONObject()
        DataMapCodec.writeSettings(settings, object : KeyValueWriter {
            override fun putDouble(key: String, value: Double) { values.put(key, value) }
            override fun putLong(key: String, value: Long) { values.put(key, value) }
            override fun putString(key: String, value: String) { values.put(key, value) }
            override fun putBoolean(key: String, value: Boolean) { values.put(key, value) }
        })
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("settings", values)
            .toString(2)
    }

    /** @throws IllegalArgumentException when the file is not a GlucoFace backup. */
    fun fromJson(text: String): GlucoseSettings {
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT) { "Not a GlucoFace settings file" }
        val values = root.getJSONObject("settings")
        return DataMapCodec.readSettings(object : KeyValueReader {
            override fun getDouble(key: String, default: Double) = values.optDouble(key, default)
            override fun getLong(key: String, default: Long) = values.optLong(key, default)
            override fun getString(key: String, default: String) = values.optString(key, default)
            override fun getBoolean(key: String, default: Boolean) = values.optBoolean(key, default)
        })
    }
}
