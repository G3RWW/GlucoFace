package com.g3rww.glucoface.ui

import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.GlucoseSettings
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {

    private val settings = GlucoseSettings(source = DataSource.NIGHTSCOUT, nightscoutUrl = "https://my-site.example", lowMgdl = 75.0, alertsEnabled = true)
    private val look = FaceStyle(accent = 6, timeFont = 5, background = 4, colors = listOf(0xFFFF8800.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt()))

    @Test fun presetsWithPhotosRoundTrip() {
        val photo = byteArrayOf(-1, -40, -1, 0, 1, 2, 3) // any bytes; a JPEG starts FF D8 FF
        val presets = listOf(
            SettingsBackup.SavedPreset("Morning", FaceStyle(accent = 3, background = FaceStyle.BACKGROUND_PHOTO), photo),
            SettingsBackup.SavedPreset("My look 1", look, null),
        )
        val b = SettingsBackup.read(SettingsBackup.toJson(settings, look, presets, now = 1_798_000_000_000L))

        assertEquals(settings, b.settings)
        assertEquals(look, b.style)
        assertEquals(1_798_000_000_000L, b.exportedAt)
        assertEquals(listOf("Morning", "My look 1"), b.presets.map { it.name })
        assertEquals(presets.map { it.style }, b.presets.map { it.style })
        assertArrayEquals(photo, b.presets[0].photo)
        assertNull(b.presets[1].photo)
    }

    @Test fun noPresets() {
        val b = SettingsBackup.read(SettingsBackup.toJson(settings, look))
        assertTrue(b.presets.isEmpty())
        assertEquals(look, b.style)
    }

    /** A file from 3.2 and earlier (version 1): settings and look, no presets, no date. */
    @Test fun oldBackupStillImports() {
        val old = """
            {
              "format": "glucoface-settings",
              "version": 1,
              "settings": { "low": 80.0, "nsUrl": "https://old.example" },
              "faceStyle": { "code1": ${look.code1()}, "code2": ${look.code2()}, "layout": ${FaceStyle.LAYOUT}, "colors": "${FaceStyle.colorsText(look.colors)}" }
            }
        """.trimIndent()
        val b = SettingsBackup.read(old)
        assertEquals(80.0, b.settings.lowMgdl, 0.0)
        assertEquals("https://old.example", b.settings.nightscoutUrl)
        assertEquals(look, b.style)
        assertTrue(b.presets.isEmpty())
        assertEquals(0L, b.exportedAt)
    }

    /** Before the face builder a backup had no look at all. */
    @Test fun oldestBackupHasNoLook() {
        val b = SettingsBackup.read("""{"format":"glucoface-settings","version":1,"settings":{}}""")
        assertNull(b.style)
        assertEquals(GlucoseSettings(), b.settings)
    }

    @Test fun brokenPhotoKeepsThePreset() {
        val json = SettingsBackup.toJson(settings, look, listOf(SettingsBackup.SavedPreset("A", look, byteArrayOf(1))))
            .replace(Regex("\"photo\": \"[^\"]*\""), "\"photo\": \"%%not base64%%\"")
        val b = SettingsBackup.read(json)
        assertEquals("A", b.presets.single().name)
        assertNull(b.presets.single().photo)
    }

    @Test(expected = IllegalArgumentException::class)
    fun otherFilesAreRefused() {
        SettingsBackup.read("""{"format":"something-else","settings":{}}""")
    }
}
