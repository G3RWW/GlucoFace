package com.g3rww.glucoface.ui

import android.app.Activity
import android.os.Bundle
import android.view.InputDevice
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.TextView
import com.g3rww.glucoface.alert.GlucoseAlerts
import com.g3rww.glucoface.alert.GlucoseAlerts.Kind
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.VibrationPattern
import com.g3rww.glucoface.shared.i18n.tr
import java.util.Locale
import kotlin.math.roundToInt

/** Try each alert's vibration on the wrist: turn the bezel to pick the alert, tap FEEL IT. */
class FeelActivity : Activity() {

    private lateinit var ui: WatchUi
    private lateinit var heading: TextView
    private lateinit var name: TextView
    private lateinit var info: TextView
    private var index = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = WatchUi(this)
        val screen = ui.screen().apply {
            background = Starfield(this@FeelActivity)
            heading = ui.label("")
            name = ui.text("", 24, ui.sansBold)
            info = ui.text("", 13, color = W.MUTED)
            addView(heading)
            addView(ui.gap(6))
            addView(name)
            addView(info)
            addView(ui.gap(16))
            addView(ui.button(tr("Feel it"), filled = true, width = 230) { feel() }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
            addView(ui.gap(12))
            addView(ui.text(tr("Turn the bezel for the next alert"), 12, color = W.MUTED))
            isFocusable = true
            isFocusableInTouchMode = true
        }
        setContentView(screen)
        screen.requestFocus()
        render()
    }

    private fun kind() = Kind.entries[index]

    private fun render() {
        val s = PrefsStore(this).settings()
        val k = kind()
        val v = when (k) {
            Kind.URGENT_LOW -> s.vibUrgentLow
            Kind.LOW -> s.vibLow
            Kind.HIGH -> s.vibHigh
            Kind.NO_DATA -> s.vibNoData
        }
        val buzzes = GlucoseAlerts.patternFor(k, s)
        heading.text = tr("VIBRATION · %1\$s", k.name.replace('_', ' '))
        name.text = tr(v.preset.label)
        info.text = String.format(
            Locale.US, tr("%.1f s · %d%% of budget"),
            VibrationPattern.lengthMs(buzzes) / 1000.0, (VibrationPattern.budgetUsed(buzzes) * 100).roundToInt(),
        )
    }

    private fun feel() = GlucoseAlerts.play(this, GlucoseAlerts.patternFor(kind(), PrefsStore(this).settings()))

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL && event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            // One step per bezel click (the size of AXIS_SCROLL differs between watches).
            val v = event.getAxisValue(MotionEvent.AXIS_SCROLL)
            val steps = if (v < 0) 1 else if (v > 0) -1 else 0
            if (steps != 0) {
                index = (index + steps).mod(Kind.entries.size)
                render()
            }
            return true
        }
        return super.onGenericMotionEvent(event)
    }
}
