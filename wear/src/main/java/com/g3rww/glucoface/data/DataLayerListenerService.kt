package com.g3rww.glucoface.data

import com.g3rww.glucoface.facepush.WatchFaceInstaller
import com.g3rww.glucoface.shared.DataMapCodec
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.asReader
import com.g3rww.glucoface.update.AppUpdater
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking

/** Receives readings, settings and watch face updates pushed by the phone app. */
class DataLayerListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val item = event.dataItem
            val map = DataMapItem.fromDataItem(item).dataMap.asReader()
            when (item.uri.path) {
                DataPaths.READING -> {
                    BatteryTracker.countWake(this)
                    DataMapCodec.readReading(map)?.let { GlucoseUpdates.onNewReading(this, it) }
                }
                DataPaths.HISTORY -> GlucoseUpdates.onHistory(this, GlucoseHistory.decode(map.getString(DataPaths.KEY_POINTS, "")))
                DataPaths.FACE_STYLE -> {
                    val style = FaceStyle.fromCodes(
                        map.getLong(DataPaths.KEY_CODE1, 0).toInt(),
                        map.getLong(DataPaths.KEY_CODE2, 0).toInt(),
                    )
                    PrefsStore(this).saveFaceStyle(style)
                    GlucoseUpdates.refreshComplications(this)
                }
                DataPaths.FACE_PHOTO -> {
                    val asset = DataMapItem.fromDataItem(item).dataMap.getAsset(DataPaths.KEY_PHOTO)
                    runCatching { FacePhoto.receive(this, asset) }
                    GlucoseUpdates.refreshComplications(this)
                }
                DataPaths.SETTINGS -> {
                    GlucoseUpdates.onSettings(this, DataMapCodec.readSettings(map))
                    WatchInfo.publish(this)
                }
            }
        }
    }

    /**
     * Watch face or watch app update streamed from the phone. Listener callbacks run on a background thread,
     * so blocking here keeps the service alive until the install has finished.
     */
    override fun onChannelOpened(channel: ChannelClient.Channel) {
        when (channel.path) {
            DataPaths.FACE_CHANNEL -> runBlocking { WatchFaceInstaller.receiveAndInstall(applicationContext, channel) }
            DataPaths.APP_CHANNEL -> runBlocking { AppUpdater.receive(applicationContext, channel) }
        }
    }
}
