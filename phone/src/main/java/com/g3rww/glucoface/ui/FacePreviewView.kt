package com.g3rww.glucoface.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.res.ResourcesCompat
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.FaceStyle
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Live preview of the GlucoFace watch face for the builder. It redraws the face from the same
 * numbers as watchface/tools/generate_watchface.py (450 x 450 canvas, same positions and
 * colours), so what you see is close to the watch. Tap it to cycle the sample glucose state.
 */
class FacePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var style: FaceStyle = FaceStyle()
        set(value) {
            field = value
            invalidate()
        }

    var photo: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }

    /** Outlines and numbers the 8 complication slots (same places as the generator). */
    var showSlots = false
        set(value) {
            field = value
            invalidate()
        }

    /** 0 low, 1 in range, 2 high, 3 stale. */
    private var state = 1
    private val samples = listOf("3.6↘" to 0.5f, "7.4→" to 1.5f, "13.1↗" to 2.5f, "6.8" to 3.5f)
    private var zone = samples[1].second

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val cosmic: Bitmap by lazy { BitmapFactory.decodeResource(resources, R.drawable.face_bg_cosmic) }
    private val fonts = HashMap<Int, Typeface>()
    private val clip = Path()

    init {
        isClickable = true
        contentDescription = "Watch face preview"
        setOnClickListener {
            state = (state + 1) % samples.size
            glideTo(samples[state].second)
        }
    }

    /** The glucose marker glides like on the watch (Transform + Animation in the face). */
    private fun glideTo(target: Float) {
        ValueAnimator.ofFloat(zone, target).apply {
            duration = if (ValueAnimator.areAnimatorsEnabled()) 800L else 0L
            interpolator = DecelerateInterpolator()
            addUpdateListener { zone = it.animatedValue as Float; invalidate() }
        }.start()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w)
    }

    private fun font(index: Int): Typeface {
        val res = TIME_FONT_RES[index]
        if (res == 0) return Typeface.DEFAULT_BOLD
        return fonts.getOrPut(index) { ResourcesCompat.getFont(context, res) ?: Typeface.DEFAULT_BOLD }
    }

    override fun onDraw(canvas: Canvas) {
        val s = width / W
        canvas.save()
        canvas.scale(s, s)
        clip.reset()
        clip.addCircle(C, C, C, Path.Direction.CW)
        canvas.clipPath(clip)

        val st = style
        val pal = FaceStyle.GLUCOSE_PALETTES[st.glucoseColors.coerceIn(0, FaceStyle.GLUCOSE_PALETTES.lastIndex)]
        val accent = FaceStyle.ACCENT_COLORS[st.accent.coerceIn(0, FaceStyle.ACCENT_COLORS.lastIndex)]
        val glucoseColor = pal[state]
        val analog = st.clockStyle != 0

        drawBackground(canvas, st)
        // date
        val now = LocalDateTime.now()
        text.typeface = Typeface.DEFAULT_BOLD
        text.textSize = 30f
        text.color = NEUTRAL
        canvas.drawText(
            "${now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${now.dayOfMonth} " +
                now.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
            C, 84f, text,
        )
        if (analog) drawTicks(canvas, accent)
        drawRing(canvas, st, pal, glucoseColor)
        drawGlucose(canvas, st, pal, glucoseColor)
        drawTime(canvas, st, accent, now)
        if (analog) drawHands(canvas, st.handStyle, accent, now)
        if (st.seconds == 1) drawSeconds(canvas, analog, now)
        drawComplications(canvas)
        if (nightVeil(st.nightMode, now.hour)) canvas.drawColor(0xA6000000.toInt())
        if (showSlots) drawSlots(canvas)
        canvas.restore()
        // Keep the clock current while the preview is on screen (no-op once it's gone).
        postInvalidateDelayed(if (st.seconds == 1) 1_000L else 20_000L)
    }

    private fun drawBackground(canvas: Canvas, st: FaceStyle) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        canvas.drawColor(Color.BLACK)
        when (st.background) {
            1 -> {
                paint.shader = RadialGradient(C, 140f, 330f, 0xFF1C2B3A.toInt(), Color.BLACK, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, W, W, paint)
                paint.shader = null
            }
            FaceStyle.BACKGROUND_PHOTO -> photo?.let {
                canvas.drawBitmap(it, null, RectF(0f, 0f, W, W), paint)
                canvas.drawColor(0x73000000)
            }
            3 -> {
                paint.shader = RadialGradient(C, C, 300f, 0xFF203A5C.toInt(), Color.BLACK, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, W, W, paint)
                paint.shader = null
                canvas.drawColor(0x73000000)
            }
            4, 5 -> canvas.drawBitmap(cosmic, null, RectF(0f, 0f, W, W), paint)
        }
    }

    private fun drawTicks(canvas: Canvas, accent: Int) {
        paint.style = Paint.Style.FILL
        for (i in 0 until 12) {
            val major = i % 3 == 0
            val (w, h) = if (major) 8f to 26f else 4f to 16f
            paint.color = if (major) accent else 0xFFBDBDBD.toInt()
            canvas.save()
            canvas.rotate(i * 30f, C, C)
            canvas.drawRoundRect(C - w / 2, 8f, C + w / 2, 8f + h, w / 2, w / 2, paint)
            canvas.restore()
        }
    }

    private fun drawRing(canvas: Canvas, st: FaceStyle, pal: List<Int>, color: Int) {
        val r = 221f
        val oval = RectF(C - r, C - r, C + r, C + r)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        when (st.ring) {
            1 -> {
                val third = 100f / 3
                paint.strokeWidth = 6f
                for (k in 0 until 3) {
                    paint.color = pal[k]
                    paint.alpha = 70
                    val a0 = -50f + k * third + if (k > 0) 2 else 0
                    val a1 = -50f + (k + 1) * third - if (k < 2) 2 else 0
                    canvas.drawArc(oval, a0 - 90f, a1 - a0, false, paint)
                }
                if (state != 3) {
                    val sweep = zone.coerceIn(0f, 3f) / 3f * 100f
                    paint.color = color
                    canvas.drawArc(oval, -140f, sweep, false, paint)
                    val a = Math.toRadians((-50f + sweep).toDouble())
                    val x = C + r * sin(a).toFloat()
                    val y = C - r * cos(a).toFloat()
                    paint.style = Paint.Style.FILL
                    paint.color = Color.WHITE
                    canvas.drawCircle(x, y, 8f, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 3f
                    paint.color = color
                    canvas.drawCircle(x, y, 8f, paint)
                }
            }
            2 -> {
                paint.strokeWidth = 5f
                paint.color = color
                canvas.drawCircle(C, C, r, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawGlucose(canvas: Canvas, st: FaceStyle, pal: List<Int>, color: Int) {
        val (value, _) = samples[state]
        val title = if (state == 3) "14m" else "+0.2 3m"
        val gx = 95f
        val gy = 96f
        text.typeface = Typeface.DEFAULT_BOLD
        when (st.glucoseStyle) {
            2 -> {
                text.textAlign = Paint.Align.RIGHT
                text.textSize = 50f
                text.color = color
                canvas.drawText(value, gx + 150f, gy + 64f, text)
                text.textAlign = Paint.Align.LEFT
                text.textSize = 22f
                text.typeface = Typeface.DEFAULT
                text.color = 0xFFBDBDBD.toInt()
                canvas.drawText(title, gx + 160f, gy + 56f, text)
                text.textAlign = Paint.Align.CENTER
            }
            1 -> {
                text.textSize = 56f
                text.color = color
                canvas.drawText(value, C, gy + 52f, text)
                for (k in 0 until 3) {
                    paint.color = pal[k]
                    val x = gx + 40f + k * 61f
                    canvas.drawRoundRect(x, gy + 66f, x + 58f, gy + 72f, 3f, 3f, paint)
                }
                if (state != 3) {
                    val x = gx + 34f + zone * 60f + 6f
                    paint.color = Color.WHITE
                    canvas.drawCircle(x, gy + 69f, 6f, paint)
                }
                text.textSize = 22f
                text.typeface = Typeface.DEFAULT
                text.color = 0xFFBDBDBD.toInt()
                canvas.drawText(title, C, gy + 100f, text)
            }
            else -> {
                text.textSize = 66f
                text.color = color
                canvas.drawText(value, C, gy + 62f, text)
                text.textSize = 26f
                text.typeface = Typeface.DEFAULT
                text.color = 0xFFBDBDBD.toInt()
                canvas.drawText(title, C, gy + 98f, text)
            }
        }
    }

    private fun drawTime(canvas: Canvas, st: FaceStyle, accent: Int, now: LocalDateTime) {
        if (st.clockStyle == 1) return
        val f = st.timeFont.coerceIn(0, TIME_SIZES.lastIndex)
        val (big, small) = TIME_SIZES[f]
        val hhmm = String.format(Locale.ROOT, "%02d:%02d", now.hour, now.minute)
        text.typeface = font(f)
        text.textAlign = Paint.Align.CENTER
        if (st.clockStyle == 0) {
            text.textSize = big.toFloat()
            text.color = accent
            centreText(canvas, hhmm, 200f, 108f)
        } else {
            text.textSize = small.toFloat()
            text.color = NEUTRAL
            centreText(canvas, hhmm, 222f, 64f)
        }
    }

    private fun centreText(canvas: Canvas, s: String, top: Float, h: Float) {
        val fm = text.fontMetrics
        canvas.drawText(s, C, top + h / 2 - (fm.ascent + fm.descent) / 2, text)
    }

    private fun drawHands(canvas: Canvas, hand: Int, accent: Int, now: LocalDateTime) {
        val hourAngle = (now.hour % 12) * 30f + now.minute * 0.5f
        val minuteAngle = now.minute * 6f
        val white = Color.WHITE
        paint.style = Paint.Style.FILL
        paint.shader = null
        when (hand) {
            1 -> { bar(canvas, hourAngle, 6f, 115f, 24f, white); bar(canvas, minuteAngle, 4f, 188f, 24f, accent); cap(canvas) }
            2 -> { bar(canvas, hourAngle, 16f, 118f, 18f, white, true); bar(canvas, minuteAngle, 12f, 180f, 18f, accent, true); cap(canvas) }
            3 -> { lollipop(canvas, hourAngle, 5f, 112f, 22f, white); lollipop(canvas, minuteAngle, 4f, 182f, 18f, accent); cap(canvas) }
            4 -> { dots(canvas, hourAngle, 12f, 18, 24, 114, white); dots(canvas, minuteAngle, 9f, 15, 24, 189, accent) }
            5 -> { slab(canvas, hourAngle, 26f, 112f, 30f, white, 8f); slab(canvas, minuteAngle, 14f, 186f, 40f, accent, 4f); squareCap(canvas) }
            6 -> { comet(canvas, hourAngle, 10f, 112f, 18f, white); comet(canvas, minuteAngle, 8f, 182f, 16f, accent) }
            7 -> orbits(canvas, hourAngle, minuteAngle, accent)
            else -> { bar(canvas, hourAngle, 12f, 120f, 18f, white); bar(canvas, minuteAngle, 8f, 180f, 18f, accent); cap(canvas) }
        }
    }

    private inline fun rotated(canvas: Canvas, angle: Float, draw: () -> Unit) {
        canvas.save()
        canvas.rotate(angle, C, C)
        draw()
        canvas.restore()
    }

    private fun bar(canvas: Canvas, angle: Float, w: Float, len: Float, tail: Float, color: Int, outline: Boolean = false) =
        rotated(canvas, angle) {
            paint.color = color
            paint.style = if (outline) Paint.Style.STROKE else Paint.Style.FILL
            paint.strokeWidth = 3f
            canvas.drawRoundRect(C - w / 2, C - len, C + w / 2, C + tail, w / 2, w / 2, paint)
            paint.style = Paint.Style.FILL
        }

    private fun lollipop(canvas: Canvas, angle: Float, w: Float, len: Float, dot: Float, color: Int) =
        rotated(canvas, angle) {
            paint.color = color
            canvas.drawRoundRect(C - w / 2, C - len + dot, C + w / 2, C + 16f, w / 2, w / 2, paint)
            canvas.drawCircle(C, C - len + dot / 2, dot / 2, paint)
        }

    private fun dots(canvas: Canvas, angle: Float, dot: Float, step: Int, start: Int, len: Int, color: Int) =
        rotated(canvas, angle) {
            paint.color = color
            for (r in start..len step step) canvas.drawCircle(C, C - r, dot / 2, paint)
        }

    private fun slab(canvas: Canvas, angle: Float, w: Float, len: Float, tail: Float, color: Int, window: Float) =
        rotated(canvas, angle) {
            paint.color = color
            canvas.drawRect(C - w / 2, C - len, C + w / 2, C + tail, paint)
            paint.color = Color.BLACK
            canvas.drawRect(C - window / 2, C - len + 8, C + window / 2, C - len + 8 + window * 2, paint)
        }

    private fun comet(canvas: Canvas, angle: Float, w: Float, len: Float, head: Float, color: Int) =
        rotated(canvas, angle) {
            paint.shader = LinearGradient(C, C - len, C, C, 0xE6FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(C - w / 2, C - len, C + w / 2, C, w / 2, w / 2, paint)
            paint.shader = null
            paint.color = 0x33FFFFFF
            canvas.drawCircle(C, C - len + head / 2, head, paint)
            paint.color = color
            canvas.drawCircle(C, C - len + head / 2, head / 2, paint)
        }

    private fun orbits(canvas: Canvas, hourAngle: Float, minuteAngle: Float, accent: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = 0x40FFFFFF
        canvas.drawCircle(C, C, 112f, paint)
        canvas.drawCircle(C, C, 178f, paint)
        paint.style = Paint.Style.FILL
        paint.color = accent
        canvas.drawCircle(C, C, 7f, paint)
        rotated(canvas, hourAngle) { paint.color = Color.WHITE; canvas.drawCircle(C, C - 112f, 11f, paint) }
        rotated(canvas, minuteAngle) {
            paint.color = accent
            canvas.drawCircle(C, C - 178f, 8f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            canvas.drawCircle(C, C - 178f, 16f, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun cap(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawCircle(C, C, 9f, paint)
        paint.color = Color.BLACK
        canvas.drawCircle(C, C, 4f, paint)
    }

    private fun squareCap(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        canvas.drawRect(C - 12, C - 12, C + 12, C + 12, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.WHITE
        canvas.drawRect(C - 12, C - 12, C + 12, C + 12, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawSeconds(canvas: Canvas, analog: Boolean, now: LocalDateTime) {
        if (analog) {
            bar(canvas, now.second * 6f, 3f, 195f, 30f, SECONDS)
            paint.color = SECONDS
            canvas.drawCircle(C, C, 5f, paint)
        } else {
            text.typeface = Typeface.DEFAULT
            text.textSize = 24f
            text.color = 0xFFBDBDBD.toInt()
            centreText(canvas, String.format(Locale.ROOT, "%02d", now.second), 292f, 30f)
        }
    }

    /** Sample values in the other slots, so the preview shows the whole face. */
    private fun drawComplications(canvas: Canvas) {
        text.typeface = Typeface.DEFAULT_BOLD
        text.textAlign = Paint.Align.CENTER
        text.color = Color.WHITE
        text.textSize = 28f
        canvas.drawText("62%", 160f, 356f, text)
        canvas.drawText("4 812", 290f, 356f, text)
        paint.style = Paint.Style.FILL
        paint.color = 0x55FFFFFF
        canvas.drawRoundRect(120f, 360f, 200f, 366f, 3f, 3f, paint)
        paint.color = Color.WHITE
        canvas.drawRoundRect(120f, 360f, 170f, 366f, 3f, 3f, paint)
        text.typeface = Typeface.DEFAULT
        text.textSize = 24f
        text.color = NEUTRAL
        canvas.drawText("14:00 Team call", C, 400f, text)
        text.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText("☁", 59f, 156f, text)
        canvas.drawText("♥", 391f, 156f, text)
        text.color = Color.WHITE
        canvas.drawText("4°", 59f, 186f, text)
        canvas.drawText("68", 391f, 186f, text)
    }

    private fun drawSlots(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = SLOT
        paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 7f), 0f)
        val boxes = listOf(
            "G" to RectF(95f, 96f, 355f, 202f),
            "1" to RectF(100f, 304f, 220f, 368f),
            "2" to RectF(230f, 304f, 350f, 368f),
            "3" to RectF(90f, 370f, 360f, 414f),
            "6" to RectF(24f, 136f, 94f, 194f),
            "7" to RectF(356f, 136f, 426f, 194f),
        )
        for ((_, r) in boxes) canvas.drawRect(r, paint)
        // Edge arcs: centred at 252 (left) and 108 (right) degrees from 12 o'clock, 46 degrees wide.
        val arc = RectF(C - 200f, C - 200f, C + 200f, C + 200f)
        for (centre in intArrayOf(252, 108)) canvas.drawArc(arc, centre - 23f - 90f, 46f, false, paint)
        paint.pathEffect = null
        paint.style = Paint.Style.FILL
        text.typeface = Typeface.DEFAULT_BOLD
        text.textSize = 22f
        text.textAlign = Paint.Align.CENTER
        fun badge(label: String, x: Float, y: Float) {
            paint.color = SLOT
            canvas.drawCircle(x, y, 15f, paint)
            text.color = Color.BLACK
            canvas.drawText(label, x, y + 8f, text)
        }
        for ((label, r) in boxes) badge(label, r.left + 4f, r.top + 4f)
        for ((label, centre) in listOf("4" to 252.0, "5" to 108.0)) {
            val a = Math.toRadians(centre)
            badge(label, C + 200f * sin(a).toFloat(), C - 200f * cos(a).toFloat())
        }
        paint.style = Paint.Style.FILL
    }

    private fun nightVeil(mode: Int, hour: Int): Boolean = when (mode) {
        1 -> hour >= 22 || hour < 7
        2 -> hour >= 23 || hour < 6
        3 -> hour >= 21 || hour < 6
        4 -> true
        else -> false
    }

    companion object {
        private const val W = 450f
        private const val C = 225f
        private const val NEUTRAL = 0xFFE0E0E0.toInt()
        private const val SECONDS = 0xFFFF7043.toInt()
        private const val SLOT = 0xFFE0B0FF.toInt()

        /** Same order as FaceStyle.TIME_FONTS; 0 = system font. */
        private val TIME_FONT_RES = intArrayOf(
            0, R.font.time_digital, R.font.time_tall, R.font.time_mono, R.font.time_rounded, R.font.time_dots,
            R.font.time_pixel, R.font.time_brutal, R.font.time_neon, R.font.time_wide, R.font.time_hairline,
        )

        /** (digital, analog + digital) sizes from the generator's TIME_FONTS. */
        private val TIME_SIZES = listOf(
            84 to 52, 70 to 44, 104 to 64, 76 to 48, 82 to 52, 82 to 52, 74 to 46, 58 to 37, 68 to 43, 62 to 39, 76 to 48,
        )
    }
}
