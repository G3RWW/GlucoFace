package com.g3rww.glucoface.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.g3rww.glucoface.R
import com.g3rww.glucoface.alert.GlucoseAlerts
import com.g3rww.glucoface.data.BatteryTracker
import com.g3rww.glucoface.data.GlucoseUpdates
import com.g3rww.glucoface.data.WatchInfo
import com.g3rww.glucoface.shared.BatteryGraphView
import com.g3rww.glucoface.shared.BatteryLog
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.FoxColors
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseGraphView
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.GlucoseZone
import com.g3rww.glucoface.shared.NightscoutClient
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.update.AppUpdater
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Status screen, opened from the app list or by tapping the glucose complication:
 * current value, 3-hour graph, time in range, alert snooze, battery tracking, versions.
 */
class StatusActivity : Activity() {

    private val scope = MainScope()
    private lateinit var store: PrefsStore
    private lateinit var scroll: ScrollView
    private lateinit var value: TextView
    private lateinit var detail: TextView
    private lateinit var snooze: TextView
    private lateinit var graph: GlucoseGraphView
    private lateinit var tir: TextView
    private lateinit var refresh: TextView
    private lateinit var about: TextView
    private lateinit var installUpdate: TextView
    private lateinit var batteryTitle: TextView
    private lateinit var battery: TextView
    private lateinit var batteryGraph: BatteryGraphView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_status)
        store = PrefsStore(this)
        scroll = findViewById(R.id.scroll)
        value = findViewById(R.id.value)
        detail = findViewById(R.id.detail)
        snooze = findViewById(R.id.snooze)
        graph = findViewById(R.id.graph)
        tir = findViewById(R.id.tir)
        refresh = findViewById(R.id.refresh)
        about = findViewById(R.id.about)
        installUpdate = findViewById(R.id.installUpdate)
        batteryTitle = findViewById(R.id.batteryTitle)
        battery = findViewById(R.id.battery)
        batteryGraph = findViewById(R.id.batteryGraph)
        installUpdate.setOnClickListener {
            installUpdate.isEnabled = false
            // In the foreground, so Android can show its "allow" / "install" prompts.
            runCatching { AppUpdater.install(this) }
        }
        refresh.setOnClickListener { refresh() }
        value.setOnClickListener { refresh() }
        snooze.setOnClickListener {
            GlucoseAlerts.snooze(this, 30)
            renderSnooze()
        }
        fitToScreen()
    }

    override fun onResume() {
        super.onResume()
        // Focus lets the rotating bezel scroll the screen.
        scroll.requestFocus()
        // Opening the app is a good moment for a battery sample too (no extra wakeup).
        runCatching { BatteryTracker.sample(this) }
        render()
        renderSnooze()
        renderBattery()
        renderUpdate()
        renderAbout()
        askNotificationPermission()
        animateIn()
    }

    /**
     * Short entrance animation each time the app opens: the value pops in and the graphs draw
     * from left to right. Under a second, and only while you are looking at it.
     */
    private fun animateIn() {
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return
        value.scaleX = 0.8f
        value.scaleY = 0.8f
        value.alpha = 0f
        value.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380L)
            .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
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

    private fun renderUpdate() {
        val pending = AppUpdater.pendingVersion(this)
        installUpdate.visibility = if (pending != null) View.VISIBLE else View.GONE
        installUpdate.isEnabled = true
        if (pending != null) installUpdate.text = getString(R.string.install_update, pending)
    }

    private fun renderAbout() {
        val info = WatchInfo.read(this)
        about.text = getString(
            R.string.about_line,
            info.appVersionName,
            info.appVersionCode,
            info.faceVersion?.let { getString(R.string.about_face_version, it) } ?: getString(R.string.about_face_none),
        )
        runCatching { WatchInfo.publish(this) }
    }

    private fun renderSnooze() {
        val settings = store.settings()
        if (!settings.alertsEnabled) {
            snooze.visibility = View.GONE
            return
        }
        snooze.visibility = View.VISIBLE
        val until = GlucoseAlerts.snoozedUntil(this)
        snooze.text = if (until > 0) {
            getString(R.string.alert_snoozed, DateFormat.getTimeFormat(this).format(until))
        } else {
            getString(R.string.snooze_now)
        }
    }

    private fun renderBattery() {
        val samples = store.batterySamples()
        val s = BatteryLog.summarize(samples)
        batteryGraph.setData(samples)
        if (s == null) {
            battery.text = getString(R.string.battery_none)
            return
        }
        val lines = mutableListOf(
            if (s.charging) getString(R.string.battery_charging, s.level) else getString(R.string.battery_level, s.level)
        )
        if (s.drainLastHour != null || s.drainSinceCharge != null) {
            lines += getString(R.string.battery_rate, s.drainLastHour ?: 0.0, s.drainSinceCharge ?: 0.0)
        }
        s.hoursLeft?.let { lines += getString(R.string.battery_left, formatHours(it)) }
        lines += getString(R.string.battery_wakes, BatteryTracker.wakesLast24h(this))
        battery.text = lines.joinToString("\n")
    }

    private fun formatHours(h: Double): String =
        if (h >= 48) "${(h / 24).roundToInt()} d" else if (h >= 1) "${h.roundToInt()} h" else "${(h * 60).roundToInt()} min"

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Scales everything from the real display size instead of fixed dp, so text and the
     * buttons stay inside the round screen on any watch (Galaxy Watch8 Classic: 438 px).
     */
    private fun fitToScreen() {
        val metrics = resources.displayMetrics
        val size = minOf(metrics.widthPixels, metrics.heightPixels).toFloat()
        // On a round screen the largest centred square has side d/√2: ~14.6% inset per edge.
        val inset = if (resources.configuration.isScreenRound) (size * 0.146f).toInt() else (size * 0.06f).toInt()
        findViewById<LinearLayout>(R.id.content).setPadding(inset, inset, inset, inset)

        value.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.19f)
        detail.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.062f)
        tir.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.055f)
        refresh.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.07f)
        about.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.05f)
        batteryTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.065f)
        battery.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.055f)
        snooze.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.055f)
        installUpdate.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.06f)

        // Touch targets: at least 48 dp tall (Wear guideline), roughly half the screen wide.
        val minTouch = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 48f, metrics).toInt()
        val hPad = (size * 0.09f).toInt()
        val gap = (size * 0.04f).toInt()
        for (button in listOf(refresh, installUpdate, snooze)) {
            button.minHeight = max(minTouch, (size * 0.15f).toInt())
            button.setPadding(hPad, 0, hPad, 0)
            (button.layoutParams as ViewGroup.MarginLayoutParams).topMargin = gap
        }
        refresh.minWidth = (size * 0.5f).toInt()
        graph.layoutParams.height = (size * 0.34f).toInt()
        (graph.layoutParams as ViewGroup.MarginLayoutParams).topMargin = gap
        batteryGraph.layoutParams.height = (size * 0.26f).toInt()
        (batteryTitle.layoutParams as ViewGroup.MarginLayoutParams).topMargin = gap * 2
        (about.layoutParams as ViewGroup.MarginLayoutParams).topMargin = gap
    }

    private fun render() {
        val settings = store.settings()
        val history = store.history()
        graph.setData(history, settings)
        val dayAgo = System.currentTimeMillis() - GlucoseHistory.KEEP_MS
        val inRange = GlucoseHistory.timeInRange(history.filter { it.timestamp >= dayAgo }, settings.lowMgdl, settings.highMgdl)
        tir.text = inRange?.let { getString(R.string.tir_line, (it * 100).roundToInt()) } ?: ""

        val reading = store.latestReading()
        if (reading == null) {
            value.text = "---"
            value.setTextColor(FoxColors.TEXT)
            detail.text = getString(R.string.status_no_data)
            return
        }
        value.text = GlucoseFormat.value(reading.mgdl, settings.unit) + GlucoseFormat.arrow(reading.direction)
        value.setTextColor(zoneColor(GlucoseZone.of(reading, settings)))
        val ago = DateUtils.getRelativeTimeSpanString(reading.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        detail.text = getString(
            R.string.status_detail,
            GlucoseFormat.delta(reading.deltaMgdl, settings.unit),
            GlucoseFormat.unitLabel(settings.unit),
            ago,
            reading.source,
        )
    }

    /** Cosmic fox glucose colours (also a "Glucose colours" choice on the watch face). */
    private fun zoneColor(zone: Float): Int = when {
        zone > 3f -> FoxColors.STALE
        zone > 2f -> FoxColors.HIGH
        zone < 1f -> FoxColors.LOW
        else -> FoxColors.IN_RANGE
    }

    /** Manual refresh: re-renders, and fetches Nightscout directly if that is configured. */
    private fun refresh() {
        val settings = store.settings()
        if (settings.source != DataSource.NIGHTSCOUT || settings.nightscoutUrl.isBlank()) {
            GlucoseUpdates.refreshComplications(this)
            render()
            renderBattery()
            return
        }
        refresh.isEnabled = false
        scope.launch {
            runCatching { NightscoutClient.fetchLatest(settings.nightscoutUrl, settings.nightscoutToken) }
                .getOrNull()
                ?.let { GlucoseUpdates.onNewReading(this@StatusActivity, it.copy(source = "Nightscout (watch)")) }
            render()
            renderBattery()
            refresh.isEnabled = true
        }
    }
}
