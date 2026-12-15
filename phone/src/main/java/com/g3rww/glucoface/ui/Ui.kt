package com.g3rww.glucoface.ui

import android.content.Context
import android.content.res.ColorStateList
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

/** Design palette (docs/REDESIGN_PLAN.md). Lilac is only for things you tap. */
object Pal {
    const val BG = 0xFF12041C.toInt()
    const val CARD = 0xFF200A30.toInt()
    const val RAISED = 0xFF2A1238.toInt()
    const val TEXT = 0xFFF7EEF8.toInt()
    const val MUTED = 0xFFBB99B5.toInt()
    const val LINE = 0xFF8E6C9E.toInt()
    const val ACCENT = 0xFFE0B0FF.toInt()
    const val LOW = 0xFFFF3B5C.toInt()
    const val IN_RANGE = 0xFF5CE1FF.toInt()
    const val HIGH = 0xFFFFD43B.toInt()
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
    val dots: Typeface by lazy { font(R.font.ui_dots) }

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
        background = box(stroke)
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
        button(name, icon, Pal.BG, box(Pal.ACCENT, Pal.ACCENT), onClick)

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
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, DotIcon(icon, fg, dp(20)), null)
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

    fun setChip(v: TextView, selected: Boolean, fill: Int = Pal.ACCENT) {
        v.background = if (selected) box(fill, fill, 1.5f) else box(Pal.LINE, 0, 1.5f)
        v.setTextColor(if (selected) Pal.BG else Pal.MUTED)
        v.typeface = if (selected) monoBold else mono
        v.isSelected = selected
    }

    /** Small filled tag: "IN RANGE". */
    fun tag(s: String, fill: Int): TextView = label(s, 12f, Pal.BG, bold = true).apply {
        setBackgroundColor(fill)
        setPadding(dp(10), dp(4), dp(10), dp(4))
    }

    /** Small outlined tag: "TARGET 3.9–10.0". */
    fun outlineTag(s: String): TextView = label(s, 12f, Pal.MUTED).apply {
        background = box(Pal.LINE, 0, 1.5f)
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
    private val fill = Paint().apply { color = Pal.CARD }
    private val shadow = Paint().apply { color = Pal.ACCENT }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Pal.TEXT; style = Paint.Style.STROKE; strokeWidth = ui.dpf(2f)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x21F7EEF8 }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val off = ui.dpf(6f)
        val r = b.right - off
        val bt = b.bottom - off
        canvas.drawRect(b.left + off, b.top + off, b.right.toFloat(), b.bottom.toFloat(), shadow)
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), r, bt, fill)
        val step = ui.dpf(10f)
        var y = b.top + step / 2
        while (y < bt) {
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
