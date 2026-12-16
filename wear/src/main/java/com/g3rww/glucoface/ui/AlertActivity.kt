package com.g3rww.glucoface.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ui = WatchUi(this)
        root = FrameLayout(this).apply { setBackgroundColor(W.BG) }
        setContentView(root)
        show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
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

    override fun onResume() {
        super.onResume()
        root.removeCallbacks(refresher)
        root.post(refresher)
    }

    override fun onPause() {
        root.removeCallbacks(refresher)
        super.onPause()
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

    private fun alertScreen(): View = ui.screen().apply {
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
        addView(ui.text(title, if (kind == Kind.URGENT_LOW) 28 else 34, ui.dots, color).apply { letterSpacing = 0.1f })
        if (kind == Kind.NO_DATA || r == null) {
            addView(ui.text("---", 104, ui.dots, color))
            val ago = r?.let { (it.ageMillis() / 60_000L).toString() }
            addView(ui.text(
                if (r == null) tr("No reading yet") else tr("Last reading %1\$s\n%2\$s min ago", GlucoseFormat.value(r.mgdl, s.unit), ago), 16,
            ))
            addView(ui.text(tr("Is the phone nearby?"), 13, color = W.MUTED))
        } else {
            addView(ui.text(GlucoseFormat.value(r.mgdl, s.unit) + GlucoseFormat.arrow(r.direction), 112, ui.dots, color).apply {
                contentDescription = "${GlucoseFormat.value(r.mgdl, s.unit)} ${GlucoseFormat.unitLabel(s.unit)}"
            })
            val ageMin = r.ageMillis() / 60_000L
            addView(ui.text("${GlucoseFormat.delta(r.deltaMgdl, s.unit)} · ${if (ageMin < 1) tr("just now") else tr("%1\$s min ago", ageMin)}", 16))
        }
        addView(ui.gap(18))
        addView(LinearLayout(this@AlertActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            val first = if (kind == Kind.NO_DATA) {
                ui.button(tr("Retry"), filled = true, width = 150) {
                    GlucoseUpdates.refreshComplications(this@AlertActivity)
                    Tiles.refresh(this@AlertActivity)
                    finish()
                }
            } else {
                ui.button(tr("Snooze"), filled = true, width = 150) { openPicker() }
            }
            addView(first)
            addView(View(this@AlertActivity), LinearLayout.LayoutParams(ui.px(10), 1))
            addView(ui.button(tr("OK"), filled = false, width = 100) {
                GlucoseAlerts.dismiss(this@AlertActivity)
                finish()
            })
        })
    }

    // ---- bezel snooze picker ----

    private fun openPicker() {
        picking = true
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
                choice = (choice + steps).coerceIn(0, OPTIONS.lastIndex)
                renderChoice()
            }
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    companion object {
        const val EXTRA_KIND = "kind"
        private const val REFRESH_MS = 30_000L
        private val OPTIONS = intArrayOf(15, 30, 60, 120)
    }
}
