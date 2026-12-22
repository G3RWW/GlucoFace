package com.g3rww.glucoface.ui

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.g3rww.glucoface.alert.GlucoseAlerts
import com.g3rww.glucoface.data.BatteryTracker
import com.g3rww.glucoface.data.FaceCatchUp
import com.g3rww.glucoface.data.GlucoseUpdates
import com.g3rww.glucoface.data.WatchInfo
import com.g3rww.glucoface.shared.AppTheme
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
 * The watch app: four round screens you scroll through with the bezel (one click = one screen)
 * or a swipe, each snapping into place: Now (the reading), Graph (3 h + time in range), Watch
 * battery, and Actions. Opened from the app list, a tile, or by tapping the glucose on the face.
 * Layout and motion follow the design's "Update 2.9" page (W2Now, W2Actions, Feedback and motion).
 */
class StatusActivity : Activity() {

    private val scope = MainScope()
    private lateinit var ui: WatchUi
    private lateinit var store: PrefsStore
    private lateinit var scroll: SnapScrollView
    private var shownTheme: Pair<Int, Int>? = null
    private var themeListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private lateinit var pageDots: PageDots

    // Now
    private lateinit var source: TextView
    private lateinit var value: TextView
    private lateinit var arrow: TextView
    private lateinit var valueRow: View
    private lateinit var delta: TextView
    private lateinit var state: TextView
    private lateinit var spark: Sparkline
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
    private lateinit var syncButton: Pressable
    private lateinit var snoozeButton: Pressable
    private lateinit var updateButton: Pressable
    private lateinit var about: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = WatchUi(this)
        store = PrefsStore(this)
        shownTheme = look()
        val screens = listOf(nowScreen(), graphScreen(), batteryScreen(), actionsScreen())
        val pages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (page in screens) {
            pages.addView(page, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.size))
        }
        pageDots = PageDots(this, ui, screens.size)
        scroll = SnapScrollView(this, ui.size) { pageDots.select(it) }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFocusable = true
            isFocusableInTouchMode = true
            addView(pages)
        }
        // One fixed starfield behind all pages: each page had its own, and its top glow showed as
        // a cut between pages while scrolling.
        val root = FrameLayout(this).apply { background = Starfield(this@StatusActivity) }
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(pageDots, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.px(6), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = ui.px(34)
        })
        setContentView(root)
    }

    /** The theme and glucose colours as drawn here: the watch is always dark, so Auto is the dark look. */
    private fun look() = store.settings().let { AppTheme.resolve(it.theme, systemDark = true) to it.zoneColors }

    /** The views take their colours when built, so a theme from the phone rebuilds the screen. */
    private fun followTheme() {
        if (look() != shownTheme && !isFinishing) recreate()
    }

    override fun onStart() {
        super.onStart()
        themeListener = store.observeTheme { followTheme() } // changed while you look at it
        followTheme() // changed while the app was in the background
    }

    override fun onStop() {
        themeListener?.let(store::stopObserving)
        themeListener = null
        super.onStop()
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

    // ---- screens (design px, 450 screen; tops are fixed lines) ----

    private fun nowScreen(): View = ui.frame(clear = true).apply {
        source = ui.label("", 15)
        value = ui.text("—", 120, ui.dots)
        arrow = ui.text("", 40, ui.sansBold).apply { setPadding(0, ui.px(14), 0, 0) }
        valueRow = ui.row(value, arrow, gap = 6, alignTop = true).apply { setOnClickListener { refresh() } }
        delta = ui.text("", 17)
        state = ui.label("", 13, W.BG).apply { setPadding(ui.px(10), ui.px(4), ui.px(10), ui.px(4)) }
        spark = Sparkline(this@StatusActivity, ui)
        snoozed = ui.text("", 12, color = W.MUTED)
        ui.place(this, source, 64)
        ui.place(this, valueRow, 104)
        ui.place(this, delta, 236)
        ui.place(this, state, 266)
        ui.place(this, spark, 318, ui.px(200), ui.px(44))
        ui.place(this, snoozed, 372)
    }

    private fun graphScreen(): View = ui.frame(clear = true).apply {
        ui.place(this, ui.label(tr("Last 3 h")), 84)
        graph = GlucoseGraphView(this@StatusActivity).apply { hours = 3; colors = W.graph() }
        ui.place(this, graph, 116, ui.px(330), ui.px(170))
        tir = ui.text("", 15)
        ui.place(this, tir, 304)
    }

    private fun batteryScreen(): View = ui.frame(clear = true).apply {
        ui.place(this, ui.label(tr("Watch battery")), 84)
        battery = ui.text("—", 96, ui.dots)
        batteryRate = ui.text("", 16)
        batteryGraph = BatteryGraphView(this@StatusActivity).apply { hours = 24; colors = W.graph() }
        wakes = ui.text("", 13, color = W.MUTED)
        ui.place(this, battery, 112)
        ui.place(this, batteryRate, 220)
        ui.place(this, batteryGraph, 252, ui.px(300), ui.px(70))
        ui.place(this, wakes, 336)
    }

    /** Design W2Actions: a centred column, label, three 270 x 60 buttons, version line, 12 px gaps. */
    private fun actionsScreen(): View = ui.frame(clear = true).apply {
        syncButton = ui.button(tr("Sync now"), filled = false) { refresh() }
        val feel = ui.button(tr("Feel vibration"), filled = false) {
            startActivity(Intent(this@StatusActivity, FeelActivity::class.java))
        }
        snoozeButton = ui.button(tr("Snooze 30 min"), filled = false) {
            GlucoseAlerts.snooze(this@StatusActivity, 30)
            snoozeButton.done(tr("Snoozed ✓"))
            render()
        }
        updateButton = ui.button(tr("Update"), filled = true) {
            // In the foreground, so Android can show its "allow" / "install" prompts.
            runCatching { AppUpdater.install(this@StatusActivity) }
        }
        about = ui.text("", 13, color = W.MUTED)
        val column = LinearLayout(this@StatusActivity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            fun add(v: View, button: Boolean, first: Boolean = false) = addView(v, LinearLayout.LayoutParams(
                if (button) ui.px(270) else ViewGroup.LayoutParams.WRAP_CONTENT,
                if (button) ui.px(60) else ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { if (!first) topMargin = ui.px(12) })
            add(ui.label(tr("Actions"), 14), button = false, first = true)
            add(syncButton, button = true)
            add(feel, button = true)
            add(snoozeButton, button = true)
            add(updateButton, button = true)
            add(about, button = false)
        }
        addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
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
        val clock = DateFormat.getTimeFormat(this).format(System.currentTimeMillis())
        spark.setData(store.history(), s)
        if (r == null) {
            source.text = "$clock · ${tr("NO READING YET")}"
            setValue("---", "", W.LINE)
            delta.text = tr("Set up xDrip+ or Nightscout\nin GlucoFace on your phone")
            state.visibility = View.GONE
            snoozed.text = ""
            return
        }
        val ageMin = (r.ageMillis() / 60_000L).toInt()
        source.text = "$clock · ${r.source.uppercase()}"
        val zone = GlucoseZone.of(r, s)
        val (color, label) = when {
            zone > 3f -> W.LINE to tr("STALE")
            zone > 2f -> W.HIGH to tr("HIGH")
            zone < 1f -> W.LOW to tr("LOW")
            else -> W.IN_RANGE to tr("IN RANGE")
        }
        setValue(GlucoseFormat.value(r.mgdl, s.unit), if (zone > 3f) "" else GlucoseFormat.arrow(r.direction), color)
        valueRow.contentDescription = "${GlucoseFormat.value(r.mgdl, s.unit)} ${GlucoseFormat.unitLabel(s.unit)}, $label"
        delta.text = "${GlucoseFormat.delta(r.deltaMgdl, s.unit)} · ${if (ageMin < 1) tr("just now") else tr("%1\$s min ago", ageMin)}"
        state.visibility = View.VISIBLE
        state.text = label
        state.setBackgroundColor(color)
        val until = GlucoseAlerts.snoozedUntil(this)
        snoozed.text = if (s.alertsEnabled && until > 0) tr("Alerts snoozed until %1\$s", DateFormat.getTimeFormat(this).format(until)) else ""
    }

    /** A new reading glides in from the old number (300 ms); colour changes cross-fade. */
    private fun setValue(number: String, trend: String, color: Int) {
        val changed = value.text.toString() != number && value.text.toString() != "—"
        val oldColor = value.currentTextColor
        val apply = {
            value.text = number
            arrow.text = trend
            arrow.visibility = if (trend.isEmpty()) View.GONE else View.VISIBLE
        }
        if (!changed || !WatchUi.animate()) {
            apply()
            value.setTextColor(color)
            arrow.setTextColor(color)
            return
        }
        val lift = ui.pxf(14f)
        valueRow.animate().alpha(0f).translationY(-lift).setDuration(120L).withEndAction {
            apply()
            valueRow.translationY = lift
            valueRow.animate().alpha(1f).translationY(0f).setDuration(180L).setInterpolator(DecelerateInterpolator()).start()
        }.start()
        if (oldColor != color) {
            ValueAnimator.ofArgb(oldColor, color).apply {
                duration = 300L
                addUpdateListener { val c = it.animatedValue as Int; value.setTextColor(c); arrow.setTextColor(c) }
            }.start()
        } else {
            value.setTextColor(color)
            arrow.setTextColor(color)
        }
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
        val pending = AppUpdater.pendingVersion(this)
        updateButton.visibility = if (pending != null) View.VISIBLE else View.GONE
        if (pending != null) updateButton.setLabel(tr("UPDATE TO v%1\$s", pending))
        val info = WatchInfo.read(this)
        about.text = tr("GlucoFace %1\$s · face %2\$s", info.appVersionName, info.faceVersion ?: "—")
        about.visibility = if (pending != null) View.GONE else View.VISIBLE
        runCatching { WatchInfo.publish(this) }
        FaceCatchUp.runInBackground(this)
    }

    private fun hours(h: Double) = if (h >= 48) tr("%1\$s d", (h / 24).roundToInt()) else if (h >= 1) tr("%1\$s h", h.roundToInt()) else tr("%1\$s min", (h * 60).roundToInt())

    /** Manual refresh: re-renders, and fetches Nightscout directly if that is configured. */
    private fun refresh() {
        val s = store.settings()
        syncButton.busy(tr("Syncing…"))
        if (s.source != DataSource.NIGHTSCOUT || s.nightscoutUrl.isBlank()) {
            GlucoseUpdates.refreshComplications(this)
            Tiles.refresh(this)
            render()
            syncButton.postDelayed({ syncButton.done(tr("Synced ✓")) }, 500L)
            return
        }
        scope.launch {
            val reading = runCatching { NightscoutClient.fetchLatest(s.nightscoutUrl, s.nightscoutToken) }.getOrNull()
            reading?.let { GlucoseUpdates.onNewReading(this@StatusActivity, it.copy(source = "Nightscout (watch)")) }
            Tiles.refresh(this@StatusActivity)
            render()
            if (reading != null) syncButton.done(tr("Synced ✓")) else syncButton.done(tr("No answer"), ok = false)
        }
    }

    /** The value pops in and the graphs draw from left to right; only while you look at it. */
    private fun animateIn() {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        valueRow.scaleX = 0.9f
        valueRow.scaleY = 0.9f
        valueRow.alpha = 0f
        valueRow.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(300L).setInterpolator(OvershootInterpolator(1.6f)).start()
        spark.animateIn(400L)
        graph.animateIn(400L)
        batteryGraph.animateIn(400L)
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

/**
 * Vertical scroll that settles on whole screens: a swipe snaps to the nearest one, one bezel
 * click moves exactly one screen (200 ms slide). [onPage] gets the screen index.
 */
class SnapScrollView(context: android.content.Context, private val page: Int, private val onPage: (Int) -> Unit) : ScrollView(context) {
    private val settle = Runnable { snap() }
    private var slide: ValueAnimator? = null
    private var current = 0

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (page > 0) {
            val p = (t + page / 2) / page
            if (p != current) {
                current = p
                onPage(p)
            }
        }
        if (slide?.isRunning != true) {
            removeCallbacks(settle)
            postDelayed(settle, 160L)
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) slide?.cancel()
        val r = super.onTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(settle)
            postDelayed(settle, 220L)
        }
        return r
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL && event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER) && page > 0) {
            val v = event.getAxisValue(MotionEvent.AXIS_SCROLL)
            if (v != 0f) {
                val pages = (getChildAt(0)?.height ?: 0) / page
                val from = if (slide?.isRunning == true) target else (scrollY + page / 2) / page * page
                target = (from + if (v < 0) page else -page).coerceIn(0, maxOf(0, (pages - 1) * page))
                slideTo(target)
            }
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    private var target = 0

    private fun slideTo(y: Int) {
        slide?.cancel()
        if (y == scrollY) return
        slide = ValueAnimator.ofInt(scrollY, y).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { scrollTo(0, it.animatedValue as Int) }
            start()
        }
    }

    private fun snap() {
        if (page <= 0) return
        val t = ((scrollY + page / 2) / page) * page
        if (t != scrollY) slideTo(t)
    }
}

/** Page dots at the bottom; the current one stretches to a bar (200 ms). */
class PageDots(context: android.content.Context, private val ui: WatchUi, private val count: Int) : View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private var pos = 0f
    private var anim: ValueAnimator? = null

    fun select(i: Int) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(pos, i.toFloat()).apply {
            duration = 200L
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(ui.px(18 + (count - 1) * 6 + (count - 1) * 8), ui.px(6))
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val d = ui.pxf(6f)
        val gap = ui.pxf(8f)
        val extra = ui.pxf(12f)
        var x = 0f
        for (i in 0 until count) {
            val on = (1f - kotlin.math.abs(pos - i)).coerceIn(0f, 1f)
            val w = d + extra * on
            paint.color = if (on > 0.5f) W.LILAC else W.DOT_OFF
            canvas.drawRect(x, 0f, x + w, d, paint)
            x += w + gap
        }
    }
}

/** 3 h of glucose as a dotted line over the target band (design W2Now). */
class Sparkline(context: android.content.Context, private val ui: WatchUi) : View(context) {
    private var points: List<com.g3rww.glucoface.shared.GlucosePoint> = emptyList()
    private var settings = GlucoseSettings()
    private val band = android.graphics.Paint().apply { color = (W.IN_RANGE and 0xFFFFFF) or 0x14000000 }
    private val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private var reveal = 1f

    fun setData(points: List<com.g3rww.glucoface.shared.GlucosePoint>, settings: GlucoseSettings) {
        this.points = points
        this.settings = settings
        invalidate()
    }

    fun animateIn(ms: Long) {
        if (!WatchUi.animate()) return
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            addUpdateListener { reveal = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val now = System.currentTimeMillis()
        val start = now - 3 * 3_600_000L
        val shown = points.filter { it.timestamp >= start }
        val lo = minOf(54.0, shown.minOfOrNull { it.mgdl } ?: 54.0)
        val hi = maxOf(250.0, shown.maxOfOrNull { it.mgdl } ?: 250.0)
        fun y(g: Double) = (h - (g - lo) / (hi - lo) * h).toFloat()
        canvas.drawRect(0f, y(settings.highMgdl), w, y(settings.lowMgdl), band)
        val r = ui.pxf(1.6f)
        val shownUntil = start + (now - start) * reveal
        for ((i, p) in shown.withIndex()) {
            if (p.timestamp > shownUntil) break
            val x = (p.timestamp - start).toFloat() / (now - start) * w
            dot.color = when {
                p.mgdl < settings.lowMgdl -> W.LOW
                p.mgdl > settings.highMgdl -> W.HIGH
                else -> W.IN_RANGE
            }
            canvas.drawCircle(x.coerceIn(r, w - r), y(p.mgdl).coerceIn(r, h - r), if (i == shown.lastIndex) r * 3 else r, dot)
        }
    }
}
