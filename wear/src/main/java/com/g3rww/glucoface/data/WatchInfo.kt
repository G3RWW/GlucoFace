package com.g3rww.glucoface.data

import android.content.Context
import android.content.pm.PackageManager
import com.g3rww.glucoface.shared.DataPaths
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

/** Versions of this watch app and of the installed GlucoFace watch face. */
object WatchInfo {

    data class Info(
        val appVersionName: String,
        val appVersionCode: Long,
        val faceVersion: Long?,
        /** Stamp of the phone photo built into the installed face; 0 = stock face. */
        val facePhoto: Long,
    )

    private const val PREFS = "watch_info"
    private const val KEY_FACE_PHOTO = "facePhoto"

    /** Called after a face install: which photo it carries (0 = the stock face). */
    fun setFacePhoto(context: Context, stamp: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_FACE_PHOTO, stamp).apply()
    }

    private fun facePhoto(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_FACE_PHOTO, 0L)

    fun read(context: Context): Info {
        val pm = context.packageManager
        val app = pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        val face = runCatching {
            pm.getPackageInfo(DataPaths.FACE_PACKAGE, PackageManager.PackageInfoFlags.of(0)).longVersionCode
        }.getOrNull()
        return Info(app.versionName ?: "?", app.longVersionCode, face, if (face == null) 0L else facePhoto(context))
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
            dataMap.putLong(DataPaths.KEY_FACE_PHOTO, info.facePhoto)
        }.asPutDataRequest()
        Wearable.getDataClient(context).putDataItem(request)
    }
}
