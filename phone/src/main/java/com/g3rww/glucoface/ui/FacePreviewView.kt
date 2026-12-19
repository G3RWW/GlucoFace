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
import com.g3rww.glucoface.shared.i18n.tr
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

    /** Outlines and numbers the 6 complication slots (same places as the generator). */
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
        contentDescription = tr("Watch face preview")
        setOnClickListener {
            showState((state + 1) % samples.size)
            onStateChange?.invoke(state)
        }
    }

    /** Shows a sample state: 0 low, 1 in range, 2 high, 3 no data (stale). */
    fun showState(index: Int) {
        state = index.coerceIn(0, samples.lastIndex)
        glideTo(samples[state].second)
    }

    /** Called after a tap cycles the sample state. */
    var onStateChange: ((Int) -> Unit)? = null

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
        val res = TIME_FONT_RES.getOrElse(index) { 0 }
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
        val (accent, second, third) = st.palette()
        val glucoseColor = pal[state]
        val analog = st.clockStyle != 0

        drawBackground(canvas, st)
        // date
        val now = LocalDateTime.now()
        val tf = textFont(st)
        text.typeface = font(tf)
        text.textSize = 30f * scale(tf, 0.8f, 1.1f)
        text.color = NEUTRAL
        canvas.drawText(
            tr("%1\$s %2\$s ", now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), now.dayOfMonth) +
                now.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
            C, 84f, text,
        )
        if (analog && st.handStyle != FaceStyle.HAND_ORBIT_DOTS) drawTicks(canvas, accent)
        drawRing(canvas, st, pal, glucoseColor)
        drawGlucose(canvas, st, pal, glucoseColor)
        drawTime(canvas, st, accent, now)
        if (analog) drawHands(canvas, st.handStyle, accent, third, now)
        if (st.seconds == 1) drawSeconds(canvas, st, analog, second, now)
        drawComplications(canvas, st, accent)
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

    /** Font for GlucoFace texts: the time font unless set to system (FaceStyle.glucoseFont). */
    private fun textFont(st: FaceStyle) = if (st.glucoseFont == 0) st.timeFont.coerceIn(0, TIME_SIZES.lastIndex) else 0

    /** Font size relative to the system font, as in the generator's font_scale. */
    private fun scale(f: Int, lo: Float, hi: Float) = (TIME_SIZES[f].first / 84f).coerceIn(lo, hi)

    private fun drawGlucose(canvas: Canvas, st: FaceStyle, pal: List<Int>, color: Int) {
        val (value, _) = samples[state]
        val title = if (state == 3) "14m" else "+0.2 3m"
        val gx = 95f
        val gy = 96f
        val f = textFont(st)
        val g = st.glucoseStyle.coerceIn(0, 2)
        // Number: drawn at the "Large" size, then scaled / moved per style like the face's group.
        val k = 1f - 0.183f * g + 0.031f * g * g
        canvas.save()
        canvas.translate(-27.5f * g * (g - 1), 8f * g * (g - 1))
        canvas.scale(k, k, gx + 130f, gy)
        text.typeface = font(f)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 66f * scale(f, 0.6f, 1.12f)
        text.color = color
        val fm = text.fontMetrics
        canvas.drawText(value, C, gy + 37f - (fm.ascent + fm.descent) / 2, text)
        canvas.restore()
        if (g == 1) {
            for (i in 0 until 3) {
                paint.color = pal[i]
                val x = gx + 40f + i * 61f
                canvas.drawRoundRect(x, gy + 66f, x + 58f, gy + 72f, 3f, 3f, paint)
            }
            if (state != 3) {
                paint.color = Color.WHITE
                canvas.drawCircle(gx + 34f + zone * 60f + 6f, gy + 69f, 6f, paint)
            }
        }
        // Title (grey): same spots as TITLE_SPOTS in the generator.
        val t = scale(f, 0.8f, 1.1f)
        text.typeface = if (f == 0) Typeface.DEFAULT else font(f)
        text.color = 0xFFBDBDBD.toInt()
        when (g) {
            2 -> { text.textAlign = Paint.Align.LEFT; text.textSize = 22f * t; centreText(canvas, title, gy + 30f, 36f, gx + 160f) }
            1 -> { text.textSize = 22f * t; centreText(canvas, title, gy + 76f, 30f) }
            else -> { text.textSize = 26f * t; centreText(canvas, title, gy + 72f, 34f) }
        }
        text.textAlign = Paint.Align.CENTER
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
        } else if (st.handStyle == 7 || st.handStyle == 8) {
            // Orbit hands: smaller, inside the hour orbit (generator: hybridOrbit).
            text.textSize = Math.round(small * 0.78f).toFloat()
            text.color = NEUTRAL
            centreText(canvas, hhmm, 220f, 60f)
        } else {
            text.textSize = small.toFloat()
            text.color = NEUTRAL
            centreText(canvas, hhmm, 222f, 64f)
        }
    }

    private fun centreText(canvas: Canvas, s: String, top: Float, h: Float, x: Float = C) {
        val fm = text.fontMetrics
        canvas.drawText(s, x, top + h / 2 - (fm.ascent + fm.descent) / 2, text)
    }

    private fun drawHands(canvas: Canvas, hand: Int, accent: Int, hourColor: Int, now: LocalDateTime) {
        val hourAngle = (now.hour % 12) * 30f + now.minute * 0.5f
        val minuteAngle = now.minute * 6f
        val white = hourColor
        paint.style = Paint.Style.FILL
        paint.shader = null
        when (hand) {
            1 -> { bar(canvas, hourAngle, 6f, 115f, 24f, white); bar(canvas, minuteAngle, 4f, 188f, 24f, accent); cap(canvas) }
            2 -> { bar(canvas, hourAngle, 16f, 118f, 18f, white, true); bar(canvas, minuteAngle, 12f, 180f, 18f, accent, true); cap(canvas) }
            3 -> { lollipop(canvas, hourAngle, 5f, 112f, 22f, white); lollipop(canvas, minuteAngle, 4f, 182f, 18f, accent); cap(canvas) }
            4 -> { dots(canvas, hourAngle, 12f, 18, 24, 114, white); dots(canvas, minuteAngle, 9f, 15, 24, 189, accent) }
            5 -> { slab(canvas, hourAngle, 26f, 112f, 30f, white, 8f); slab(canvas, minuteAngle, 14f, 186f, 40f, accent, 4f); squareCap(canvas) }
            6 -> { comet(canvas, hourAngle, 10f, 112f, 18f, white); comet(canvas, minuteAngle, 8f, 182f, 16f, accent) }
            7 -> orbits(canvas, hourAngle, minuteAngle, accent, hourColor)
            FaceStyle.HAND_ORBIT_DOTS -> orbitDots(canvas, hourAngle, minuteAngle, accent, hourColor)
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

    private fun orbits(canvas: Canvas, hourAngle: Float, minuteAngle: Float, accent: Int, hourColor: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = 0x40FFFFFF
        canvas.drawCircle(C, C, 112f, paint)
        canvas.drawCircle(C, C, 178f, paint)
        paint.style = Paint.Style.FILL
        paint.color = accent
        canvas.drawCircle(C, C, 7f, paint)
        rotated(canvas, hourAngle) { paint.color = hourColor; canvas.drawCircle(C, C - 112f, 11f, paint) }
        rotated(canvas, minuteAngle) {
            paint.color = accent
            canvas.drawCircle(C, C - 178f, 8f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            canvas.drawCircle(C, C - 178f, 16f, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun dotRing(canvas: Canvas, r: Float, count: Int, size: Float, color: Int, bigEvery: Int = 0, big: Float = 0f, bigColor: Int = color) {
        for (i in 0 until count) {
            val a = Math.toRadians(i * 360.0 / count)
            val isBig = bigEvery > 0 && i % bigEvery == 0
            paint.color = if (isBig) bigColor else color
            canvas.drawCircle(C + r * sin(a).toFloat(), C - r * cos(a).toFloat(), (if (isBig) big else size) / 2, paint)
        }
    }

    private fun cluster(canvas: Canvas, angle: Float, r: Float, size: Float, gap: Float, color: Int, ring: Int) =
        rotated(canvas, angle) {
            paint.color = color
            canvas.drawCircle(C, C - r, size / 2, paint)
            for (k in 0 until ring) {
                val a = Math.toRadians(k * 360.0 / ring)
                canvas.drawCircle(C + gap * sin(a).toFloat(), C - r - gap * cos(a).toFloat(), size / 2, paint)
            }
        }

    /** Orbit · dots: same as the generator (40 + 60 dot orbits, dot clusters, 3 x 3 centre). */
    private fun orbitDots(canvas: Canvas, hourAngle: Float, minuteAngle: Float, accent: Int, hourColor: Int) {
        paint.style = Paint.Style.FILL
        dotRing(canvas, 112f, 40, 4f, 0x4DFFFFFF)
        dotRing(canvas, 178f, 60, 4f, 0x4DFFFFFF, 5, 7f, 0x80FFFFFF.toInt())
        cluster(canvas, hourAngle, 112f, 7f, 9f, hourColor, 6)
        cluster(canvas, minuteAngle, 178f, 6f, 7f, accent, 4)
        paint.color = accent
        for (dx in -1..1) for (dy in -1..1) canvas.drawCircle(C + dx * 7f, C + dy * 7f, 2f, paint)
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

    /** Seconds in the hand style, in the second colour (generator: SECOND_HANDS). */
    private fun drawSeconds(canvas: Canvas, st: FaceStyle, analog: Boolean, secondColor: Int, now: LocalDateTime) {
        if (!analog) {
            val f = st.timeFont.coerceIn(0, TIME_SIZES.lastIndex)
            text.typeface = if (f == 0) Typeface.DEFAULT else font(f)
            text.textSize = 24f * scale(f, 0.75f, 1.15f)
            text.color = 0xFFBDBDBD.toInt()
            centreText(canvas, String.format(Locale.ROOT, "%02d", now.second), 292f, 30f)
            return
        }
        val c = secondColor
        val a = now.second * 6f
        paint.style = Paint.Style.FILL
        when (st.handStyle) {
            1 -> { bar(canvas, a, 2f, 200f, 30f, c); dotAt(canvas, c, 3f) }
            2 -> {
                bar(canvas, a, 2f, 160f, 30f, c)
                rotated(canvas, a) {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f; paint.color = c
                    canvas.drawCircle(C, C - 176f, 8f, paint); paint.style = Paint.Style.FILL
                }
                dotAt(canvas, c, 4f)
            }
            3 -> { bar(canvas, a, 2f, 180f, 24f, c); lollipop(canvas, a, 2f, 200f, 14f, c); dotAt(canvas, c, 4f) }
            4 -> dots(canvas, a, 5f, 12, 24, 198, c)
            5 -> {
                rotated(canvas, a) { paint.color = c; canvas.drawRect(C - 2f, C - 196f, C + 2f, C + 40f, paint) }
                paint.color = c
                canvas.drawRect(C - 6f, C - 6f, C + 6f, C + 6f, paint)
            }
            6 -> comet(canvas, a, 4f, 196f, 10f, c)
            7 -> rotated(canvas, a) { paint.color = c; canvas.drawCircle(C, C - 200f, 5f, paint) }
            FaceStyle.HAND_ORBIT_DOTS -> {
                dotRing(canvas, 202f, 60, 3f, 0x33FFFFFF)
                for ((back, size, alpha) in listOf(Triple(12f, 4f, 0x59), Triple(6f, 6f, 0xA6), Triple(0f, 8f, 0xFF))) {
                    rotated(canvas, a - back) {
                        paint.color = (c and 0xFFFFFF) or (alpha shl 24)
                        canvas.drawCircle(C, C - 202f, size / 2, paint)
                    }
                }
            }
            else -> { bar(canvas, a, 3f, 195f, 30f, c); dotAt(canvas, c, 5f) }
        }
    }

    private fun dotAt(canvas: Canvas, color: Int, r: Float) {
        paint.color = color
        canvas.drawCircle(C, C, r, paint)
    }

    /** Sample values in the other slots, so the preview shows the whole face. */
    /**
     * The lower and upper side spots: either a sample of the slot's app complication or, when
     * the style picks one, the item the face draws itself (dot icon in the accent, value in the
     * GlucoFace font, bar for battery and steps), as in the generator's ITEM_SPOTS.
     */
    private fun drawComplications(canvas: Canvas, st: FaceStyle, accent: Int) {
        val items = st.items()
        val tf = textFont(st)
        // (x, y, w, h) of the four spots, and the sample app complications.
        val spots = listOf(floatArrayOf(16f, 186f, 84f, 64f), floatArrayOf(350f, 186f, 84f, 64f),
            floatArrayOf(100f, 304f, 120f, 64f), floatArrayOf(230f, 304f, 120f, 64f))
        spots.forEachIndexed { i, r ->
            val item = items[i]
            if (item == FaceStyle.ITEM_APP) drawAppSample(canvas, i) else drawItem(canvas, item, r, accent, tf)
        }
        text.typeface = Typeface.DEFAULT
        text.textSize = 24f
        text.color = NEUTRAL
        canvas.drawText(tr("14:00 Team call"), C, 400f, text)
    }

    private fun drawAppSample(canvas: Canvas, spot: Int) {
        text.textAlign = Paint.Align.CENTER
        text.typeface = Typeface.DEFAULT_BOLD
        when (spot) {
            0, 1 -> {
                // Big side slots 4 / 5: icon, value, title, in the middle of the box.
                val x = if (spot == 0) 58f else 392f
                text.textSize = 30f
                text.color = NEUTRAL
                canvas.drawText(if (spot == 0) "☁" else "♥", x, 192f, text)
                text.textSize = 27f
                text.color = Color.WHITE
                canvas.drawText(if (spot == 0) "4°" else "68", x, 228f, text)
                text.typeface = Typeface.DEFAULT
                text.textSize = 17f
                text.color = 0xFFBDBDBD.toInt()
                canvas.drawText(if (spot == 0) tr("Cloudy") else "BPM", x, 254f, text)
            }
            else -> {
                val x = if (spot == 2) 160f else 290f
                text.textSize = 28f
                text.color = Color.WHITE
                canvas.drawText(if (spot == 2) "62%" else "4 812", x, 356f, text)
                if (spot == 2) {
                    paint.style = Paint.Style.FILL
                    paint.color = 0x55FFFFFF
                    canvas.drawRoundRect(120f, 360f, 200f, 366f, 3f, 3f, paint)
                    paint.color = Color.WHITE
                    canvas.drawRoundRect(120f, 360f, 170f, 366f, 3f, 3f, paint)
                }
            }
        }
    }

    private fun drawItem(canvas: Canvas, item: Int, r: FloatArray, accent: Int, tf: Int) {
        val (x, y, w, h) = r.toList()
        paint.style = Paint.Style.FILL
        paint.color = accent
        val icon = ITEM_ICONS[item - 1]
        val ix = x + ((w - 19f) / 2f).toInt()
        for ((row, line) in icon.withIndex()) for ((col, ch) in line.withIndex()) {
            if (ch == 'X') canvas.drawCircle(ix + col * 4f + 1.5f, y + row * 4f + 1.5f, 1.5f, paint)
        }
        val (value, frac) = when (item) {
            FaceStyle.ITEM_BATTERY -> "62%" to 0.62f
            FaceStyle.ITEM_STEPS -> "4812" to 0.48f
            FaceStyle.ITEM_HEART -> "68" to -1f
            else -> "4°" to -1f
        }
        text.textAlign = Paint.Align.CENTER
        text.typeface = font(tf)
        text.textSize = (if (w < 100f) 24f else 27f) * scale(tf, 0.7f, 1.05f)
        text.color = 0xFFF7EEF8.toInt()
        val top = y + 20f
        val box = h - 26f
        canvas.drawText(value, x + w / 2f, top + box / 2f - (text.descent() + text.ascent()) / 2f, text)
        if (frac >= 0f) {
            val bw = minOf(76f, w - 16f)
            val bx = x + ((w - bw) / 2f).toInt()
            paint.color = 0xFF2A1238.toInt()
            canvas.drawRect(bx, y + h - 6f, bx + bw, y + h - 1f, paint)
            paint.color = accent
            canvas.drawRect(bx, y + h - 6f, bx + bw * frac, y + h - 1f, paint)
        }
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
            "4" to RectF(16f, 136f, 100f, 300f),
            "5" to RectF(350f, 136f, 434f, 300f),
        )
        for ((_, r) in boxes) canvas.drawRect(r, paint)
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
        private const val SLOT = 0xFFE0B0FF.toInt()

        /** Same order as FaceStyle.TIME_FONTS; 0 = system font. */
        /** Dot icons of the face-drawn items (generator DOT_ICONS): battery, steps, heart, weather. */
        private val ITEM_ICONS = listOf(
            listOf("..XX.", ".XX..", "XXXXX", "..XX.", ".XX.."),
            listOf("XX...", "XX.XX", ".X.XX", "...X.", "....."),
            listOf(".X.X.", "XXXXX", "XXXXX", ".XXX.", "..X.."),
            listOf(".....", ".XX..", "XXXX.", "XXXXX", "....."),
        )

        val TIME_FONT_RES = intArrayOf(
            0, R.font.time_digital, R.font.time_tall, R.font.time_mono, R.font.time_rounded, R.font.time_dots,
            R.font.time_pixel, R.font.time_brutal, R.font.time_neon, R.font.time_wide, R.font.time_hairline,
        )

        /** (digital, analog + digital) sizes from the generator's TIME_FONTS. */
        private val TIME_SIZES = listOf(
            84 to 52, 70 to 44, 104 to 64, 76 to 48, 82 to 52, 82 to 52, 74 to 46, 58 to 37, 68 to 43, 62 to 39, 76 to 48,
        )
    }
}
