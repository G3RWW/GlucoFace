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
 * Face tab: the watch face builder. Preview on top (try low / high / no data / slots), the
 * options in four tabs (Clock, Glucose, Look, Slots), the watch app / face version below.
 * The style rides to the watch app as a small Data Layer item and reaches the face through
 * the glucose complication, so a change is on the watch a moment later.
 */
class FacePage(host: MainActivity) : Page(host) {

    private var style = store.faceStyle()
    private var sendJob: Job? = null
    private val rows = mutableListOf<Triple<Option, View, LinearLayout>>()
    private val photoFile = WearSync.photoFile(host)
    private val preview = FacePreviewView(host)
    private val status = ui.label("")
    private val stateChips = mutableListOf<TextView>()
    private lateinit var slotsButton: TextView
    private val updateInfo = ui.text("", 13f, color = Pal.MUTED)
    private lateinit var updateButton: TextView
    private val photoInfo = ui.text("", 13f, color = Pal.MUTED)
    private lateinit var photoColours: TextView
    private val tabs = mutableListOf<Pair<TextView, View>>()
    private var secondsSwitch: androidx.appcompat.widget.SwitchCompat? = null
    private var glucoseFontSwitch: androidx.appcompat.widget.SwitchCompat? = null

    private class Option(
        val title: String,
        val labels: List<String>,
        val get: (FaceStyle) -> Int,
        val set: (FaceStyle, Int) -> FaceStyle,
        val visible: (FaceStyle) -> Boolean = { true },
        val swatches: List<Int>? = null,
    )

    private val clockOptions = listOf(
        Option("Clock", FaceStyle.CLOCK_STYLES, { it.clockStyle }, { s, v -> s.copy(clockStyle = v) }),
        Option("Font", FaceStyle.TIME_FONTS, { it.timeFont }, { s, v -> s.copy(timeFont = v) }),
        Option("Hands", FaceStyle.HAND_STYLES, { it.handStyle }, { s, v -> s.copy(handStyle = v) }, { it.clockStyle != 0 }),
    )
    private val glucoseOptions = listOf(
        Option("Glucose", FaceStyle.GLUCOSE_STYLES, { it.glucoseStyle }, { s, v -> s.copy(glucoseStyle = v) }),
        Option("Glucose colours", FaceStyle.GLUCOSE_COLORS, { it.glucoseColors }, { s, v -> s.copy(glucoseColors = v) },
            swatches = FaceStyle.GLUCOSE_PALETTES.map { it[1] }),
        Option("Glucose ring", FaceStyle.RINGS, { it.ring }, { s, v -> s.copy(ring = v) }),
    )
    private val backgroundOption =
        Option("Background", FaceStyle.BACKGROUNDS, { it.background }, { s, v -> s.copy(background = v) })
    private val accentOption =
        Option("Accent", FaceStyle.ACCENTS, { it.accent }, { s, v -> s.copy(accent = v) }, swatches = FaceStyle.ACCENT_COLORS)
    private val nightOption =
        Option("Night dimming", FaceStyle.NIGHT_MODES, { it.nightMode }, { s, v -> s.copy(nightMode = v) })

    private val pickPhoto = host.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) usePhoto(uri)
    }

    init {
        add(header("Watch face"))

        preview.style = style
        if (photoFile.exists()) preview.photo = BitmapFactory.decodeFile(photoFile.path)
        preview.onStateChange = { markState(it) }
        val size = minOf(host.resources.displayMetrics.widthPixels - ui.dp(40), ui.dp(300))
        add(LinearLayout(host).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(preview, LinearLayout.LayoutParams(size, size))
        })
        // Try the states the face can show, and where the slots are.
        val tryRow = ui.row(8)
        listOf("Low", "In range", "High", "No data").forEachIndexed { i, name ->
            val chip = ui.chip(name) { preview.showState(i); markState(i) }
            stateChips += chip
            tryRow.addView(chip)
        }
        slotsButton = ui.chip("Slots") { toggleSlots() }
        tryRow.addView(slotsButton)
        add(HorizontalScrollView(host).apply { isHorizontalScrollBarEnabled = false; addView(tryRow) })
        markState(1)
        add(status)

        // Tabs
        val tabRow = ui.row(8)
        val pages = listOf(
            "Clock" to clockTab(),
            "Glucose" to glucoseTab(),
            "Look" to lookTab(),
            "Slots" to complications(),
        )
        for ((name, view) in pages) {
            val chip = ui.chip(name) { showTab(name) }
            tabRow.addView(chip)
            tabs += chip to view
        }
        add(tabRow)
        for ((_, view) in tabs) add(view)
        showTab("Clock")

        add(updates())
        refreshRows()
    }

    private fun markState(index: Int) {
        stateChips.forEachIndexed { i, chip -> ui.setChip(chip, i == index, Pal.TEXT) }
    }

    private fun showTab(name: String) {
        for ((chip, view) in tabs) {
            val on = chip.text.toString().equals(name, ignoreCase = true)
            ui.setChip(chip, on)
            view.visibility = if (on) View.VISIBLE else View.GONE
        }
    }

    // ---- tabs ----

    private fun optionSection(option: Option, extra: List<TextView> = emptyList()): View {
        val section = ui.column(8)
        section.addView(ui.h2(option.title))
        val pills = ui.row(8)
        option.labels.forEachIndexed { i, label -> pills.addView(pill(label, option.swatches?.getOrNull(i)) { choose(option, i) }) }
        extra.forEach { pills.addView(it) }
        section.addView(HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            addView(pills)
        })
        rows += Triple(option, section, pills)
        return section
    }

    private fun clockTab(): View = ui.column(16).apply {
        clockOptions.forEach { addView(optionSection(it)) }
        addView(ui.switchRow("Seconds", "Drawn in your hand style (or your font on digital). Uses more battery.",
            style.seconds == 1) { on -> update(style.copy(seconds = if (on) 1 else 0)) }.also {
            secondsSwitch = it.getChildAt(1) as androidx.appcompat.widget.SwitchCompat
        })
    }

    private fun glucoseTab(): View = ui.column(16).apply {
        glucoseOptions.forEach { addView(optionSection(it)) }
        addView(ui.switchRow("GlucoFace text in my font",
            "Glucose, change and date use the font from the Clock tab. Other apps' complications keep the watch's font.",
            style.glucoseFont == 0) { on -> update(style.copy(glucoseFont = if (on) 0 else 1)) }.also {
            glucoseFontSwitch = it.getChildAt(1) as androidx.appcompat.widget.SwitchCompat
        })
    }

    private fun lookTab(): View = ui.column(16).apply {
        val photoPill = pill("Photo…", null) { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        addView(optionSection(backgroundOption, listOf(photoPill)))
        addView(photoInfo)
        addView(optionSection(accentOption))
        photoColours = ui.outline("Colours from my photo", "face") { coloursFromPhoto() }
        addView(photoColours)
        addView(optionSection(nightOption))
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
                "• Other apps' complications keep their own colours and the watch's font: a watch face " +
                "can't pass your style to them. GlucoFace's own texts follow your font (Glucose tab).\n" +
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
            renderPhoto(watches)
            updateButton.isEnabled = app != null || face != null
        }
    }

    override fun onShow() = renderUpdates()

    /** Whether the background photo made it to the watch (watch app 2.6+ reports it). */
    private var lastWatches = emptyList<VersionInfo.Watch>()

    private fun renderPhoto(watches: List<VersionInfo.Watch>) {
        lastWatches = watches
        val usesPhoto = style.background == FaceStyle.BACKGROUND_PHOTO
        photoInfo.visibility = if (usesPhoto) View.VISIBLE else View.GONE
        photoColours.visibility = if (photoFile.exists()) View.VISIBLE else View.GONE
        if (!usesPhoto) return
        val reporting = watches.filter { it.appVersionCode >= 21 }
        photoInfo.text = when {
            !photoFile.exists() -> "No photo picked yet: tap Photo…"
            reporting.isEmpty() -> "Photo sent. The watch app confirms it once it is updated."
            reporting.all { it.hasPhoto } -> "Photo is on your watch ✓"
            else -> "Photo not on the watch yet. It is sent again when the watch connects (or tap Sync on Home)."
        }
    }

    /**
     * Accent from the photo: the most vivid colour that is still readable on black, snapped to
     * the nearest of the 16 accents (the face can only draw colours it was built with).
     */
    private fun coloursFromPhoto() {
        val bitmap = BitmapFactory.decodeFile(photoFile.path) ?: return host.toast("Pick a photo first")
        host.lifecycleScope.launch {
            val pick = withContext(Dispatchers.Default) { PhotoColours.accentFor(bitmap) }
            if (pick == null) {
                host.toast("No strong colour in this photo; keeping ${FaceStyle.ACCENTS[style.accent]}")
                return@launch
            }
            host.toast("Accent from your photo: ${FaceStyle.ACCENTS[pick]}")
            update(style.copy(accent = pick))
        }
    }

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
        secondsSwitch?.let { if (it.isChecked != (style.seconds == 1)) it.isChecked = style.seconds == 1 }
        glucoseFontSwitch?.let { if (it.isChecked != (style.glucoseFont == 0)) it.isChecked = style.glucoseFont == 0 }
        if (::photoColours.isInitialized) renderPhoto(lastWatches)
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
