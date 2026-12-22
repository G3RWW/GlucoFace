package com.g3rww.glucoface.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import com.g3rww.glucoface.shared.AppTheme
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Opening animation, played once when the app starts: the fox logo assembles from dots flying in
 * from the starfield, "GLUCOFACE" types in letter by letter with the version under it, then the whole thing zooms past and
 * fades to reveal the app. About 1.6 s; a tap skips it. Not shown with "Remove animations".
 */
class LaunchView(context: Context, private val ui: Ui, private val onDone: () -> Unit) : View(context) {

    private class Dot(val tx: Float, val ty: Float, val sx: Float, val sy: Float, val color: Int, val delay: Float)

    private val dots = mutableListOf<Dot>()
    // Logo cells per side of its 108 units. Cosmic's fox is itself drawn on a grid of 42;
    // Orrery's thin lines need a finer one.
    private val grid = when (AppTheme.family(Pal.theme)) {
        AppTheme.Family.COSMIC -> 42
        AppTheme.Family.SIMPLE -> 54
        AppTheme.Family.ORRERY -> 81
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ui.dots
        textAlign = Paint.Align.CENTER
        color = Pal.TEXT
        letterSpacing = 0.08f
    }
    private val version = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ui.mono
        textAlign = Paint.Align.CENTER
        color = Pal.MUTED
        textSize = ui.dpf(13f)
        letterSpacing = 0.12f
    }
    private val versionText = "v" + runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()
    private var t = 0f                         // 0..1 over the whole animation
    private var animator: ValueAnimator? = null
    private var finished = false

    init {
        setBackgroundColor(Pal.BG)
        isClickable = true
        setOnClickListener { finish() }
        contentDescription = "GlucoFace"
        sampleLogo()
    }

    /**
     * Draws the theme's fox into a small bitmap and keeps one dot per filled cell. Light themes
     * include the logo's round ground: their white parts would vanish on the light page.
     */
    private fun sampleLogo() {
        val step = 5
        val bmp = ThemeLogo.layers(context, grid * step, ground = Pal.light && !AppTheme.isOrrery(Pal.theme))
        val rnd = Random(7)
        val radius = grid / 3f // the visible 72 of 108 units
        for (gy in 0 until grid) for (gx in 0 until grid) {
            if (hypot(gx + 0.5f - grid / 2f, gy + 0.5f - grid / 2f) > radius) continue
            val c = bmp.getPixel(gx * step + step / 2, gy * step + step / 2)
            if (Color.alpha(c) < 128 || c == Pal.BG) continue
            val a = rnd.nextFloat() * 6.283f
            val r = 0.9f + rnd.nextFloat() * 0.9f
            dots += Dot(
                tx = gx.toFloat(), ty = gy.toFloat(),
                sx = (grid / 2f) + cos(a) * grid * r, sy = (grid / 2f) + sin(a) * grid * r,
                color = c, delay = rnd.nextFloat() * 0.35f,
            )
        }
        bmp.recycle()
    }

    fun start() {
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = TOTAL_MS
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = finish()
            })
            start()
        }
    }

    private fun finish() {
        if (finished) return
        finished = true
        animator?.removeAllListeners()
        animator?.cancel()
        onDone()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.removeAllListeners()
        animator?.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        // Phases (fractions of TOTAL_MS): dots fly 0..0.55, letters 0.45..0.75, exit 0.82..1.
        val exit = ((t - 0.82f) / 0.18f).coerceIn(0f, 1f)
        val exitEase = exit * exit
        val zoom = 1f + exitEase * 2.2f
        val fade = 1f - exitEase
        background?.alpha = (255 * (1f - exit.pow(0.6f))).toInt()

        val cell = min(w, h) * 0.72f / grid
        val ox = w / 2 - grid * cell / 2
        val oy = h * 0.42f - grid * cell / 2
        canvas.save()
        canvas.scale(zoom, zoom, w / 2, h * 0.42f)
        for (d in dots) {
            val p = ((t / 0.55f - d.delay) / (1f - 0.35f)).coerceIn(0f, 1f)
            val e = 1f - (1f - p).pow(3)
            if (p <= 0f) continue
            val x = ox + (d.sx + (d.tx - d.sx) * e) * cell + cell / 2
            val y = oy + (d.sy + (d.ty - d.sy) * e) * cell + cell / 2
            paint.color = d.color
            paint.alpha = (255 * min(1f, p * 3f) * fade).toInt()
            // Dots start small and grow to fill most of their cell.
            canvas.drawCircle(x, y, cell * (0.18f + 0.24f * e), paint)
        }
        canvas.restore()

        val word = "GLUCOFACE"
        val letters = (((t - 0.45f) / 0.3f).coerceIn(0f, 1f) * word.length).toInt()
        if (letters > 0) {
            text.textSize = ui.dpf(30f)
            text.alpha = (255 * fade).toInt()
            val y = oy + grid * cell * 5 / 6 + ui.dpf(64f) // under the visible part
            // Placed by the whole word's width, so letters don't shift as they appear.
            val full = text.measureText(word)
            val shown = word.substring(0, letters)
            text.textAlign = Paint.Align.LEFT
            canvas.drawText(shown, w / 2 - full / 2, y, text)
            text.textAlign = Paint.Align.CENTER
            // The version fades in under the name once it is typed.
            val v = ((t - 0.72f) / 0.08f).coerceIn(0f, 1f)
            if (v > 0f) {
                version.alpha = (255 * v * fade).toInt()
                canvas.drawText(versionText, w / 2, y + ui.dpf(30f), version)
            }
        }
        if (t < 1f) postInvalidateOnAnimation()
    }

    companion object {
        const val TOTAL_MS = 1_700L
    }
}
