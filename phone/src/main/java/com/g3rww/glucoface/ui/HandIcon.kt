package com.g3rww.glucoface.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.LinearLayout

/** Small picture of a hand style (FaceStyle.HAND_STYLES order) for the hand cards. */
@SuppressLint("ViewConstructor")
class HandIcon(
    context: Context,
    private val ui: Ui,
    private val style: Int,
    /** Also draw a dial ring with 12 ticks (the "Analog" clock card). */
    private val dial: Boolean = false,
    sizeDp: Int = 40,
) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Pal.TEXT }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Pal.TEXT; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    init {
        layoutParams = LinearLayout.LayoutParams(ui.dp(sizeDp), ui.dp(sizeDp))
    }

    override fun onDraw(canvas: Canvas) {
        val c = width / 2f
        val cy = height / 2f
        val u = width / 40f
        if (dial) {
            stroke.strokeWidth = 1.5f * u
            canvas.drawCircle(c, cy, 18f * u, stroke)
            for (k in 0 until 12) {
                val a = Math.toRadians(k * 30.0)
                canvas.drawCircle(c + (Math.sin(a) * 14.5f * u).toFloat(), cy - (Math.cos(a) * 14.5f * u).toFloat(), (if (k % 3 == 0) 1.3f else 0.7f) * u, fill)
            }
        }
        // Hour hand to 10 o'clock and minute hand to 2 o'clock, both as a hand of this style.
        hand(canvas, c, cy, -60f, 11f * u, u)
        hand(canvas, c, cy, 60f, 16f * u, u)
        canvas.drawCircle(c, cy, 2f * u, fill)
    }

    private fun hand(canvas: Canvas, cx: Float, cy: Float, deg: Float, len: Float, u: Float) {
        canvas.save()
        canvas.rotate(deg, cx, cy)
        when (style) {
            0 -> canvas.drawRect(cx - 1.6f * u, cy - len, cx + 1.6f * u, cy, fill) // classic
            1 -> canvas.drawRect(cx - 0.7f * u, cy - len, cx + 0.7f * u, cy, fill) // slim
            2 -> { stroke.strokeWidth = u; canvas.drawRect(cx - 2f * u, cy - len, cx + 2f * u, cy, stroke) } // outline
            3 -> { // lollipop
                canvas.drawRect(cx - 0.7f * u, cy - len + 3f * u, cx + 0.7f * u, cy, fill)
                canvas.drawCircle(cx, cy - len + 2.5f * u, 2.6f * u, fill)
            }
            4 -> { var y = cy - 3f * u; while (y > cy - len) { canvas.drawCircle(cx, y, 1.3f * u, fill); y -= 3.4f * u } } // dot matrix
            5 -> canvas.drawRect(cx - 3f * u, cy - len, cx + 3f * u, cy + 3f * u, fill) // brutal slab
            6 -> { // comet: tapered, round head
                val p = Path().apply { moveTo(cx - 0.4f * u, cy); lineTo(cx - 2f * u, cy - len + 2f * u); lineTo(cx + 2f * u, cy - len + 2f * u); lineTo(cx + 0.4f * u, cy); close() }
                canvas.drawPath(p, fill)
                canvas.drawCircle(cx, cy - len + 2f * u, 2f * u, fill)
            }
            7 -> { stroke.strokeWidth = 1.2f * u; canvas.drawCircle(cx, cy - len + 3f * u, 3f * u, stroke); canvas.drawCircle(cx, cy - len + 3f * u, 1f * u, fill) } // orbit
            else -> for (k in 0 until 8) { // orbit · dots
                val a = Math.toRadians(k * 45.0)
                canvas.drawCircle(cx + (Math.cos(a) * 3.2f * u).toFloat(), cy - len + 3f * u + (Math.sin(a) * 3.2f * u).toFloat(), 0.9f * u, fill)
            }
        }
        canvas.restore()
    }
}

/** Dashed outline box for "add / choose another" buttons. */
class DashedBox(private val ui: Ui, color: Int = Pal.LINE) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = ui.dpf(2f)
        pathEffect = DashPathEffect(floatArrayOf(ui.dpf(6f), ui.dpf(4f)), 0f)
    }

    override fun draw(canvas: Canvas) {
        val h = p.strokeWidth / 2
        canvas.drawRect(bounds.left + h, bounds.top + h, bounds.right - h, bounds.bottom - h, p)
    }

    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { p.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
