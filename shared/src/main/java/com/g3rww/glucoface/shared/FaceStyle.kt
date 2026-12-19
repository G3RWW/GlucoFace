package com.g3rww.glucoface.shared

/**
 * Watch face look, chosen in the phone app's face builder (no Samsung app needed).
 *
 * Android lets only the system editor change a watch face's own options, so the face reads
 * its style from data instead: the GlucoFace glucose complication carries it, packed into the
 * RANGED_VALUE min and max (the value itself stays the glucose zone):
 *
 *   min = -1 - code1     max = 1000 + code2
 *
 * Each code is a mixed-radix number of the option indexes below (first field = lowest digit).
 * watchface/tools/generate_watchface.py decodes it with the same field order and radixes.
 * Keep both in step.
 */
data class FaceStyle(
    val clockStyle: Int = 0,    // 0 digital, 1 analog, 2 analog + digital
    val handStyle: Int = 0,     // HAND_STYLES in the generator
    val accent: Int = 0,        // accent colours
    val glucoseStyle: Int = 0,  // 0 large, 1 large + bar, 2 compact
    val glucoseColors: Int = 0, // glucose colour themes
    val ring: Int = 0,          // 0 off, 1 top gauge, 2 halo
    val timeFont: Int = 0,      // TIME_FONTS in the generator
    val nightMode: Int = 0,     // 0 off, 1 22-07, 2 23-06, 3 21-06, 4 always
    val seconds: Int = 0,       // 0 off, 1 on
    val background: Int = 0,    // 0 black, 1 gradient, 2 my photo, 3 animated, 4 cosmic fox, 5 cosmic fox animated
    val glucoseFont: Int = 0,   // 0 GlucoFace texts in the time font, 1 system font
    /** Charging face while the watch charges (stored inverted: digit 0 = on, so older codes get it). */
    val chargingFace: Boolean = true,
    /**
     * Items the face draws itself, in the time font and accent (COMP_ITEMS: 0 = the slot's own
     * app complication). Positions: upper left / right (slots 6 / 7), lower left / right (1 / 2).
     */
    val itemTopLeft: Int = 0,
    val itemTopRight: Int = 0,
    val itemBottomLeft: Int = 0,
    val itemBottomRight: Int = 0,
    /**
     * Own colours (ARGB): accent, second (seconds), third (hour hand). Empty = made from the
     * [accent] preset. Not in the codes: the watch app hands them to the face as the glucose
     * complication's colour list (WFF 4). [accent] then holds the nearest preset, for older faces.
     */
    val colors: List<Int> = emptyList(),
) {
    /** The three colours the face draws with: accent, second, third. */
    fun palette(): List<Int> = if (colors.size == 3) colors else presetPalette(accent)

    fun code1(): Int = pack(CODE1, listOf(clockStyle, handStyle, accent, glucoseStyle, glucoseColors, ring))
    fun code2(): Int = pack(CODE2, code2Values())

    private fun code2Values() = listOf(
        timeFont, nightMode, seconds, background, glucoseFont,
        if (chargingFace) 0 else 1, itemTopLeft, itemTopRight, itemBottomLeft, itemBottomRight,
    )

    /** The face-drawn items by position: upper left, upper right, lower left, lower right. */
    fun items(): List<Int> = listOf(itemTopLeft, itemTopRight, itemBottomLeft, itemBottomRight)

    /** RANGED_VALUE min / max carrying this style. */
    fun rangeMin(): Float = (-1 - code1()).toFloat()

    /**
     * max = 1000 + the first five CODE2 fields, then the "colours sent" digit, then the fields
     * added in 2.9 (charging face, face-drawn items). Faces older than 2.9 read only the digits
     * they know; the generator's CODE2 has the same order.
     */
    fun rangeMax(): Float {
        val v = code2Values()
        val low = pack(CODE2.take(LOW_FIELDS), v.take(LOW_FIELDS))
        val high = pack(CODE2.drop(LOW_FIELDS), v.drop(LOW_FIELDS))
        return (MAX_BASE + low + COLORS_FLAG + COLORS_FLAG * 2 * high).toFloat()
    }

    companion object {
        const val MAX_BASE = 1000

        /**
         * Added to max by watch apps that send the colour list (2.8+): one more digit after
         * CODE2 ("colors" in the generator). Faces fall back to fixed colours without it.
         */
        val COLORS_FLAG: Int get() = CODE2.take(LOW_FIELDS).fold(1) { acc, f -> acc * f.second }

        /** CODE2 fields that come before the colours digit on the wire. */
        private const val LOW_FIELDS = 5

        // (name, radix) in digit order. Radixes leave room for a few more options.
        val CODE1 = listOf("clockStyle" to 3, "handStyle" to 9, "accent" to 16, "glucoseStyle" to 3, "glucoseColors" to 6, "ring" to 3)
        val CODE2 = listOf(
            "timeFont" to 11, "nightMode" to 5, "seconds" to 2, "background" to 7, "glucoseFont" to 2,
            "noChargingFace" to 2, "itemTL" to 5, "itemTR" to 5, "itemBL" to 5, "itemBR" to 5,
        )

        /**
         * Code layout version. 1 = before v2.6 (8 hand styles, 7 accents, no glucoseFont).
         * Codes saved or sent without a layout are layout 1 and are read with the old radixes.
         */
        const val LAYOUT = 2
        private val CODE1_V1 = listOf("clockStyle" to 3, "handStyle" to 8, "accent" to 7, "glucoseStyle" to 3, "glucoseColors" to 6, "ring" to 3)
        private val CODE2_V1 = listOf("timeFont" to 11, "nightMode" to 5, "seconds" to 2, "background" to 7)

        // Option labels for the builder (same order as the face).
        val CLOCK_STYLES = listOf("Digital", "Analog", "Analog + digital")
        val HAND_STYLES = listOf("Classic", "Slim", "Outline", "Lollipop", "Dot matrix", "Brutal slab", "Comet", "Orbit", "Orbit · dots")
        val ACCENTS = listOf(
            "Mint", "Ice", "Amber", "Rose", "Violet", "White", "Cosmic fox",
            "Coral", "Orange", "Lemon", "Lime", "Teal", "Sky", "Periwinkle", "Orchid", "Sand",
        )
        val ACCENT_COLORS = listOf(
            0xFF4DD0A1, 0xFF7FC8FF, 0xFFFFC857, 0xFFFF7AA2, 0xFFB39DFF, 0xFFFFFFFF, 0xFFE0B0FF,
            0xFFFF7F66, 0xFFFFA24D, 0xFFFFE66D, 0xFFB5F25E, 0xFF3EE0C8, 0xFF5CC8FF, 0xFF8FA2FF, 0xFFE28CFF, 0xFFE8D3B0,
        ).map { it.toInt() }
        val GLUCOSE_STYLES = listOf("Large", "Large + bar", "Compact")
        val GLUCOSE_COLORS = listOf("Classic", "Colour-blind", "Soft", "White in range", "Night", "Cosmic fox")
        /** low, in range, high, stale per theme. */
        val GLUCOSE_PALETTES = listOf(
            listOf(0xFFFF5C5C, 0xFF6EF0A0, 0xFFFFC14D, 0xFF8C8C8C),
            listOf(0xFFFF7A3D, 0xFF56B4E9, 0xFFF0E442, 0xFF8C8C8C),
            listOf(0xFFFF8FA3, 0xFF8EE6C9, 0xFFFFD38A, 0xFF8C8C8C),
            listOf(0xFFFF6B6B, 0xFFFFFFFF, 0xFFFFD166, 0xFF7A7A7A),
            listOf(0xFFB34747, 0xFF4F9E72, 0xFFB38A3A, 0xFF5A5A5A),
            listOf(0xFFFF3B5C, 0xFF5CE1FF, 0xFFFFD43B, 0xFF6E6A8C),
        ).map { p -> p.map { it.toInt() } }
        val RINGS = listOf("Off", "Top gauge", "Halo")
        val TIME_FONTS = listOf("System", "Digital", "Tall", "Mono", "Rounded", "Dot matrix", "Pixel", "Brutal", "Neon", "Wide", "Hairline")
        val NIGHT_MODES = listOf("Off", "22–07", "23–06", "21–06", "Always")
        val BACKGROUNDS = listOf("Black", "Gradient", "My photo", "Animated", "Cosmic fox", "Cosmic fox (animated)")
        const val BACKGROUND_PHOTO = 2
        const val HAND_ORBIT_DOTS = 8
        val GLUCOSE_FONTS = listOf("Time font", "System")
        /** What the face can draw itself (FaceComps board): 0 leaves the slot to its app. */
        val COMP_ITEMS = listOf("Any app", "Battery", "Steps", "Heart rate", "Weather")
        const val ITEM_APP = 0
        const val ITEM_BATTERY = 1
        const val ITEM_STEPS = 2
        const val ITEM_HEART = 3
        const val ITEM_WEATHER = 4

        private fun pack(fields: List<Pair<String, Int>>, values: List<Int>): Int {
            var code = 0
            var mult = 1
            for ((i, f) in fields.withIndex()) {
                code += values[i].coerceIn(0, f.second - 1) * mult
                mult *= f.second
            }
            return code
        }

        private fun unpack(fields: List<Pair<String, Int>>, code: Int): List<Int> {
            var rest = code
            return fields.map { (_, radix) -> (rest % radix).also { rest /= radix } }
        }

        /** Preset accent as a palette: the accent, a light tint of it for seconds, white hour hand. */
        fun presetPalette(accent: Int): List<Int> {
            val a = ACCENT_COLORS[accent.coerceIn(0, ACCENT_COLORS.lastIndex)]
            return listOf(a, mix(a, 0xFFFFFFFF.toInt(), 0.35f), 0xFFFFFFFF.toInt())
        }

        /** a..b by t, opaque. */
        fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * t).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        /** Index of the preset accent closest to [color] (for faces that only know presets). */
        fun nearestAccent(color: Int): Int = ACCENT_COLORS.indices.minBy { i ->
            val p = ACCENT_COLORS[i]
            var d = 0
            for (shift in intArrayOf(16, 8, 0)) {
                val x = ((p shr shift) and 0xFF) - ((color shr shift) and 0xFF)
                d += x * x
            }
            d
        }

        /** "FF4DD0A1,FFFFFFFF,…" (empty for preset colours). */
        fun colorsText(colors: List<Int>): String = colors.joinToString(",") { String.format("%08X", it) }

        fun parseColors(text: String?): List<Int> = text.orEmpty().split(',').mapNotNull {
            it.trim().takeIf { t -> t.length == 8 }?.toLongOrNull(16)?.toInt()
        }.takeIf { it.size == 3 } ?: emptyList()

        fun fromCodes(code1: Int, code2: Int, layout: Int = LAYOUT): FaceStyle {
            val a = unpack(if (layout < 2) CODE1_V1 else CODE1, code1)
            val b = unpack(if (layout < 2) CODE2_V1 else CODE2, code2)
            return FaceStyle(
                a[0], a[1], a[2], a[3], a[4], a[5], b[0], b[1], b[2], b[3], b.getOrElse(4) { 0 },
                chargingFace = b.getOrElse(5) { 0 } == 0,
                itemTopLeft = b.getOrElse(6) { 0 }, itemTopRight = b.getOrElse(7) { 0 },
                itemBottomLeft = b.getOrElse(8) { 0 }, itemBottomRight = b.getOrElse(9) { 0 },
            )
        }
    }
}
