package com.g3rww.glucoface.ui

import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.BatteryLog
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseGraphView
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.GlucoseUnit
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.sync.WatchCommands
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** Home: the current reading, graph, time in range, the watch, and the two main actions. */
class HomePage(host: MainActivity) : Page(host) {

    // The glucose card and the graph use the window colours (WIN*).
    private val source = ui.label("", color = Pal.WIN_MUTED)
    private val unit = ui.label("", color = Pal.WIN_MUTED)
    // Font padding on: the dot digits reach above the font's ascent and were clipped at the top.
    private val value = ui.text("—", VALUE_SP, ui.dots, Pal.IN_RANGE).apply {
        letterSpacing = -0.02f; includeFontPadding = true; setLineSpacing(0f, 1f); isSingleLine = true
    }
    private val arrow = ui.text("", 44f, ui.sansBold, Pal.IN_RANGE).apply { isSingleLine = true }
    private val delta = ui.text("", 16f, ui.mono, Pal.WIN_TEXT).apply { isSingleLine = true }
    private val tags = ui.row(8)

    private val graph = GlucoseGraphView(host).apply { colors = Pal.graph() }
    private val graphTitle = ui.text("", 16f, ui.sansBold, Pal.WIN_TEXT)
    private val spanChips = mutableListOf<Pair<Int, TextView>>()
    private var hours = 6

    private val tirValue = ui.label("", bold = true, color = Pal.TEXT)
    private val tirDots = TirDotsView(host)
    private val tirLegend = ui.label("", 11f)

    private val battery = ui.text("—", 40f, ui.dots)
    private val batterySub = ui.text("", 13f, color = Pal.MUTED)
    private val watchName = ui.text(tr("Watch"), 18f, ui.sansBold)
    private val watchSub = ui.text("", 13f, color = Pal.MUTED)
    private lateinit var syncButton: TextView
    private val logo = ImageView(host)

    // Shown when a newer GlucoFace release is on GitHub (MainActivity checks twice a day).
    private val updateTitle = ui.text("", 18f, ui.sansBold)
    private val updateButton = ui.primary(tr("Install update")) { host.availableUpdate?.let(host::installUpdate) }
    private val updateBanner = ui.card(stroke = Pal.TEXT).apply {
        visibility = View.GONE
        addView(updateTitle)
        addView(ui.label(tr("The watch app and face update themselves afterwards."), 13f))
        addView(updateButton)
    }

    private val heroCard = ui.heroCard()

    // Design 3.3 "Home with no readings": in place of the glucose card until the first reading.
    private val setupCard = ui.card(stroke = Pal.TEXT, gapDp = 12).apply {
        visibility = View.GONE
        addView(ui.h2(tr("No readings yet").uppercase()))
        addView(ui.text(tr("Where do your readings come from?"), 22f, ui.sansBold))
        addView(ui.primary(tr("Connect xDrip+"), "out") { host.connectSource(DataSource.XDRIP) })
        addView(ui.outline(tr("Connect Nightscout"), "out") { host.connectSource(DataSource.NIGHTSCOUT) })
        addView(ui.text(tr("xDrip+ is an app on this phone. Nightscout is a website, and you need its address."), 13f, color = Pal.MUTED))
    }

    fun showUpdate(release: com.g3rww.glucoface.update.PhoneUpdater.Release?) {
        updateBanner.visibility = if (release != null) View.VISIBLE else View.GONE
        if (release == null) return
        updateTitle.text = tr("GlucoFace %1\$s is available", release.version)
        updateButton.text = tr("Install update")
        updateButton.isEnabled = true
    }

    fun showProgress(p: Float) {
        updateBanner.visibility = View.VISIBLE
        updateButton.isEnabled = false
        updateButton.text = if (p < 0f) tr("Downloading…") else tr("Downloading %1\$s%%", (p * 100).roundToInt())
    }

    init {
        add(ui.row(10).apply {
            setPadding(0, ui.dp(8), 0, 0)
            logo.setImageBitmap(ThemeLogo.round(host, ui.dp(40)))
            logo.contentDescription = tr("GlucoFace logo")
            addView(logo, LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)))
            addView(ui.text("GLUCOFACE", 24f, ui.dots).apply { letterSpacing = 0.06f })
        })
        add(updateBanner)

        add(setupCard)
        add(heroCard.apply {
            contentDescription = tr("Current glucose")
            addView(ui.row().apply { addView(source, ui.weight()); addView(unit) })
            addView(ValueRow().apply {
                gravity = Gravity.BOTTOM
                addView(value)
                addView(arrow, ui.wrap().apply { bottomMargin = ui.dp(10) })
                addView(ui.spacer())
                addView(delta, ui.wrap().apply { bottomMargin = ui.dp(14) })
            })
            addView(tags)
        })

        add(ui.window().apply {
            val head = ui.row(4)
            head.addView(graphTitle, ui.weight())
            for (h in intArrayOf(3, 6, 12, 24)) {
                val chip = ui.chip(tr("%1\$sH", h)) { setHours(h) }
                spanChips += h to chip
                head.addView(chip)
            }
            addView(head)
            addView(graph, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(150)))
        })

        add(ui.column(8).apply {
            addView(ui.row().apply { addView(ui.label(tr("Time in range · 24h")), ui.weight()); addView(tirValue) })
            addView(tirDots)
            addView(tirLegend)
        })

        add(ui.pair(
            ui.card(padDp = 14, gapDp = 6).apply {
                addView(ui.label(tr("Watch battery"), 11f)); addView(battery); addView(batterySub)
            },
            ui.card(padDp = 14, gapDp = 6).apply {
                addView(ui.label(tr("Watch"), 11f)); addView(watchName); addView(watchSub)
            },
        ))

        syncButton = ui.outline(tr("Sync now"), "sync") { sync() }
        add(ui.pair(ui.primary(tr("Style watch face"), "out") { host.selectTab(MainActivity.TAB_FACE, null) }, syncButton))
        setHours(hours, animate = false)
    }

    /**
     * The reading row. On narrow phones the big number pushed the arrow onto a second line;
     * this shrinks the number (not the arrow) until number, arrow and delta fit on one line.
     */
    private inner class ValueRow : LinearLayout(host) {
        init {
            orientation = HORIZONTAL
            showDividers = SHOW_DIVIDER_MIDDLE
            dividerDrawable = object : android.graphics.drawable.ColorDrawable(0) {
                override fun getIntrinsicWidth() = ui.dp(12)
            }
        }

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            val avail = MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight
            val rest = arrow.paint.measureText(arrow.text.toString()) +
                delta.paint.measureText(delta.text.toString()) + ui.dp(12) * 3 + ui.dp(2)
            var sp = VALUE_SP
            value.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            while (sp > 48f && MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED &&
                value.paint.measureText(value.text.toString()) + rest > avail) {
                sp -= 4f
                value.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            }
            super.onMeasure(widthSpec, heightSpec)
        }
    }

    private fun setHours(h: Int, animate: Boolean = true) {
        hours = h
        for ((v, chip) in spanChips) ui.setWindowChip(chip, v == h)
        graphTitle.text = tr("Last %1\$s hours", h)
        graph.hours = h
        graph.contentDescription = tr("Glucose over the last %1\$s hours", h)
        if (animate) graph.animateIn(600L)
    }

    override fun onShow() {
        val s = store.settings()
        renderReading(s)
        graph.setData(store.history(), s)
        graph.hours = hours
        graph.animateIn()
        renderTir(s)
        renderWatch()
    }

    private fun renderReading(s: GlucoseSettings) {
        unit.text = GlucoseFormat.unitLabel(s.unit).uppercase()
        tags.removeAllViews()
        val r = store.latestReading()
        setupCard.visibility = if (r == null) View.VISIBLE else View.GONE
        heroCard.visibility = if (r == null) View.GONE else View.VISIBLE
        if (r == null) {
            source.text = tr("NO READING YET")
            value.text = "—"
            value.setTextColor(Pal.STALE)
            arrow.text = ""
            delta.text = ""
            tags.addView(ui.outlineTag(tr("Target %1\$s", range(s)), onWindow = true))
            return
        }
        val now = System.currentTimeMillis()
        val ageMin = ((now - r.timestamp) / 60_000L).toInt().coerceAtLeast(0)
        val stale = ageMin >= STALE_MIN
        source.text = "${r.source} · ${ago(ageMin)}".uppercase()
        val (color, state) = when {
            stale -> Pal.STALE to tr("STALE")
            r.mgdl < s.lowMgdl -> Pal.LOW to tr("LOW")
            r.mgdl > s.highMgdl -> Pal.HIGH to tr("HIGH")
            else -> Pal.IN_RANGE to tr("IN RANGE")
        }
        Motion.setTextFading(value, GlucoseFormat.value(r.mgdl, s.unit))
        value.setTextColor(color)
        arrow.text = if (stale) "" else GlucoseFormat.arrow(r.direction)
        arrow.setTextColor(color)
        delta.text = if (stale) "" else GlucoseFormat.delta(r.deltaMgdl, s.unit)
        tags.addView(ui.tag(state, color))
        tags.addView(ui.outlineTag(tr("Target %1\$s", range(s)), onWindow = true))
        value.contentDescription = "${GlucoseFormat.value(r.mgdl, s.unit)} ${GlucoseFormat.unitLabel(s.unit)}, $state"
    }

    private fun renderTir(s: GlucoseSettings) {
        val dayAgo = System.currentTimeMillis() - GlucoseHistory.KEEP_MS
        val pts = store.history().filter { it.timestamp >= dayAgo }
        if (pts.isEmpty()) {
            tirValue.text = "—"
            tirDots.clear()
            tirLegend.text = tr("No readings in the last 24 h")
            return
        }
        val low = pts.count { it.mgdl < s.lowMgdl }.toDouble() / pts.size
        val high = pts.count { it.mgdl > s.highMgdl }.toDouble() / pts.size
        val inRange = 1 - low - high
        fun pct(x: Double) = "${(x * 100).roundToInt()}%"
        tirValue.text = pct(inRange)
        tirDots.set(low, high)
        tirDots.contentDescription = tr("Low %1\$s, in range %2\$s, high %3\$s", pct(low), pct(inRange), pct(high))
        tirLegend.text = tr("● LOW %1\$s   ● IN %2\$s   ● HIGH %3\$s", pct(low), pct(inRange), pct(high))
    }

    private fun renderWatch() {
        host.lifecycleScope.launch {
            val report = runCatching { WatchBattery.read(host) }.getOrNull()
            val summary = report?.let { BatteryLog.summarize(it.samples) }
            if (summary == null) {
                battery.text = "—"
                batterySub.text = tr("No report yet")
            } else {
                battery.text = "${summary.level}%"
                batterySub.text = when {
                    summary.charging -> tr("Charging")
                    else -> listOfNotNull(
                        summary.hoursLeft?.let { tr("≈ %1\$s left", hoursText(it)) },
                        (summary.drainLastHour ?: summary.drainSinceCharge)?.let { String.format(Locale.US, "%.1f %%/h", it) },
                    ).joinToString(" · ").ifEmpty { tr("Measuring…") }
                }
            }
            val name = runCatching { WatchCommands.connectedWatch(host) }.getOrNull()
            val face = runCatching { VersionInfo.watches(host) }.getOrDefault(emptyList()).firstOrNull()?.faceVersion
            watchName.text = name ?: tr("Watch")
            watchSub.text = when {
                name == null -> tr("Not connected")
                face != null -> tr("Connected · face v%1\$s", face)
                else -> tr("Connected")
            }
            watchSub.setTextColor(if (name != null) Pal.IN_RANGE else Pal.MUTED)
        }
    }

    private fun sync() {
        syncButton.isEnabled = false
        Motion.spin(logo)
        host.lifecycleScope.launch {
            host.toast(host.syncNow())
            syncButton.isEnabled = true
            onShow()
        }
    }

    private fun range(s: GlucoseSettings): String {
        fun f(mgdl: Double) = if (s.unit == GlucoseUnit.MMOL) String.format(Locale.US, "%.1f", mgdl / GlucoseFormat.MGDL_PER_MMOL)
        else mgdl.roundToInt().toString()
        return "${f(s.lowMgdl)}–${f(s.highMgdl)}"
    }

    companion object {
        const val STALE_MIN = 15
        private const val VALUE_SP = 104f

        fun ago(min: Int) = when {
            min < 1 -> tr("just now")
            min < 60 -> tr("%1\$s min ago", min)
            else -> tr("%1\$s h ago", min / 60)
        }

        fun hoursText(h: Double): String = when {
            h >= 48 -> String.format(Locale.US, "%.1f days", h / 24)
            h >= 1 -> tr("%1\$s h", h.roundToInt())
            else -> tr("%1\$s min", (h * 60).roundToInt())
        }
    }
}

@Suppress("unused")
private fun View.gone() { visibility = View.GONE }
