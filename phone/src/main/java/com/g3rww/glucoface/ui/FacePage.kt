package com.g3rww.glucoface.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.sync.AutoUpdater
import com.g3rww.glucoface.sync.WatchAppSender
import com.g3rww.glucoface.sync.WatchCommands
import com.g3rww.glucoface.sync.WatchFaceSender
import com.g3rww.glucoface.sync.WearSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Face tab: the watch face builder. Pick the look, see it live, and it is on the watch a moment
 * later (the style rides to the watch app as a small Data Layer item and reaches the face
 * through the glucose complication). Below: the 8 complication slots and how to change them,
 * and the watch app / face update.
 */
class FacePage(host: MainActivity) : Page(host) {

    private var style = store.faceStyle()
    private var sendJob: Job? = null
    private val rows = mutableListOf<Triple<Option, View, LinearLayout>>()
    private val photoFile = File(host.filesDir, "face_photo.jpg")
    private val preview = FacePreviewView(host)
    private val status = ui.label("Tap the preview to try low / high / stale")
    private lateinit var slotsButton: TextView
    private val updateInfo = ui.text("", 13f, color = Pal.MUTED)
    private lateinit var updateButton: TextView

    private class Option(
        val title: String,
        val labels: List<String>,
        val get: (FaceStyle) -> Int,
        val set: (FaceStyle, Int) -> FaceStyle,
        val visible: (FaceStyle) -> Boolean = { true },
        val swatches: List<Int>? = null,
    )

    private val options = listOf(
        Option("Clock", FaceStyle.CLOCK_STYLES, { it.clockStyle }, { s, v -> s.copy(clockStyle = v) }),
        Option("Time font", FaceStyle.TIME_FONTS, { it.timeFont }, { s, v -> s.copy(timeFont = v) }, { it.clockStyle != 1 }),
        Option("Hands", FaceStyle.HAND_STYLES, { it.handStyle }, { s, v -> s.copy(handStyle = v) }, { it.clockStyle != 0 }),
        Option("Accent", FaceStyle.ACCENTS, { it.accent }, { s, v -> s.copy(accent = v) }, swatches = FaceStyle.ACCENT_COLORS),
        Option("Background", FaceStyle.BACKGROUNDS, { it.background }, { s, v -> s.copy(background = v) }),
        Option("Glucose", FaceStyle.GLUCOSE_STYLES, { it.glucoseStyle }, { s, v -> s.copy(glucoseStyle = v) }),
        Option("Glucose colours", FaceStyle.GLUCOSE_COLORS, { it.glucoseColors }, { s, v -> s.copy(glucoseColors = v) },
            swatches = FaceStyle.GLUCOSE_PALETTES.map { it[1] }),
        Option("Glucose ring", FaceStyle.RINGS, { it.ring }, { s, v -> s.copy(ring = v) }),
        Option("Seconds (more battery)", listOf("Off", "On"), { it.seconds }, { s, v -> s.copy(seconds = v) }),
        Option("Night dimming", FaceStyle.NIGHT_MODES, { it.nightMode }, { s, v -> s.copy(nightMode = v) }),
    )

    private val pickPhoto = host.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) usePhoto(uri)
    }

    init {
        add(header("Watch face"))

        preview.style = style
        if (photoFile.exists()) preview.photo = BitmapFactory.decodeFile(photoFile.path)
        val size = minOf(host.resources.displayMetrics.widthPixels - ui.dp(40), ui.dp(300))
        add(LinearLayout(host).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(preview, LinearLayout.LayoutParams(size, size))
        })
        slotsButton = ui.chip("Show slots") { toggleSlots() }
        add(ui.row(8).apply { addView(status, ui.weight()); addView(slotsButton) })

        for (option in options) {
            val section = ui.column(8)
            section.addView(ui.h2(option.title))
            val pills = ui.row(8)
            option.labels.forEachIndexed { i, label -> pills.addView(pill(label, option.swatches?.getOrNull(i)) { choose(option, i) }) }
            if (option.title == "Background") {
                pills.addView(pill("Photo…", null) {
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                })
            }
            section.addView(HorizontalScrollView(host).apply {
                isHorizontalScrollBarEnabled = false
                addView(pills)
            })
            rows += Triple(option, section, pills)
            add(section)
        }

        add(complications())
        add(updates())
        refreshRows()
    }

    // ---- complications ----

    private fun complications(): View = ui.column(12).apply {
        addView(ui.row(8).apply {
            addView(ui.h2("Complications"), ui.weight())
            addView(ui.label("8 / 8 slots", 12f, Pal.TEXT, bold = true))
        })
        val list = ui.card(padDp = 0, gapDp = 0)
        SLOTS.forEachIndexed { i, s ->
            if (i > 0) list.addView(ui.dottedRule())
            list.addView(ui.row(12).apply {
                setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
                addView(ui.label(s.id, 14f, Pal.BG, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = ui.box(Pal.TEXT, Pal.TEXT, 0f)
                }, LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)))
                addView(ui.column(2).apply {
                    addView(ui.text(s.name, 15f, ui.sansBold))
                    addView(ui.text(s.where, 12f, color = Pal.MUTED))
                }, ui.weight())
                addView(ui.label(s.default, 11f))
            })
        }
        addView(list)
        addView(ui.label("All 8 slots used · the most a watch face can have", 11f, Pal.ACCENT))
        addView(ui.text(
            "• Slots stay where they are; styles can't move them.\n" +
                "• Other complications keep their own colours, not your accent.\n" +
                "• Keep slot G on GlucoFace, or your style can't reach the watch.\n" +
                "• Slot 6 starts empty: Wear OS has no built-in weather, so pick your weather app there.",
            13f, color = Pal.MUTED,
        ))
        addView(ui.primary("Edit complications on watch", "face") { editOnWatch() })
        addView(ui.text("or open Galaxy Wearable on this phone ›", 14f, ui.sansBold, Pal.ACCENT).apply {
            setPadding(0, ui.dp(4), 0, ui.dp(4))
            isClickable = true
            setOnClickListener { openWearable() }
        })
    }

    private fun toggleSlots() {
        preview.showSlots = !preview.showSlots
        ui.setChip(slotsButton, preview.showSlots)
    }

    /** The phone can't open the watch's editor directly; the watch app shows the way there. */
    private fun editOnWatch() {
        host.lifecycleScope.launch {
            val n = runCatching { WatchCommands.send(host, DataPaths.CMD_CUSTOMISE) }.getOrDefault(0)
            host.toast(
                if (n > 0) "Check your watch: long-press the face, then Customise"
                else "Watch not reachable. On the watch: long-press the face → Customise",
            )
        }
    }

    private fun openWearable() {
        val launch = host.packageManager.getLaunchIntentForPackage(WEARABLE_PACKAGE)
        try {
            host.startActivity(
                launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$WEARABLE_PACKAGE")),
            )
        } catch (e: ActivityNotFoundException) {
            host.toast("Galaxy Wearable isn't installed")
        }
    }

    // ---- watch app / face updates ----

    private fun updates(): View = ui.card().apply {
        addView(ui.h2("Watch app and face"))
        addView(updateInfo)
        updateButton = ui.outline("Update watch now", "sync") { updateWatch() }
        addView(updateButton)
        addView(ui.label("New watch, or GlucoFace not on it yet? Install the watch app once over Wi-Fi:", 12f))
        addView(ui.outline("Install watch app") { host.openOverlay(InstallPage(host)) })
    }

    private fun updateWatch() {
        updateButton.isEnabled = false
        host.lifecycleScope.launch {
            val message = try {
                AutoUpdater.check(host.applicationContext, manual = true).joinToString("\n")
            } catch (e: Exception) {
                host.getString(R.string.face_send_failed, e.message ?: e.javaClass.simpleName)
            }
            host.toast(message)
            updateButton.isEnabled = true
            renderUpdates()
        }
    }

    private fun renderUpdates() {
        host.lifecycleScope.launch {
            val app = WatchAppSender.bundledVersion(host.applicationContext)
            val face = WatchFaceSender.bundledVersion(host.applicationContext)
            val (phoneName, _) = VersionInfo.phoneVersion(host)
            val watches = runCatching { VersionInfo.watches(host) }.getOrDefault(emptyList())
            val lines = mutableListOf("Phone app $phoneName · carries watch app v${app ?: "—"} and face v${face ?: "—"}")
            if (watches.isEmpty()) lines += "Watch: not reported yet"
            for (w in watches) {
                lines += "Watch app ${w.appVersionName} (v${w.appVersionCode}) · face " + (w.faceVersion?.let { "v$it" } ?: "not installed")
            }
            lines += "The watch updates itself when this app is updated; the button does it now."
            updateInfo.text = lines.joinToString("\n")
            updateButton.isEnabled = app != null || face != null
        }
    }

    override fun onShow() = renderUpdates()

    // ---- builder ----

    private fun choose(option: Option, index: Int) {
        if (option.title == "Background" && index == FaceStyle.BACKGROUND_PHOTO && !photoFile.exists()) {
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
        sendJob = host.lifecycleScope.launch {
            Motion.setTextFading(status, "SENDING…")
            delay(600)
            val ok = runCatching { WearSync.sendFaceStyle(host, newStyle) }.isSuccess
            Motion.setTextFading(status, if (ok) "ON YOUR WATCH" else "WATCH NOT REACHABLE · SENDS LATER")
        }
    }

    private fun refreshRows() {
        for ((option, section, pills) in rows) {
            section.visibility = if (option.visible(style)) View.VISIBLE else View.GONE
            val selected = option.get(style)
            for (i in option.labels.indices) styleSelected(pills.getChildAt(i) as TextView, i == selected)
        }
    }

    /** Centre-crop to a square, shrink to 256 px, JPEG: small enough to ride along with each glucose update. */
    private fun usePhoto(uri: Uri) {
        host.lifecycleScope.launch {
            Motion.setTextFading(status, "SENDING…")
            val jpeg = withContext(Dispatchers.Default) { runCatching { squareJpeg(uri) }.getOrNull() }
            if (jpeg == null) {
                Motion.setTextFading(status, "COULDN'T READ THAT PHOTO")
                return@launch
            }
            withContext(Dispatchers.IO) { photoFile.writeBytes(jpeg) }
            preview.photo = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
            val ok = runCatching { WearSync.sendFacePhoto(host, jpeg) }.isSuccess
            if (!ok) Motion.setTextFading(status, "WATCH NOT REACHABLE · SENDS LATER")
            update(style.copy(background = FaceStyle.BACKGROUND_PHOTO))
        }
    }

    private fun squareJpeg(uri: Uri): ByteArray {
        val resolver = host.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PHOTO_PX) sample *= 2
        val decoded = resolver.openInputStream(uri)!!.use {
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

    private fun pill(label: String, swatch: Int?, onClick: () -> Unit): TextView = ui.chip(label, onClick).apply {
        if (swatch != null) {
            val dot = GradientDrawable().apply {
                setColor(swatch)
                setStroke(ui.dp(1), Pal.BG)
                setSize(ui.dp(14), ui.dp(14))
            }
            setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
            compoundDrawablePadding = ui.dp(6)
        }
    }

    private fun styleSelected(view: TextView, selected: Boolean) = ui.setChip(view, selected, Pal.TEXT)

    private class Slot(val id: String, val name: String, val where: String, val default: String)

    companion object {
        private const val PHOTO_PX = 256
        private const val WEARABLE_PACKAGE = "com.samsung.android.app.watchmanager"

        private val SLOTS = listOf(
            Slot("G", "Glucose", "Number + ring · keep on GlucoFace", "GLUCOFACE"),
            Slot("1", "Bottom left", "Small · text or gauge", "BATTERY"),
            Slot("2", "Bottom right", "Small · text or gauge", "STEPS"),
            Slot("3", "Bottom line", "Long text", "NEXT EVENT"),
            Slot("4", "Left edge", "Curved along the bezel", "EMPTY"),
            Slot("5", "Right edge", "Curved along the bezel", "EMPTY"),
            Slot("6", "Top left", "Small · icon + value", "WEATHER APP"),
            Slot("7", "Top right", "Small · icon + value", "HEART RATE"),
        )
    }
}
