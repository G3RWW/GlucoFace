package com.g3rww.glucoface.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.BatteryGraphView
import com.g3rww.glucoface.shared.BatteryLog
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseUnit
import com.g3rww.glucoface.shared.i18n.tr
import kotlinx.coroutines.launch
import java.util.Locale

/** Data tab: where readings come from, units and target range, watch battery. The rest is in [AppPage]. */
class DataPage(host: MainActivity) : Page(host) {

    private var source = DataSource.XDRIP
    private val xdripChip = ui.chip("xDrip+") { setSource(DataSource.XDRIP); save() }
    private val nsChip = ui.chip("Nightscout") { setSource(DataSource.NIGHTSCOUT); save() }
    private val sourceInfo = ui.text("", 13f, color = Pal.MUTED)
    private val xdripHelp = ui.column(10)
    private val nsUrl = textField().apply { hint = "https://…" }
    private val nsToken = textField().apply { hint = "optional" }
    private var nsFallback = false
    private val nsBox = ui.column(12)
    private val savedTag = ui.label("", 11f, Pal.BG, bold = true).apply { setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4)) }

    private val mmolChip = ui.chip("mmol/L") { setUnit(GlucoseUnit.MMOL); save() }
    private val mgdlChip = ui.chip("mg/dL") { setUnit(GlucoseUnit.MGDL); save() }
    private val rangeTitle = ui.h2("")
    private val low: EditText = dialField { tr("Low") }
    private val high: EditText = dialField { tr("High") }
    private var shownUnit = GlucoseUnit.MMOL
    private var loading = false

    private val batteryGraph = BatteryGraphView(host).apply { hours = 72; colors = Pal.graph() }
    private val batteryInfo = ui.text("", 13f, color = Pal.WIN_MUTED)

    init {
        // Design 3.3 "Data saves by itself": no Save button, a tag says where the change is.
        add(ui.row(12).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ui.dp(8), 0, 0)
            addView(ui.title(tr("Data")), ui.weight())
            addView(savedTag)
        })

        xdripHelp.addView(ui.text(host.getString(R.string.xdrip_help), 13f, color = Pal.MUTED))
        xdripHelp.addView(copyRow(host.packageName))
        xdripHelp.addView(ui.text(host.getString(R.string.xdrip_help_sync), 13f, color = Pal.MUTED))
        nsBox.addView(ui.field(tr("Nightscout URL"), nsUrl))
        nsBox.addView(ui.field(tr("Access token or API secret"), nsToken))
        nsBox.addView(ui.switchRow(tr("Watch fetches by itself"), tr("When the phone is out of reach (uses more watch battery)"), false) {
            nsFallback = it
            save()
        })
        add(ui.column(10).apply {
            addView(ui.h2(tr("Source")))
            addView(ui.row(8).apply { addView(xdripChip, ui.weight()); addView(nsChip, ui.weight()) })
            addView(sourceInfo)
            addView(xdripHelp)
            addView(nsBox)
        })

        add(ui.column(10).apply {
            addView(rangeTitle)
            addView(ui.row(8).apply { addView(mmolChip, ui.weight()); addView(mgdlChip, ui.weight()) })
            addView(ui.pair(ui.field(tr("Low"), low), ui.field(tr("High"), high)))
            addView(rangeBar())
        })
        add(ui.window().apply {
            addView(ui.label(tr("Watch battery · 3 days"), 12f, Pal.WIN_MUTED, bold = true))
            addView(batteryGraph, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(100)))
            addView(batteryInfo)
        })

        load()
    }

    /** Low / in range / high as three blocks. */
    private fun rangeBar(): View = ui.row(4).apply {
        for ((c, w) in listOf(Pal.LOW to 1f, Pal.IN_RANGE to 3f, Pal.HIGH to 1.5f)) {
            addView(View(host).apply { setBackgroundColor(c) }, LinearLayout.LayoutParams(0, ui.dp(8), w))
        }
    }

    private fun load() {
        loading = true
        val s = store.settings()
        source = s.source
        shownUnit = s.unit
        nsUrl.setText(s.nightscoutUrl)
        nsToken.setText(s.nightscoutToken)
        nsFallback = s.watchStandaloneFallback
        (nsBox.getChildAt(2) as LinearLayout).let { row ->
            (row.getChildAt(1) as androidx.appcompat.widget.SwitchCompat).isChecked = nsFallback
        }
        low.setText(AlertsPage.fmt(s.lowMgdl, s.unit))
        high.setText(AlertsPage.fmt(s.highMgdl, s.unit))
        renderSource()
        renderUnit()
        loading = false
    }

    /** [value] with a Copy button; it says Copied for 2 seconds (design "xDrip+ receiver: copy button"). */
    private fun copyRow(value: String): View = LinearLayout(host).apply {
        background = ui.box(Pal.LINE, Pal.CARD)
        setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2))
        addView(ui.text(value, 14f, ui.mono).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(12), ui.dp(12), ui.dp(8), ui.dp(12))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        val button = ui.label("", 12f, bold = true).apply {
            gravity = Gravity.CENTER
            minWidth = ui.dp(104)
            minHeight = ui.dp(48)
            setPadding(ui.dp(10), 0, ui.dp(10), 0)
            isClickable = true
            isFocusable = true
        }
        fun show(copied: Boolean) {
            button.text = tr(if (copied) "Copied" else "Copy").uppercase()
            button.setBackgroundColor(if (copied) Pal.TEXT else Pal.ACCENT)
            button.setTextColor(if (copied) Pal.BG else Pal.ON_ACCENT)
        }
        show(false)
        val reset = Runnable { show(false) }
        button.setOnClickListener {
            host.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("GlucoFace", value))
            show(true)
            button.removeCallbacks(reset)
            button.postDelayed(reset, 2_000L)
        }
        addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
    }

    private fun setSource(s: DataSource) {
        source = s
        renderSource()
    }

    private fun renderSource() {
        ui.setChip(xdripChip, source == DataSource.XDRIP)
        ui.setChip(nsChip, source == DataSource.NIGHTSCOUT)
        val ns = source == DataSource.NIGHTSCOUT
        nsBox.visibility = if (ns) View.VISIBLE else View.GONE
        xdripHelp.visibility = if (ns) View.GONE else View.VISIBLE
        val r = store.latestReading()
        val last = r?.let { tr("last reading %1\$s", HomePage.ago(((System.currentTimeMillis() - it.timestamp) / 60_000L).toInt())) }
            ?: tr("no reading yet")
        sourceInfo.text = (if (ns) tr("Polled every 5 min") else tr("Local broadcast")) + " · " + last
    }

    /** A number field that opens the turning dial on tap (typing is still possible in the dial). */
    private fun dialField(title: () -> String): EditText = ui.input("").apply {
        isFocusable = false
        isCursorVisible = false
        setOnClickListener {
            val mmol = shownUnit == GlucoseUnit.MMOL
            val current = text.toString().replace(',', '.').toDoubleOrNull() ?: if (mmol) 5.0 else 90.0
            NumberDial.pick(host, title(), current,
                if (mmol) 2.2 else 40.0, if (mmol) 22.2 else 400.0, if (mmol) 0.1 else 1.0,
                GlucoseFormat.unitLabel(shownUnit)) { v ->
                setText(AlertsPage.fmt(GlucoseFormat.fromUnit(v, shownUnit), shownUnit))
                save()
            }
        }
    }

    /** Typed text saves when the field is left, or on the keyboard's Done. */
    private fun textField(): EditText = ui.input("", number = false).apply {
        setOnFocusChangeListener { _, focused -> if (!focused) save() }
        setOnEditorActionListener { v, _, _ -> v.clearFocus(); save(); false }
    }

    /** Home's "Connect xDrip+ / Nightscout". */
    fun chooseSource(s: DataSource) {
        setSource(s)
        save()
        if (s == DataSource.NIGHTSCOUT && nsUrl.text.isBlank()) nsUrl.requestFocus()
    }

    private fun setUnit(u: GlucoseUnit) {
        if (u == shownUnit) return
        fun convert(field: TextView) {
            field.text.toString().replace(',', '.').toDoubleOrNull()?.let {
                field.text = AlertsPage.fmt(GlucoseFormat.fromUnit(it, shownUnit), u)
            }
        }
        convert(low)
        convert(high)
        shownUnit = u
        renderUnit()
    }

    private fun renderUnit() {
        ui.setChip(mmolChip, shownUnit == GlucoseUnit.MMOL)
        ui.setChip(mgdlChip, shownUnit == GlucoseUnit.MGDL)
        rangeTitle.text = tr("TARGET RANGE · %1\$s", GlucoseFormat.unitLabel(shownUnit).uppercase())
    }

    /**
     * Saves what is on screen (3.3: no Save button). A range or address that isn't valid is not
     * saved: the rest is, and the stored range or address stays as it was.
     */
    private fun save() {
        if (loading) return // the switch fires while the stored values are being shown
        val saved = store.settings()
        var next = saved.copy(
            source = source,
            nightscoutToken = nsToken.text.toString().trim(),
            watchStandaloneFallback = nsFallback,
        )
        val unit = shownUnit
        val l = low.text.toString().replace(',', '.').toDoubleOrNull()?.let { GlucoseFormat.fromUnit(it, unit) }
        val h = high.text.toString().replace(',', '.').toDoubleOrNull()?.let { GlucoseFormat.fromUnit(it, unit) }
        if (validRange(l, h)) next = next.copy(unit = unit, lowMgdl = l!!, highMgdl = h!!)
        else host.toast(host.getString(R.string.invalid_thresholds))
        val url = nsUrl.text.toString().trim()
        if (validAddress(url)) next = next.copy(nightscoutUrl = url)
        else host.toast(tr("Check the address: it starts with https://"))
        if (next == saved) return
        host.applySettings(next, quiet = true)
        renderSource()
        renderTag()
    }

    /** "Saved ✓" once a watch has it; the Data Layer brings it over when the watch connects. */
    private fun renderTag() {
        host.lifecycleScope.launch {
            val connected = runCatching { com.g3rww.glucoface.sync.WatchCommands.connectedWatch(host) }.getOrNull() != null
            val fill = if (connected) Pal.ACCENT else Pal.MUTED
            savedTag.text = if (connected) tr("SAVED ✓") else tr("WAITING FOR WATCH")
            savedTag.setBackgroundColor(fill)
            savedTag.setTextColor(Pal.on(fill))
        }
    }

    override fun onShow() {
        renderSource()
        renderTag()
        renderBattery()
    }

    // Leaving the tab or the app saves too (a field that still has focus has not been left yet).
    override fun onHide() = save()
    override fun onLeave() = save()

    companion object {
        fun validRange(lowMgdl: Double?, highMgdl: Double?): Boolean =
            lowMgdl != null && highMgdl != null && lowMgdl >= 40 && highMgdl <= 400 && lowMgdl < highMgdl

        /** Empty (not set yet) or an http(s) address with a host. */
        fun validAddress(url: String): Boolean = url.isEmpty() || runCatching {
            val u = java.net.URI(url)
            (u.scheme.equals("https", true) || u.scheme.equals("http", true)) && !u.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    private fun renderBattery() {
        host.lifecycleScope.launch {
            val report = runCatching { WatchBattery.read(host) }.getOrNull()
            batteryGraph.setData(report?.samples ?: emptyList())
            batteryGraph.animateIn()
            val summary = report?.let { BatteryLog.summarize(it.samples) }
            batteryInfo.text = if (report == null || summary == null) host.getString(R.string.battery_none) else listOfNotNull(
                if (summary.charging) tr("Charging, %1\$s%%", summary.level) else "${summary.level}%",
                summary.drainSinceCharge?.let { String.format(Locale.US, "average %.1f %%/h", it) },
                summary.hoursLeft?.let { tr("≈ %1\$s left", HomePage.hoursText(it)) },
                tr("%1\$s wakeups in 24 h", report.wakes24h),
            ).joinToString(" · ")
        }
    }
}
