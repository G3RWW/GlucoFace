package com.g3rww.glucoface.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import androidx.core.content.res.ResourcesCompat
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.i18n.tr
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Face presets (design: Update 2.9 → Presets): six built-in looks and your own saved ones.
 * A preset keeps the whole FaceStyle (clock, hands, fonts, colours, background, charging face,
 * face-drawn items); a saved one with "My photo" also keeps a copy of its photo.
 */
data class Preset(val id: String, val name: String, val style: FaceStyle, val builtIn: Boolean = false) {
    fun photoFile(context: Context): File = File(Presets.dir(context), "$id.jpg")
}

object Presets {

    private const val PREFS = "presets"
    private const val KEY = "mine"

    /** GlucoFace's own presets. Items: upper left, upper right, lower left, lower right. */
    val BUILT_IN: List<Preset> = listOf(
        Preset("cosmic", "Cosmic", FaceStyle(
            accent = 6, glucoseColors = 5, ring = 1, timeFont = 5, background = 4,
            itemTopLeft = FaceStyle.ITEM_HEART, itemTopRight = FaceStyle.ITEM_WEATHER,
            itemBottomLeft = FaceStyle.ITEM_BATTERY, itemBottomRight = FaceStyle.ITEM_STEPS,
        ), builtIn = true),
        Preset("midnight", "Midnight", FaceStyle(accent = 5, glucoseColors = 5, timeFont = 0, background = 0), builtIn = true),
        Preset("photo", "My photo", FaceStyle(accent = 15, glucoseColors = 3, timeFont = 0, background = FaceStyle.BACKGROUND_PHOTO,
            itemBottomLeft = FaceStyle.ITEM_BATTERY, itemBottomRight = FaceStyle.ITEM_STEPS), builtIn = true),
        Preset("analog", "Analog", FaceStyle(clockStyle = 1, handStyle = 0, accent = 8, glucoseColors = 0, timeFont = 3,
            background = 1, seconds = 1, itemBottomLeft = FaceStyle.ITEM_BATTERY, itemBottomRight = FaceStyle.ITEM_STEPS), builtIn = true),
        Preset("orbit", "Orbit", FaceStyle(clockStyle = 1, handStyle = FaceStyle.HAND_ORBIT_DOTS, accent = 12, glucoseColors = 5,
            timeFont = 5, background = 0, itemTopLeft = FaceStyle.ITEM_HEART, itemTopRight = FaceStyle.ITEM_WEATHER), builtIn = true),
        Preset("night", "Night", FaceStyle(accent = 7, glucoseColors = 4, timeFont = 3, background = 0, nightMode = 4), builtIn = true),
    )

    fun dir(context: Context): File = File(context.filesDir, "presets").apply { mkdirs() }

    fun mine(context: Context): List<Preset> {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(text)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Preset(
                    o.getString("id"), o.getString("name"),
                    FaceStyle.fromCodes(o.getInt("code1"), o.getInt("code2"), o.optInt("layout", 1))
                        .copy(colors = FaceStyle.parseColors(o.optString("colors"))),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, list: List<Preset>) {
        val array = JSONArray()
        for (p in list) {
            array.put(JSONObject().put("id", p.id).put("name", p.name).put("code1", p.style.code1()).put("code2", p.style.code2())
                .put("layout", FaceStyle.LAYOUT).put("colors", FaceStyle.colorsText(p.style.colors)))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    /** Saves [style] as a new preset (with a copy of the photo when it uses one). */
    fun add(context: Context, name: String, style: FaceStyle, photo: File?): Preset {
        val p = Preset(newId(), name, style)
        keepPhoto(context, p, photo)
        save(context, mine(context) + p)
        return p
    }

    /** Adds presets from a backup next to the ones already here; a photo comes as its JPEG. */
    fun addAll(context: Context, list: List<SettingsBackup.SavedPreset>) {
        val added = list.map { b ->
            Preset(newId(), b.name, b.style).also { p ->
                if (b.photo != null && b.style.background == FaceStyle.BACKGROUND_PHOTO) p.photoFile(context).writeBytes(b.photo)
            }
        }
        save(context, mine(context) + added)
    }

    /** Own presets as they go into a backup, photos included. */
    fun forBackup(context: Context): List<SettingsBackup.SavedPreset> = mine(context).map { p ->
        SettingsBackup.SavedPreset(p.name, p.style, p.photoFile(context).takeIf { it.exists() }?.readBytes())
    }

    private fun newId() = "p" + java.util.UUID.randomUUID().toString().replace("-", "")

    fun replace(context: Context, preset: Preset, style: FaceStyle, photo: File?) {
        val updated = preset.copy(style = style)
        keepPhoto(context, updated, photo)
        save(context, mine(context).map { if (it.id == preset.id) updated else it })
    }

    fun rename(context: Context, preset: Preset, name: String) =
        save(context, mine(context).map { if (it.id == preset.id) it.copy(name = name) else it })

    fun delete(context: Context, preset: Preset) {
        preset.photoFile(context).delete()
        save(context, mine(context).filterNot { it.id == preset.id })
    }

    private fun keepPhoto(context: Context, preset: Preset, photo: File?) {
        val target = preset.photoFile(context)
        if (preset.style.background == FaceStyle.BACKGROUND_PHOTO && photo != null && photo.exists()) photo.copyTo(target, overwrite = true)
        else target.delete()
    }

    /** Next free "My look N". */
    fun nextName(context: Context): String {
        val names = mine(context).map { it.name }.toSet()
        var n = mine(context).size + 1
        while (tr("My look %1\$s", n) in names) n++
        return tr("My look %1\$s", n)
    }
}

/** Small round picture of a preset: background, glucose "7.4→" and the time in its font and accent. */
class MiniFace(context: Context, private val style: FaceStyle, private val photo: File?) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val dots: Typeface? = ResourcesCompat.getFont(context, R.font.ui_dots)
    private val timeFace: Typeface = FacePreviewView.TIME_FONT_RES.getOrElse(style.timeFont) { 0 }.let {
        if (it == 0) Typeface.DEFAULT_BOLD else ResourcesCompat.getFont(context, it) ?: Typeface.DEFAULT_BOLD
    }
    private val photoBitmap: Bitmap? = photo?.takeIf { it.exists() }?.let {
        BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 4 })
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val r = w / 2f
        paint.shader = null
        paint.style = Paint.Style.FILL
        when (style.background) {
            FaceStyle.BACKGROUND_PHOTO -> {
                val b = photoBitmap
                if (b != null) {
                    paint.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                        setLocalMatrix(android.graphics.Matrix().apply { setScale(w / b.width, w / b.height) })
                    }
                } else paint.color = 0xFF3B2A1E.toInt()
            }
            1 -> paint.shader = RadialGradient(r, w * 0.3f, w * 0.75f, 0xFF1C2B3A.toInt(), 0xFF000000.toInt(), Shader.TileMode.CLAMP)
            4, 5 -> paint.shader = RadialGradient(r, w * 0.2f, w * 0.8f, 0xFF3A1A52.toInt(), 0xFF12041C.toInt(), Shader.TileMode.CLAMP)
            else -> paint.color = 0xFF000000.toInt()
        }
        canvas.drawCircle(r, r, r - 1f, paint)
        if (style.background == FaceStyle.BACKGROUND_PHOTO) {
            paint.shader = null
            paint.color = 0x73000000
            canvas.drawCircle(r, r, r - 1f, paint)
        }
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.02f
        paint.color = 0xFF3A2448.toInt()
        canvas.drawCircle(r, r, r - paint.strokeWidth, paint)
        val glucose = FaceStyle.GLUCOSE_PALETTES[style.glucoseColors.coerceIn(0, FaceStyle.GLUCOSE_PALETTES.lastIndex)][1]
        text.typeface = dots
        text.textSize = w * 0.16f
        text.color = glucose
        canvas.drawText("7.4→", r, w * 0.42f, text)
        val accent = style.palette()[0]
        text.color = accent
        text.typeface = timeFace
        text.textSize = w * 0.22f
        if (style.clockStyle == 0) {
            canvas.drawText("10:42", r, w * 0.7f, text)
        } else {
            // Analog: two hands in the accent.
            paint.color = accent
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = w * 0.035f
            canvas.drawLine(r, w * 0.62f, r - w * 0.14f, w * 0.52f, paint)
            paint.strokeWidth = w * 0.025f
            canvas.drawLine(r, w * 0.62f, r + w * 0.2f, w * 0.7f, paint)
        }
    }
}

/** Name for a preset card (built-in names are translated). */
fun Preset.label(): String = if (builtIn) tr(name).uppercase() else name.uppercase()
