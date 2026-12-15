package com.g3rww.glucoface.ui

import android.graphics.Bitmap
import android.graphics.Color
import com.g3rww.glucoface.shared.i18n.tr
import kotlin.math.abs
import kotlin.math.min

/**
 * Colour palettes from a photo: the photo's main colours, made readable on a black face.
 * A palette is (accent, second, third) as the face uses them: accent for the time, minute hand
 * and hour markers, second for the seconds, third for the hour hand. The face draws any colour
 * (WFF 4), so nothing is snapped to presets.
 */
object PhotoColours {

    class Palette(val name: String, val colors: List<Int>)

    /** 3 to 5 palettes, most photo-like first. Photos without strong colour get soft ones. */
    fun palettesFor(photo: Bitmap): List<Palette> {
        val peaks = huePeaks(photo)
        val tone = readable(averageTone(photo), minSat = 0.12f, maxSat = 0.3f)
        val white = Color.WHITE
        val out = mutableListOf<Palette>()
        if (peaks.isNotEmpty()) {
            val main = peaks[0]
            out += Palette(tr("Photo"), listOf(main, tint(main, 0.45f), white))
            out += Palette(tr("Tonal"), listOf(main, tint(main, 0.6f), tint(main, 0.8f)))
            if (peaks.size >= 2) {
                out += Palette(tr("Pair"), listOf(main, peaks[1], white))
                out += Palette(tr("Swapped"), listOf(peaks[1], main, tint(main, 0.75f)))
            }
            if (peaks.size >= 3) out += Palette(tr("Three colours"), listOf(main, peaks[2], peaks[1]))
            out += Palette(tr("Soft"), listOf(readable(main, 0.25f, 0.4f), tone, white))
        } else {
            out += Palette(tr("Soft"), listOf(tone, tint(tone, 0.5f), white))
            out += Palette(tr("Tonal"), listOf(tint(tone, 0.3f), tone, tint(tone, 0.8f)))
            out += Palette(tr("Mono"), listOf(white, 0xFFBDBDBD.toInt(), tone))
        }
        return out.distinctBy { it.colors }.take(5)
    }

    /** Up to 3 dominant, clearly different hues, as readable colours. */
    private fun huePeaks(photo: Bitmap): List<Int> {
        val small = Bitmap.createScaledBitmap(photo, 64, 64, true)
        val buckets = 36
        val weight = DoubleArray(buckets)
        val sumH = DoubleArray(buckets)
        val sumS = DoubleArray(buckets)
        val hsv = FloatArray(3)
        for (y in 0 until small.height) for (x in 0 until small.width) {
            Color.colorToHSV(small.getPixel(x, y), hsv)
            val (h, s, v) = Triple(hsv[0], hsv[1], hsv[2])
            if (s < 0.22f || v < 0.25f) continue // greys and shadows say nothing about the colour
            val b = (h / (360f / buckets)).toInt().coerceIn(0, buckets - 1)
            val w = (s * v).toDouble()
            weight[b] += w
            sumH[b] += h * w
            sumS[b] += s * w
        }
        if (small !== photo) small.recycle()
        // Neighbouring buckets count too, so a hue split across two buckets still wins.
        val score = DoubleArray(buckets) { weight[it] + 0.5 * (weight[(it + buckets - 1) % buckets] + weight[(it + 1) % buckets]) }
        val picked = mutableListOf<Int>()
        for (b in (0 until buckets).sortedByDescending { score[it] }) {
            if (weight[b] < 64 * 64 * 0.015) break
            // At least 40° away from hues already picked.
            if (picked.any { hueDistance(b, it, buckets) < 4 }) continue
            picked += b
            if (picked.size == 3) break
        }
        return picked.map { b ->
            val w = weight[b]
            Color.HSVToColor(floatArrayOf((sumH[b] / w).toFloat(), (sumS[b] / w).toFloat().coerceIn(0.45f, 0.85f), 0.95f))
        }
    }

    private fun hueDistance(a: Int, b: Int, n: Int) = abs(a - b).let { min(it, n - it) }

    private fun averageTone(photo: Bitmap): Int {
        val small = Bitmap.createScaledBitmap(photo, 16, 16, true)
        var r = 0L; var g = 0L; var b = 0L
        for (y in 0 until 16) for (x in 0 until 16) {
            val c = small.getPixel(x, y)
            r += Color.red(c); g += Color.green(c); b += Color.blue(c)
        }
        if (small !== photo) small.recycle()
        return Color.rgb((r / 256).toInt(), (g / 256).toInt(), (b / 256).toInt())
    }

    /** Same hue, saturation clamped, bright enough to read on black. */
    fun readable(color: Int, minSat: Float = 0.3f, maxSat: Float = 0.9f): Int {
        val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
        return Color.HSVToColor(floatArrayOf(hsv[0], hsv[1].coerceIn(minSat, maxSat), hsv[2].coerceAtLeast(0.85f)))
    }

    /** Towards white by [t]. */
    fun tint(color: Int, t: Float): Int {
        fun mix(c: Int) = (c + (255 - c) * t).toInt().coerceIn(0, 255)
        return Color.rgb(mix(Color.red(color)), mix(Color.green(color)), mix(Color.blue(color)))
    }
}
