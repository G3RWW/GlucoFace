package com.g3rww.glucoface.ui

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.format.DateFormat
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.g3rww.glucoface.alert.GlucoseAlerts
import com.g3rww.glucoface.data.BatteryTracker
import com.g3rww.glucoface.data.FaceCatchUp
import com.g3rww.glucoface.data.GlucoseUpdates
import com.g3rww.glucoface.data.WatchInfo
import com.g3rww.glucoface.shared.BatteryGraphView
import com.g3rww.glucoface.shared.BatteryLog
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseGraphView
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.GlucoseZone
import com.g3rww.glucoface.shared.NightscoutClient
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.tile.Tiles
import com.g3rww.glucoface.update.AppUpdater
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The watch app: four round screens you scroll through with the bezel or a swipe, each snapping
 * into place: Now (the reading), Graph (3 h + time in range), Watch battery, and Sync & update.
 * Opened from the app list, a tile, or by tapping the glucose on the face.
 */
class StatusActivity : Activity() {

    private val scope = MainScope()
    private lateinit var ui: WatchUi
    private lateinit var store: PrefsStore
    private lateinit var scroll: ScrollView

    // Now
    private lateinit var source: TextView
    private lateinit var value: TextView
    private lateinit var delta: TextView
    private lateinit var state: TextView
    private lateinit var snoozed: TextView
    // Graph
    private lateinit var graph: GlucoseGraphView
    private lateinit var tir: TextView
    // Battery
    private lateinit var battery: TextView
    private lateinit var batteryRate: TextView
    private lateinit var batteryGraph: BatteryGraphView
    private lateinit var wakes: TextView
    // Actions
    private lateinit var actionsSource: TextView
    private lateinit var syncButton: TextView
    private lateinit var updateButton: TextView
    private lateinit var about: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = WatchUi(this)
        store = PrefsStore(this)
        val pages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (page in listOf(nowScreen(), graphScreen(), batteryScreen(), actionsScreen())) {
            pages.addView(page, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.size))
        }
        scroll = SnapScrollView(this, ui.size).apply {
            isVerticalScrollBarEnabled = false
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundColor(W.BG)
            addView(pages)
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        scroll.requestFocus() // the rotating bezel scrolls the focused view
        runCatching { BatteryTracker.sample(this) } // opening the app is a free moment for a sample
        render()
        askNotificationPermission()
        animateIn()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ---- screens ----

    private fun nowScreen(): View = ui.screen().apply {
        source = ui.text("", 15, color = W.MUTED)
        value = ui.text("—", 128, ui.dots)
        delta = ui.text("", 17)
        state = ui.label("", 13, W.BG).apply { setPadding(ui.px(10), ui.px(3), ui.px(10), ui.px(3)) }
        snoozed = ui.text("", 13, color = W.MUTED)
        addView(source)
        addView(value)
        addView(delta)
        addView(ui.gap(10))
        addView(state, ui.wrap())
        addView(ui.gap(8))
        addView(snoozed)
        value.setOnClickListener { refresh() }
    }

    private fun graphScreen(): View = ui.screen().apply {
        addView(ui.label(tr("Last 3 h")))
        graph = GlucoseGraphView(this@StatusActivity).apply { hours = 3 }
        addView(graph, LinearLayout.LayoutParams(ui.px(330), ui.px(170)))
        addView(ui.gap(8))
        tir = ui.text("", 15)
        addView(tir)
    }

    private fun batteryScreen(): View = ui.screen().apply {
        addView(ui.label(tr("Watch battery")))
        battery = ui.text("—", 96, ui.dots)
        batteryRate = ui.text("", 16)
        batteryGraph = BatteryGraphView(this@StatusActivity).apply { hours = 24 }
        wakes = ui.text("", 13, color = W.MUTED)
        addView(battery)
        addView(batteryRate)
        addView(ui.gap(6))
        addView(batteryGraph, LinearLayout.LayoutParams(ui.px(300), ui.px(70)))
        addView(ui.gap(6))
        addView(wakes)
    }

    private fun actionsScreen(): View = ui.screen().apply {
        actionsSource = ui.text("", 13, color = W.MUTED)
        syncButton = ui.button(tr("Sync now"), filled = true) { refresh() }
        updateButton = ui.button(tr("Update"), filled = false) {
            updateButton.isEnabled = false
            // In the foreground, so Android can show its "allow" / "install" prompts.
            runCatching { AppUpdater.install(this@StatusActivity) }
        }
        val feel = ui.button(tr("Feel vibrations"), filled = false) {
            startActivity(Intent(this@StatusActivity, FeelActivity::class.java))
        }
        about = ui.text("", 13, color = W.MUTED)
        addView(actionsSource)
        addView(ui.gap(10))
        addView(syncButton, ui.wrap())
        addView(ui.gap(8))
        addView(updateButton, ui.wrap())
        addView(feel, ui.wrap())
        addView(ui.gap(6))
        addView(about)
    }

    // ---- data ----

    private fun render() {
        val s = store.settings()
        renderNow(s)
        val history = store.history()
        graph.setData(history, s)
        val dayAgo = System.currentTimeMillis() - GlucoseHistory.KEEP_MS
        val inRange = GlucoseHistory.timeInRange(history.filter { it.timestamp >= dayAgo }, s.lowMgdl, s.highMgdl)
        tir.text = inRange?.let { tr("%1\$s%% IN RANGE TODAY", (it * 100).roundToInt()) } ?: tr("NO READINGS TODAY")
        renderBattery()
        renderActions()
    }

    private fun renderNow(s: GlucoseSettings) {
        val r = store.latestReading()
        if (r == null) {
            source.text = tr("NO READING YET")
            value.text = "---"
            value.setTextColor(W.LINE)
            delta.text = tr("Set up xDrip+ or Nightscout\nin GlucoFace on your phone")
            state.visibility = View.GONE
            snoozed.text = ""
            return
        }
        val ageMin = (r.ageMillis() / 60_000L).toInt()
        source.text = "${r.source} · ${if (ageMin < 1) tr("just now") else tr("%1\$s min ago", ageMin)}"
        val zone = GlucoseZone.of(r, s)
        val (color, label) = when {
            zone > 3f -> W.LINE to tr("STALE")
            zone > 2f -> W.HIGH to tr("HIGH")
            zone < 1f -> W.LOW to tr("LOW")
            else -> W.IN_RANGE to tr("IN RANGE")
        }
        value.text = GlucoseFormat.value(r.mgdl, s.unit) + if (zone > 3f) "" else GlucoseFormat.arrow(r.direction)
        value.setTextColor(color)
        value.contentDescription = "${GlucoseFormat.value(r.mgdl, s.unit)} ${GlucoseFormat.unitLabel(s.unit)}, $label"
        delta.text = "${GlucoseFormat.delta(r.deltaMgdl, s.unit)} ${GlucoseFormat.unitLabel(s.unit)}"
        state.visibility = View.VISIBLE
        state.text = label
        state.setBackgroundColor(color)
        val until = GlucoseAlerts.snoozedUntil(this)
        snoozed.text = if (s.alertsEnabled && until > 0) tr("Alerts snoozed until %1\$s", DateFormat.getTimeFormat(this).format(until)) else ""
    }

    private fun renderBattery() {
        val samples = store.batterySamples()
        batteryGraph.setData(samples)
        val s = BatteryLog.summarize(samples)
        if (s == null) {
            battery.text = "—"
            batteryRate.text = tr("Measuring…")
        } else {
            battery.text = "${s.level}%"
            batteryRate.text = if (s.charging) tr("Charging") else listOfNotNull(
                (s.drainLastHour ?: s.drainSinceCharge)?.let { String.format(Locale.US, "%.1f %%/h", it) },
                s.hoursLeft?.let { tr("~%1\$s left", hours(it)) },
            ).joinToString(" · ")
        }
        wakes.text = tr("%1\$s wakeups in 24 h", BatteryTracker.wakesLast24h(this))
    }

    private fun renderActions() {
        val s = store.settings()
        val r = store.latestReading()
        val via = if (s.source == DataSource.NIGHTSCOUT) "Nightscout" else tr("xDrip+ via phone")
        actionsSource.text = via + (r?.let { tr(" · %1\$s min ago", (it.ageMillis() / 60_000L)) } ?: "")
        val pending = AppUpdater.pendingVersion(this)
        updateButton.visibility = if (pending != null) View.VISIBLE else View.GONE
        updateButton.isEnabled = true
        if (pending != null) updateButton.text = tr("UPDATE TO v%1\$s", pending)
        val info = WatchInfo.read(this)
        about.text = tr("GlucoFace %1\$s · face %2\$s", info.appVersionName, info.faceVersion ?: "—")
        runCatching { WatchInfo.publish(this) }
        FaceCatchUp.runInBackground(this)
    }

    private fun hours(h: Double) = if (h >= 48) tr("%1\$s d", (h / 24).roundToInt()) else if (h >= 1) tr("%1\$s h", h.roundToInt()) else tr("%1\$s min", (h * 60).roundToInt())

    /** Manual refresh: re-renders, and fetches Nightscout directly if that is configured. */
    private fun refresh() {
        val s = store.settings()
        if (s.source != DataSource.NIGHTSCOUT || s.nightscoutUrl.isBlank()) {
            GlucoseUpdates.refreshComplications(this)
            Tiles.refresh(this)
            render()
            return
        }
        syncButton.isEnabled = false
        scope.launch {
            runCatching { NightscoutClient.fetchLatest(s.nightscoutUrl, s.nightscoutToken) }
                .getOrNull()
                ?.let { GlucoseUpdates.onNewReading(this@StatusActivity, it.copy(source = "Nightscout (watch)")) }
            Tiles.refresh(this@StatusActivity)
            render()
            syncButton.isEnabled = true
        }
    }

    /** The value pops in and the graphs draw from left to right; only while you look at it. */
    private fun animateIn() {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        value.scaleX = 0.8f
        value.scaleY = 0.8f
        value.alpha = 0f
        value.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380L).setInterpolator(OvershootInterpolator(2f)).start()
        graph.animateIn(700L)
        batteryGraph.animateIn(900L)
    }

    /** Alert notifications need this permission on Wear OS 4+; vibration works without it. */
    private fun askNotificationPermission() {
        if (store.settings().alertsEnabled &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }
}

/** Vertical scroll that settles on whole screens (after a swipe or a bezel turn). */
class SnapScrollView(context: android.content.Context, private val page: Int) : ScrollView(context) {
    private val settle = Runnable { snap() }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        removeCallbacks(settle)
        postDelayed(settle, 160L)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val r = super.onTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(settle)
            postDelayed(settle, 220L)
        }
        return r
    }

    private fun snap() {
        if (page <= 0) return
        val target = ((scrollY + page / 2) / page) * page
        if (target != scrollY) smoothScrollTo(0, target)
    }
}
