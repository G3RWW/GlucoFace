package com.g3rww.glucoface.data

import android.content.Context
import android.os.BatteryManager
import com.g3rww.glucoface.shared.BatteryLog
import com.g3rww.glucoface.shared.BatterySample
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.PrefsStore
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

/**
 * Built-in battery tracking: the watch app writes down the battery level each time it is awake
 * anyway (a new reading, ~every 5 min), so it needs no wakeups of its own. It also counts how
 * often GlucoFace itself woke the watch, so you can see whether it is a big consumer.
 * Every 30 min (or when charging starts/stops) the log goes to the phone app, as one
 * non-urgent Data Layer item that rides along with the next Bluetooth exchange.
 */
object BatteryTracker {

    private const val KEY_WAKES = "wakes"
    private const val KEY_LAST_PUBLISH = "batteryPublishedAt"
    private const val PUBLISH_EVERY_MS = 30 * 60_000L

    fun sample(context: Context) {
        val bm = context.getSystemService(BatteryManager::class.java) ?: return
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (level !in 0..100) return
        val store = PrefsStore(context)
        val before = store.batterySamples()
        val sample = BatterySample(System.currentTimeMillis(), level, bm.isCharging)
        val after = BatteryLog.append(before, sample)
        store.saveBatterySamples(after)
        val chargeChanged = before.lastOrNull()?.charging != sample.charging
        if (chargeChanged || sample.timestamp - store.getLong(KEY_LAST_PUBLISH) > PUBLISH_EVERY_MS) {
            store.putLong(KEY_LAST_PUBLISH, sample.timestamp)
            publish(context, after, wakesLast24h(context))
        }
    }

    /** Records one wakeup caused by GlucoFace (reading delivered, alarm, fallback fetch). */
    fun countWake(context: Context) {
        val store = PrefsStore(context)
        val nowMin = System.currentTimeMillis() / 60_000L
        val kept = wakeMinutes(store).filter { nowMin - it < 24 * 60 } + nowMin
        store.putString(KEY_WAKES, kept.joinToString(","))
    }

    fun wakesLast24h(context: Context): Int {
        val nowMin = System.currentTimeMillis() / 60_000L
        return wakeMinutes(PrefsStore(context)).count { nowMin - it < 24 * 60 }
    }

    private fun wakeMinutes(store: PrefsStore): List<Long> =
        store.getString(KEY_WAKES).split(',').mapNotNull { it.toLongOrNull() }

    private fun publish(context: Context, samples: List<BatterySample>, wakes: Int) {
        val request = PutDataMapRequest.create(DataPaths.BATTERY).apply {
            dataMap.putString(DataPaths.KEY_SAMPLES, BatteryLog.encode(samples))
            dataMap.putInt(DataPaths.KEY_WAKES_24H, wakes)
        }.asPutDataRequest() // not urgent: delivered with the next sync, no radio wakeup
        runCatching { Wearable.getDataClient(context).putDataItem(request) }
    }
}
