package com.g3rww.glucoface.alert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.g3rww.glucoface.data.BatteryTracker

/** No reading for the configured time. */
class NoDataReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        BatteryTracker.countWake(context)
        GlucoseAlerts.onNoDataAlarm(context)
    }
}

/** "Snooze" button on the alert notification. */
class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GlucoseAlerts.snooze(context, intent.getIntExtra(EXTRA_MINUTES, 30))
    }

    companion object {
        const val EXTRA_MINUTES = "minutes"
    }
}
