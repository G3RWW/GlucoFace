package com.g3rww.glucoface.ui

import android.content.Context
import android.net.Uri
import com.g3rww.glucoface.shared.BatteryLog
import com.g3rww.glucoface.shared.BatterySample
import com.g3rww.glucoface.shared.DataPaths
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/** Battery log the watch app shares (see wear data/BatteryTracker), read from the Data Layer. */
object WatchBattery {

    data class Report(val samples: List<BatterySample>, val wakes24h: Int)

    /** The most detailed report among connected watches, or null before the watch has sent one. */
    suspend fun read(context: Context): Report? {
        val uri = Uri.Builder().scheme("wear").authority("*").path(DataPaths.BATTERY).build()
        val buffer = Wearable.getDataClient(context).getDataItems(uri).await()
        try {
            return buffer.map { item ->
                val map = DataMapItem.fromDataItem(item).dataMap
                Report(
                    BatteryLog.decode(map.getString(DataPaths.KEY_SAMPLES, "")),
                    map.getInt(DataPaths.KEY_WAKES_24H, 0),
                )
            }.maxByOrNull { it.samples.size }
        } finally {
            buffer.release()
        }
    }
}
