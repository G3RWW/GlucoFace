package com.g3rww.glucoface.ui

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.res.ResourcesCompat
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.AppTheme
import com.g3rww.glucoface.shared.GlucoseColors
import com.g3rww.glucoface.shared.GraphColors

/** Design palette (docs/REDESIGN_PLAN.md). Lilac is only for things you tap. */
/**
 * The app's colours for the current theme (design "Themes: same layout, four looks"). [apply]
 * sets them before any screen is built; changing the theme recreates the screen. WIN* are the
 * "window" colours of the glucose card, the graphs and the widget. Since 3.2 they are light on the
 * light themes, which use darker range colours: 4.5:1 or better on their cards, and low and high
 * 2:1 apart in lightness, so they differ for red-green colour blindness too.
 */
object Pal {
    /** Glucose colours of [set] (a [GlucoseColors] set, the app's own by default) on a theme. */
    fun rangeOf(resolved: Int, set: Int = zones): GlucoseColors.Range = GlucoseColors.of(set, AppTheme.isLight(resolved))

    /** Colour of an old reading: the line colour, or the readable muted one on light themes. */
    fun staleOf(resolved: Int): Int = colorsOf(resolved).let { if (AppTheme.isLight(resolved)) it.winMuted else it.winLine }.toInt()

    @JvmField var BG = 0xFF12041C.toInt()
    @JvmField var CARD = 0xFF200A30.toInt()
    @JvmField var RAISED = 0xFF2A1238.toInt()
    @JvmField var TEXT = 0xFFF7EEF8.toInt()
    @JvmField var MUTED = 0xFFBB99B5.toInt()
    @JvmField var LINE = 0xFF8E6C9E.toInt()
    @JvmField var ACCENT = 0xFFE0B0FF.toInt()
    /** Text on an [ACCENT] fill. */
    @JvmField var ON_ACCENT = 0xFF12041C.toInt()
    /** The hard shadow of the glucose card. */
    @JvmField var SHADOW = 0xFFE0B0FF.toInt()
    @JvmField var WIN = 0xFF200A30.toInt()
    @JvmField var WIN_TEXT = 0xFFF7EEF8.toInt()
    @JvmField var WIN_MUTED = 0xFFBB99B5.toInt()
    @JvmField var WIN_LINE = 0xFF8E6C9E.toInt()
    /** The resolved [AppTheme] (never AUTO). */
    @JvmField var theme = AppTheme.COSMIC
    @JvmField var light = false
    /** Simple themes: no art, dot grids or hard shadows; plain sans numbers. */
    @JvmField var simple = false
    /** The chosen [GlucoseColors] set. */
    @JvmField var zones = GlucoseColors.COSMIC_FOX

    @JvmField var LOW = GlucoseColors.of(GlucoseColors.COSMIC_FOX, false).low
    @JvmField var IN_RANGE = GlucoseColors.of(GlucoseColors.COSMIC_FOX, false).inRange
    @JvmField var HIGH = GlucoseColors.of(GlucoseColors.COSMIC_FOX, false).high
    /** An old reading. */
    @JvmField var STALE = 0xFF8E6C9E.toInt()
    /** Text on a bright fill. */
    const val ON_RANGE = 0xFF12041C.toInt()
    /** Text on a range colour or [STALE] (tags). */
    @JvmField var ON_ZONE = ON_RANGE

    class Colors(
        val bg: Long, val card: Long, val raised: Long, val text: Long, val muted: Long, val line: Long,
        val accent: Long, val onAccent: Long, val shadow: Long,
        val win: Long, val winText: Long, val winMuted: Long, val winLine: Long,
    )

    private val THEMES = mapOf(
        AppTheme.COSMIC to Colors(0xFF12041C, 0xFF200A30, 0xFF2A1238, 0xFFF7EEF8, 0xFFBB99B5, 0xFF8E6C9E,
            0xFFE0B0FF, 0xFF12041C, 0xFFE0B0FF, 0xFF200A30, 0xFFF7EEF8, 0xFFBB99B5, 0xFF8E6C9E),
        AppTheme.DAWN to Colors(0xFFF7EDF0, 0xFFFFF8F7, 0xFFF0E1EA, 0xFF2A1238, 0xFF7A5C80, 0xFFB79AC4,
            0xFF7B3FA0, 0xFFFFFFFF, 0xFFF2A27E, 0xFFFFF8F7, 0xFF2A1238, 0xFF7A5C80, 0xFFB79AC4),
        AppTheme.ORRERY_BLACK to Colors(0xFF000000, 0xFF0E0E0E, 0xFF1A1A1A, 0xFFFFFFFF, 0xFFA6A6A6, 0xFF5C5C5C,
            0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF, 0xFF0E0E0E, 0xFFFFFFFF, 0xFFA6A6A6, 0xFF5C5C5C),
        AppTheme.ORRERY_WHITE to Colors(0xFFF5F4F0, 0xFFFFFFFF, 0xFFE9E8E3, 0xFF000000, 0xFF5E5E5E, 0xFFA6A6A6,
            0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFF5E5E5E, 0xFFA6A6A6),
        // 3.1 Simple (design "Simple themes: same layout, no decoration"): neutral greys, one calm
        // indigo accent that stays apart from the blue "in range". Shadow = page colour (none drawn).
        AppTheme.SIMPLE_DARK to Colors(0xFF121212, 0xFF1C1C1C, 0xFF262626, 0xFFEDEDED, 0xFFA3A3A3, 0xFF3D3D3D,
            0xFFA5B4FC, 0xFF121212, 0xFF121212, 0xFF1C1C1C, 0xFFEDEDED, 0xFFA3A3A3, 0xFF3D3D3D),
        AppTheme.SIMPLE_LIGHT to Colors(0xFFF4F4F5, 0xFFFFFFFF, 0xFFE9E9EB, 0xFF18181B, 0xFF5B5B63, 0xFFD4D4D8,
            0xFF4F46E5, 0xFFFFFFFF, 0xFFF4F4F5, 0xFFFFFFFF, 0xFF18181B, 0xFF5B5B63, 0xFFD4D4D8),
    )

    /**
     * Sets the colours for [choice] (an [AppTheme], AUTO resolved with the system's dark mode) and
     * [zoneColors] (a [GlucoseColors] set).
     */
    fun apply(context: Context, choice: Int, zoneColors: Int) {
        zones = zoneColors
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO
        theme = AppTheme.resolve(choice, dark)
        light = AppTheme.isLight(theme)
        simple = AppTheme.isSimple(theme)
        val c = THEMES.getValue(theme)
        BG = c.bg.toInt(); CARD = c.card.toInt(); RAISED = c.raised.toInt(); TEXT = c.text.toInt()
        MUTED = c.muted.toInt(); LINE = c.line.toInt(); ACCENT = c.accent.toInt(); ON_ACCENT = c.onAccent.toInt()
        SHADOW = c.shadow.toInt(); WIN = c.win.toInt(); WIN_TEXT = c.winText.toInt(); WIN_MUTED = c.winMuted.toInt()
        WIN_LINE = c.winLine.toInt()
        val r = rangeOf(theme)
        LOW = r.low; IN_RANGE = r.inRange; HIGH = r.high; ON_ZONE = r.on
        STALE = staleOf(theme)
    }

    /** Graph colours for the current theme. */
    fun graph() = GraphColors(low = LOW, inRange = IN_RANGE, high = HIGH, label = WIN_MUTED, grid = WIN_TEXT, line = ACCENT)

    /** Colours of a resolved theme, without changing the app's (the widget draws with these). */
    fun colorsOf(theme: Int): Colors = THEMES[theme] ?: THEMES.getValue(AppTheme.COSMIC)

    /** Page background, window, shadow and main (text) colour of [theme], for the picker. */
    fun swatch(theme: Int): IntArray = THEMES.getValue(theme).let {
        intArrayOf(it.bg.toInt(), it.win.toInt(), it.shadow.toInt(), it.text.toInt())
    }

    /** Text colour that reads on [fill]. */
    fun on(fill: Int): Int = when (fill) {
        LOW, IN_RANGE, HIGH, STALE -> ON_ZONE
        ACCENT -> ON_ACCENT
        else -> if (fill == TEXT) BG else ON_RANGE
    }
}

/**
 * Small view kit for the redesigned phone app: Space Grotesk for text, Space Mono for labels,
 * Doto for big numbers, square boxes with 2 dp borders and a hard lilac shadow on the main card.
 * Screens are built in code from these pieces.
 */
class Ui(val ctx: Context) {
    private val density = ctx.resources.displayMetrics.density

    val sans: Typeface by lazy { font(R.font.ui_sans) }
    val sansBold: Typeface by lazy { font(R.font.ui_sans_bold) }
    val mono: Typeface by lazy { font(R.font.ui_mono) }
    val monoBold: Typeface by lazy { font(R.font.ui_mono_bold) }
    /** Big numbers: the dot-matrix font, or plain bold sans on the Simple themes. */
    val dots: Typeface by lazy { font(if (Pal.simple) R.font.ui_sans_bold else R.font.ui_dots) }

    private fun font(res: Int) = ResourcesCompat.getFont(ctx, res) ?: Typeface.DEFAULT

    fun dp(v: Int) = (v * density).toInt()
    fun dpf(v: Float) = v * density

    // ---- text ----

    fun text(s: CharSequence, sp: Float = 15f, face: Typeface = sans, color: Int = Pal.TEXT): TextView =
        TextView(ctx).apply {
            text = s
            typeface = face
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            setTextColor(color)
            includeFontPadding = false
            setLineSpacing(0f, 1.15f)
        }

    /** Upper-case mono label, e.g. "TIME IN RANGE · 24H". */
    fun label(s: CharSequence, sp: Float = 12f, color: Int = Pal.MUTED, bold: Boolean = false): TextView =
        text(s.toString().uppercase(), sp, if (bold) monoBold else mono, color).apply { letterSpacing = 0.06f }

    /** Screen title in dot-matrix letters. */
    fun title(s: String): TextView = text(s.uppercase(), 30f, dots, Pal.TEXT).apply { letterSpacing = 0.06f }

    fun h2(s: String): TextView = label(s, 12f, Pal.MUTED, bold = true)

    // ---- layout ----

    fun column(gapDp: Int = 0): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        if (gapDp > 0) gap(this, gapDp)
    }

    fun row(gapDp: Int = 0): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        if (gapDp > 0) gap(this, gapDp)
    }

    private fun gap(l: LinearLayout, gapDp: Int) {
        l.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        l.dividerDrawable = object : ColorDrawable(0) {
            override fun getIntrinsicWidth() = dp(gapDp)
            override fun getIntrinsicHeight() = dp(gapDp)
        }
    }

    fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    fun wrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    fun weight(w: Float = 1f) = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w)
    fun spacer(): View = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }

    /** Two equal columns. */
    fun pair(a: View, b: View, gapDp: Int = 12): LinearLayout = row(gapDp).apply {
        gravity = Gravity.TOP
        addView(a, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    }

    // ---- boxes ----

    fun box(stroke: Int = Pal.LINE, fill: Int = 0, strokeDp: Float = 2f): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        setStroke(dpf(strokeDp).toInt(), stroke)
    }

    /** Bordered card section. */
    fun card(stroke: Int = Pal.LINE, padDp: Int = 16, gapDp: Int = 10): LinearLayout = column(gapDp).apply {
        // Slightly see-through card colour, so text stays clear over the background art.
        background = box(stroke, (Pal.CARD and 0xFFFFFF) or 0xD9000000.toInt())
        setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
    }

    /** A "window" card (graphs): solid, so the background art does not show through the graph. */
    fun window(padDp: Int = 16, gapDp: Int = 10): LinearLayout = column(gapDp).apply {
        background = box(Pal.LINE, Pal.WIN)
        setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
    }

    /** The main card: white border, dot grid, hard lilac shadow 6 dp down-right. */
    fun heroCard(): LinearLayout = column(12).apply {
        background = HeroBackground(this@Ui)
        val pad = dp(20)
        setPadding(pad, pad, pad + dp(6), pad + dp(6))
    }

    // ---- controls ----

    /** Filled lilac button. */
    fun primary(name: String, icon: String? = null, onClick: () -> Unit): TextView =
        button(name, icon, Pal.ON_ACCENT, box(Pal.ACCENT, Pal.ACCENT), onClick)

    /** Outlined white button. */
    fun outline(name: String, icon: String? = null, color: Int = Pal.TEXT, onClick: () -> Unit): TextView =
        button(name, icon, color, box(color), onClick)

    private fun button(name: String, icon: String?, fg: Int, bg: Drawable, onClick: () -> Unit) =
        text(name, 16f, sansBold, fg).apply {
            background = bg
            minHeight = dp(52)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            if (icon != null) {
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, ThemeIcon(icon, fg, dp(20)), null)
                compoundDrawablePadding = dp(8)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            Motion.pressable(this)
        }

    /** Small square mono chip (3H, 30 MIN, XDRIP+...). */
    fun chip(name: String, onClick: () -> Unit): TextView = label(name, 12f, Pal.MUTED).apply {
        gravity = Gravity.CENTER
        minWidth = dp(48)
        minHeight = dp(40)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        setChip(this, false)
        Motion.pressable(this)
    }

    /** A chip inside a window. */
    fun setWindowChip(v: TextView, selected: Boolean) {
        v.background = if (selected) box(Pal.ACCENT, Pal.ACCENT, 1.5f) else box(Pal.WIN_LINE, 0, 1.5f)
        v.setTextColor(if (selected) Pal.ON_ACCENT else Pal.WIN_MUTED)
        v.typeface = if (selected) monoBold else mono
        v.isSelected = selected
    }

    fun setChip(v: TextView, selected: Boolean, fill: Int = Pal.ACCENT) {
        v.background = if (selected) box(fill, fill, 1.5f) else box(Pal.LINE, 0, 1.5f)
        v.setTextColor(if (selected) Pal.on(fill) else Pal.MUTED)
        v.typeface = if (selected) monoBold else mono
        v.isSelected = selected
    }

    /** Small filled tag: "IN RANGE". */
    fun tag(s: String, fill: Int): TextView = label(s, 12f, Pal.on(fill), bold = true).apply {
        setBackgroundColor(fill)
        setPadding(dp(10), dp(4), dp(10), dp(4))
    }

    /** Small outlined tag: "TARGET 3.9–10.0". */
    fun outlineTag(s: String, onWindow: Boolean = false): TextView = label(s, 12f, if (onWindow) Pal.WIN_MUTED else Pal.MUTED).apply {
        background = box(if (onWindow) Pal.WIN_LINE else Pal.LINE, 0, 1.5f)
        setPadding(dp(10), dp(3), dp(10), dp(3))
    }

    /** Square switch: a square thumb in a square track, like the rest of the app. */
    fun switch(checked: Boolean, onChange: (Boolean) -> Unit): SwitchCompat = SwitchCompat(ctx).apply {
        isChecked = checked
        thumbDrawable = GradientDrawable().apply {
            setColor(Color.WHITE)
            setStroke(dp(4), Color.TRANSPARENT)
            setSize(dp(26), dp(26))
        }
        trackDrawable = GradientDrawable().apply {
            setColor(Color.WHITE)
            setSize(dp(48), dp(26))
        }
        showText = false
        thumbTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Pal.BG, Pal.MUTED),
        )
        trackTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Pal.ACCENT, Pal.RAISED),
        )
        setOnCheckedChangeListener { _, on -> onChange(on) }
    }

    /** Labelled switch row ("Watch alerts  [o ]"). */
    fun switchRow(name: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout =
        row(12).apply {
            minimumHeight = dp(52)
            val texts = column(2)
            texts.addView(text(name, 16f, sansBold))
            if (sub != null) texts.addView(text(sub, 13f, sans, Pal.MUTED))
            addView(texts, weight())
            addView(switch(checked, onChange))
        }

    /** Boxed number / text field. */
    fun input(value: String, number: Boolean = true): EditText = EditText(ctx).apply {
        setText(value)
        typeface = monoBold
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setTextColor(Pal.TEXT)
        setHintTextColor(Pal.LINE)
        background = box(Pal.LINE)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        isSingleLine = true
        inputType = if (number) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT
    }

    /** Label above a field. */
    fun field(name: String, input: View): LinearLayout = column(6).apply {
        addView(label(name, 11f))
        addView(input, matchWrap())
    }

    /** Divider of dots, like the nav bar's top edge. */
    fun dottedRule(): View = object : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Pal.LINE }
        override fun onDraw(canvas: Canvas) {
            var x = dpf(1.5f)
            while (x < width) { canvas.drawCircle(x, height / 2f, dpf(1f), p); x += dpf(6f) }
        }
    }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4)) }
}

/** White-bordered card with a 10 dp dot grid inside and a solid lilac shadow. */
private class HeroBackground(private val ui: Ui) : Drawable() {
    private val fill = Paint().apply { color = Pal.WIN }
    private val shadow = Paint().apply { color = Pal.SHADOW }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (Pal.simple) Pal.WIN_LINE else Pal.WIN_TEXT; style = Paint.Style.STROKE; strokeWidth = ui.dpf(2f)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (Pal.WIN_TEXT and 0xFFFFFF) or 0x21000000 }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val off = ui.dpf(6f)
        val r = b.right - off
        val bt = b.bottom - off
        // Simple: no hard shadow and no dot grid, a quiet frame; the card keeps its size.
        if (!Pal.simple) canvas.drawRect(b.left + off, b.top + off, b.right.toFloat(), b.bottom.toFloat(), shadow)
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), r, bt, fill)
        val step = ui.dpf(10f)
        var y = b.top + step / 2
        while (!Pal.simple && y < bt) {
            var x = b.left + step / 2
            while (x < r) { canvas.drawCircle(x, y, ui.dpf(1.2f), dot); x += step }
            y += step
        }
        val h = stroke.strokeWidth / 2
        canvas.drawRect(b.left + h, b.top + h, r - h, bt - h, stroke)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun getPadding(padding: Rect) = false
}
