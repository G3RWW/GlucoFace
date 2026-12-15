package com.g3rww.glucoface.sync

import android.content.Context
import com.g3rww.glucoface.shared.DataMapCodec
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.GlucosePoint
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.asWriter
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pushes data to the watch as Data Layer items. Data items are persisted and re-synced
 * after a Bluetooth reconnect, so nothing needs to retry or poll on either side.
 */
object WearSync {

    suspend fun sendReading(context: Context, reading: GlucoseReading, force: Boolean = false) {
        val request = PutDataMapRequest.create(DataPaths.READING).apply {
            DataMapCodec.writeReading(reading, dataMap.asWriter())
            if (force) dataMap.putLong(DataPaths.KEY_SENT_AT, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent() // glucose is time-critical; skip the batching delay
        Wearable.getDataClient(context).putDataItem(request).await()
    }

    suspend fun sendSettings(context: Context, settings: GlucoseSettings, force: Boolean = false) {
        val request = PutDataMapRequest.create(DataPaths.SETTINGS).apply {
            DataMapCodec.writeSettings(settings, dataMap.asWriter())
            if (force) dataMap.putLong(DataPaths.KEY_SENT_AT, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request).await()
    }

    /** Graph history (24 h), sent on "Sync now" so a new or reinstalled watch has a full graph. */
    suspend fun sendHistory(context: Context, points: List<GlucosePoint>) {
        if (points.isEmpty()) return
        val request = PutDataMapRequest.create(DataPaths.HISTORY).apply {
            dataMap.putString(DataPaths.KEY_POINTS, GlucoseHistory.encode(points))
            dataMap.putLong(DataPaths.KEY_SENT_AT, System.currentTimeMillis())
        }.asPutDataRequest()
        Wearable.getDataClient(context).putDataItem(request).await()
    }

    /** Face look from the builder. Urgent so the watch face changes while you watch it. */
    suspend fun sendFaceStyle(context: Context, style: FaceStyle, force: Boolean = false) {
        val request = PutDataMapRequest.create(DataPaths.FACE_STYLE).apply {
            dataMap.putLong(DataPaths.KEY_CODE1, style.code1().toLong())
            dataMap.putLong(DataPaths.KEY_CODE2, style.code2().toLong())
            dataMap.putLong(DataPaths.KEY_STYLE_LAYOUT, FaceStyle.LAYOUT.toLong())
            dataMap.putString(DataPaths.KEY_STYLE_COLORS, FaceStyle.colorsText(style.colors))
            if (force) dataMap.putLong(DataPaths.KEY_SENT_AT, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request).await()
    }

    /** Background photo (small JPEG) from the builder; null removes it. */
    suspend fun sendFacePhoto(context: Context, jpeg: ByteArray?) {
        val request = PutDataMapRequest.create(DataPaths.FACE_PHOTO).apply {
            jpeg?.let { dataMap.putAsset(DataPaths.KEY_PHOTO, Asset.createFromBytes(it)) }
            dataMap.putLong(DataPaths.KEY_SENT_AT, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request).await()
    }

    /** The photo picked in the builder, kept on the phone so it can be sent again. */
    fun photoFile(context: Context): File = File(context.filesDir, "face_photo.jpg")

    /**
     * Sends the face style, and the photo when the style uses it, even if unchanged. Covers a
     * watch app that was reinstalled or never got them (the photo used to stay on the phone).
     */
    suspend fun resendFace(context: Context) {
        val style = PrefsStore(context).faceStyle()
        sendFaceStyle(context, style, force = true)
        val file = photoFile(context)
        if (style.background == FaceStyle.BACKGROUND_PHOTO && file.length() > 0) {
            sendFacePhoto(context, withContext(Dispatchers.IO) { file.readBytes() })
        }
    }

    /**
     * Manual "Sync to watch now": re-sends settings, the latest reading and the face look even if unchanged.
     * Returns the names of the watches currently connected (empty = none reachable right now;
     * the data is still queued and delivered when one reconnects).
     */
    suspend fun syncNow(context: Context, settings: GlucoseSettings, reading: GlucoseReading?): List<String> {
        sendSettings(context, settings, force = true)
        reading?.let { sendReading(context, it, force = true) }
        runCatching { resendFace(context) }
        return Wearable.getNodeClient(context).connectedNodes.await().map { it.displayName }
    }
}
