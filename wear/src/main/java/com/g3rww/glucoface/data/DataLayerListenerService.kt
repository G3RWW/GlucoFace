package com.g3rww.glucoface.data

import com.g3rww.glucoface.alert.GlucoseAlerts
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
import com.google.android.gms.wearable.MessageEvent
import com.g3rww.glucoface.shared.VibrationPattern
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking

/** Receives readings, settings, commands and watch face updates pushed by the phone app. */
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
                        map.getLong(DataPaths.KEY_STYLE_LAYOUT, 1).toInt(),
                    ).copy(colors = FaceStyle.parseColors(map.getString(DataPaths.KEY_STYLE_COLORS, "")))
                    PrefsStore(this).saveFaceStyle(style)
                    GlucoseUpdates.refreshComplications(this)
                }
                DataPaths.FACE_PHOTO -> {
                    val asset = DataMapItem.fromDataItem(item).dataMap.getAsset(DataPaths.KEY_PHOTO)
                    runCatching { FacePhoto.receive(this, asset) }
                        .onFailure { android.util.Log.w("GlucoFace", "Couldn't save the face photo", it) }
                    GlucoseUpdates.refreshComplications(this)
                    WatchInfo.publish(this)
                }
                DataPaths.SETTINGS -> {
                    GlucoseUpdates.onSettings(this, DataMapCodec.readSettings(map))
                    WatchInfo.publish(this)
                }
            }
        }
    }

    /** One-off commands from the phone app (see DataPaths.COMMAND). */
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != DataPaths.COMMAND) return
        val cmd = event.data.decodeToString()
        when {
            cmd.startsWith(DataPaths.CMD_SNOOZE) ->
                GlucoseAlerts.snooze(this, cmd.removePrefix(DataPaths.CMD_SNOOZE).toIntOrNull() ?: 30)
            cmd.startsWith(DataPaths.CMD_VIBRATE) ->
                GlucoseAlerts.play(this, VibrationPattern.decode(cmd.removePrefix(DataPaths.CMD_VIBRATE)))
            cmd == DataPaths.CMD_SYNC -> {
                runCatching { FaceCatchUp.run(this) }
                GlucoseUpdates.refreshComplications(this)
                WatchInfo.publish(this)
            }
            cmd == DataPaths.CMD_CUSTOMISE -> GlucoseAlerts.showCustomiseHint(this)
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
