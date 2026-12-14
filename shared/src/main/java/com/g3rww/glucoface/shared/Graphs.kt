package com.g3rww.glucoface.shared

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import java.util.Calendar

/** Cosmic fox palette, shared by the phone and watch apps. */
object FoxColors {
    const val SPACE = 0xFF0B0A1F.toInt()
    const val NEBULA = 0xFF3B1F5C.toInt()
    const val FOX = 0xFFFF7A2F.toInt()
    const val STAR = 0xFF5CE1FF.toInt()
    const val TEXT = 0xFFF4EEFF.toInt()
    const val MUTED = 0xFFA79BC9.toInt()

    /** Glucose zone colours (same as the watch face's "Cosmic fox" glucose colours). */
    const val LOW = 0xFFFF4F8B.toInt()
    const val IN_RANGE = 0xFF5CE1FF.toInt()
    const val HIGH = 0xFFFF9A3C.toInt()
    const val STALE = 0xFF6E6A8C.toInt()

    fun forMgdl(mgdl: Double, s: GlucoseSettings): Int = when {
        mgdl < s.lowMgdl -> LOW
        mgdl > s.highMgdl -> HIGH
        else -> IN_RANGE
    }
}

/**
 * Glucose graph: dots coloured by range over the last [hours], target band shaded, hour grid.
 * Drawn only when the screen shows it (no background work).
 */
class GlucoseGraphView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    var hours = 3
        set(value) { field = value; invalidate() }
    private var points: List<GlucosePoint> = emptyList()
    private var settings = GlucoseSettings()

    private val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2E5CE1FF }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33FFFFFF; strokeWidth = 1.5f; pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FoxColors.MUTED }

    fun setData(points: List<GlucosePoint>, settings: GlucoseSettings) {
        this.points = points
        this.settings = settings
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        label.textSize = h * 0.11f
        val now = System.currentTimeMillis()
        val span = hours * 3_600_000L
        val start = now - span
        val shown = points.filter { it.timestamp >= start }
        // Y range: at least 2.2..15 mmol/L (40..270 mg/dL), widened to fit the data.
        val minG = minOf(40.0, shown.minOfOrNull { it.mgdl } ?: 40.0)
        val maxG = maxOf(270.0, shown.maxOfOrNull { it.mgdl } ?: 270.0)
        val top = h * 0.04f
        val bottom = h * 0.86f
        fun y(g: Double) = (bottom - (g - minG) / (maxG - minG) * (bottom - top)).toFloat()
        fun x(t: Long) = ((t - start).toFloat() / span) * w

        canvas.drawRect(0f, y(settings.highMgdl), w, y(settings.lowMgdl), band)
        // Hour lines with labels ("14", "15"...)
        val cal = Calendar.getInstance().apply {
            timeInMillis = start; set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.HOUR_OF_DAY, 1)
        }
        val step = if (hours > 6) 3 else 1
        while (cal.timeInMillis < now) {
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            if (hour % step == 0) {
                val gx = x(cal.timeInMillis)
                canvas.drawLine(gx, top, gx, bottom, grid)
                val text = hour.toString()
                canvas.drawText(text, gx - label.measureText(text) / 2, h * 0.99f, label)
            }
            cal.add(Calendar.HOUR_OF_DAY, 1)
        }
        val r = (w / (hours * 12f) * 0.42f).coerceIn(2f, h * 0.04f)
        for (p in shown) {
            dot.color = FoxColors.forMgdl(p.mgdl, settings)
            canvas.drawCircle(x(p.timestamp), y(p.mgdl), r, dot)
        }
        if (shown.isEmpty()) {
            val text = "—"
            label.textSize = h * 0.2f
            canvas.drawText(text, (w - label.measureText(text)) / 2, h * 0.55f, label)
        }
    }
}

/** Battery level over time (default 24 h), charging periods highlighted. */
class BatteryGraphView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    var hours = 24
        set(value) { field = value; invalidate() }
    private var samples: List<BatterySample> = emptyList()

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = FoxColors.FOX; style = Paint.Style.STROKE; strokeWidth = 4f; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FF7A2F }
    private val charge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x405CE1FF }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x26FFFFFF; strokeWidth = 1.5f }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FoxColors.MUTED }

    fun setData(samples: List<BatterySample>) {
        this.samples = samples
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        label.textSize = h * 0.12f
        line.strokeWidth = (h * 0.025f).coerceAtLeast(2f)
        val now = System.currentTimeMillis()
        val span = hours * 3_600_000L
        val start = now - span
        val top = h * 0.04f
        val bottom = h * 0.86f
        fun y(level: Int) = bottom - level / 100f * (bottom - top)
        fun x(t: Long) = ((t - start).toFloat() / span).coerceIn(0f, 1f) * w
        for (level in intArrayOf(0, 50, 100)) canvas.drawLine(0f, y(level), w, y(level), grid)
        canvas.drawText("100%", 4f, y(100) + label.textSize, label)

        val shown = samples.filter { it.timestamp >= start - 30 * 60_000L }
        if (shown.size < 2) return
        // Charging stretches as a blue background
        for (i in 0 until shown.size - 1) {
            if (shown[i].charging) canvas.drawRect(x(shown[i].timestamp), top, x(shown[i + 1].timestamp), bottom, charge)
        }
        val path = Path()
        shown.forEachIndexed { i, s ->
            if (i == 0) path.moveTo(x(s.timestamp), y(s.level)) else path.lineTo(x(s.timestamp), y(s.level))
        }
        val area = Path(path).apply {
            lineTo(x(shown.last().timestamp), bottom); lineTo(x(shown.first().timestamp), bottom); close()
        }
        canvas.drawPath(area, fill)
        canvas.drawPath(path, line)
        val text = "-${hours}h"
        canvas.drawText(text, 4f, h * 0.99f, label)
        canvas.drawText("now", w - label.measureText("now") - 4f, h * 0.99f, label)
    }
}
