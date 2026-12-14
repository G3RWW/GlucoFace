package com.g3rww.glucoface.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.g3rww.glucoface.shared.Buzz
import com.g3rww.glucoface.shared.VibrationPattern
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dot-matrix icon on a 7 x 7 grid ("X" dot, "O" big dot), same set as the design canvas.
 */
class DotIcon(private val name: String, color: Int, private val sizePx: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    var color: Int
        get() = paint.color
        set(value) { paint.color = value; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val rows = ICONS[name] ?: return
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

    companion object {
        val ICONS = mapOf(
            "home" to listOf(".......", "......X", "....XX.", "..XX...", ".X.....", "X......", "......."),
            "face" to listOf("..XXX..", ".X...X.", "X..X..X", "X..XX.X", "X.....X", ".X...X.", "..XXX.."),
            "alerts" to listOf("...X...", "..XXX..", ".XXXXX.", ".XXXXX.", ".XXXXX.", "XXXXXXX", "...O..."),
            "data" to listOf(".......", "XXXXOXX", ".......", "XOXXXXX", ".......", "XXXOXXX", "......."),
            "back" to listOf("...X...", "..X....", ".X.....", "XXXXXXX", ".X.....", "..X....", "...X..."),
            "sync" to listOf("..XXX..", ".X...X.", "X......", "X...XXX", "X....XX", ".X...X.", "..XXX.."),
            "out" to listOf("...XXXX", ".....XX", "....X.X", "...X..X", "..X....", ".X.....", "X......"),
            "bolt" to listOf("....XX.", "...XX..", "..XX...", ".XXXXX.", "...XX..", "..XX...", ".XX...."),
            "photo" to listOf("XXXXXXX", "X.....X", "X.O...X", "X...X.X", "X..XXXX", "XXXXXXX", "......."),
            "wave" to listOf(".......", "X..X..X", ".XX.XX.", ".......", "X..X..X", ".XX.XX.", "......."),
            "chev" to listOf(".......", "..X....", "...X...", "....X..", "...X...", "..X....", "......."),
        )
    }
}

/** Orbit mark under the selected tab: an ellipse with a small planet that swings into place. */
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
