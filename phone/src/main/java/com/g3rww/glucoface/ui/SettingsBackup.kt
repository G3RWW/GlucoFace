package com.g3rww.glucoface.ui

import com.g3rww.glucoface.shared.DataMapCodec
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.KeyValueReader
import com.g3rww.glucoface.shared.KeyValueWriter
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * Settings backup as a small JSON file (saved/opened with the system file picker), so a
 * reinstall or a new phone takes one tap to set up. Uses the same keys as the Data Layer.
 * Version 2 (3.3) adds own presets with their photos and the export time; version 1 files
 * still import, with no presets.
 * Note: the Nightscout token is included - keep the file private.
 */
object SettingsBackup {
    private const val FORMAT = "glucoface-settings"
    private const val VERSION = 2

    /** An own preset in a backup; [photo] is its JPEG, when it uses one. */
    class SavedPreset(val name: String, val style: FaceStyle, val photo: ByteArray?)

    /** A read backup. [style] is null in files made before the face builder; [exportedAt] 0 before 3.3. */
    class Backup(val settings: GlucoseSettings, val style: FaceStyle?, val presets: List<SavedPreset>, val exportedAt: Long)

    fun toJson(settings: GlucoseSettings, style: FaceStyle, presets: List<SavedPreset> = emptyList(), now: Long = System.currentTimeMillis()): String {
        val values = JSONObject()
        DataMapCodec.writeSettings(settings, object : KeyValueWriter {
            override fun putDouble(key: String, value: Double) { values.put(key, value) }
            override fun putLong(key: String, value: Long) { values.put(key, value) }
            override fun putString(key: String, value: String) { values.put(key, value) }
            override fun putBoolean(key: String, value: Boolean) { values.put(key, value) }
        })
        val list = JSONArray()
        for (p in presets) {
            val o = styleJson(p.style).put("name", p.name)
            p.photo?.let { o.put("photo", Base64.getEncoder().encodeToString(it)) }
            list.put(o)
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAt", now)
            .put("settings", values)
            .put("faceStyle", styleJson(style))
            .put("presets", list)
            .toString(2)
    }

    /** @throws IllegalArgumentException when the file is not a GlucoFace backup. */
    fun read(text: String): Backup {
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT) { "Not a GlucoFace settings file" }
        val settings = DataMapCodec.readSettings(reader(root.getJSONObject("settings")))
        val list = root.optJSONArray("presets") ?: JSONArray()
        val presets = (0 until list.length()).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            // A broken photo drops the photo, not the preset.
            val photo = o.optString("photo").takeIf { it.isNotEmpty() }?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            SavedPreset(o.optString("name").ifBlank { "?" }, styleOf(o), photo)
        }
        return Backup(settings, root.optJSONObject("faceStyle")?.let(::styleOf), presets, root.optLong("exportedAt", 0L))
    }

    private fun styleJson(style: FaceStyle) = JSONObject().put("code1", style.code1()).put("code2", style.code2())
        .put("layout", FaceStyle.LAYOUT).put("colors", FaceStyle.colorsText(style.colors))

    private fun styleOf(o: JSONObject) = FaceStyle.fromCodes(o.optInt("code1"), o.optInt("code2"), o.optInt("layout", 1))
        .copy(colors = FaceStyle.parseColors(o.optString("colors")))

    private fun reader(values: JSONObject) = object : KeyValueReader {
        override fun getDouble(key: String, default: Double) = values.optDouble(key, default)
        override fun getLong(key: String, default: Long) = values.optLong(key, default)
        override fun getString(key: String, default: String) = values.optString(key, default)
        override fun getBoolean(key: String, default: Boolean) = values.optBoolean(key, default)
    }
}
