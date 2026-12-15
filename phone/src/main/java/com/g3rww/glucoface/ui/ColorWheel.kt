package com.g3rww.glucoface.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import com.g3rww.glucoface.shared.i18n.tr
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Hue / saturation wheel. Drag anywhere on it; brightness is a separate bar ([BrightnessBar]).
 * Any RGB colour can be reached: the watch face draws whatever it gets (WFF 4).
 */
@SuppressLint("ViewConstructor")
class ColorWheel(context: Context, private val ui: Ui) : View(context) {

    /** Hue 0..360, saturation 0..1, value 0..1. */
    val hsv = floatArrayOf(0f, 1f, 1f)
    var onChange: (() -> Unit)? = null

    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    val color: Int get() = Color.HSVToColor(hsv)

    fun set(color: Int) {
        Color.colorToHSV(color, hsv)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val side = min(w, ui.dp(260))
        setMeasuredDimension(w, side)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val cx = w / 2f
        val cy = h / 2f
        val r = radius()
        val hues = IntArray(7) { Color.HSVToColor(floatArrayOf((it * 60f) % 360f, 1f, 1f)) }
        // Android's sweep runs clockwise from 3 o'clock, as does the angle used in touch().
        disc.shader = ComposeShader(
            SweepGradient(cx, cy, hues, null),
            RadialGradient(cx, cy, r, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP),
            PorterDuff.Mode.SRC_OVER,
        )
    }

    private fun radius() = min(width, height) / 2f - ui.dpf(10f)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = radius()
        canvas.drawCircle(cx, cy, r, disc)
        dim.color = Color.argb(((1f - hsv[2]) * 255).toInt(), 0, 0, 0)
        canvas.drawCircle(cx, cy, r, dim)
        ring.color = Pal.LINE
        ring.strokeWidth = ui.dpf(2f)
        canvas.drawCircle(cx, cy, r, ring)
        // Picked point: a square marker, like the rest of the app.
        val a = Math.toRadians(hsv[0].toDouble())
        val px = cx + (cos(a) * hsv[1] * r).toFloat()
        val py = cy + (sin(a) * hsv[1] * r).toFloat()
        val s = ui.dpf(9f)
        fill.color = color
        canvas.drawRect(px - s, py - s, px + s, py + s, fill)
        ring.color = if (hsv[2] > 0.6f) Pal.BG else Pal.TEXT
        ring.strokeWidth = ui.dpf(3f)
        canvas.drawRect(px - s, py - s, px + s, py + s, ring)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> parent.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_MOVE -> {}
            MotionEvent.ACTION_UP -> { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); return true }
            else -> return true
        }
        val dx = event.x - width / 2f
        val dy = event.y - height / 2f
        var deg = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
        if (deg < 0) deg += 360f
        hsv[0] = deg
        hsv[1] = (hypot(dx, dy) / radius()).coerceIn(0f, 1f)
        if (hsv[2] < 0.15f) hsv[2] = 1f // dragging on a black wheel should show something
        invalidate()
        onChange?.invoke()
        return true
    }
}

/** Brightness (HSV value) bar for [ColorWheel]. */
@SuppressLint("ViewConstructor")
class BrightnessBar(context: Context, private val ui: Ui, private val wheel: ColorWheel) : View(context) {
    var onChange: (() -> Unit)? = null
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), ui.dp(36))

    override fun onDraw(canvas: Canvas) {
        val pad = ui.dpf(10f)
        val top = ui.dpf(8f)
        val bottom = height - ui.dpf(8f)
        val full = Color.HSVToColor(floatArrayOf(wheel.hsv[0], wheel.hsv[1], 1f))
        bar.shader = LinearGradient(pad, 0f, width - pad, 0f, Color.BLACK, full, Shader.TileMode.CLAMP)
        canvas.drawRect(pad, top, width - pad, bottom, bar)
        ring.color = Pal.LINE
        ring.strokeWidth = ui.dpf(2f)
        canvas.drawRect(pad, top, width - pad, bottom, ring)
        val x = pad + wheel.hsv[2] * (width - 2 * pad)
        ring.color = Pal.TEXT
        ring.strokeWidth = ui.dpf(3f)
        canvas.drawRect(x - ui.dpf(5f), ui.dpf(2f), x + ui.dpf(5f), height - ui.dpf(2f), ring)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) parent.requestDisallowInterceptTouchEvent(true)
        val pad = ui.dpf(10f)
        wheel.hsv[2] = ((event.x - pad) / (width - 2 * pad)).coerceIn(0f, 1f)
        wheel.invalidate()
        invalidate()
        onChange?.invoke()
        return true
    }

    companion object {
        /**
         * Dialog to set the three face colours: accent (time, minute hand, markers), seconds and
         * hour hand. [onSave] gets the new list.
         */
        fun pick(host: MainActivity, start: List<Int>, onSave: (List<Int>) -> Unit) {
            val ui = host.ui
            val colors = start.toMutableList()
            var target = 0
            val wheel = ColorWheel(host, ui)
            val bright = BrightnessBar(host, ui, wheel)
            val hex = ui.input("", number = false).apply { hint = "#E0B0FF" }
            var syncing = false
            val targets = mutableListOf<TextView>()

            fun swatch(i: Int) = android.graphics.drawable.GradientDrawable().apply {
                setColor(colors[i])
                setStroke(ui.dp(1), Pal.BG)
                setSize(ui.dp(14), ui.dp(14))
            }
            fun renderTargets() = targets.forEachIndexed { i, chip ->
                ui.setChip(chip, i == target, Pal.TEXT)
                chip.setCompoundDrawablesRelativeWithIntrinsicBounds(swatch(i), null, null, null)
                chip.compoundDrawablePadding = ui.dp(6)
            }
            fun showTarget() {
                syncing = true
                wheel.set(colors[target])
                bright.invalidate()
                hex.setText(String.format("#%06X", colors[target] and 0xFFFFFF))
                syncing = false
                renderTargets()
            }
            val changed = {
                colors[target] = wheel.color or 0xFF000000.toInt()
                bright.invalidate()
                syncing = true
                hex.setText(String.format("#%06X", colors[target] and 0xFFFFFF))
                syncing = false
                renderTargets()
            }
            wheel.onChange = changed
            bright.onChange = changed
            hex.doAfterTextChanged { t ->
                if (syncing) return@doAfterTextChanged
                val s = t.toString().trim().removePrefix("#")
                if (s.length != 6) return@doAfterTextChanged
                val v = s.toIntOrNull(16) ?: return@doAfterTextChanged
                colors[target] = v or 0xFF000000.toInt()
                wheel.set(colors[target])
                bright.invalidate()
                renderTargets()
            }
            val row = ui.row(8)
            listOf(tr("Accent"), tr("Seconds"), tr("Hour hand")).forEachIndexed { i, name ->
                val chip = ui.chip(name) { target = i; showTarget() }
                targets += chip
                row.addView(chip, ui.weight())
            }
            val box = ui.column(12).apply {
                setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0)
                addView(row, ui.matchWrap())
                addView(wheel, ui.matchWrap())
                addView(bright, ui.matchWrap())
                addView(ui.field(tr("Hex"), hex))
                addView(ui.label(tr("Accent: time, minute hand and markers. Seconds: the seconds. Hour hand: the hour hand."), 11f))
            }
            showTarget()
            AlertDialog.Builder(host)
                .setTitle(tr("Face colours"))
                .setView(android.widget.ScrollView(host).apply { addView(box) })
                .setNegativeButton(tr("Cancel"), null)
                .setPositiveButton(tr("Save")) { _, _ -> onSave(colors.toList()) }
                .show()
        }
    }
}
