package com.g3rww.glucoface.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class GlucoseColorsTest {

    private class Store : KeyValueReader, KeyValueWriter {
        val map = mutableMapOf<String, Any>()
        override fun putDouble(key: String, value: Double) { map[key] = value }
        override fun putLong(key: String, value: Long) { map[key] = value }
        override fun putString(key: String, value: String) { map[key] = value }
        override fun putBoolean(key: String, value: Boolean) { map[key] = value }
        override fun getDouble(key: String, default: Double) = map[key] as? Double ?: default
        override fun getLong(key: String, default: Long) = map[key] as? Long ?: default
        override fun getString(key: String, default: String) = map[key] as? String ?: default
        override fun getBoolean(key: String, default: Boolean) = map[key] as? Boolean ?: default
    }

    @Test fun choiceIsStoredAndSent() {
        for (set in GlucoseColors.ALL) {
            val store = Store()
            DataMapCodec.writeSettings(GlucoseSettings(zoneColors = set), store)
            assertEquals(set, DataMapCodec.readSettings(store).zoneColors)
        }
    }

    @Test fun olderPhonesAndBackupsKeepTodaysColours() {
        assertEquals(GlucoseColors.COSMIC_FOX, DataMapCodec.readSettings(Store()).zoneColors)
        val unknown = Store().apply { putLong(DataPaths.KEY_ZONE_COLORS, 99) }
        assertEquals(GlucoseColors.COSMIC_FOX, DataMapCodec.readSettings(unknown).zoneColors)
    }

    private fun luminance(c: Int) = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (shift, weight) ->
        val v = (c shr shift and 0xFF) / 255.0
        weight * if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun contrast(a: Int, b: Int): Double {
        val (dark, light) = listOf(luminance(a), luminance(b)).sorted()
        return (light + 0.05) / (dark + 0.05)
    }

    /** On the darkest light card and the lightest dark card, and with their own text on them. */
    @Test fun everySetIsReadable() {
        for (set in GlucoseColors.ALL) for ((light, card) in listOf(true to 0xFFFFF8F7.toInt(), false to 0xFF200A30.toInt())) {
            val r = GlucoseColors.of(set, light)
            for (c in listOf(r.low, r.inRange, r.high)) {
                assertTrue("${GlucoseColors.NAMES[set]} light=$light on card", contrast(c, card) >= 4.5)
                assertTrue("${GlucoseColors.NAMES[set]} light=$light text", contrast(c, r.on) >= 4.5)
            }
        }
    }
}
