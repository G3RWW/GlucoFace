package com.g3rww.glucoface.ui

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.g3rww.glucoface.R

/**
 * View kit for the watch app: black background, white accent (lilac stays on the phone),
 * Doto for big numbers, Space Mono for labels. Sizes are given for a 450 px design screen and
 * scaled to the real one, so everything fits 40-47 mm watches.
 */
class WatchUi(private val activity: Activity) {

    val size: Int = activity.resources.displayMetrics.let { minOf(it.widthPixels, it.heightPixels) }
    private val k = size / 450f

    val dots: Typeface by lazy { font(R.font.ui_dots) }
    val mono: Typeface by lazy { font(R.font.ui_mono) }
    val monoBold: Typeface by lazy { font(R.font.ui_mono_bold) }
    val sansBold: Typeface by lazy { font(R.font.ui_sans_bold) }

    private fun font(id: Int) = ResourcesCompat.getFont(activity, id) ?: Typeface.DEFAULT

    /** Design px (450 screen) to real px. */
    fun px(v: Int) = (v * k).toInt()

    fun text(s: CharSequence, size: Int, face: Typeface = mono, color: Int = W.TEXT): TextView = TextView(activity).apply {
        text = s
        typeface = face
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k)
        setTextColor(color)
        includeFontPadding = false
        gravity = Gravity.CENTER
    }

    fun label(s: String, size: Int = 14, color: Int = W.MUTED) =
        text(s.uppercase(), size, monoBold, color).apply { letterSpacing = 0.08f }

    /** Full-width pill-free square button: filled white or outlined. */
    fun button(s: String, filled: Boolean, width: Int = 270, onClick: () -> Unit): TextView =
        text(s.uppercase(), 17, monoBold, if (filled) W.BG else W.TEXT).apply {
            letterSpacing = 0.06f
            background = GradientDrawable().apply {
                setColor(if (filled) W.TEXT else 0)
                setStroke(px(3).coerceAtLeast(2), W.TEXT)
            }
            minHeight = maxOf(px(60), dp(48))
            minWidth = px(width)
            setPadding(px(16), px(8), px(16), px(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), activity.resources.displayMetrics).toInt()

    /** One round screen: content centred, kept inside the circle. */
    fun screen(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        val inset = px(56)
        setPadding(inset, inset, inset, inset)
    }

    fun gap(h: Int): View = View(activity).apply { layoutParams = LinearLayout.LayoutParams(1, px(h)) }

    fun wrap() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
}

/** Watch palette: white accent on black; glucose colours as on the phone and face. */
object W {
    const val BG = 0xFF000000.toInt()
    const val TEXT = 0xFFF7EEF8.toInt()
    const val MUTED = 0xFFBB99B5.toInt()
    const val LINE = 0xFF8E6C9E.toInt()
    const val LOW = 0xFFFF3B5C.toInt()
    const val IN_RANGE = 0xFF5CE1FF.toInt()
    const val HIGH = 0xFFFFD43B.toInt()
}
