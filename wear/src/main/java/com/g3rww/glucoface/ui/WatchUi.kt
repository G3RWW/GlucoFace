package com.g3rww.glucoface.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.GlucoseColors
import com.g3rww.glucoface.shared.AppTheme
import com.g3rww.glucoface.shared.GraphColors
import com.g3rww.glucoface.alert.GlucoseAlerts
import com.g3rww.glucoface.shared.PrefsStore

/**
 * View kit for the watch app (design: "Update 2.9" page). Black background with a faint
 * purple glow and a few stars on the normal screens; pure black on alert and charging screens.
 * Doto for big numbers, Space Mono for labels. Sizes are given for a 450 px design screen and
 * scaled to the real one, so everything fits 40-47 mm watches.
 *
 * Layout rule: everything sits on fixed lines inside a circle 24 px in from the edge (wide rows
 * inside the 318 px square), so a long value never pushes buttons off the screen.
 */
class WatchUi(private val activity: Activity) {
    init {
        W.apply(PrefsStore(activity).settings())
    }

    val context: Context get() = activity
    val size: Int = activity.resources.displayMetrics.let { minOf(it.widthPixels, it.heightPixels) }
    private val k = size / 450f

    val dots: Typeface by lazy { font(if (W.simple) R.font.ui_sans_bold else R.font.ui_dots) }
    val mono: Typeface by lazy { font(R.font.ui_mono) }
    val monoBold: Typeface by lazy { font(R.font.ui_mono_bold) }
    val sansBold: Typeface by lazy { font(R.font.ui_sans_bold) }

    private fun font(id: Int) = ResourcesCompat.getFont(activity, id) ?: Typeface.DEFAULT

    /** Design px (450 screen) to real px. */
    fun px(v: Int) = (v * k).toInt()
    fun pxf(v: Float) = v * k

    fun text(s: CharSequence, size: Int, face: Typeface = mono, color: Int = W.TEXT): TextView = TextView(activity).apply {
        text = s
        typeface = face
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k)
        setTextColor(color)
        includeFontPadding = false
        gravity = Gravity.CENTER
    }

    fun label(s: String, size: Int = 14, color: Int = W.MUTED) =
        text(s.uppercase(), size, monoBold, color).apply { letterSpacing = 0.06f }

    /**
     * Square button, filled white or outlined, with press feedback (design "Feedback and
     * motion"): touch down fills it lilac and shrinks it to 96 % in 80 ms with a short tick;
     * release springs back. [Pressable.busy] / [Pressable.done] show work in progress and the
     * result.
     */
    fun button(s: String, filled: Boolean, width: Int = 270, height: Int = 60, onClick: () -> Unit): Pressable =
        Pressable(this, s, filled).apply {
            minHeight = maxOf(px(height), dp(48))
            minWidth = px(width)
            setPadding(px(14), px(6), px(14), px(6))
            setOnClickListener { onClick() }
        }

    fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), activity.resources.displayMetrics).toInt()

    /**
     * A round screen whose children sit on fixed lines: add them with [place]. [clear] leaves the
     * background to the parent (the main app's pages share one fixed starfield, so scrolling
     * between pages shows no seam).
     */
    fun frame(starfield: Boolean = true, clear: Boolean = false): FrameLayout = FrameLayout(activity).apply {
        when {
            clear -> background = null
            starfield -> background = Starfield(activity)
            else -> setBackgroundColor(W.BG)
        }
    }

    /** Puts [view] centred horizontally with its top at design y [top]. */
    fun place(parent: FrameLayout, view: View, top: Int, width: Int = FrameLayout.LayoutParams.WRAP_CONTENT, height: Int = FrameLayout.LayoutParams.WRAP_CONTENT) {
        parent.addView(view, FrameLayout.LayoutParams(width, height, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = px(top) })
    }

    /** A centred row (number + arrow, button pairs). */
    fun row(vararg views: View, gap: Int = 0, alignTop: Boolean = false): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = if (alignTop) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.CENTER
        views.forEachIndexed { i, v ->
            addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (i > 0) leftMargin = px(gap)
            })
        }
    }

    fun gap(h: Int): View = View(activity).apply { layoutParams = LinearLayout.LayoutParams(1, px(h)) }

    fun wrap() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    /** Old-style centred column, for simple screens (Feel, snooze picker). */
    fun screen(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        val inset = px(56)
        setPadding(inset, inset, inset, inset)
    }

    /** Haptics (design: tap = one 12 ms tick, done = two ticks). Silent while charging. */
    fun tick(double: Boolean = false) = haptic(activity, double)

    companion object {
        fun haptic(context: Context, double: Boolean = false) {
            val s = PrefsStore(context).settings()
            if (s.quietCharging && GlucoseAlerts.isCharging(context)) return
            val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
            val effect = VibrationEffect.createPredefined(if (double) VibrationEffect.EFFECT_DOUBLE_CLICK else VibrationEffect.EFFECT_TICK)
            runCatching { vibrator.vibrate(effect) }
        }

        fun animate(): Boolean = ValueAnimator.areAnimatorsEnabled()
    }
}

/** Button with rest / pressed / busy / done states. */
@SuppressLint("ViewConstructor")
class Pressable(private val ui: WatchUi, label: String, private val filled: Boolean) : TextView(ui.context) {
    private var restText = label.uppercase()
    private var state = 0 // 0 rest, 1 busy, 2 done, 3 failed
    private val bg = GradientDrawable()

    init {
        text = restText
        typeface = ui.monoBold
        setTextSize(TypedValue.COMPLEX_UNIT_PX, ui.pxf(16f))
        includeFontPadding = false
        gravity = Gravity.CENTER
        letterSpacing = 0.05f
        isClickable = true
        isFocusable = true
        background = bg
        paint(false)
    }

    fun setLabel(s: String) {
        restText = s.uppercase()
        if (state == 0) text = restText
    }

    private fun paint(pressed: Boolean) {
        val (fill, line, ink) = when {
            pressed || state == 1 -> Triple(W.LILAC, W.LILAC, W.BG)
            state == 2 -> Triple(0, W.IN_RANGE, W.IN_RANGE)
            state == 3 -> Triple(0, W.LOW, W.LOW)
            filled -> Triple(W.TEXT, W.TEXT, W.BG)
            else -> Triple(0, W.TEXT, W.TEXT)
        }
        bg.setColor(fill)
        bg.setStroke(ui.px(2).coerceAtLeast(2), line)
        setTextColor(ink)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                paint(true)
                animate().scaleX(0.96f).scaleY(0.96f).setDuration(80L).setInterpolator(DecelerateInterpolator()).start()
                ui.tick()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                paint(false)
                animate().scaleX(1f).scaleY(1f).setDuration(220L).setInterpolator(OvershootInterpolator(3f)).start()
            }
        }
        return super.onTouchEvent(event)
    }

    /** Work in progress: lilac with three moving dots in front of [label]. */
    fun busy(label: String) {
        state = 1
        isEnabled = false
        paint(false)
        val frames = listOf("■□□ ", "■■□ ", "■■■ ")
        var i = 0
        val step = object : Runnable {
            override fun run() {
                if (state != 1) return
                text = frames[i++ % frames.size] + label.uppercase()
                postDelayed(this, 260L)
            }
        }
        post(step)
    }

    /** Result for 1.2 s ("done" in blue-green, failure in red), then back to rest. */
    fun done(label: String, ok: Boolean = true) {
        state = if (ok) 2 else 3
        text = label.uppercase()
        paint(false)
        if (ok) ui.tick(double = true)
        postDelayed({
            state = 0
            isEnabled = true
            text = restText
            paint(false)
        }, 1200L)
    }
}

/** Faint purple glow at the top and a few dim stars (static: drawn once, no battery cost). */
class Starfield(context: Context) : Drawable() {
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x80F7EEF8.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        canvas.drawColor(W.BG)
        val s = w / 450f
        if (W.simple) return // plain black
        if (W.orrery) {
            // Orrery: thin orbits round a sun above the screen, three planets, fine star dust.
            line.strokeWidth = s.coerceAtLeast(1f)
            for ((r, a) in listOf(120f to 0x4D, 170f to 0x38, 225f to 0x26)) {
                line.color = (a shl 24) or 0xFFFFFF
                canvas.drawCircle(225f * s, -60f * s, r * s, line)
            }
            star.color = 0xFFFFFFFF.toInt()
            for ((r, an, pr) in listOf(Triple(120f, 70.0, 3f), Triple(170f, 115.0, 4f), Triple(225f, 60.0, 2.5f))) {
                val rad = Math.toRadians(an)
                canvas.drawCircle((225f + r * Math.cos(rad).toFloat()) * s, (-60f + r * Math.sin(rad).toFloat()) * s, pr * s, star)
            }
            val rnd = java.util.Random(5)
            repeat(140) {
                star.color = ((intArrayOf(0x33, 0x59, 0x8C)[rnd.nextInt(3)]) shl 24) or 0xFFFFFF
                canvas.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, (0.5f + rnd.nextFloat() * 0.5f) * s.coerceAtLeast(1f), star)
            }
            return
        }
        glow.shader = RadialGradient(w / 2f, 0f, w * 0.7f, W.GLOW, 0, Shader.TileMode.CLAMP)
        canvas.save()
        canvas.scale(1f, 0.45f, w / 2f, 0f)
        canvas.drawCircle(w / 2f, 0f, w * 0.7f, glow)
        canvas.restore()
        // Tiled like the design (131 x 149 cells, offset 17 / 23), scaled to the screen.
        star.color = 0x80F7EEF8.toInt()
        val r = 1f * s.coerceAtLeast(1f)
        var y = 23f * s
        while (y < h) {
            var x = 17f * s
            while (x < w) {
                canvas.drawCircle(x, y, r, star)
                x += 131f * s
            }
            y += 149f * s
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

/**
 * Watch palette: glucose colours as on the phone and face; the accent ([LILAC]) only on things
 * you press. The phone's theme (3.0, design "Watch app follows the theme") sets the accent and
 * the starfield's glow or orrery art; the background stays black in every theme (OLED).
 */
object W {
    const val BG = 0xFF000000.toInt()
    @JvmField var TEXT = 0xFFF7EEF8.toInt()
    @JvmField var MUTED = 0xFFBB99B5.toInt()
    @JvmField var LINE = 0xFF8E6C9E.toInt()
    @JvmField var LILAC = 0xFFE0B0FF.toInt()
    @JvmField var GLOW = 0x8C59285C.toInt()
    @JvmField var orrery = false
    /** Simple themes: plain black, grey text, indigo accent, plain sans numbers. */
    @JvmField var simple = false
    @JvmField var DOT_OFF = 0xFF5A3D6B.toInt()

    fun graph() = GraphColors(low = LOW, inRange = IN_RANGE, high = HIGH, label = MUTED, line = LILAC)

    /** Auto is the dark look here: the watch is always dark. */
    fun apply(settings: GlucoseSettings) {
        val zones = GlucoseColors.of(settings.zoneColors, light = false)
        LOW = zones.low; IN_RANGE = zones.inRange; HIGH = zones.high
        val t = AppTheme.resolve(settings.theme, systemDark = true)
        simple = AppTheme.isSimple(t)
        if (simple) {
            TEXT = 0xFFEDEDED.toInt(); MUTED = 0xFFA3A3A3.toInt(); LINE = 0xFF3D3D3D.toInt(); DOT_OFF = 0xFF3D3D3D.toInt()
        } else {
            TEXT = 0xFFF7EEF8.toInt(); MUTED = 0xFFBB99B5.toInt(); LINE = 0xFF8E6C9E.toInt(); DOT_OFF = 0xFF5A3D6B.toInt()
        }
        when (t) {
            AppTheme.DAWN -> { LILAC = 0xFFFFB38A.toInt(); GLOW = 0x8CC8704F.toInt(); orrery = false }
            AppTheme.ORRERY_BLACK, AppTheme.ORRERY_WHITE -> { LILAC = 0xFFFFFFFF.toInt(); GLOW = 0; orrery = true }
            AppTheme.SIMPLE_DARK, AppTheme.SIMPLE_LIGHT -> { LILAC = 0xFFA5B4FC.toInt(); GLOW = 0; orrery = false }
            else -> { LILAC = 0xFFE0B0FF.toInt(); GLOW = 0x8C59285C.toInt(); orrery = false }
        }
    }
    @JvmField var LOW = 0xFFFF3B5C.toInt()
    @JvmField var IN_RANGE = 0xFF5CE1FF.toInt()
    @JvmField var HIGH = 0xFFFFD43B.toInt()
}
