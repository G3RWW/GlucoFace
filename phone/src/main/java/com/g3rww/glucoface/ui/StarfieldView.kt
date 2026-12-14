package com.g3rww.glucoface.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.g3rww.glucoface.shared.FoxColors
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated Cosmic fox backdrop for the phone app: twinkling stars in three depth layers that
 * drift slowly and move with scrolling (parallax), plus an occasional shooting star.
 *
 * Runs only while the screen is visible, at about 30 fps, and stands still when Android's
 * "Remove animations" setting is on.
 */
class StarfieldView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    private class Star(var x: Float, var y: Float, val r: Float, val layer: Int, val phase: Float, val speed: Float, val color: Int)

    private val stars = mutableListOf<Star>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val streak = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val random = Random(42)
    private var running = false
    private var lastFrame = 0L

    /** Scroll position of the content, for parallax. */
    var scrollOffset = 0f
        set(value) { field = value; invalidate() }

    // Shooting star state
    private var shootStart = 0L
    private var nextShoot = SystemClock.uptimeMillis() + 4_000L
    private var shootX = 0f
    private var shootY = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        stars.clear()
        val density = resources.displayMetrics.density
        val count = (w * h / (density * density * 2600f)).toInt().coerceIn(60, 220)
        repeat(count) {
            val layer = random.nextInt(3) // 0 far, 2 near
            val color = when (random.nextInt(14)) {
                0 -> FoxColors.FOX
                1, 2 -> FoxColors.STAR
                else -> FoxColors.TEXT
            }
            stars += Star(
                x = random.nextFloat() * w,
                y = random.nextFloat() * h,
                r = (0.5f + layer * 0.45f + random.nextFloat() * 0.5f) * density,
                layer = layer,
                phase = random.nextFloat() * 2f * PI.toFloat(),
                speed = 0.6f + random.nextFloat() * 1.6f,
                color = color,
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame).coerceAtMost(100L)) / 1000f
        lastFrame = now
        val t = now / 1000f
        val animate = running && ValueAnimator.areAnimatorsEnabled()

        for (s in stars) {
            if (animate) {
                // Slow drift down-left, faster for nearer layers.
                s.x -= dt * (2f + s.layer * 3f) * resources.displayMetrics.density
                s.y += dt * (1f + s.layer * 2f) * resources.displayMetrics.density
                if (s.x < -4f) s.x += w + 8f
                if (s.y > h + 4f) s.y -= h + 8f
            }
            val parallax = (scrollOffset * (0.04f + s.layer * 0.08f)) % h
            var y = s.y - parallax
            if (y < -4f) y += h + 8f
            val twinkle = if (animate) 0.55f + 0.45f * sin(t * s.speed + s.phase) else 0.8f
            paint.color = s.color
            paint.alpha = (twinkle * (120 + s.layer * 60)).toInt().coerceIn(0, 255)
            canvas.drawCircle(s.x, y, s.r, paint)
        }

        if (animate) drawShootingStar(canvas, now, w, h)
        if (animate) postInvalidateDelayed(33L) // ~30 fps is plenty for a backdrop
    }

    private fun drawShootingStar(canvas: Canvas, now: Long, w: Float, h: Float) {
        if (shootStart == 0L && now >= nextShoot) {
            shootStart = now
            shootX = w * (0.3f + random.nextFloat() * 0.7f)
            shootY = h * random.nextFloat() * 0.5f
        }
        if (shootStart == 0L) return
        val p = (now - shootStart) / 900f
        if (p >= 1f) {
            shootStart = 0L
            nextShoot = now + 5_000L + random.nextLong(9_000L)
            return
        }
        val d = resources.displayMetrics.density
        val len = 90f * d
        val headX = shootX - p * 260f * d
        val headY = shootY + p * 130f * d
        val tailX = headX + len * 0.9f
        val tailY = headY - len * 0.45f
        val alpha = (sin(p * PI).toFloat() * 255).toInt()
        streak.shader = LinearGradient(
            headX, headY, tailX, tailY,
            (alpha shl 24) or (FoxColors.TEXT and 0xFFFFFF), 0x00FF7A2F, Shader.TileMode.CLAMP,
        )
        streak.strokeWidth = 2.2f * d
        canvas.drawLine(headX, headY, tailX, tailY, streak)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        running = isVisible
        lastFrame = 0L
        if (isVisible) invalidate()
    }
}
