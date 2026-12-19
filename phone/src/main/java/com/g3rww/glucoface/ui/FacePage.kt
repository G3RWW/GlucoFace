package com.g3rww.glucoface.ui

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
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.sync.AutoUpdater
import com.g3rww.glucoface.sync.PhotoBuild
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
 * options in five tabs (Presets, Clock, Glucose, Look, Slots) as picture cards, the watch app / face
 * version in one line below. The style rides to the watch app as a small Data Layer item and
 * reaches the face through the glucose complication, so a change is on the watch a moment later.
 */
class FacePage(host: MainActivity) : Page(host) {

    private var style = store.faceStyle()
    private var sendJob: Job? = null
    private val grids = mutableListOf<Grid>()
    private val photoFile = WearSync.photoFile(host)
    private val preview = FacePreviewView(host)
    private val statusPill = ui.label("", 11f, Pal.BG, bold = true)
    private val stateChips = mutableListOf<TextView>()
    private var previewState = 1
    private lateinit var slotsButton: TextView
    private val updateInfo = ui.label("", 12f, Pal.TEXT, bold = true)
    private val updateNote = ui.text("", 13f, color = Pal.MUTED)
    private lateinit var updateButton: TextView
    private val photoInfo = ui.text("", 13f, color = Pal.MUTED)

    // Photos picked in the watch's own editor show at once, with no rebuild: point there clearly.
    private val watchPhotos = ui.card(stroke = Pal.ACCENT, padDp = 14, gapDp = 8).apply {
        addView(ui.label(tr("Faster: photos on the watch"), 11f, Pal.ACCENT, bold = true))
        addView(ui.text(tr("On the watch: long-press the face → Customise → Background photos. They show at once and need no rebuild, and they take the place of the photo above while they are set."), 13f, color = Pal.MUTED))
        addView(ui.outline(tr("Show me on the watch"), "face") { editOnWatch() })
    }
    private lateinit var photoColours: TextView
    private lateinit var anotherPhoto: TextView
    private lateinit var customCell: TextView
    private val tabs = mutableListOf<Pair<TextView, View>>()
    private var secondsSwitch: androidx.appcompat.widget.SwitchCompat? = null
    private var glucoseFontSwitch: androidx.appcompat.widget.SwitchCompat? = null
    private val builtInBox = ui.column(10)
    private val mineBox = ui.column(10)
    private val itemChips = mutableListOf<Triple<Int, Int, TextView>>() // spot, item, chip

    private class Option(
        val labels: List<String>,
        val get: (FaceStyle) -> Int,
        val set: (FaceStyle, Int) -> FaceStyle,
        val visible: (FaceStyle) -> Boolean = { true },
    )

    /** One option shown as a grid of cards; [cells] are in option order. */
    private class Grid(val option: Option, val section: View, val cells: List<View>, val names: List<TextView>)

    private val clockOption = Option(FaceStyle.CLOCK_STYLES, { it.clockStyle }, { s, v -> s.copy(clockStyle = v) })
    private val fontOption = Option(FaceStyle.TIME_FONTS, { it.timeFont }, { s, v -> s.copy(timeFont = v) })
    private val handOption = Option(FaceStyle.HAND_STYLES, { it.handStyle }, { s, v -> s.copy(handStyle = v) }, { it.clockStyle != 0 })
    private val glucoseOption = Option(FaceStyle.GLUCOSE_STYLES, { it.glucoseStyle }, { s, v -> s.copy(glucoseStyle = v) })
    private val glucoseColourOption = Option(FaceStyle.GLUCOSE_COLORS, { it.glucoseColors }, { s, v -> s.copy(glucoseColors = v) })
    private val ringOption = Option(FaceStyle.RINGS, { it.ring }, { s, v -> s.copy(ring = v) })
    private val backgroundOption = Option(FaceStyle.BACKGROUNDS, { it.background }, { s, v -> s.copy(background = v) })
    /** Preset accents; none is selected while own colours are in use. */
    private val accentOption = Option(FaceStyle.ACCENTS, { if (it.colors.isEmpty()) it.accent else -1 },
        { s, v -> s.copy(accent = v, colors = emptyList()) })
    private val nightOption = Option(FaceStyle.NIGHT_MODES, { it.nightMode }, { s, v -> s.copy(nightMode = v) })

    private val pickPhoto = host.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) usePhoto(uri)
    }

    init {
        // Header: title and whether the face on the watch has this style.
        add(ui.row(12).apply {
            setPadding(0, ui.dp(8), 0, 0)
            addView(ui.title(tr("Watch face")), ui.weight())
            statusPill.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4))
            addView(statusPill)
        })
        setStatus(tr("ON WATCH ✓"), Pal.ACCENT)

        preview.style = style
        if (photoFile.exists()) preview.photo = BitmapFactory.decodeFile(photoFile.path)
        preview.onStateChange = { previewState = it; markState() }
        val size = minOf(host.resources.displayMetrics.widthPixels - ui.dp(40), ui.dp(300))
        add(LinearLayout(host).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(preview, LinearLayout.LayoutParams(size, size))
        })
        // Try the states the face can show (tap again to go back to in range), and the slots.
        val tryRow = ui.row(8)
        listOf(0 to tr("Try low"), 2 to tr("Try high"), 3 to tr("No data")).forEach { (state, name) ->
            val chip = ui.chip(name.uppercase()) {
                val next = if (previewState == state) 1 else state
                preview.showState(next)
                previewState = next
                markState()
            }
            chip.tag = state
            stateChips += chip
            tryRow.addView(chip, ui.weight())
        }
        slotsButton = ui.chip(tr("Slots").uppercase()) { toggleSlots() }
        tryRow.addView(slotsButton, ui.weight())
        fitRow(tryRow)
        // The preview buttons belong to the preview: keep them close under it, and give the
        // tabs their own labelled block so the two chip rows no longer run into each other.
        add(ui.column(10).apply {
            addView(ui.label(tr("Try on the preview"), 11f))
            addView(tryRow)
        })
        markState()

        // Tabs: equal cells, one text size for all.
        val tabRow = ui.row(6)
        val pages = listOf(
            tr("Presets") to presetsTab(),
            tr("Clock") to clockTab(),
            tr("Glucose") to glucoseTab(),
            tr("Look") to lookTab(),
            tr("Slots") to complications(),
        )
        for ((name, view) in pages) {
            val chip = ui.chip(name.uppercase()) { showTab(name) }
            chip.setPadding(ui.dp(4), chip.paddingTop, ui.dp(4), chip.paddingBottom)
            tabRow.addView(chip, ui.weight())
            tabs += chip to view
        }
        fitRow(tabRow)
        add(ui.column(10).apply {
            addView(ui.label(tr("Style"), 11f))
            addView(tabRow)
        })
        for ((_, view) in tabs) add(view)
        showTab(tr("Presets"))

        add(updates())
        refreshRows()
    }

    private fun setStatus(text: String, fill: Int) {
        statusPill.text = text
        statusPill.setBackgroundColor(fill)
        statusPill.setTextColor(Pal.on(fill))
    }

    private fun markState() {
        stateChips.forEach { chip -> ui.setChip(chip, chip.tag == previewState, Pal.TEXT) }
    }

    private fun showTab(name: String) {
        for ((chip, view) in tabs) {
            val on = chip.text.toString().equals(name, ignoreCase = true)
            ui.setChip(chip, on)
            view.visibility = if (on) View.VISIBLE else View.GONE
        }
    }

    // ---- building blocks ----

    /**
     * An option as a grid of cards, [columns] across. [art] draws the top of each card (null for
     * a text-only card); the option's label is written under it.
     */
    private fun grid(
        option: Option,
        title: String?,
        columns: Int,
        cellHeightDp: Int = 0,
        showNames: Boolean = true,
        art: ((Int) -> View?)? = null,
    ): View {
        val section = ui.column(8)
        if (title != null) section.addView(ui.h2(title.uppercase()))
        val cells = mutableListOf<View>()
        val names = mutableListOf<TextView>()
        var row: LinearLayout? = null
        option.labels.forEachIndexed { i, label ->
            if (i % columns == 0) {
                row = ui.row(8)
                section.addView(row, ui.matchWrap())
            }
            val cell = ui.column(6).apply {
                gravity = Gravity.CENTER
                setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(10))
                if (cellHeightDp > 0) minimumHeight = ui.dp(cellHeightDp)
                isClickable = true
                isFocusable = true
                contentDescription = tr(label)
                setOnClickListener { choose(option, i) }
                Motion.pressable(this)
            }
            art?.invoke(i)?.let { cell.addView(it) }
            val name = ui.label(tr(label).uppercase(), 10f, Pal.MUTED).apply {
                gravity = Gravity.CENTER
                if (!showNames) visibility = View.GONE
            }
            cell.addView(name)
            row!!.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            cells += cell
            names += name
        }
        // Fill the last row so cells keep their width.
        val rest = (columns - option.labels.size % columns) % columns
        repeat(rest) { row!!.addView(View(host), LinearLayout.LayoutParams(0, 1, 1f)) }
        grids += Grid(option, section, cells, names)
        return section
    }

    private fun markCell(cell: View, name: TextView, selected: Boolean) {
        cell.background = if (selected) ui.box(Pal.ACCENT, Pal.RAISED, 2.5f) else ui.box(Pal.LINE, 0, 1.5f)
        name.setTextColor(if (selected) Pal.ACCENT else Pal.MUTED)
        name.typeface = if (selected) ui.monoBold else ui.mono
        cell.isSelected = selected
    }

    private fun bigText(s: String, sp: Float, face: android.graphics.Typeface = ui.dots, color: Int = Pal.TEXT) =
        ui.text(s, sp, face, color).apply {
            gravity = Gravity.CENTER
            fitOneLine(this)
        }

    /**
     * One line that shrinks to fit its width instead of wrapping or cutting off ("GLUCOS/E",
     * "10:0" in a wide font). Chips and cards share a row equally, so the width is known only
     * after layout.
     */
    private fun fitOneLine(view: TextView) {
        view.isSingleLine = true
        view.ellipsize = null
        val full = view.textSize
        view.addOnLayoutChangeListener { v, l, _, r, _, ol, _, or, _ ->
            if (r - l == or - ol) return@addOnLayoutChangeListener
            val tv = v as TextView
            val room = (r - l - tv.paddingLeft - tv.paddingRight).toFloat()
            if (room <= 0f) return@addOnLayoutChangeListener
            var size = full
            tv.paint.textSize = size
            while (size > full * 0.5f && tv.paint.measureText(tv.text.toString()) > room) {
                size *= 0.92f
                tv.paint.textSize = size
            }
            if (size != tv.textSize) tv.post { tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size) }
        }
    }

    /**
     * A row of chips that share one text size: the largest size at which every label fits on one
     * line in bold (the selected style), so labels don't change size between chips or on tap.
     */
    private fun fitRow(row: LinearLayout) {
        val chips = (0 until row.childCount).map { row.getChildAt(it) as TextView }
        chips.forEach { it.isSingleLine = true; it.ellipsize = null }
        val full = chips.first().textSize
        val probe = android.graphics.Paint(chips.first().paint).apply { typeface = ui.monoBold }
        row.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ ->
            if (r - l == or - ol) return@addOnLayoutChangeListener
            var size = full
            fun fits() = chips.all { c ->
                probe.textSize = size
                probe.letterSpacing = c.letterSpacing
                probe.measureText(c.text.toString()) <= c.width - c.paddingLeft - c.paddingRight
            }
            while (size > full * 0.5f && !fits()) size *= 0.94f
            row.post { chips.forEach { it.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size) } }
        }
    }

    private fun timeFace(i: Int): android.graphics.Typeface {
        val res = FacePreviewView.TIME_FONT_RES[i]
        return if (res == 0) android.graphics.Typeface.DEFAULT_BOLD
        else androidx.core.content.res.ResourcesCompat.getFont(host, res) ?: android.graphics.Typeface.DEFAULT_BOLD
    }

    private fun swatches(colors: List<Int>, sizeDp: Int = 14): LinearLayout = ui.row(4).apply {
        gravity = Gravity.CENTER
        for (c in colors) addView(View(host).apply { background = ui.box(Pal.BG, c, 1f) }, LinearLayout.LayoutParams(ui.dp(sizeDp), ui.dp(sizeDp)))
    }

    // ---- tabs ----

    // Design: Update 2.9 → Presets.
    private fun presetsTab(): View = ui.column(18).apply {
        addView(ui.column(10).apply {
            addView(ui.h2(tr("GlucoFace presets · tap to use").uppercase()))
            addView(builtInBox)
        })
        addView(ui.column(10).apply {
            addView(ui.h2(tr("My presets").uppercase()))
            addView(mineBox)
            addView(ui.text(tr("Tap a preset: the face changes at once. Long-press one of yours to rename, update or delete it. A preset keeps clock, hands, fonts, colours, background and the items the face draws; a photo preset also keeps its photo."),
                13f, color = Pal.MUTED))
        })
        renderPresets()
    }

    private fun renderPresets() {
        fun cards(box: LinearLayout, list: List<View>) {
            box.removeAllViews()
            list.chunked(2).forEach { pair ->
                box.addView(ui.row(10).apply {
                    pair.forEach { addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)) }
                    if (pair.size == 1) addView(View(host), LinearLayout.LayoutParams(0, 1, 1f))
                }, ui.matchWrap())
            }
        }
        cards(builtInBox, Presets.BUILT_IN.map { presetCard(it) })
        val mine = Presets.mine(host).map { presetCard(it) } + ui.column(8).apply {
            gravity = Gravity.CENTER
            minimumHeight = ui.dp(150)
            background = DashedBox(ui, Pal.ACCENT)
            addView(ui.text("+", 32f, ui.monoBold, Pal.ACCENT).apply { gravity = Gravity.CENTER })
            addView(ui.label(tr("Save current").uppercase(), 13f, Pal.ACCENT, bold = true).apply { gravity = Gravity.CENTER })
            isClickable = true
            contentDescription = tr("Save current look as a preset")
            setOnClickListener { saveCurrent() }
            Motion.pressable(this)
        }
        cards(mineBox, mine)
    }

    private fun presetCard(p: Preset): View = ui.column(6).apply {
        gravity = Gravity.CENTER
        setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(10))
        minimumHeight = ui.dp(150)
        val on = p.style == style
        background = if (on) ui.box(Pal.ACCENT, Pal.RAISED, 2.5f) else ui.box(Pal.LINE, 0, 1.5f)
        val photo = if (p.builtIn) photoFile else p.photoFile(host)
        addView(MiniFace(host, p.style, photo), LinearLayout.LayoutParams(ui.dp(96), ui.dp(96)))
        addView(ui.label(p.label(), 12f, Pal.TEXT, bold = true).apply { gravity = Gravity.CENTER })
        isClickable = true
        contentDescription = tr("Preset %1\$s", p.label())
        setOnClickListener { applyPreset(p) }
        if (!p.builtIn) setOnLongClickListener { presetMenu(p); true }
        Motion.pressable(this)
    }

    private fun applyPreset(p: Preset) {
        val wantsPhoto = p.style.background == FaceStyle.BACKGROUND_PHOTO
        val own = if (p.builtIn) null else p.photoFile(host).takeIf { it.exists() }
        if (wantsPhoto && own != null && !(photoFile.exists() && photoFile.readBytes().contentEquals(own.readBytes()))) {
            own.copyTo(photoFile, overwrite = true)
            preview.photo = BitmapFactory.decodeFile(photoFile.path)
            rebuildPhotoCard()
            update(p.style)
            sendPhoto()
            return
        }
        if (wantsPhoto && !photoFile.exists()) {
            // Built-in "My photo" without a photo yet: take the look, then pick the photo.
            update(p.style.copy(background = 0))
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            return
        }
        update(p.style)
    }

    private fun saveCurrent() {
        val input = ui.input(Presets.nextName(host), number = false)
        androidx.appcompat.app.AlertDialog.Builder(host)
            .setTitle(tr("Save current look"))
            .setView(LinearLayout(host).apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0); addView(input, ui.matchWrap()) })
            .setPositiveButton(tr("Save")) { _, _ ->
                val name = input.text.toString().trim().ifEmpty { Presets.nextName(host) }
                Presets.add(host, name, style, photoFile)
                renderPresets()
            }
            .setNegativeButton(tr("Cancel"), null)
            .show()
    }

    private fun presetMenu(p: Preset) {
        val items = arrayOf(tr("Rename"), tr("Update with current look"), tr("Delete"))
        androidx.appcompat.app.AlertDialog.Builder(host)
            .setTitle(p.name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        val input = ui.input(p.name, number = false)
                        androidx.appcompat.app.AlertDialog.Builder(host)
                            .setTitle(tr("Rename"))
                            .setView(LinearLayout(host).apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0); addView(input, ui.matchWrap()) })
                            .setPositiveButton(tr("Save")) { _, _ ->
                                input.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Presets.rename(host, p, it) }
                                renderPresets()
                            }
                            .setNegativeButton(tr("Cancel"), null)
                            .show()
                    }
                    1 -> { Presets.replace(host, p, style, photoFile); renderPresets() }
                    else -> { Presets.delete(host, p); renderPresets() }
                }
            }
            .show()
    }

    // Design: Update 2.9 → Complications in GlucoFace style.
    private fun itemsSection(): View = ui.column(10).apply {
        addView(ui.h2(tr("Drawn by GlucoFace").uppercase()))
        addView(ui.text(tr("The face can draw these itself, in your font and accent. Pick one, then set that slot to Empty on the watch so its app doesn't draw on top."),
            13f, color = Pal.MUTED))
        val spots = listOf(tr("Left side · slot 4"), tr("Right side · slot 5"), tr("Bottom left · slot 1"), tr("Bottom right · slot 2"))
        val names = listOf(tr("App"), tr("Battery"), tr("Steps"), tr("Heart"), tr("Weather"))
        spots.forEachIndexed { spot, title ->
            addView(ui.label(title.uppercase(), 11f, Pal.TEXT, bold = true))
            addView(ui.row(6).apply {
                names.forEachIndexed { item, name ->
                    val chip = ui.chip(name.uppercase()) { setItem(spot, item) }
                    fitOneLine(chip)
                    itemChips += Triple(spot, item, chip)
                    addView(chip, ui.weight())
                }
            })
        }
    }

    private fun setItem(spot: Int, item: Int) {
        // The face draws the item exactly where the slot draws: the slot must be Empty or both show.
        if (item != FaceStyle.ITEM_APP && style.items()[spot] != item) {
            host.toast(tr("Now set slot %1\$s to Empty on the watch: long-press the face → Customise", intArrayOf(4, 5, 1, 2)[spot]))
        }
        update(when (spot) {
            0 -> style.copy(itemTopLeft = item)
            1 -> style.copy(itemTopRight = item)
            2 -> style.copy(itemBottomLeft = item)
            else -> style.copy(itemBottomRight = item)
        })
    }

    private fun clockTab(): View = ui.column(18).apply {
        addView(grid(clockOption, null, 3, art = { i ->
            when (i) {
                0 -> bigText("10:08", 20f)
                1 -> HandIcon(host, ui, 0, dial = true)
                else -> ui.row(4).apply {
                    gravity = Gravity.CENTER
                    addView(HandIcon(host, ui, 0, dial = true, sizeDp = 28))
                    addView(bigText("10:08", 14f))
                }
            }
        }))
        addView(grid(fontOption, tr("Font"), 3, art = { i -> bigText("10:08", 22f, timeFace(i)) }))
        addView(grid(handOption, tr("Hands"), 3, art = { i -> HandIcon(host, ui, i) }))
        addView(ui.switchRow(tr("Seconds"), tr("Drawn in your hand style (or your font on digital). Uses more battery."),
            style.seconds == 1) { on -> update(style.copy(seconds = if (on) 1 else 0)) }.also {
            secondsSwitch = it.getChildAt(1) as androidx.appcompat.widget.SwitchCompat
        })
    }

    private fun glucoseTab(): View = ui.column(18).apply {
        addView(grid(glucoseOption, tr("Glucose"), 3, art = { i ->
            when (i) {
                0 -> bigText("7.4", 26f)
                1 -> ui.column(4).apply {
                    gravity = Gravity.CENTER
                    addView(bigText("7.4", 20f))
                    addView(View(host).apply { setBackgroundColor(Pal.IN_RANGE) }, LinearLayout.LayoutParams(ui.dp(36), ui.dp(3)))
                }
                else -> bigText("7.4 →", 16f)
            }
        }))
        addView(grid(glucoseColourOption, tr("Glucose colours"), 3, art = { i ->
            swatches(FaceStyle.GLUCOSE_PALETTES[i].take(3))
        }))
        addView(grid(ringOption, tr("Glucose ring"), 3, cellHeightDp = 48))
        addView(ui.switchRow(tr("GlucoFace text in my font"),
            tr("Glucose, change and date use the font from the Clock tab. Other apps' complications keep the watch's font."),
            style.glucoseFont == 0) { on -> update(style.copy(glucoseFont = if (on) 0 else 1)) }.also {
            glucoseFontSwitch = it.getChildAt(1) as androidx.appcompat.widget.SwitchCompat
        })
    }

    private fun lookTab(): View = ui.column(18).apply {
        addView(grid(backgroundOption, tr("Background"), 3, art = { i -> backgroundArt(i) }))
        anotherPhoto = ui.outline(tr("Choose another photo…")) {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.apply { background = DashedBox(ui) }
        addView(anotherPhoto)
        addView(photoInfo)
        addView(watchPhotos)

        // Accent: 16 presets and one cell for own colours (the RGB wheel).
        val accents = grid(accentOption, tr("Accent"), 6, showNames = false, art = { i ->
            View(host).apply { background = ui.box(Pal.BG, FaceStyle.ACCENT_COLORS[i], 1f) }.also {
                it.layoutParams = LinearLayout.LayoutParams(ui.dp(26), ui.dp(26))
            }
        }) as LinearLayout
        customCell = ui.label(tr("RGB"), 11f, Pal.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = tr("Face colours")
            setOnClickListener { BrightnessBar.pick(host, style.palette()) { saveColors(it) } }
            Motion.pressable(this)
        }
        // The grid's last row has 4 cells and 2 fillers: put the RGB cell in the first filler.
        val lastRow = accents.getChildAt(accents.childCount - 1) as LinearLayout
        lastRow.removeViewAt(4)
        lastRow.addView(customCell, 4, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        addView(accents)
        photoColours = ui.outline(tr("Colours from my photo"), "face") { coloursFromPhoto() }
        addView(photoColours)
        addView(ui.text(tr("Glucose colours never change with the photo: low, in range and high must always look the same."),
            13f, color = Pal.MUTED))
        addView(grid(nightOption, tr("Night dimming"), 5, cellHeightDp = 44))
    }

    private fun backgroundArt(i: Int): View {
        val art = View(host)
        art.background = when (i) {
            0 -> ui.box(Pal.LINE, 0xFF000000.toInt(), 1f)
            1 -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF2A1238.toInt(), 0xFF000000.toInt()))
            FaceStyle.BACKGROUND_PHOTO -> photoThumb() ?: ui.box(Pal.LINE, Pal.RAISED, 1f)
            3 -> GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3B1A5A.toInt(), 0xFF000000.toInt(), 0xFF12304A.toInt()))
            else -> GradientDrawable(GradientDrawable.Orientation.BL_TR, intArrayOf(0xFF12041C.toInt(), 0xFF5A2A7A.toInt(), 0xFFFF8A4D.toInt()))
        }
        art.layoutParams = LinearLayout.LayoutParams(ui.dp(44), ui.dp(44))
        return art
    }

    private fun photoThumb(): android.graphics.drawable.Drawable? {
        if (!photoFile.exists()) return null
        val bmp = BitmapFactory.decodeFile(photoFile.path, BitmapFactory.Options().apply { inSampleSize = 4 }) ?: return null
        return android.graphics.drawable.BitmapDrawable(host.resources, bmp)
    }

    private fun saveColors(colors: List<Int>) {
        update(style.copy(colors = colors, accent = FaceStyle.nearestAccent(colors[0])))
    }

    // ---- complications ----

    private fun complications(): View = ui.column(12).apply {
        addView(ui.row(8).apply {
            addView(ui.h2(tr("Complications").uppercase()), ui.weight())
            addView(ui.label(tr("8 slots · all used"), 12f, Pal.TEXT, bold = true))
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
                isClickable = true
                setOnClickListener { if (!preview.showSlots) toggleSlots() }
            })
        }
        addView(list)
        addView(itemsSection())
        addView(ui.text(
            tr("• Slots stay where they are; styles can't move them.\n• Other apps' complications keep their own colours and the watch's font. GlucoFace's own texts follow your font (Glucose tab).\n• Slot 4 starts empty: Wear OS has no built-in weather, so pick your weather app there.\n• 2.9.1 merged the old edge and upper side slots into slots 4 and 5: set them again once if they are empty."),
            13f, color = Pal.MUTED,
        ))
        addView(ui.primary(tr("Change complications on the watch"), "face") { editOnWatch() })
        addView(ui.label(tr("Keep slot G on GlucoFace: it carries your style to the watch."), 11f, Pal.ACCENT))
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
                if (n > 0) tr("Check your watch: long-press the face, then Customise")
                else tr("Watch not reachable. On the watch: long-press the face → Customise"),
            )
        }
    }

    // ---- watch app / face updates ----

    private fun updates(): View = ui.column(8).apply {
        addView(ui.dottedRule(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(4)))
        addView(ui.row(12).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.column(2).apply {
                addView(updateInfo)
                addView(updateNote)
            }, ui.weight())
            updateButton = ui.chip(tr("Update").uppercase()) { updateWatch() }
            addView(updateButton)
        })
        addView(ui.outline(tr("Force update watch face"), "face") { forceFace() })
        addView(ui.text(tr("Builds the face again, reinstalls it on the watch and shows each step, so a face that won't show can be traced."), 12f, color = Pal.MUTED))
        addView(ui.text(tr("New watch, or GlucoFace not on it yet? Install the watch app ›"), 13f, ui.sansBold, Pal.ACCENT).apply {
            setPadding(0, ui.dp(4), 0, ui.dp(4))
            isClickable = true
            setOnClickListener { host.openOverlay(InstallPage(host)) }
        })
    }

    private fun updateWatch() {
        updateButton.isEnabled = false
        host.lifecycleScope.launch {
            val message = try {
                AutoUpdater.check(host.applicationContext, manual = true).joinToString("\n")
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                host.getString(R.string.face_send_failed, com.g3rww.glucoface.sync.FacePhotoBuilder.describe(e))
            }
            host.toast(message)
            updateButton.isEnabled = true
            renderUpdates()
        }
    }

    /**
     * Rebuilds the face (with the photo when "My photo" is on), reinstalls it on the watch even
     * at the same version, and shows the report: the phone's steps first, then the watch's
     * answer when it arrives.
     */
    private fun forceFace() {
        val report = ui.text(tr("Working…"), 13f).apply {
            setTextIsSelectable(true)
            setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0)
        }
        val lines = mutableListOf<String>()
        fun show() { report.text = lines.joinToString("\n") }
        androidx.appcompat.app.AlertDialog.Builder(host)
            .setTitle(tr("Force update watch face"))
            .setMessage(tr("The face is removed and added again on the watch: complications you changed go back to their defaults, and you may need to pick GlucoFace again."))
            .setNegativeButton(tr("Cancel"), null)
            .setPositiveButton(tr("Force update")) { _, _ ->
                val scroll = android.widget.ScrollView(host).apply { addView(report) }
                val dialog = androidx.appcompat.app.AlertDialog.Builder(host)
                    .setTitle(tr("Force update watch face"))
                    .setView(scroll)
                    .setPositiveButton(tr("Close"), null)
                    .setOnDismissListener { host.faceResultHandler = null }
                    .show()
                host.faceResultHandler = { text ->
                    lines += text.lines()
                    show()
                    renderUpdates()
                    dialog.isShowing
                }
                host.lifecycleScope.launch {
                    val phone = try {
                        AutoUpdater.forceFace(host.applicationContext)
                    } catch (e: Throwable) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        listOf(tr("Sending failed: %1\$s", com.g3rww.glucoface.sync.FacePhotoBuilder.describe(e)))
                    }
                    lines.addAll(0, phone)
                    lines += tr("Waiting for the watch's answer…")
                    show()
                }
            }
            .show()
    }

    private fun renderUpdates() {
        host.lifecycleScope.launch {
            val app = WatchAppSender.bundledVersion(host.applicationContext)
            val face = WatchFaceSender.bundledVersion(host.applicationContext)
            val watches = runCatching { VersionInfo.watches(host) }.getOrDefault(emptyList())
            val w = watches.firstOrNull()
            updateInfo.text = if (w == null) tr("Watch: not reported yet")
            else tr("Watch app %1\$s · face %2\$s", w.appVersionName,
                w.faceVersion?.let { if (it == w.appVersionCode) w.appVersionName else "v$it" } ?: tr("not installed"))
            val behind = w == null || (app != null && w.appVersionCode < app) || (face != null && (w.faceVersion ?: 0L) < face)
            updateNote.text = if (app == null) tr("This phone app has no watch app inside, so the watch app can't be updated. Install the phone app from the GitHub release.")
            else if (w != null && !behind) tr("Up to date. Changes here reach the watch in a few seconds.")
            else tr("Phone carries watch app v%1\$s and face v%2\$s. The watch updates itself; Update does it now.", app, face ?: "—")
            updateButton.isEnabled = app != null || face != null
        }
    }

    override fun onShow() {
        // The charging face switch on the Alerts tab changes the style too.
        val saved = store.faceStyle()
        if (saved != style) {
            style = saved
            preview.style = saved
            refreshRows()
        }
        renderUpdates()
    }

    /**
     * The photo picked here is built into the watch face (FacePhotoBuilder); photos picked in the
     * watch face editor (Customise → Background photos) take its place while they are set.
     */
    private fun renderPhoto() {
        val usesPhoto = style.background == FaceStyle.BACKGROUND_PHOTO
        photoInfo.visibility = if (usesPhoto) View.VISIBLE else View.GONE
        watchPhotos.visibility = photoInfo.visibility
        anotherPhoto.visibility = if (usesPhoto && photoFile.exists()) View.VISIBLE else View.GONE
        photoColours.visibility = if (photoFile.exists()) View.VISIBLE else View.GONE
        photoInfo.text = tr("Your photo is built into the watch face and sent to the watch (about a minute). The first time, the face reinstalls once and complications you changed go back to their defaults.")
    }

    /** Palettes from the photo (any colour, not just the presets): pick one of 3 to 5. */
    private fun coloursFromPhoto() {
        val bitmap = BitmapFactory.decodeFile(photoFile.path) ?: return host.toast(tr("Pick a photo first"))
        host.lifecycleScope.launch {
            val palettes = withContext(Dispatchers.Default) { PhotoColours.palettesFor(bitmap) }
            var dialog: androidx.appcompat.app.AlertDialog? = null
            val list = ui.column(8).apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0) }
            for (p in palettes) {
                list.addView(ui.row(12).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = ui.box(Pal.LINE, 0, 1.5f)
                    setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
                    addView(swatches(p.colors, 26))
                    addView(ui.text(p.name, 15f, ui.sansBold), ui.weight())
                    isClickable = true
                    setOnClickListener { saveColors(p.colors); dialog?.dismiss() }
                    Motion.pressable(this)
                }, ui.matchWrap())
            }
            list.addView(ui.label(tr("Accent · seconds · hour hand. Fine-tune any of them with RGB."), 11f))
            dialog = androidx.appcompat.app.AlertDialog.Builder(host)
                .setTitle(tr("Colours from my photo"))
                .setView(android.widget.ScrollView(host).apply { addView(list) })
                .setNegativeButton(tr("Cancel"), null)
                .show()
        }
    }

    // ---- builder ----

    private fun choose(option: Option, index: Int) {
        if (option === backgroundOption && index == FaceStyle.BACKGROUND_PHOTO && !photoFile.exists()) {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            return
        }
        update(option.set(style, index))
    }

    private fun update(newStyle: FaceStyle) {
        if (newStyle == style) return
        val photoTurnedOn = newStyle.background == FaceStyle.BACKGROUND_PHOTO && style.background != FaceStyle.BACKGROUND_PHOTO
        style = newStyle
        preview.style = newStyle
        store.saveFaceStyle(newStyle)
        refreshRows()
        // Debounce: tapping through options sends only the last one.
        sendJob?.cancel()
        sendJob = host.lifecycleScope.launch {
            delay(600)
            val ok = runCatching { WearSync.sendFaceStyle(host, newStyle) }.isSuccess
            if (ok) setStatus(tr("ON WATCH ✓"), Pal.ACCENT) else setStatus(tr("SENDS LATER"), Pal.MUTED)
        }
        if (photoTurnedOn && photoFile.exists()) sendPhoto()
    }

    /**
     * Builds the face with the photo inside and sends it (AutoUpdater sees the new photo). Only
     * on a photo change: colours and the rest keep travelling with the readings. Runs in
     * [PhotoBuild], outside this screen: it keeps going when you leave the app, and the face on
     * the watch keeps working until the new one is installed.
     */
    private fun sendPhoto() {
        setStatus(tr("BUILDING PHOTO…"), Pal.TEXT)
        host.toast(tr("Building the face with your photo in the background (about a minute). The current face keeps working until then."))
        PhotoBuild.start(host.applicationContext)
    }

    private fun refreshRows() {
        for (g in grids) {
            g.section.visibility = if (g.option.visible(style)) View.VISIBLE else View.GONE
            val selected = g.option.get(style)
            g.cells.forEachIndexed { i, cell -> markCell(cell, g.names[i], i == selected) }
        }
        if (::customCell.isInitialized) {
            val own = style.colors.isNotEmpty()
            customCell.background = if (own) {
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, style.colors.toIntArray()).apply {
                    setStroke(ui.dp(3), Pal.ACCENT)
                }
            } else ui.box(Pal.LINE, 0, 1.5f)
            customCell.setTextColor(if (own) Pal.ON_RANGE else Pal.TEXT)
        }
        secondsSwitch?.let { if (it.isChecked != (style.seconds == 1)) it.isChecked = style.seconds == 1 }
        glucoseFontSwitch?.let { if (it.isChecked != (style.glucoseFont == 0)) it.isChecked = style.glucoseFont == 0 }
        if (::photoColours.isInitialized) renderPhoto()
        val items = style.items()
        itemChips.forEach { (spot, item, chip) -> ui.setChip(chip, items[spot] == item) }
        renderPresets()
    }

    /** Centre-crop to a square, shrink to 450 px, JPEG: built into the watch face, and for the preview and photo colours. */
    private fun usePhoto(uri: Uri) {
        host.lifecycleScope.launch {
            val jpeg = withContext(Dispatchers.Default) { runCatching { squareJpeg(uri) }.getOrNull() }
            if (jpeg == null) {
                setStatus(tr("COULDN'T READ THAT PHOTO"), Pal.LOW)
                return@launch
            }
            withContext(Dispatchers.IO) { photoFile.writeBytes(jpeg) }
            preview.photo = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
            rebuildPhotoCard()
            val alreadyPhoto = style.background == FaceStyle.BACKGROUND_PHOTO
            update(style.copy(background = FaceStyle.BACKGROUND_PHOTO))
            if (alreadyPhoto) sendPhoto()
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

    /** Shows the new photo on the background card. */
    private fun rebuildPhotoCard() {
        val g = grids.firstOrNull { it.option === backgroundOption } ?: return
        val cell = g.cells[FaceStyle.BACKGROUND_PHOTO] as LinearLayout
        cell.removeViewAt(0)
        cell.addView(backgroundArt(FaceStyle.BACKGROUND_PHOTO), 0)
        renderPhoto()
    }

    private class Slot(val id: String, val name: String, val where: String, val default: String)

    companion object {
        private const val PHOTO_PX = 450

        private val SLOTS = listOf(
            Slot("G", tr("Glucose"), tr("Number + ring · keep on GlucoFace"), "GLUCOFACE"),
            Slot("1", tr("Bottom left"), tr("Small · text or gauge"), tr("BATTERY")),
            Slot("2", tr("Bottom right"), tr("Small · text or gauge"), tr("STEPS")),
            Slot("3", tr("Bottom line"), tr("Long text"), tr("NEXT EVENT")),
            Slot("4", tr("Left side"), tr("Big · ring, icon, value and title"), tr("WEATHER APP")),
            Slot("5", tr("Right side"), tr("Big · ring, icon, value and title"), tr("HEART RATE")),
        )
    }
}
