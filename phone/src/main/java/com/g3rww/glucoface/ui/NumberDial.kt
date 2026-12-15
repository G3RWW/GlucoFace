package com.g3rww.glucoface.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import com.g3rww.glucoface.shared.i18n.tr
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A rotary dial for picking a number, like turning the watch's bezel: drag around the ring and
 * the value moves one step every [DEG_PER_STEP] degrees, with a haptic tick per step. Values are
 * kept as whole steps so 0.1 mmol/L never drifts.
 */
@SuppressLint("ViewConstructor")
class NumberDial(
    context: Context,
    private val ui: Ui,
    private val min: Double,
    private val max: Double,
    private val step: Double,
    value: Double,
    private val unit: String,
) : View(context) {

    var onChange: ((Double) -> Unit)? = null

    private var steps = toSteps(value)
    private val maxSteps = toSteps(max)
    private val minSteps = toSteps(min)
    private var lastAngle = 0.0
    private var carry = 0.0

    val value: Double get() = steps * step

    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ui.dots
        textAlign = Paint.Align.CENTER
        color = Pal.TEXT
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ui.mono
        textAlign = Paint.Align.CENTER
        color = Pal.MUTED
    }

    init {
        contentDescription = format(value)
        isFocusable = true
    }

    private fun toSteps(v: Double) = (v / step).roundToInt()

    fun set(v: Double) {
        val s = toSteps(v).coerceIn(minSteps, maxSteps)
        if (s == steps) return
        steps = s
        contentDescription = format(value)
        invalidate()
    }

    fun format(v: Double): String =
        if (step < 1) String.format(Locale.getDefault(), "%.1f", v) else v.roundToInt().toString()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val side = min(w, ui.dp(260))
        setMeasuredDimension(w, side)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - ui.dpf(14f)
        // 60 dots around, the ones "behind" the knob dimmer: the ring turns with the value.
        val turn = steps * DEG_PER_STEP
        for (i in 0 until 60) {
            val a = Math.toRadians(i * 6.0 + turn)
            val major = i % 5 == 0
            dot.color = if (major) Pal.TEXT else Pal.LINE
            canvas.drawCircle(cx + (r * sin(a)).toFloat(), cy - (r * cos(a)).toFloat(), ui.dpf(if (major) 3f else 2f), dot)
        }
        // Fill: how far between min and max, as an arc of dots inside.
        val frac = ((steps - minSteps).toFloat() / (maxSteps - minSteps).coerceAtLeast(1)).coerceIn(0f, 1f)
        val inner = r - ui.dpf(18f)
        val lit = (frac * 48).roundToInt()
        for (i in 0 until 48) {
            val a = Math.toRadians(-135.0 + i * (270.0 / 47))
            dot.color = if (i < lit) Pal.ACCENT else Pal.RAISED
            canvas.drawCircle(cx + (inner * sin(a)).toFloat(), cy - (inner * cos(a)).toFloat(), ui.dpf(2.5f), dot)
        }
        // Knob at 12 o'clock: the fixed marker the ring turns under.
        dot.color = Pal.ACCENT
        canvas.drawCircle(cx, cy - r, ui.dpf(7f), dot)
        big.textSize = ui.dpf(52f)
        canvas.drawText(format(value), cx, cy + ui.dpf(14f), big)
        small.textSize = ui.dpf(12f)
        canvas.drawText(unit.uppercase(), cx, cy + ui.dpf(40f), small)
        small.textSize = ui.dpf(10f)
        canvas.drawText(tr("TURN TO CHANGE"), cx, cy + ui.dpf(62f), small)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val cx = width / 2f
        val cy = height / 2f
        val angle = Math.toDegrees(atan2((e.x - cx).toDouble(), (cy - e.y).toDouble()))
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastAngle = angle
                carry = 0.0
            }
            MotionEvent.ACTION_MOVE -> {
                var d = angle - lastAngle
                if (d > 180) d -= 360
                if (d < -180) d += 360
                lastAngle = angle
                // Near the centre the angle jumps about; ignore those moves.
                if (abs(e.x - cx) + abs(e.y - cy) < ui.dpf(30f)) return true
                carry += d
                val n = (carry / DEG_PER_STEP).toInt()
                if (n != 0) {
                    carry -= n * DEG_PER_STEP
                    val next = (steps + n).coerceIn(minSteps, maxSteps)
                    if (next != steps) {
                        steps = next
                        contentDescription = format(value)
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onChange?.invoke(value)
                        invalidate()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }

    companion object {
        const val DEG_PER_STEP = 9.0

        /**
         * Dialog with the dial and a field to type the number instead. [onPick] gets the value
         * (in the shown unit) when Save is tapped.
         */
        fun pick(
            host: MainActivity,
            title: String,
            value: Double,
            min: Double,
            max: Double,
            step: Double,
            unit: String,
            onPick: (Double) -> Unit,
        ) {
            val ui = host.ui
            val dial = NumberDial(host, ui, min, max, step, value.coerceIn(min, max), unit)
            val input: EditText = ui.input(dial.format(dial.value), number = true)
            var typing = false
            dial.onChange = { v -> if (!typing) input.setText(dial.format(v)) }
            input.doAfterTextChanged { t ->
                val v = t.toString().replace(',', '.').toDoubleOrNull() ?: return@doAfterTextChanged
                typing = true
                dial.set(v.coerceIn(min, max))
                typing = false
            }
            val box = ui.column(10).apply {
                setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0)
                addView(dial, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(ui.field(tr("Or type it"), input))
            }
            AlertDialog.Builder(host)
                .setTitle(title)
                .setView(box)
                .setNegativeButton(tr("Cancel"), null)
                .setPositiveButton(tr("Save")) { _, _ ->
                    val typed = input.text.toString().replace(',', '.').toDoubleOrNull()
                    onPick((typed ?: dial.value).coerceIn(min, max))
                }
                .show()
        }
    }
}
