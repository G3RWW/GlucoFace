package com.g3rww.glucoface.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.g3rww.glucoface.alert.GlucoseAlerts
import com.g3rww.glucoface.alert.GlucoseAlerts.Kind
import com.g3rww.glucoface.data.GlucoseUpdates
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.tile.Tiles

/**
 * Full-screen alert (low, high, urgent low, no data), shown by the alert notification even with
 * the screen off. SNOOZE opens a picker you turn with the bezel (15 min to 2 h, tap to set);
 * OK dismisses. Urgent low can't be snoozed past its 5-minute repeat.
 */
class AlertActivity : Activity() {

    private lateinit var ui: WatchUi
    private lateinit var root: FrameLayout
    private var kind = Kind.LOW
    private var picking = false
    private var choice = 1
    private val choiceViews = mutableListOf<TextView>()

    private var lastTouch = 0L
    private var ring: CountdownRing? = null
    private var countdown: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ui = WatchUi(this)
        root = FrameLayout(this).apply { setBackgroundColor(W.BG) }
        setContentView(root)
        lastTouch = SystemClock.uptimeMillis()
        show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        lastTouch = SystemClock.uptimeMillis()
        show()
    }

    // Redraw while visible: a screen left open (or brought back from recents) must show the
    // current reading and the alert that reading calls for, not the one that first opened it.
    private val refresher = object : Runnable {
        override fun run() {
            if (!picking) show()
            root.postDelayed(this, REFRESH_MS)
        }
    }

    /**
     * Gives the watch face back (design: "Alert fits the circle, closes itself"): after the time
     * set on the phone without a touch, the screen closes. The alert itself stays: the face, the
     * tile and the notification still show it until you snooze, tap OK or glucose is back in
     * range. Without this the alert sat over the face and the lock screen for hours.
     */
    private val ticker = object : Runnable {
        override fun run() {
            if (updateCountdown()) root.postDelayed(this, 250L)
        }
    }

    /** False once the time is up (the screen then closes). */
    private fun updateCountdown(): Boolean {
        val total = closeAfterMs()
        val left = total - (SystemClock.uptimeMillis() - lastTouch)
        if (left <= 0) {
            finish()
            return false
        }
        ring?.fraction = left.toFloat() / total
        countdown?.text = tr("face again in %1\$s s", (left + 999) / 1000)
        return true
    }

    private fun closeAfterMs() = PrefsStore(this).settings().alertScreenSec.coerceIn(15, 600) * 1000L

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        lastTouch = SystemClock.uptimeMillis()
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        root.removeCallbacks(refresher)
        root.postDelayed(refresher, REFRESH_MS)
        root.removeCallbacks(ticker)
        root.post(ticker)
    }

    override fun onPause() {
        root.removeCallbacks(refresher)
        root.removeCallbacks(ticker)
        super.onPause()
    }

    /** Screen off (or another app on top): close, so always-on and the lock screen show the face. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    private fun show() {
        val current = currentKind()
        if (current == null) {
            // Back in range: nothing to alert about any more.
            finish()
            return
        }
        kind = current
        picking = false
        root.removeAllViews()
        root.addView(alertScreen())
    }

    /**
     * The label always follows the latest reading (3.7 falling is LOW), never the alert that
     * opened the screen, which can be hours old. Without a fresh reading it is NO DATA.
     */
    private fun currentKind(): Kind? {
        val store = PrefsStore(this)
        val r = store.latestReading() ?: return Kind.NO_DATA
        return if (r.isStale()) Kind.NO_DATA else GlucoseAlerts.kindFor(r, store.settings())
    }

    /** Design W2Alert: fixed lines, buttons inside the safe circle, countdown ring at the edge. */
    private fun alertScreen(): View = ui.frame(starfield = false).apply {
        val store = PrefsStore(this@AlertActivity)
        val s = store.settings()
        val r = store.latestReading()
        val color = when (kind) {
            Kind.URGENT_LOW, Kind.LOW -> W.LOW
            Kind.HIGH -> W.HIGH
            Kind.NO_DATA -> W.LINE
        }
        val title = when (kind) {
            Kind.URGENT_LOW -> tr("URGENT LOW")
            Kind.LOW -> tr("LOW")
            Kind.HIGH -> tr("HIGH")
            Kind.NO_DATA -> tr("NO DATA")
        }
        ring = CountdownRing(this@AlertActivity, ui, color).also {
            addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        ui.place(this, ui.text(title, if (kind == Kind.URGENT_LOW) 26 else 32, ui.dots, color).apply { letterSpacing = 0.1f }, 84)
        if (kind == Kind.NO_DATA || r == null) {
            ui.place(this, ui.text("---", 96, ui.dots, color), 124)
            val ago = r?.let { (it.ageMillis() / 60_000L).toString() }
            ui.place(this, ui.text(
                if (r == null) tr("No reading yet") else tr("Last reading %1\$s · %2\$s min ago", GlucoseFormat.value(r.mgdl, s.unit), ago), 15,
            ).apply { maxWidth = ui.px(320) }, 232)
            ui.place(this, ui.text(tr("Is the phone nearby?"), 13, color = W.MUTED), 262)
        } else {
            val number = ui.text(GlucoseFormat.value(r.mgdl, s.unit), 108, ui.dots, color)
            val arrow = ui.text(GlucoseFormat.arrow(r.direction), 38, ui.sansBold, color).apply { setPadding(0, ui.px(12), 0, 0) }
            ui.place(this, ui.row(number, arrow, gap = 6, alignTop = true).apply {
                contentDescription = "${GlucoseFormat.value(r.mgdl, s.unit)} ${GlucoseFormat.unitLabel(s.unit)}"
            }, 122)
            val ageMin = r.ageMillis() / 60_000L
            ui.place(this, ui.text("${GlucoseFormat.delta(r.deltaMgdl, s.unit)} · ${if (ageMin < 1) tr("just now") else tr("%1\$s min ago", ageMin)}", 16), 240)
        }
        val first = if (kind == Kind.NO_DATA) {
            ui.button(tr("Retry"), filled = true, width = 140, height = 56) {
                GlucoseUpdates.refreshComplications(this@AlertActivity)
                Tiles.refresh(this@AlertActivity)
                finish()
            }
        } else {
            ui.button(tr("Snooze"), filled = true, width = 140, height = 56) { openPicker() }
        }
        val ok = ui.button(tr("OK"), filled = false, width = 100, height = 56) {
            GlucoseAlerts.dismiss(this@AlertActivity)
            finish()
        }
        ui.place(this, ui.row(first, ok, gap = 10), 296)
        countdown = ui.text("", 12, color = W.MUTED).also { ui.place(this, it, 368) }
        updateCountdown()
    }

    // ---- bezel snooze picker ----

    private fun openPicker() {
        picking = true
        ring = null
        countdown = null
        choice = 1
        choiceViews.clear()
        root.removeAllViews()
        root.addView(ui.screen().apply {
            addView(ui.label(tr("Snooze %1\$s", kind.name.replace('_', ' '))))
            addView(ui.gap(8))
            for ((i, min) in OPTIONS.withIndex()) {
                val v = ui.text(if (min < 60) tr("%1\$s MIN", min) else tr("%1\$s H", min / 60), 22, ui.monoBold).apply {
                    minWidth = ui.px(250)
                    minHeight = maxOf(ui.px(56), ui.dp(48))
                    isClickable = true
                    setOnClickListener { choice = i; snooze() }
                }
                choiceViews += v
                addView(v)
            }
            addView(ui.gap(8))
            addView(ui.text(tr("Turn the bezel · tap to set"), 12, color = W.MUTED))
        })
        root.isFocusable = true
        root.isFocusableInTouchMode = true
        root.requestFocus()
        renderChoice()
    }

    private fun renderChoice() {
        choiceViews.forEachIndexed { i, v ->
            val on = i == choice
            v.setTextColor(if (on) W.BG else W.TEXT)
            v.setBackgroundColor(if (on) W.TEXT else 0)
        }
    }

    private fun snooze() {
        GlucoseAlerts.snooze(this, OPTIONS[choice])
        finish()
    }

    /** Rotating bezel moves the highlighted choice. */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (picking && event.action == MotionEvent.ACTION_SCROLL && event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            // One step per bezel click (the size of AXIS_SCROLL differs between watches).
            val v = event.getAxisValue(MotionEvent.AXIS_SCROLL)
            val steps = if (v < 0) 1 else if (v > 0) -1 else 0
            if (steps != 0) {
                lastTouch = SystemClock.uptimeMillis()
                ui.tick()
                choice = (choice + steps).coerceIn(0, OPTIONS.lastIndex)
                renderChoice()
            }
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    /** Thin ring at the edge that empties as the screen's time runs out. */
    private class CountdownRing(context: android.content.Context, ui: WatchUi, color: Int) : View(context) {
        var fraction = 1f
            set(v) { field = v.coerceIn(0f, 1f); invalidate() }
        private val stroke = ui.pxf(6f)
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; this.color = (color and 0x00FFFFFF) or 0x40000000
        }
        private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; this.color = color
        }
        private val box = RectF()

        override fun onDraw(canvas: Canvas) {
            val inset = stroke / 2f + width * (9f / 450f)
            box.set(inset, inset, width - inset, height - inset)
            canvas.drawOval(box, track)
            canvas.drawArc(box, -90f, 360f * fraction, false, arc)
        }
    }

    companion object {
        const val EXTRA_KIND = "kind"
        private const val REFRESH_MS = 30_000L
        private val OPTIONS = intArrayOf(15, 30, 60, 120)
    }
}
