package com.g3rww.glucoface.shared.i18n

import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.GlucoseColors
import com.g3rww.glucoface.shared.VibrationPattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every English text the apps show has a Lithuanian and a Russian translation, with the same arguments. */
class I18nTest {

    private val tables = mapOf("lt" to StringsLt.map, "ru" to StringsRu.map)

    /** The tr("…") keys in the phone and watch sources, as the compiler sees them. */
    private fun sourceKeys(): Set<String> {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").exists() || File(it, "settings.gradle").exists() }
        val call = Regex("""\btr\("((?:[^"\\]|\\.)*)"""")
        return listOf("phone", "wear").flatMap { module ->
            File(root, "$module/src/main/java").walkTopDown().filter { it.extension == "kt" }
                .flatMap { file -> call.findAll(file.readText()).map { unescape(it.groupValues[1]) } }
                .toList()
        }.toSet()
    }

    private fun unescape(s: String) = s.replace("\\$", "$").replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\")

    /** Labels passed to tr() through a variable. */
    private val labelKeys: List<String> =
        FaceStyle.CLOCK_STYLES + FaceStyle.HAND_STYLES + FaceStyle.ACCENTS + FaceStyle.GLUCOSE_STYLES +
            FaceStyle.GLUCOSE_COLORS + FaceStyle.RINGS + FaceStyle.TIME_FONTS + FaceStyle.NIGHT_MODES +
            FaceStyle.BACKGROUNDS + FaceStyle.GLUCOSE_FONTS + GlucoseColors.NAMES + VibrationPattern.Preset.entries.map { it.label } +
            listOf("soft", "normal", "strong")

    @Test fun sourcesFound() {
        assertTrue("found no tr() calls; is the test running from the project?", sourceKeys().size > 100)
    }

    @Test fun everyTextIsTranslated() {
        val keys = sourceKeys().filter { k -> k.any { it.isLetter() } } + labelKeys
        for ((lang, map) in tables) {
            val missing = keys.filter { it !in map }.distinct()
            assertTrue("$lang is missing: ${missing.joinToString(" | ")}", missing.isEmpty())
        }
    }

    @Test fun argumentsMatch() {
        val arg = Regex("""%(\d+\$)?[.\d]*[sdf%]""")
        for ((lang, map) in tables) for ((en, text) in map) {
            assertEquals("$lang: $en", arg.findAll(en).map { it.value }.sorted().toList(), arg.findAll(text).map { it.value }.sorted().toList())
        }
    }

    @Test fun sameKeysInBothLanguages() {
        assertEquals(StringsLt.map.keys, StringsRu.map.keys)
    }
}
