package com.g3rww.glucoface.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.g3rww.glucoface.shared.AppTheme
import com.g3rww.glucoface.shared.FoxColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated backdrop for the phone app, drawn for the current theme ([Pal.theme], design
 * "Themes: same layout, four looks"): a still layer (glow and orbit line art) under twinkling stars in three depth layers that drift slowly and move with scrolling
 * (parallax), plus an occasional shooting star. Cosmic: lilac stars, purple glow, dotted orbit.
 * Dawn: violet and peach stars on a sunrise glow. Orrery: fine star dust and thin orrery line art
 * (orbits with planets) in the main colour, white on black or black on white.
 *
 * Simple themes draw nothing (and so never animate).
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
        val count = (w * h / (density * density * (if (orrery) 1400f else 2600f))).toInt().coerceIn(60, 400)

        repeat(count) {
            val layer = random.nextInt(3) // 0 far, 2 near
            val pick = random.nextInt(14)
            val color = when (Pal.theme) {
                AppTheme.DAWN -> if (pick < 4) 0xFFF2A27E.toInt() else 0xFF7B3FA0.toInt()
                AppTheme.ORRERY_BLACK, AppTheme.ORRERY_WHITE -> Pal.TEXT
                else -> when (pick) {
                    0 -> FoxColors.FOX
                    1, 2 -> FoxColors.STAR
                    else -> FoxColors.TEXT
                }
            }
            val dust = if (orrery) 0.55f else 1f // Orrery: finer star dust
            stars += Star(
                x = random.nextFloat() * w,
                y = random.nextFloat() * h,
                r = (0.5f + layer * 0.45f + random.nextFloat() * 0.5f) * density * dust,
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
        if (w <= 0f || h <= 0f || Pal.simple) return // Simple: plain page colour, nothing animates
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame).coerceAtMost(100L)) / 1000f
        lastFrame = now
        val t = now / 1000f
        val animate = running && ValueAnimator.areAnimatorsEnabled()

        drawStill(canvas, w, h, resources.displayMetrics.density)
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
            paint.alpha = (twinkle * (120 + s.layer * 60) * (if (Pal.light) 0.8f else 1f)).toInt().coerceIn(0, 255)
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
            (alpha shl 24) or (streakColor and 0xFFFFFF), streakColor and 0xFFFFFF, Shader.TileMode.CLAMP,
        )
        streak.strokeWidth = 2.2f * d
        canvas.drawLine(headX, headY, tailX, tailY, streak)
    }

    private val orrery = AppTheme.isOrrery(Pal.theme)
    private val streakColor = when (Pal.theme) {
        AppTheme.DAWN -> 0xFFF2A27E.toInt()
        AppTheme.ORRERY_BLACK, AppTheme.ORRERY_WHITE -> Pal.TEXT
        else -> FoxColors.TEXT
    }

    /** The still layer: glows and orbit line art, scaled from the 390 px wide design. */
    private fun drawStill(c: Canvas, w: Float, h: Float, density: Float) {
        val k = w / 390f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun glow(cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
            p.shader = RadialGradient(0f, 0f, 1f, color, color and 0xFFFFFF, Shader.TileMode.CLAMP)
            c.save(); c.translate(cx, cy); c.scale(rx, ry); c.drawCircle(0f, 0f, 1f, p); c.restore()
            p.shader = null
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        fun ellipse(rx: Float, ry: Float, color: Int, width: Float, dotted: Boolean) {
            line.color = color
            line.strokeWidth = width * density
            line.strokeCap = Paint.Cap.ROUND
            line.pathEffect = if (dotted) DashPathEffect(floatArrayOf(0.1f, 9f * k), 0f) else null
            c.save(); c.translate(340f * k, 40f * k); c.rotate(-16f)
            c.drawOval(RectF(-rx * k, -ry * k, rx * k, ry * k), line)
            c.restore()
        }
        when (Pal.theme) {
            AppTheme.COSMIC -> {
                glow(0.9f * w, 0f, 0.75f * w, 0.35f * h, 0xCC59285C.toInt())
                glow(0f, 0.7f * h, 0.6f * w, 0.25f * h, 0x993B0A46.toInt())
                ellipse(250f, 72f, 0x29F7EEF8, 1.5f, false)
                ellipse(205f, 56f, 0x66E0B0FF, 2.5f, true)
            }
            AppTheme.DAWN -> {
                glow(0.9f * w, 0f, 0.8f * w, 0.38f * h, 0xBFFFB896.toInt())
                glow(0f, 0.75f * h, 0.7f * w, 0.3f * h, 0x73C8A0E8)
                ellipse(250f, 72f, 0x387B3FA0, 1.5f, false)
                ellipse(205f, 56f, 0xB3F2A27E.toInt(), 2.5f, true)
            }
            else -> {
                // Orrery: a sun at the top right, five orbits with planets, two faint arcs low left.
                val ink = Pal.TEXT and 0xFFFFFF
                fun a(alpha: Float) = ((alpha * 255).toInt() shl 24) or ink
                val cx = w - 40f * k
                val cy = 40f * k
                line.pathEffect = null
                line.strokeWidth = density
                for ((r, al) in listOf(70f to 0.35f, 120f to 0.28f, 185f to 0.22f, 260f to 0.16f, 345f to 0.12f)) {
                    line.color = a(al); c.drawCircle(cx, cy, r * k, line)
                }
                p.color = a(0.9f)
                for ((r, an, pr) in listOf(Triple(70f, 110f, 3f), Triple(120f, 150f, 4.5f), Triple(185f, 128f, 2.5f), Triple(260f, 160f, 6f), Triple(345f, 118f, 3.5f))) {
                    val rad = Math.toRadians(an.toDouble())
                    val px = cx + r * k * cos(rad).toFloat()
                    val py = cy + r * k * sin(rad).toFloat()
                    c.drawCircle(px, py, pr * k, p)
                    if (r == 260f) { line.color = a(0.9f); c.drawOval(RectF(px - 11f * k, py - 3.5f * k, px + 11f * k, py + 3.5f * k), line) }
                }
                line.color = a(0.8f); c.drawCircle(cx, cy, 14f * k, line)
                c.drawCircle(cx, cy, 4f * k, p)
                line.color = a(0.12f)
                for (r in floatArrayOf(120f, 190f)) c.drawCircle(-30f * k, h - 120f * k, r * k, line)
            }
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        running = isVisible
        lastFrame = 0L
        if (isVisible) invalidate()
    }
}
