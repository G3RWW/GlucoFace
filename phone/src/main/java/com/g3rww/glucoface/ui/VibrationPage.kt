package com.g3rww.glucoface.ui

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.shared.AlertVibration
import com.g3rww.glucoface.shared.Buzz
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.VibrationPattern
import com.g3rww.glucoface.shared.VibrationPattern.Preset
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.sync.WatchCommands
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * How one alert vibrates: a preset at a strength, or "My pattern", recorded by tapping three
 * zones (soft / medium / strong; hold a zone for a longer buzz). Recording stops when the
 * battery budget or the 4 s limit is reached, so every pattern stays battery-safe.
 */
class VibrationPage(host: MainActivity, private val kind: AlertsPage.Kind) : Page(host) {

    private var draft: List<Buzz> = store.settings().customPattern
    private val presetRows = mutableListOf<Pair<Preset, LinearLayout>>()
    private val strengthChips = mutableListOf<TextView>()
    private val lengthText = ui.label("")
    private val pattern = PatternView(host)
    private val budgetText = ui.label("", color = Pal.TEXT, bold = true)
    private val meter = MeterView(host)
    private val zones = mutableListOf<TextView>()
    private lateinit var saveButton: TextView

    init {
        val s = store.settings()
        add(header(tr("Vibration"), tr("%1\$s alert · %2\$s", kind.title, thresholdText(s))) { host.closeOverlay() })

        add(ui.column(10).apply {
            addView(ui.h2(tr("Pattern")))
            val list = ui.card(padDp = 0, gapDp = 0)
            Preset.entries.forEachIndexed { i, p ->
                if (i > 0) list.addView(ui.dottedRule())
                val row = presetRow(p)
                presetRows += p to row
                list.addView(row)
            }
            addView(list)
        })

        add(ui.column(10).apply {
            addView(ui.h2(tr("Strength")))
            addView(ui.row(8).apply {
                AlertsPage.STRENGTHS.forEachIndexed { i, label ->
                    val chip = ui.chip(tr(label)) { pick(current().copy(strength = i)) }
                    strengthChips += chip
                    addView(chip, ui.weight())
                }
            })
        })

        add(ui.card(stroke = Pal.TEXT, gapDp = 12).apply {
            addView(ui.row().apply { addView(ui.h2(tr("Record your own")), ui.weight()); addView(lengthText) })
            addView(pattern)
            addView(ui.row().apply { addView(ui.label(tr("Battery budget"), 11f), ui.weight()); addView(budgetText) })
            addView(meter)
            addView(ui.row(8).apply {
                for ((level, label) in listOf(0 to tr("Soft"), 1 to tr("Medium"), 2 to tr("Strong"))) {
                    val zone = zone(level, label)
                    zones += zone
                    addView(zone, LinearLayout.LayoutParams(0, ui.dp(96), 1f))
                }
            })
            addView(ui.text(
                tr("Tap a zone to add a buzz; hold it for a longer one. Recording stops when the budget is full, so every pattern stays battery-safe."),
                13f, color = Pal.MUTED,
            ))
            saveButton = ui.primary(tr("Save pattern")) { saveDraft() }
            addView(ui.pair(ui.outline(tr("Clear")) { draft = emptyList(); renderDraft() }, saveButton, 8))
        })

        add(ui.outline(tr("Feel it on watch"), "wave") { feel() })
        add(ui.text(tr("Urgent low always plays at full strength, whatever you pick here."), 13f, color = Pal.MUTED))
        render()
        renderDraft()
    }

    private fun current(): AlertVibration = AlertsPage.vibrationOf(store.settings(), kind)

    private fun pick(v: AlertVibration) {
        host.applySettings(AlertsPage.withVibration(store.settings(), kind, v), quiet = true)
        render()
    }

    private fun presetRow(p: Preset): LinearLayout = ui.row(12).apply {
        setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        minimumHeight = ui.dp(56)
        isClickable = true
        setOnClickListener {
            if (p == Preset.CUSTOM && store.settings().customPattern.isEmpty()) {
                host.toast(tr("Record your pattern below first, then save it"))
            } else pick(current().copy(preset = p))
        }
        addView(View(host), LinearLayout.LayoutParams(ui.dp(14), ui.dp(14))) // radio dot
        val texts = ui.column(2)
        texts.addView(ui.text(tr(p.label), 15f, ui.sansBold))
        texts.addView(ui.label("", 11f))
        addView(texts, ui.weight())
        addView(View(host).apply { background = ThemeIcon("wave", Pal.MUTED, ui.dp(18)) }, LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)))
    }

    private fun render() {
        val s = store.settings()
        val v = current()
        val urgent = kind == AlertsPage.Kind.URGENT_LOW
        for ((p, row) in presetRows) {
            val on = p == v.preset
            row.setBackgroundColor(if (on) Pal.RAISED else 0)
            row.getChildAt(0).background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                if (on) setColor(Pal.ACCENT) else setStroke(ui.dp(2), Pal.LINE)
            }
            val buzzes = VibrationPattern.buzzes(p, if (urgent) 2 else v.strength, s.customPattern)
            val sub = ((row.getChildAt(1) as LinearLayout).getChildAt(1) as TextView)
            sub.text = if (p == Preset.CUSTOM && s.customPattern.isEmpty()) tr("NOT RECORDED YET") else seconds(VibrationPattern.lengthMs(buzzes))
            row.contentDescription = if (on) tr("%1\$s, selected", tr(p.label)) else tr(p.label)
        }
        strengthChips.forEachIndexed { i, chip ->
            ui.setChip(chip, i == (if (urgent) 2 else v.strength))
            chip.isEnabled = !urgent && v.preset != Preset.CUSTOM
            chip.alpha = if (chip.isEnabled) 1f else 0.5f
        }
    }

    private fun renderDraft() {
        pattern.buzzes = draft
        pattern.contentDescription = tr("Recorded pattern, %1\$s buzzes", draft.size)
        lengthText.text = "${seconds(VibrationPattern.lengthMs(draft))} / ${seconds(VibrationPattern.MAX_MS)}"
        val used = VibrationPattern.budgetUsed(draft)
        val lengthUsed = VibrationPattern.lengthMs(draft).toDouble() / VibrationPattern.MAX_MS
        val fill = maxOf(used, lengthUsed)
        meter.fraction = fill.toFloat()
        meter.color = if (fill > 0.85) Pal.HIGH else Pal.ACCENT
        budgetText.text = "${(fill * 100).roundToInt().coerceAtMost(100)}%"
        zones.forEachIndexed { level, zone ->
            val canAdd = VibrationPattern.canAdd(draft, level, VibrationPattern.MIN_BUZZ_MS)
            zone.isEnabled = canAdd
            zone.alpha = if (canAdd) 1f else 0.45f
            zone.text = if (canAdd) zoneLabel(level) else tr("FULL ·\nBATTERY-SAFE")
        }
        saveButton.isEnabled = draft.isNotEmpty()
        saveButton.alpha = if (draft.isNotEmpty()) 1f else 0.5f
    }

    private fun zoneLabel(level: Int) = "·".repeat(level + 1) + "\n" + listOf(tr("SOFT"), tr("MEDIUM"), tr("STRONG"))[level]

    @SuppressLint("ClickableViewAccessibility")
    private fun zone(level: Int, label: String): TextView = ui.label(zoneLabel(level), 12f, Pal.TEXT, bold = true).apply {
        gravity = Gravity.CENTER
        background = ui.box(Pal.TEXT, listOf(Pal.CARD, Pal.RAISED, 0xFF3A1A4E.toInt())[level])
        contentDescription = tr("Add a %1\$s buzz", label.lowercase())
        isClickable = true
        var downAt = 0L
        setOnTouchListener { v, e ->
            if (!v.isEnabled) return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downAt = SystemClock.uptimeMillis()
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90L).start()
                }
                MotionEvent.ACTION_UP -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
                    val held = (SystemClock.uptimeMillis() - downAt).toInt()
                    // A tap adds the standard buzz; holding longer makes it longer (up to 1 s).
                    val ms = maxOf(VibrationPattern.TAP_MS, held).coerceAtMost(VibrationPattern.MAX_BUZZ_MS)
                    val next = VibrationPattern.add(draft, level, ms)
                    if (next.size > draft.size) {
                        draft = next
                        renderDraft()
                    }
                    v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
            }
            true
        }
    }

    private fun saveDraft() {
        if (draft.isEmpty()) return
        val s = store.settings().copy(customPattern = draft)
        host.applySettings(AlertsPage.withVibration(s, kind, AlertVibration(Preset.CUSTOM, current().strength)))
        render()
    }

    private fun feel() {
        val s = store.settings()
        val v = current()
        val buzzes = if (v.preset == Preset.CUSTOM && draft.isNotEmpty()) draft
        else VibrationPattern.buzzes(v.preset, if (kind == AlertsPage.Kind.URGENT_LOW) 2 else v.strength, s.customPattern)
        host.lifecycleScope.launch {
            val n = runCatching { WatchCommands.vibrate(host, buzzes) }.getOrDefault(0)
            host.toast(if (n > 0) tr("Playing on your watch") else tr("Watch not reachable"))
        }
    }

    private fun thresholdText(s: GlucoseSettings) = when (kind) {
        AlertsPage.Kind.URGENT_LOW -> "< ${AlertsPage.fmt(AlertsPage.URGENT_LOW_MGDL, s.unit)}"
        AlertsPage.Kind.LOW -> "< ${AlertsPage.fmt(s.alertLowMgdl, s.unit)}"
        AlertsPage.Kind.HIGH -> "> ${AlertsPage.fmt(s.alertHighMgdl, s.unit)}"
        AlertsPage.Kind.NO_DATA -> tr("%1\$s min", s.alertNoDataMin)
    }

    private fun seconds(ms: Int) = String.format(Locale.US, "%.1f s", ms / 1000.0)
}
