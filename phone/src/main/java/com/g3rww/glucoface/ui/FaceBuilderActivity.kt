package com.g3rww.glucoface.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.sync.WearSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Watch face builder: pick the look on the phone, see it live, and it is on the watch a moment
 * later. No Samsung / Wear OS companion app needed. The style travels to the watch app as a
 * small Data Layer item, and the face reads it through the glucose complication (FaceStyle).
 */
class FaceBuilderActivity : AppCompatActivity() {

    private lateinit var store: PrefsStore
    private lateinit var preview: FacePreviewView
    private lateinit var status: TextView
    private var style = FaceStyle()
    private var sendJob: Job? = null
    private val rows = mutableListOf<Pair<Option, LinearLayout>>()
    private val photoFile by lazy { File(filesDir, "face_photo.jpg") }

    /** One builder row: label, choices, and how it maps onto FaceStyle. */
    private class Option(
        val title: Int,
        val labels: List<String>,
        val get: (FaceStyle) -> Int,
        val set: (FaceStyle, Int) -> FaceStyle,
        val visible: (FaceStyle) -> Boolean = { true },
        val swatches: List<Int>? = null,
    )

    private val options = listOf(
        Option(R.string.builder_clock, FaceStyle.CLOCK_STYLES, { it.clockStyle }, { s, v -> s.copy(clockStyle = v) }),
        Option(R.string.builder_font, FaceStyle.TIME_FONTS, { it.timeFont }, { s, v -> s.copy(timeFont = v) }, { it.clockStyle != 1 }),
        Option(R.string.builder_hands, FaceStyle.HAND_STYLES, { it.handStyle }, { s, v -> s.copy(handStyle = v) }, { it.clockStyle != 0 }),
        Option(R.string.builder_accent, FaceStyle.ACCENTS, { it.accent }, { s, v -> s.copy(accent = v) }, swatches = FaceStyle.ACCENT_COLORS),
        Option(R.string.builder_background, FaceStyle.BACKGROUNDS, { it.background }, { s, v -> s.copy(background = v) }),
        Option(R.string.builder_glucose, FaceStyle.GLUCOSE_STYLES, { it.glucoseStyle }, { s, v -> s.copy(glucoseStyle = v) }),
        Option(R.string.builder_colours, FaceStyle.GLUCOSE_COLORS, { it.glucoseColors }, { s, v -> s.copy(glucoseColors = v) },
            swatches = FaceStyle.GLUCOSE_PALETTES.map { it[1] }),
        Option(R.string.builder_ring, FaceStyle.RINGS, { it.ring }, { s, v -> s.copy(ring = v) }),
        Option(R.string.builder_seconds, listOf("Off", "On"), { it.seconds }, { s, v -> s.copy(seconds = v) }),
        Option(R.string.builder_night, FaceStyle.NIGHT_MODES, { it.nightMode }, { s, v -> s.copy(nightMode = v) }),
    )

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) usePhoto(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PrefsStore(this)
        style = store.faceStyle()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(32))
        }
        content.addView(TextView(this).apply {
            setText(R.string.builder_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTextColor(color(R.color.fox))
        })
        content.addView(TextView(this).apply {
            setText(R.string.builder_hint)
            setTextColor(color(R.color.muted))
            setPadding(0, dp(4), 0, dp(12))
        })

        preview = FacePreviewView(this).apply {
            this.style = this@FaceBuilderActivity.style
            if (photoFile.exists()) photo = BitmapFactory.decodeFile(photoFile.path)
        }
        val size = minOf(resources.displayMetrics.widthPixels - dp(40), dp(300))
        content.addView(preview, LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })

        status = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(color(R.color.star))
            setPadding(0, dp(8), 0, 0)
            setText(R.string.builder_tap_preview)
        }
        content.addView(status)

        for (option in options) {
            val section = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            section.addView(TextView(this).apply {
                setText(option.title)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(color(R.color.fox))
                setPadding(0, dp(18), 0, dp(6))
            })
            val pills = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            option.labels.forEachIndexed { i, label ->
                pills.addView(pill(label, option.swatches?.getOrNull(i)) { choose(option, i) })
            }
            if (option.title == R.string.builder_background) {
                pills.addView(pill(getString(R.string.builder_pick_photo), null) {
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                })
            }
            section.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(pills)
            })
            rows += option to pills
            content.addView(section)
        }

        val scroll = ScrollView(this).apply {
            fitsSystemWindows = true
            addView(content)
        }
        val root = FrameLayout(this).apply {
            addView(StarfieldView(this@FaceBuilderActivity), ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(scroll, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        setContentView(root)
        refreshRows()
        Motion.staggerIn(content)
    }

    private fun choose(option: Option, index: Int) {
        if (option.title == R.string.builder_background && index == FaceStyle.BACKGROUND_PHOTO && !photoFile.exists()) {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            return
        }
        update(option.set(style, index))
    }

    private fun update(newStyle: FaceStyle) {
        if (newStyle == style) return
        style = newStyle
        preview.style = newStyle
        store.saveFaceStyle(newStyle)
        refreshRows()
        // Debounce: tapping through options sends only the last one.
        sendJob?.cancel()
        sendJob = lifecycleScope.launch {
            Motion.setTextFading(status, getString(R.string.builder_sending))
            delay(600)
            val ok = runCatching { WearSync.sendFaceStyle(this@FaceBuilderActivity, newStyle) }.isSuccess
            Motion.setTextFading(status, getString(if (ok) R.string.builder_sent else R.string.builder_failed))
        }
    }

    private fun refreshRows() {
        for ((option, pills) in rows) {
            (pills.parent.parent as View).visibility = if (option.visible(style)) View.VISIBLE else View.GONE
            val selected = option.get(style)
            for (i in option.labels.indices) styleSelected(pills.getChildAt(i) as TextView, i == selected)
        }
    }

    /** Centre-crop to a square, shrink to 256 px, JPEG: small enough to ride along with each glucose update. */
    private fun usePhoto(uri: Uri) {
        lifecycleScope.launch {
            Motion.setTextFading(status, getString(R.string.builder_sending))
            val jpeg = withContext(Dispatchers.Default) { runCatching { squareJpeg(uri) }.getOrNull() }
            if (jpeg == null) {
                Motion.setTextFading(status, getString(R.string.builder_photo_failed))
                return@launch
            }
            withContext(Dispatchers.IO) { photoFile.writeBytes(jpeg) }
            preview.photo = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
            val ok = runCatching { WearSync.sendFacePhoto(this@FaceBuilderActivity, jpeg) }.isSuccess
            if (!ok) Motion.setTextFading(status, getString(R.string.builder_failed))
            update(style.copy(background = FaceStyle.BACKGROUND_PHOTO))
            if (ok && style.background == FaceStyle.BACKGROUND_PHOTO) {
                Motion.setTextFading(status, getString(R.string.builder_sent))
            }
        }
    }

    private fun squareJpeg(uri: Uri): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PHOTO_PX) sample *= 2
        val decoded = contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("decode failed")
        val side = minOf(decoded.width, decoded.height)
        val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, PHOTO_PX, PHOTO_PX, true)
        return ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        }
    }

    private fun pill(label: String, swatch: Int?, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        gravity = Gravity.CENTER_VERTICAL
        if (swatch != null) {
            val dot = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(swatch)
                setSize(dp(12), dp(12))
            }
            setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
            compoundDrawablePadding = dp(6)
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { marginEnd = dp(8) }
        styleSelected(this, false)
        setOnClickListener { onClick() }
        Motion.pressable(this)
    }

    private fun styleSelected(view: TextView, selected: Boolean) {
        view.background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            if (selected) setColor(color(R.color.fox)) else setColor(0x332A1648)
            setStroke(dp(1), color(if (selected) R.color.fox else R.color.nebula_light))
        }
        view.setTextColor(color(if (selected) R.color.space else R.color.star_text))
    }

    private fun color(res: Int) = ContextCompat.getColor(this, res)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val PHOTO_PX = 256
    }
}
