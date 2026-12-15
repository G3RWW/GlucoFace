package com.g3rww.glucoface.data

import android.content.Context
import android.content.pm.PackageManager
import com.g3rww.glucoface.shared.DataPaths
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

/** Versions of this watch app and of the installed GlucoFace watch face. */
object WatchInfo {

    data class Info(val appVersionName: String, val appVersionCode: Long, val faceVersion: Long?, val hasPhoto: Boolean)

    fun read(context: Context): Info {
        val pm = context.packageManager
        val app = pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        val face = runCatching {
            pm.getPackageInfo(DataPaths.FACE_PACKAGE, PackageManager.PackageInfoFlags.of(0)).longVersionCode
        }.getOrNull()
        return Info(app.versionName ?: "?", app.longVersionCode, face, FacePhoto.has(context))
    }

    /**
     * Shares the versions with the phone app (About section). Fire-and-forget, and only on rare
     * events (settings sync, face install, opening the app); an unchanged item costs nothing.
     */
    fun publish(context: Context) {
        val info = read(context)
        val request = PutDataMapRequest.create(DataPaths.WATCH_INFO).apply {
            dataMap.putString(DataPaths.KEY_APP_VERSION_NAME, info.appVersionName)
            dataMap.putLong(DataPaths.KEY_APP_VERSION_CODE, info.appVersionCode)
            dataMap.putLong(DataPaths.KEY_FACE_VERSION, info.faceVersion ?: -1L)
            dataMap.putBoolean(DataPaths.KEY_HAS_PHOTO, info.hasPhoto)
        }.asPutDataRequest()
        Wearable.getDataClient(context).putDataItem(request)
    }
}
