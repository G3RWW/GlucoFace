package com.g3rww.glucoface.ui

import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.shared.AlertEntry
import com.g3rww.glucoface.shared.AlertVibration
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.GlucoseUnit
import com.g3rww.glucoface.shared.Snooze
import com.g3rww.glucoface.shared.VibrationPattern
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.sync.WatchCommands
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Alerts tab: which alerts the watch raises and how each one vibrates, snooze all, and the
 * last alerts the watch reported (with what you did about them).
 */
class AlertsPage(host: MainActivity) : Page(host) {

    enum class Kind {
        URGENT_LOW, LOW, HIGH, NO_DATA;

        /** Read on use, so a language change shows without restarting the app. */
        val title: String get() = when (this) {
            URGENT_LOW -> tr("Urgent low")
            LOW -> tr("Low")
            HIGH -> tr("High")
            NO_DATA -> tr("No data")
        }

        /** Read on use: the colours change with the theme, enum values live as long as the app. */
        val color: Int get() = when (this) {
            URGENT_LOW, LOW -> Pal.LOW
            HIGH -> Pal.HIGH
            NO_DATA -> Pal.LINE
        }
    }

    private val rowsBox = ui.card(padDp = 0, gapDp = 0)
    private val rowsTitle = ui.h2("")
    private val enabledSwitch = ui.switchRow(tr("Watch alerts"), tr("On · the watch vibrates"), true) { on ->
        setAlerts(on)
    }

    // Design 3.3 "Alerts off": says plainly that nothing will alert, urgent low included (with
    // alerts off the watch returns before it checks urgent low).
    private val offCard = ui.card(stroke = Pal.LOW, gapDp = 12).apply {
        addView(ui.row(12).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.text("!", 20f, ui.monoBold, Pal.on(Pal.LOW)).apply {
                gravity = Gravity.CENTER
                setBackgroundColor(Pal.LOW)
            }, LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)))
            addView(ui.text(tr("Alerts are off"), 20f, ui.sansBold), ui.weight())
        })
        addView(ui.text(tr("Your watch won’t warn you about lows, highs or missing data. This includes urgent low."), 15f))
        addView(ui.primary(tr("Turn on alerts"), "alerts") { setAlerts(true) })
    }

    // Snooze: three chips, or while snoozed until when, how long and End snooze.
    private var snoozedUntil = 0L
    private var ticker: Job? = null
    private val snoozeUntilText = ui.text("", 24f, ui.sansBold)
    private val snoozeLeft = ui.label("", 11f, Pal.TEXT, bold = true)
    private val snoozeChooser = ui.column(10)
    private val snoozedCard = ui.card(stroke = Pal.HIGH, gapDp = 10).apply {
        addView(ui.row(8).apply {
            addView(ui.column(4).apply {
                addView(ui.label(tr("Snoozed").uppercase(), 11f, Pal.HIGH, bold = true))
                addView(snoozeUntilText)
            }, ui.weight())
            addView(snoozeLeft)
        })
        addView(ui.text(tr("Urgent low still alerts."), 13f, color = Pal.MUTED))
        addView(ui.primary(tr("End snooze"), "alerts") { endSnooze() })
    }
    private val quietSwitch = ui.switchRow(tr("No vibration"), tr("Alerts still show on the watch. Your phone (xDrip+) keeps alerting."), true) { on ->
        host.applySettings(store.settings().copy(quietCharging = on), quiet = true)
        urgentSwitch.alpha = if (on) 1f else 0.45f
    }
    private val urgentSwitch = ui.switchRow(tr("Urgent low still vibrates"), tr("Below 3.1 mmol/L the watch buzzes even on the charger."), false) { on ->
        host.applySettings(store.settings().copy(urgentWhileCharging = on), quiet = true)
    }
    private val chargingFaceSwitch = ui.switchRow(tr("Charging face"), tr("A ring of dots fills with the battery; time and glucose stay big. Always-on shows it still, without the moving dot."), true) { on ->
        val style = store.faceStyle().copy(chargingFace = on)
        store.saveFaceStyle(style)
        host.lifecycleScope.launch { runCatching { com.g3rww.glucoface.sync.WearSync.sendFaceStyle(host, style) } }
    }
    private val closeChips = mutableListOf<Pair<Int, TextView>>()
    private val logBox = ui.column(0)

    init {
        add(header(tr("Alerts")))
        add(offCard)
        add(enabledSwitch)
        snoozeChooser.addView(ui.h2(tr("Snooze").uppercase()))
        snoozeChooser.addView(ui.row(8).apply {
            for ((min, label) in listOf(30 to tr("30 min"), 60 to tr("1 h"), 120 to tr("2 h"))) {
                addView(ui.chip(label.uppercase()) { snooze(min) }, ui.weight())
            }
        })
        snoozeChooser.addView(ui.text(tr("Urgent low still alerts while snoozed."), 13f, color = Pal.MUTED))
        add(snoozeChooser)
        add(snoozedCard)
        add(ui.column(10).apply {
            addView(rowsTitle)
            addView(rowsBox)
        })
        // Design "While charging" (Update 2.9 page).
        add(ui.card(padDp = 0, gapDp = 0).apply {
            addView(ui.h2(tr("While the watch charges").uppercase()).apply { setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(2)) })
            for ((i, row) in listOf(quietSwitch, urgentSwitch, chargingFaceSwitch).withIndex()) {
                if (i > 0) addView(ui.dottedRule())
                row.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10))
                addView(row)
            }
        })
        add(ui.column(10).apply {
            addView(ui.h2(tr("Alert screen closes after").uppercase()))
            addView(ui.row(8).apply {
                for ((sec, label) in listOf(30 to tr("30 s"), 60 to tr("1 min"), 120 to tr("2 min"))) {
                    val chip = ui.chip(label.uppercase()) {
                        host.applySettings(store.settings().copy(alertScreenSec = sec), quiet = true)
                        markClose(sec)
                    }
                    closeChips += sec to chip
                    addView(chip, ui.weight())
                }
            })
            addView(ui.text(tr("Then the watch face is back, on the lock screen too. The alert itself stays active until glucose is back in range, you snooze or tap OK; the tile and the face still show it."), 13f, color = Pal.MUTED))
        })
        add(ui.column(10).apply {
            addView(ui.h2(tr("Recent alerts")))
            addView(logBox)
        })
    }

    override fun onShow() {
        render()
        renderLog()
        // The minutes left count down while the tab is open.
        ticker?.cancel()
        ticker = host.lifecycleScope.launch {
            while (true) {
                delay(30_000L)
                renderSnooze()
            }
        }
    }

    override fun onHide() {
        ticker?.cancel()
        ticker = null
    }

    private fun setAlerts(on: Boolean) {
        host.applySettings(store.settings().copy(alertsEnabled = on), quiet = true)
        render()
    }

    private fun render() {
        val s = store.settings()
        (enabledSwitch.getChildAt(1) as androidx.appcompat.widget.SwitchCompat).apply {
            if (isChecked != s.alertsEnabled) isChecked = s.alertsEnabled
        }
        offCard.visibility = if (s.alertsEnabled) View.GONE else View.VISIBLE
        enabledSwitch.visibility = if (s.alertsEnabled) View.VISIBLE else View.GONE
        rowsTitle.text = (if (s.alertsEnabled) tr("Alerts") else tr("What you get when they are on")).uppercase()
        renderSnooze()
        fun sync(row: LinearLayout, on: Boolean) = (row.getChildAt(1) as androidx.appcompat.widget.SwitchCompat).let { if (it.isChecked != on) it.isChecked = on }
        sync(quietSwitch, s.quietCharging)
        sync(urgentSwitch, s.urgentWhileCharging)
        sync(chargingFaceSwitch, store.faceStyle().chargingFace)
        urgentSwitch.alpha = if (s.quietCharging) 1f else 0.45f
        markClose(s.alertScreenSec)
        rowsBox.removeAllViews()
        rowsBox.alpha = if (s.alertsEnabled) 1f else 0.45f
        Kind.entries.forEachIndexed { i, kind ->
            if (i > 0) rowsBox.addView(ui.dottedRule())
            rowsBox.addView(alertRow(kind, s))
        }
    }

    /** Snooze is hidden while alerts are off: there is nothing to snooze. */
    private fun renderSnooze() {
        val on = store.settings().alertsEnabled
        val now = System.currentTimeMillis()
        val left = Snooze.minutesLeft(snoozedUntil, now)
        snoozeChooser.visibility = if (on && left == 0) View.VISIBLE else View.GONE
        snoozedCard.visibility = if (on && left > 0) View.VISIBLE else View.GONE
        if (left > 0) {
            snoozeUntilText.text = tr("Until %1\$s", clock(snoozedUntil))
            snoozeLeft.text = tr("%1\$s MIN LEFT", left)
        }
    }

    private fun markClose(sec: Int) {
        closeChips.forEach { (v, chip) -> ui.setChip(chip, v == sec) }
    }

    private fun alertRow(kind: Kind, s: GlucoseSettings): View = ui.row(12).apply {
        setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12))
        minimumHeight = ui.dp(64)
        addView(View(host).apply { setBackgroundColor(kind.color) }, LinearLayout.LayoutParams(ui.dp(4), ui.dp(36)))
        val texts = ui.column(4)
        texts.addView(ui.text(kind.title, 16f, ui.sansBold))
        val vib = vibrationOf(s, kind)
        val strength = if (vib.preset == VibrationPattern.Preset.CUSTOM) "" else " · ${tr(STRENGTHS[if (kind == Kind.URGENT_LOW) 2 else vib.strength])}"
        texts.addView(ui.text("≋ ${tr(vib.preset.label)}$strength ›", 13f, ui.sans, Pal.ACCENT))
        texts.isClickable = true
        texts.setOnClickListener { host.openOverlay(VibrationPage(host, kind)) }
        texts.contentDescription = tr("%1\$s vibration: %2\$s. Change", kind.title, vib.preset.label)
        addView(texts, ui.weight())
        val value = ui.text(threshold(kind, s), 18f, ui.monoBold).apply {
            gravity = Gravity.END
            if (kind != Kind.URGENT_LOW) {
                background = ui.box(Pal.LINE, 0, 1.5f)
                setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
                isClickable = true
                contentDescription = tr("%1\$s threshold %2\$s. Change", kind.title, text)
                setOnClickListener { editThreshold(kind) }
            }
        }
        addView(value)
    }

    private fun threshold(kind: Kind, s: GlucoseSettings): String = when (kind) {
        Kind.URGENT_LOW -> "< ${fmt(URGENT_LOW_MGDL, s.unit)}"
        Kind.LOW -> "< ${fmt(s.alertLowMgdl, s.unit)}"
        Kind.HIGH -> "> ${fmt(s.alertHighMgdl, s.unit)}"
        Kind.NO_DATA -> if (s.alertNoDataMin <= 0) tr("OFF") else tr("%1\$s MIN", s.alertNoDataMin)
    }

    /** Turn the dial (or type) to set an alert level. */
    private fun editThreshold(kind: Kind) {
        val s = store.settings()
        val mmol = s.unit == GlucoseUnit.MMOL
        val (value, min, max, step) = when (kind) {
            Kind.LOW -> listOf(GlucoseFormat.value(s.alertLowMgdl, s.unit).replace(',', '.').toDouble(), if (mmol) 2.2 else 40.0, if (mmol) 22.2 else 400.0, if (mmol) 0.1 else 1.0)
            Kind.HIGH -> listOf(GlucoseFormat.value(s.alertHighMgdl, s.unit).replace(',', '.').toDouble(), if (mmol) 2.2 else 40.0, if (mmol) 22.2 else 400.0, if (mmol) 0.1 else 1.0)
            else -> listOf(s.alertNoDataMin.toDouble(), 0.0, 240.0, 5.0)
        }
        val unitText = if (kind == Kind.NO_DATA) tr("minutes, 0 = off") else GlucoseFormat.unitLabel(s.unit)
        NumberDial.pick(host, tr("%1\$s alert", kind.title), value, min, max, step, unitText) { v ->
            val next = when (kind) {
                Kind.LOW -> s.copy(alertLowMgdl = GlucoseFormat.fromUnit(v, s.unit))
                Kind.HIGH -> s.copy(alertHighMgdl = GlucoseFormat.fromUnit(v, s.unit))
                else -> s.copy(alertNoDataMin = v.roundToInt().coerceIn(0, 240))
            }
            if (next.alertLowMgdl < 40 || next.alertHighMgdl > 400 || next.alertLowMgdl >= next.alertHighMgdl) {
                host.toast(tr("Check the alert levels: low must be below high (2.2–22.2 mmol/L)."))
                return@pick
            }
            host.applySettings(next)
            render()
        }
    }

    private fun snooze(minutes: Int) {
        host.lifecycleScope.launch {
            val n = runCatching { WatchCommands.snooze(host, minutes) }.getOrDefault(0)
            if (n == 0) {
                host.toast(tr("Watch not reachable, so alerts are not snoozed"))
                return@launch
            }
            snoozedUntil = Snooze.until(System.currentTimeMillis(), minutes)
            renderSnooze()
        }
    }

    /** Ends the snooze on the watch; with no watch to tell, nothing changes. */
    private fun endSnooze() {
        host.lifecycleScope.launch {
            val n = runCatching { WatchCommands.snooze(host, 0) }.getOrDefault(0)
            if (n == 0) {
                host.toast(tr("Watch not reachable, so the snooze goes on"))
                return@launch
            }
            snoozedUntil = 0L
            renderSnooze()
        }
    }

    private fun renderLog() {
        host.lifecycleScope.launch {
            val state = runCatching { WatchCommands.alertState(host) }.getOrNull()
            snoozedUntil = state?.snoozedUntil ?: 0L
            renderSnooze()
            logBox.removeAllViews()
            val entries = state?.log.orEmpty().takeLast(5).reversed()
            if (entries.isEmpty()) {
                logBox.addView(ui.text(tr("No alerts yet."), 14f, color = Pal.MUTED))
                return@launch
            }
            val unit = store.settings().unit
            entries.forEachIndexed { i, e ->
                if (i > 0) logBox.addView(ui.dottedRule())
                logBox.addView(logRow(e, unit))
            }
        }
    }

    private fun logRow(e: AlertEntry, unit: GlucoseUnit): View = ui.row(12).apply {
        setPadding(0, ui.dp(10), 0, ui.dp(10))
        val kind = Kind.entries.firstOrNull { it.name == e.kind } ?: Kind.NO_DATA
        addView(View(host).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(kind.color)
            }
        }, LinearLayout.LayoutParams(ui.dp(10), ui.dp(10)))
        addView(ui.column(2).apply {
            val value = if (e.mgdl > 0) "  ${GlucoseFormat.value(e.mgdl, unit)}" else "  —"
            addView(ui.text(kind.title + value, 15f, ui.sansBold))
            addView(ui.text(outcome(e.outcome), 13f, color = Pal.MUTED))
        }, ui.weight())
        addView(ui.label(
            DateUtils.getRelativeTimeSpanString(e.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
            11f,
        ))
    }

    private fun outcome(o: String) = when {
        o.startsWith("snoozed:") -> tr("Snoozed %1\$s min", o.removePrefix("snoozed:"))
        o == "dismissed" -> tr("Dismissed")
        o == "cleared" -> tr("Back in range")
        else -> tr("No action")
    }

    companion object {
        const val URGENT_LOW_MGDL = 55.0
        val STRENGTHS = listOf("soft", "normal", "strong")

        fun vibrationOf(s: GlucoseSettings, kind: Kind): AlertVibration = when (kind) {
            Kind.URGENT_LOW -> s.vibUrgentLow
            Kind.LOW -> s.vibLow
            Kind.HIGH -> s.vibHigh
            Kind.NO_DATA -> s.vibNoData
        }

        fun withVibration(s: GlucoseSettings, kind: Kind, v: AlertVibration): GlucoseSettings = when (kind) {
            Kind.URGENT_LOW -> s.copy(vibUrgentLow = v)
            Kind.LOW -> s.copy(vibLow = v)
            Kind.HIGH -> s.copy(vibHigh = v)
            Kind.NO_DATA -> s.copy(vibNoData = v)
        }

        fun fmt(mgdl: Double, unit: GlucoseUnit) =
            if (unit == GlucoseUnit.MMOL) String.format(Locale.US, "%.1f", mgdl / GlucoseFormat.MGDL_PER_MMOL)
            else mgdl.roundToInt().toString()

        private fun clock(t: Long) = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))
    }
}
