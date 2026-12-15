package com.g3rww.glucoface.ui

import android.graphics.Bitmap
import android.graphics.Color
import com.g3rww.glucoface.shared.FaceStyle
import kotlin.math.abs
import kotlin.math.min

/**
 * Picks an accent from a photo. The watch face can only draw the colours it was built with, so
 * the photo's colour is matched to the nearest of FaceStyle.ACCENT_COLORS.
 */
object PhotoColours {

    /** Index into FaceStyle.ACCENTS, or null when the photo has no colour strong enough. */
    fun accentFor(photo: Bitmap): Int? {
        val small = Bitmap.createScaledBitmap(photo, 64, 64, true)
        // 24 hue buckets; each pixel votes with how vivid it is.
        val weight = DoubleArray(24)
        val sumH = DoubleArray(24)
        val sumS = DoubleArray(24)
        val sumV = DoubleArray(24)
        val hsv = FloatArray(3)
        for (y in 0 until small.height) for (x in 0 until small.width) {
            Color.colorToHSV(small.getPixel(x, y), hsv)
            val (h, s, v) = Triple(hsv[0], hsv[1], hsv[2])
            if (s < 0.25f || v < 0.3f) continue // greys and shadows say nothing about the colour
            val b = (h / 15f).toInt().coerceIn(0, 23)
            val w = (s * v).toDouble()
            weight[b] += w
            sumH[b] += h * w
            sumS[b] += s * w
            sumV[b] += v * w
        }
        if (small !== photo) small.recycle()
        // Neighbouring buckets count too, so a hue split across two buckets still wins.
        val best = (0 until 24).maxByOrNull { weight[it] + 0.5 * (weight[(it + 23) % 24] + weight[(it + 1) % 24]) } ?: return null
        if (weight[best] < 64 * 64 * 0.02) return null
        val w = weight[best]
        val colour = Color.HSVToColor(floatArrayOf(
            (sumH[best] / w).toFloat(),
            (sumS[best] / w).toFloat().coerceIn(0.45f, 0.85f),
            // Readable on black: bright enough for the time digits.
            (sumV[best] / w).toFloat().coerceAtLeast(0.85f),
        ))
        return nearestAccent(colour)
    }

    /** Nearest accent by hue first (what people see as "the colour"), then saturation / value. */
    fun nearestAccent(colour: Int): Int {
        val a = FloatArray(3).also { Color.colorToHSV(colour, it) }
        val b = FloatArray(3)
        return FaceStyle.ACCENT_COLORS.indices.minByOrNull { i ->
            Color.colorToHSV(FaceStyle.ACCENT_COLORS[i], b)
            if (b[1] < 0.15f) return@minByOrNull 10f // white: only if nothing else fits
            val dh = abs(a[0] - b[0]).let { min(it, 360f - it) } / 180f
            dh * 3f + abs(a[1] - b[1]) + abs(a[2] - b[2]) * 0.5f
        } ?: 0
    }
}
