package com.g3rww.glucoface.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.PathParser
import com.g3rww.glucoface.shared.AppTheme
import com.g3rww.glucoface.shared.Buzz
import com.g3rww.glucoface.shared.VibrationPattern
import kotlin.math.cos
import kotlin.math.sin

/**
 * An icon in the look of the theme (3.3, design "Icons follow the theme"): clean lines on Simple,
 * dot matrix on Cosmic, thin orbit lines with small planets on Orrery.
 */
class ThemeIcon(private val name: String, color: Int, private val sizePx: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    var color: Int
        get() = paint.color
        set(value) { paint.color = value; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        when (AppTheme.family(Pal.theme)) {
            AppTheme.Family.SIMPLE -> LINES[name]?.let { drawLines(canvas, it, 2f) }
            AppTheme.Family.ORRERY -> ORBITS[name]?.let { drawLines(canvas, it, 1.25f) }
            AppTheme.Family.COSMIC -> DOTS[name]?.let { drawDots(canvas, it) }
        }
    }

    private fun drawLines(canvas: Canvas, icon: Lines, stroke: Float) {
        val s = bounds.width() / 24f
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(s, s)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(icon.path, paint)
        paint.style = Paint.Style.FILL
        for ((x, y, r) in icon.planets) canvas.drawCircle(x, y, r, paint)
        canvas.restore()
    }

    private fun drawDots(canvas: Canvas, rows: List<String>) {
        val s = bounds.width() / 24f
        for ((y, row) in rows.withIndex()) for ((x, ch) in row.withIndex()) {
            if (ch == '.') continue
            val r = if (ch == 'O') 2.1f else 1.3f
            canvas.drawCircle(bounds.left + (3 + x * 3) * s, bounds.top + (3 + y * 3) * s, r * s, paint)
        }
    }

    override fun getIntrinsicWidth() = sizePx
    override fun getIntrinsicHeight() = sizePx
    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    /** SVG path data on a 24 x 24 grid, and filled circles (x, y, radius). */
    private class Lines(data: String, vararg val planets: Triple<Float, Float, Float>) {
        val path: Path = PathParser.createPathFromPathData(data)
    }

    private companion object {
        fun ring(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"
        fun planet(x: Float, y: Float, r: Float = 2f) = Triple(x, y, r)

        /** 7 x 7 grid: "X" dot, "O" big dot. */
        val DOTS = mapOf(
            "home" to listOf(".......", "......X", "....XX.", "..XX...", ".X.....", "X......", "......."),
            "face" to listOf("..XXX..", ".X...X.", "X..X..X", "X..XX.X", "X.....X", ".X...X.", "..XXX.."),
            "alerts" to listOf("...X...", "..XXX..", ".XXXXX.", ".XXXXX.", ".XXXXX.", "XXXXXXX", "...O..."),
            "data" to listOf("...X...", "..XXX..", "..XXX..", ".XXXXX.", ".XXXXX.", ".XXXXX.", "..XXX.."),
            "app" to listOf(".......", "XXXXOXX", ".......", "XOXXXXX", ".......", "XXXOXXX", "......."),
            "back" to listOf("...X...", "..X....", ".X.....", "XXXXXXX", ".X.....", "..X....", "...X..."),
            "sync" to listOf("..XXX..", ".X...X.", "X......", "X...XXX", "X....XX", ".X...X.", "..XXX.."),
            "out" to listOf("...XXXX", ".....XX", "....X.X", "...X..X", "..X....", ".X.....", "X......"),
            "bolt" to listOf("....XX.", "...XX..", "..XX...", ".XXXXX.", "...XX..", "..XX...", ".XX...."),
            "photo" to listOf("XXXXXXX", "X.....X", "X.O...X", "X...X.X", "X..XXXX", "XXXXXXX", "......."),
            "wave" to listOf(".......", "X..X..X", ".XX.XX.", ".......", "X..X..X", ".XX.XX.", "......."),
        )

        val LINES = mapOf(
            "home" to Lines("M3 17l6-6 4 4 8-9"),
            "face" to Lines(ring(12f, 12f, 9f) + "M12 7v5l3.5 2"),
            "alerts" to Lines("M6 17v-6a6 6 0 0 1 12 0v6l2 2H4l2-2zM10.5 22h3"),
            "data" to Lines("M12 3c4 4.5 6 7.5 6 11a6 6 0 0 1-12 0c0-3.5 2-6.5 6-11z"),
            "app" to Lines("M3 6h9M18 6h3M3 12h2M11 12h10M3 18h8M17 18h4" + ring(15f, 6f, 2.5f) + ring(8f, 12f, 2.5f) + ring(14f, 18f, 2.5f)),
            "back" to Lines("M20 12H4M10 6l-6 6 6 6"),
            "sync" to Lines("M20 10a8 8 0 0 0-14.5-3L4 9M4 4v5h5M4 14a8 8 0 0 0 14.5 3l1.5-2M20 20v-5h-5"),
            "out" to Lines("M6 18L18 6M9 6h9v9"),
            "bolt" to Lines("M13 3L5 14h6l-1 7 8-11h-6l1-7z"),
            "photo" to Lines("M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM4 18l6-5 3 2.5 4-4.5 4 4" + ring(8.5f, 9.5f, 1.5f)),
            "wave" to Lines("M3 12h3l2.5-6 4 12 3-9 1.5 3h4"),
        )

        val ORBITS = mapOf(
            "home" to Lines("M3.5 18C10 18 11 7 20 6", planet(3.5f, 18f), planet(20f, 6f, 2.4f), planet(11.4f, 12.4f, 1.5f)),
            "face" to Lines(ring(12f, 12f, 9f) + "M12 12V6.5M12 12l4 2.5", planet(12f, 12f, 1.4f), planet(12f, 6f), planet(16.3f, 14.6f, 1.6f)),
            "alerts" to Lines("M6 17v-6a6 6 0 0 1 12 0v6M3.5 17h17", planet(12f, 20.6f, 2.1f)),
            "data" to Lines("M12 2.5c4 4.5 6.5 8 6.5 11.5a6.5 6.5 0 0 1-13 0c0-3.5 2.5-7 6.5-11.5z", planet(12f, 14.5f, 2.3f)),
            "app" to Lines("M3 6h18M3 12h18M3 18h18", planet(15.5f, 6f, 2.4f), planet(8f, 12f, 2.4f), planet(13.5f, 18f, 2.4f)),
            "back" to Lines("M20 12H4M9.5 6.5L4 12l5.5 5.5", planet(20f, 12f)),
            "sync" to Lines("M19.5 8.5A8.3 8.3 0 1 0 20.3 12M20.5 4v4.5H16", planet(20.3f, 12.5f), planet(12f, 12f, 1.5f)),
            "out" to Lines("M6 18L18 6M10 6h8v8", planet(6f, 18f)),
            "bolt" to Lines("M13 3L5.5 14H11l-1 7 7.5-11H12l1-7z", planet(13f, 3f, 1.6f), planet(10f, 21f, 1.6f)),
            "photo" to Lines("M3 4h18v16H3zM3 17.5C8 11 12 19 21 11", planet(8.5f, 9f)),
            "wave" to Lines("M3 12c2-8 4-8 6 0s4 8 6 0 4-8 6 0", planet(3f, 12f, 1.6f), planet(12f, 12f, 1.6f), planet(21f, 12f, 1.6f)),
        )
    }
}

/**
 * Mark under the selected tab: an ellipse with a small planet that swings into place, or a plain
 * bar on Simple.
 */
class OrbitView(context: Context) : View(context) {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Pal.ACCENT; style = Paint.Style.STROKE }
    private val planet = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Pal.TEXT }
    private val oval = RectF()
    private var angle = -40f

    fun play() {
        if (!ValueAnimator.areAnimatorsEnabled()) { angle = -40f; invalidate(); return }
        ValueAnimator.ofFloat(140f, 320f).apply {
            duration = 600L
            interpolator = DecelerateInterpolator()
            addUpdateListener { angle = it.animatedValue as Float; invalidate() }
        }.start()
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        if (Pal.simple) {
            ring.style = Paint.Style.FILL
            return canvas.drawRect(width / 2f - 11 * d, height / 2f - 1.5f * d, width / 2f + 11 * d, height / 2f + 1.5f * d, ring)
        }
        ring.strokeWidth = 1.5f * d
        val rx = width / 2f - 2 * d
        val ry = height / 2f - 1.5f * d
        oval.set(width / 2f - rx, height / 2f - ry, width / 2f + rx, height / 2f + ry)
        canvas.drawOval(oval, ring)
        val a = Math.toRadians(angle.toDouble())
        canvas.drawCircle(width / 2f + rx * cos(a).toFloat(), height / 2f + ry * sin(a).toFloat(), 1.8f * d, planet)
    }
}

/** Row of 20 dots split low / in range / high, for "time in range". */
class TirDotsView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var low = 0
    private var high = 0
    private var hasData = false

    fun set(lowShare: Double, highShare: Double) {
        low = (lowShare * N).let { if (lowShare > 0 && it < 1) 1 else it.toInt() }
        high = (highShare * N).let { if (highShare > 0 && it < 1) 1 else it.toInt() }
        hasData = true
        invalidate()
    }

    fun clear() { hasData = false; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (14 * resources.displayMetrics.density).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val r = 6f * resources.displayMetrics.density
        val step = (width - 2 * r) / (N - 1)
        for (i in 0 until N) {
            paint.color = when {
                !hasData -> Pal.RAISED
                i < low -> Pal.LOW
                i >= N - high -> Pal.HIGH
                else -> Pal.IN_RANGE
            }
            canvas.drawCircle(r + i * step, height / 2f, r, paint)
        }
    }

    companion object { private const val N = 20 }
}

/**
 * A vibration pattern drawn to scale: one bar per buzz (taller = stronger), across the 4 s
 * limit, so you can see how much room is left.
 */
class PatternView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    var buzzes: List<Buzz> = emptyList()
        set(value) { field = value; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (56 * resources.displayMetrics.density).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        // 4 s track as dots
        paint.color = Pal.RAISED
        var x = 2 * d
        while (x < w) { canvas.drawCircle(x, h / 2, 1.2f * d, paint); x += 6 * d }
        val perMs = w / VibrationPattern.MAX_MS
        var t = 0f
        for ((i, b) in buzzes.withIndex()) {
            if (i > 0) t += VibrationPattern.GAP_MS
            val bh = h * (0.35f + 0.3f * b.level)
            rect.set(t * perMs, (h - bh) / 2, (t + b.ms) * perMs, (h + bh) / 2)
            paint.color = when (b.level) { 0 -> Pal.MUTED; 1 -> Pal.ACCENT; else -> Pal.TEXT }
            canvas.drawRoundRect(rect, 2 * d, 2 * d, paint)
            t += b.ms
        }
    }
}

/** Thin horizontal meter (battery budget). */
class MeterView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var fraction = 0f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }
    var color = Pal.ACCENT
        set(value) { field = value; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (10 * resources.displayMetrics.density).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        paint.color = Pal.RAISED
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = color
        canvas.drawRect(0f, 0f, width * fraction, height.toFloat(), paint)
    }
}
