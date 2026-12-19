package com.g3rww.glucoface.source

import android.content.Context
import android.util.Log
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.sync.WearSync
import com.g3rww.glucoface.widget.GlucoseWidget

/** Stores a new reading on the phone and forwards it to the watch. */
object ReadingPipeline {

    suspend fun publish(context: Context, reading: GlucoseReading): Boolean {
        val store = PrefsStore(context)
        val previous = store.latestReading()
        if (previous != null && reading.timestamp <= previous.timestamp) return false
        store.saveReading(reading)
        runCatching { GlucoseWidget.updateAll(context) } // home-screen widgets: only on a new reading
        try {
            WearSync.sendReading(context, reading)
        } catch (e: Exception) {
            // Watch not connected: the data item is still queued by Play Services.
            Log.w("GlucoFace", "Sending reading to watch failed", e)
        }
        return true
    }
}
