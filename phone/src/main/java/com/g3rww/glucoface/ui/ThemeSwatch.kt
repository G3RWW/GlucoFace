package com.g3rww.glucoface.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import com.g3rww.glucoface.shared.AppTheme
import kotlin.random.Random

/**
 * Small picture of a theme for the picker (design "Theme picker"): its page colour with a few
 * stars or orbit lines, and the glucose card as a little dark window with its shadow. Auto shows
 * Cosmic and Dawn side by side.
 */
class ThemeSwatch(context: Context, private val theme: Int) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (theme == AppTheme.AUTO) {
            canvas.save(); canvas.clipRect(0f, 0f, w / 2, h); look(canvas, AppTheme.COSMIC, w, h); canvas.restore()
            canvas.save(); canvas.clipRect(w / 2, 0f, w, h); look(canvas, AppTheme.DAWN, w, h); canvas.restore()
        } else if (theme == AppTheme.SIMPLE_AUTO) {
            canvas.save(); canvas.clipRect(0f, 0f, w / 2, h); look(canvas, AppTheme.SIMPLE_DARK, w, h); canvas.restore()
            canvas.save(); canvas.clipRect(w / 2, 0f, w, h); look(canvas, AppTheme.SIMPLE_LIGHT, w, h); canvas.restore()
        } else look(canvas, theme, w, h)
    }

    private fun look(c: Canvas, t: Int, w: Float, h: Float) {
        val (bg, win, shadow, ink) = Pal.swatch(t).toList()
        c.drawColor(bg)
        val r = Random(t)
        p.style = Paint.Style.FILL
        if (AppTheme.isSimple(t)) {
            // Plain: a small accent bar at the top right, then the card below without a shadow.
            p.color = Pal.colorsOf(t).accent.toInt()
            c.drawRect(w - 22 * d, 8 * d, w - 8 * d, 14 * d, p)
            val x = 8 * d
            val y = h - 24 * d
            p.color = win
            c.drawRect(x, y, x + 26 * d, y + 16 * d, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = d
            p.color = Pal.colorsOf(t).line.toInt()
            c.drawRect(x, y, x + 26 * d, y + 16 * d, p)
            p.style = Paint.Style.FILL
            p.color = Pal.IN_RANGE
            c.drawRect(x + 5 * d, y + 5 * d, x + 16 * d, y + 11 * d, p)
            return
        }
        if (AppTheme.isOrrery(t)) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = d * 0.8f
            p.color = (ink and 0xFFFFFF) or 0x55000000
            for (rad in floatArrayOf(18f, 32f, 48f)) c.drawCircle(w - 8 * d, 8 * d, rad * d, p)
            p.style = Paint.Style.FILL
            p.color = ink
            c.drawCircle(w - 8 * d - 32 * d * 0.7f, 8 * d + 32 * d * 0.7f, 2.2f * d, p)
            repeat(26) { p.color = (ink and 0xFFFFFF) or ((60 + r.nextInt(150)) shl 24); c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, 0.6f * d, p) }
        } else {
            val glow = if (t == AppTheme.DAWN) 0x99FFB896.toInt() else 0x9959285C.toInt()
            p.shader = android.graphics.RadialGradient(w, 0f, w * 0.8f, glow, glow and 0xFFFFFF, android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
            val star = if (t == AppTheme.DAWN) 0xFF7B3FA0.toInt() else 0xFFF7EEF8.toInt()
            repeat(12) { p.color = (star and 0xFFFFFF) or ((90 + r.nextInt(140)) shl 24); c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, 0.9f * d, p) }
        }
        // The glucose card: a small dark window with its hard shadow and border.
        val x = 8 * d
        val y = h - 24 * d
        p.color = shadow
        c.drawRect(x + 3 * d, y + 3 * d, x + 29 * d, y + 19 * d, p)
        p.color = win
        c.drawRect(x, y, x + 26 * d, y + 16 * d, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * d
        p.color = if (AppTheme.isLight(t)) shadow else ink
        c.drawRect(x, y, x + 26 * d, y + 16 * d, p)
        p.style = Paint.Style.FILL
        p.color = Pal.IN_RANGE
        c.drawRect(x + 5 * d, y + 5 * d, x + 16 * d, y + 11 * d, p)
    }
}
