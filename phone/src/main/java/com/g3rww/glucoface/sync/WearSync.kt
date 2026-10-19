package com.g3rww.glucoface.sync

import android.content.Context
import com.g3rww.glucoface.shared.DataMapCodec
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.asWriter
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/**
 * Pushes data to the watch as Data Layer items. Data items are persisted and re-synced
 * after a Bluetooth reconnect, so nothing needs to retry or poll on either side.
 */
object WearSync {

    suspend fun sendReading(context: Context, reading: GlucoseReading) {
        val request = PutDataMapRequest.create(DataPaths.READING).apply {
            DataMapCodec.writeReading(reading, dataMap.asWriter())
        }.asPutDataRequest().setUrgent() // glucose is time-critical; skip the batching delay
        Wearable.getDataClient(context).putDataItem(request).await()
    }

    suspend fun sendSettings(context: Context, settings: GlucoseSettings) {
        val request = PutDataMapRequest.create(DataPaths.SETTINGS).apply {
            DataMapCodec.writeSettings(settings, dataMap.asWriter())
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request).await()
    }
}
