package com.g3rww.glucoface.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Re-renders the complication so an old reading is shown greyed out. */
class StaleCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GlucoseUpdates.refreshComplications(context)
    }
}
