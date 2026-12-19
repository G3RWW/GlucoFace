package com.g3rww.glucoface.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceStyleTest {

    @Test fun defaultIsZero() {
        assertEquals(0, FaceStyle().code1())
        assertEquals(0, FaceStyle().code2())
        assertEquals(FaceStyle(), FaceStyle.fromCodes(0, 0))
    }

    @Test fun everyOptionRoundTrips() {
        val last = FaceStyle(
            clockStyle = 2, handStyle = FaceStyle.HAND_ORBIT_DOTS, accent = FaceStyle.ACCENTS.size - 1,
            glucoseStyle = 2, glucoseColors = FaceStyle.GLUCOSE_COLORS.size - 1, ring = 2,
            timeFont = FaceStyle.TIME_FONTS.size - 1, nightMode = 4, seconds = 1,
            background = FaceStyle.BACKGROUNDS.size - 1, glucoseFont = 1, chargingFace = false,
            itemTopLeft = 4, itemTopRight = 3, itemBottomLeft = 2, itemBottomRight = 1,
        )
        assertEquals(last, FaceStyle.fromCodes(last.code1(), last.code2()))
        for (h in FaceStyle.HAND_STYLES.indices) for (a in FaceStyle.ACCENTS.indices) {
            val s = FaceStyle(clockStyle = 1, handStyle = h, accent = a, seconds = 1)
            assertEquals(s, FaceStyle.fromCodes(s.code1(), s.code2()))
        }
    }

    /** Codes saved before v2.6 (layout 1: 8 hands, 7 accents) still read as the same look. */
    @Test fun layoutOneCodesReadAsBefore() {
        // clock 1, hands 7 (Orbit), accent 4 (Violet), glucose 2, colours 5, ring 1 in the old radixes.
        val code1 = 1 + 7 * 3 + 4 * 3 * 8 + 2 * 3 * 8 * 7 + 5 * 3 * 8 * 7 * 3 + 1 * 3 * 8 * 7 * 3 * 6
        val code2 = 3 + 2 * 11 + 1 * 55 + 2 * 110
        val s = FaceStyle.fromCodes(code1, code2, layout = 1)
        assertEquals(
            FaceStyle(clockStyle = 1, handStyle = 7, accent = 4, glucoseStyle = 2, glucoseColors = 5, ring = 1,
                timeFont = 3, nightMode = 2, seconds = 1, background = 2),
            s,
        )
    }

    @Test fun labelsFitTheirRadix() {
        val radix1 = FaceStyle.CODE1.toMap()
        val radix2 = FaceStyle.CODE2.toMap()
        assertTrue(FaceStyle.HAND_STYLES.size <= radix1.getValue("handStyle"))
        assertEquals(FaceStyle.ACCENTS.size, FaceStyle.ACCENT_COLORS.size)
        assertTrue(FaceStyle.ACCENTS.size <= radix1.getValue("accent"))
        assertTrue(FaceStyle.TIME_FONTS.size <= radix2.getValue("timeFont"))
        assertTrue(FaceStyle.BACKGROUNDS.size <= radix2.getValue("background"))
        assertTrue(FaceStyle.GLUCOSE_FONTS.size <= radix2.getValue("glucoseFont"))
    }

    /** min/max travel as floats: every code must stay exact (below 2^24). */
    @Test fun codesStayExactAsFloats() {
        val max1 = FaceStyle.CODE1.fold(1) { m, f -> m * f.second }
        val max2 = FaceStyle.CODE2.fold(1) { m, f -> m * f.second }
        assertTrue(max1 < (1 shl 24) && max2 < (1 shl 24))
    }

    /** Own colours: saved as text and read back; anything malformed means "use the preset". */
    @Test fun coloursRoundTrip() {
        val colors = listOf(0xFF123456.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt())
        assertEquals(colors, FaceStyle.parseColors(FaceStyle.colorsText(colors)))
        assertEquals(emptyList<Int>(), FaceStyle.parseColors(""))
        assertEquals(emptyList<Int>(), FaceStyle.parseColors("FF123456,FFFFFFFF"))
        assertEquals(emptyList<Int>(), FaceStyle.parseColors("nonsense,FFFFFFFF,FF000000"))
    }

    @Test fun paletteIsOwnColoursOrPreset() {
        val preset = FaceStyle(accent = 3)
        assertEquals(FaceStyle.ACCENT_COLORS[3], preset.palette()[0])
        assertEquals(3, preset.palette().size)
        val own = listOf(1, 2, 3).map { it or 0xFF000000.toInt() }
        assertEquals(own, preset.copy(colors = own).palette())
    }

    /** max carries the "colours sent" flag on top of code2, as the face's CODE2 "colors" field. */
    @Test fun maxCarriesTheColoursFlag() {
        val style = FaceStyle(timeFont = 4, nightMode = 2, seconds = 1, background = 3, glucoseFont = 1)
        val rest = style.rangeMax().toInt() - FaceStyle.MAX_BASE
        assertEquals(style.code2(), rest % FaceStyle.COLORS_FLAG)
        assertEquals(1, rest / FaceStyle.COLORS_FLAG)
        assertTrue(style.rangeMax() < (1 shl 24))
    }

    /** 2.9 fields ride above the colours digit: older faces still read the first five and the flag. */
    @Test fun newFieldsSitAboveTheColoursDigit() {
        val style = FaceStyle(timeFont = 4, background = 3, chargingFace = false, itemTopLeft = 3, itemBottomRight = 2)
        val rest = style.rangeMax().toInt() - FaceStyle.MAX_BASE
        val flag = FaceStyle.COLORS_FLAG
        assertEquals(FaceStyle(timeFont = 4, background = 3).code2(), rest % flag)
        assertEquals(1, rest / flag % 2)
        val high = rest / (flag * 2)
        assertEquals(1, high % 2)               // no charging face
        assertEquals(3, high / 2 % 5)           // upper left: heart rate
        assertEquals(2, high / (2 * 125) % 5)   // lower right: steps
        assertTrue(FaceStyle(chargingFace = false, itemTopLeft = 4, itemTopRight = 4, itemBottomLeft = 4, itemBottomRight = 4,
            timeFont = 10, nightMode = 4, seconds = 1, background = 6, glucoseFont = 1).rangeMax() < (1 shl 24))
    }

    /** Styles saved before 2.9 get the charging face and leave every slot to its app. */
    @Test fun oldCodesGetChargingFaceAndAppSlots() {
        val s = FaceStyle.fromCodes(0, 3 + 2 * 11)
        assertTrue(s.chargingFace)
        assertEquals(listOf(0, 0, 0, 0), s.items())
    }
}
