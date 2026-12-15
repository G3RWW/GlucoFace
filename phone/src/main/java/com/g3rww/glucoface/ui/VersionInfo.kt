package com.g3rww.glucoface.ui

import android.content.Context
import android.net.Uri
import com.g3rww.glucoface.shared.DataPaths
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/** Versions shown in the phone app's About section. */
object VersionInfo {

    data class Watch(
        val nodeId: String,
        val appVersionName: String,
        val appVersionCode: Long,
        val faceVersion: Long?,
        val hasPhoto: Boolean = false,
        /** The face's photo slot uses GlucoFace's photo source; null = watch app too old to say. */
        val photoSlot: Boolean? = null,
    )

    fun phoneVersion(context: Context): Pair<String, Long> {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return (info.versionName ?: "?") to info.longVersionCode
    }

    /** What each watch last reported (empty until a watch app has published its versions). */
    suspend fun watches(context: Context): List<Watch> {
        val uri = Uri.Builder().scheme("wear").authority("*").path(DataPaths.WATCH_INFO).build() // all watches
        val buffer = Wearable.getDataClient(context).getDataItems(uri).await()
        try {
            return buffer.map { item ->
                val map = DataMapItem.fromDataItem(item).dataMap
                Watch(
                    nodeId = item.uri.host ?: "",
                    appVersionName = map.getString(DataPaths.KEY_APP_VERSION_NAME, "?"),
                    appVersionCode = map.getLong(DataPaths.KEY_APP_VERSION_CODE, 0L),
                    faceVersion = map.getLong(DataPaths.KEY_FACE_VERSION, -1L).takeIf { it >= 0 },
                    hasPhoto = map.getBoolean(DataPaths.KEY_HAS_PHOTO, false),
                    photoSlot = map.getInt(DataPaths.KEY_PHOTO_SLOT, -1).let { if (it < 0) null else it == 1 },
                )
            }
        } finally {
            buffer.release()
        }
    }
}
