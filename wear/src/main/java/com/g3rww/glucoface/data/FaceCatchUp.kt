package com.g3rww.glucoface.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.PrefsStore
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import java.util.concurrent.TimeUnit

/**
 * Reads the face style and photo the phone already put in the Data Layer.
 *
 * The listener only hears about an item when it changes. After the watch app is reinstalled
 * (new signing key, cleared data) the phone's items are still there unchanged, so the new app
 * never got them: the photo background stayed empty. This fetches them directly, no phone needed.
 */
object FaceCatchUp {

    private const val TAG = "GlucoFace"
    @Volatile private var triedThisProcess = false

    /** Blocking; call off the main thread. Returns true if anything was restored. */
    fun run(context: Context): Boolean {
        val client = Wearable.getDataClient(context)
        var changed = false
        fun items(path: String) = runCatching {
            Tasks.await(client.getDataItems(Uri.parse("wear://*$path")), 10, TimeUnit.SECONDS)
        }.onFailure { Log.w(TAG, "Couldn't read $path", it) }.getOrNull()

        items(DataPaths.FACE_STYLE)?.use { buffer ->
            buffer.maxByOrNull { DataMapItem.fromDataItem(it).dataMap.getLong(DataPaths.KEY_SENT_AT, 0) }?.let { item ->
                val map = DataMapItem.fromDataItem(item).dataMap
                val style = FaceStyle.fromCodes(map.getLong(DataPaths.KEY_CODE1, 0).toInt(), map.getLong(DataPaths.KEY_CODE2, 0).toInt(), map.getLong(DataPaths.KEY_STYLE_LAYOUT, 1L).toInt())
                    .copy(colors = FaceStyle.parseColors(map.getString(DataPaths.KEY_STYLE_COLORS)))
                val store = PrefsStore(context)
                if (store.faceStyle() != style) { store.saveFaceStyle(style); changed = true }
            }
        }
        if (!FacePhoto.has(context)) {
            items(DataPaths.FACE_PHOTO)?.use { buffer ->
                val asset = buffer.firstNotNullOfOrNull { DataMapItem.fromDataItem(it).dataMap.getAsset(DataPaths.KEY_PHOTO) }
                if (asset != null) {
                    runCatching { FacePhoto.receive(context, asset); changed = true }
                        .onFailure { Log.w(TAG, "Couldn't restore the face photo", it) }
                }
            }
        }
        if (changed) GlucoseUpdates.refreshComplications(context)
        return changed
    }

    /** Once per process, in the background: for places that run often (the complication). */
    fun runOnceInBackground(context: Context) {
        if (triedThisProcess) return
        triedThisProcess = true
        val app = context.applicationContext
        Thread({ runCatching { run(app) } }, "face-catch-up").start()
    }

    fun runInBackground(context: Context) {
        val app = context.applicationContext
        Thread({ runCatching { run(app) } }, "face-catch-up").start()
    }
}
