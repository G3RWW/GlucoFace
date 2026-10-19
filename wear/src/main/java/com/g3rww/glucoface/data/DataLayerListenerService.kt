package com.g3rww.glucoface.data

import com.g3rww.glucoface.shared.DataMapCodec
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.asReader
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/** Receives readings and settings pushed by the phone app. */
class DataLayerListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val item = event.dataItem
            val map = DataMapItem.fromDataItem(item).dataMap.asReader()
            when (item.uri.path) {
                DataPaths.READING -> DataMapCodec.readReading(map)?.let { GlucoseUpdates.onNewReading(this, it) }
                DataPaths.SETTINGS -> GlucoseUpdates.onSettings(this, DataMapCodec.readSettings(map))
            }
        }
    }
}
