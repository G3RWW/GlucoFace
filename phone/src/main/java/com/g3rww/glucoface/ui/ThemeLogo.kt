package com.g3rww.glucoface.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.content.ContextCompat
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.AppTheme

/**
 * The curled fox drawn for each theme (3.3, design board "A logo for each theme"): flat on Simple,
 * dots on Cosmic, lines on Orrery. The drawables are launcher layers: 108 units wide, of which
 * the middle 72 are seen.
 */
object ThemeLogo {

    private class Art(val background: Int, val foreground: Int, val edge: Boolean)

    private fun art(theme: Int): Art = when (theme) {
        AppTheme.DAWN -> Art(R.drawable.logo_dawn_background, R.drawable.logo_dawn_foreground, false)
        AppTheme.SIMPLE_DARK -> Art(R.drawable.logo_simple_dark_background, R.drawable.logo_simple_dark_foreground, true)
        AppTheme.SIMPLE_LIGHT -> Art(R.drawable.logo_simple_light_background, R.drawable.logo_simple_light_foreground, false)
        AppTheme.ORRERY_BLACK -> Art(R.drawable.logo_orrery_black_background, R.drawable.logo_orrery_black_foreground, true)
        AppTheme.ORRERY_WHITE -> Art(R.drawable.logo_orrery_white_background, R.drawable.logo_orrery_white_foreground, true)
        else -> Art(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground, false)
    }

    /** The round logo, [size] px across, for the resolved [theme]. */
    fun round(context: Context, size: Int, theme: Int = Pal.theme): Bitmap {
        val art = art(theme)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = size / 2f
        canvas.save()
        canvas.clipPath(Path().apply { addCircle(c, c, c, Path.Direction.CW) })
        canvas.translate(-size / 4f, -size / 4f)
        drawLayers(context, canvas, size * 3 / 2, art, ground = true)
        canvas.restore()
        // A thin edge where the ground is almost the page's colour; it also smooths the clip.
        if (art.edge) {
            val stroke = size / 48f
            canvas.drawCircle(c, c, c - stroke / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                color = Pal.LINE
            })
        }
        return bitmap
    }

    /** All 108 units, [size] px across; [ground] false leaves only the fox. */
    fun layers(context: Context, size: Int, ground: Boolean, theme: Int = Pal.theme): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            drawLayers(context, Canvas(it), size, art(theme), ground)
        }

    private fun drawLayers(context: Context, canvas: Canvas, size: Int, art: Art, ground: Boolean) {
        for (res in if (ground) listOf(art.background, art.foreground) else listOf(art.foreground)) {
            ContextCompat.getDrawable(context, res)?.run { setBounds(0, 0, size, size); draw(canvas) }
        }
    }
}
