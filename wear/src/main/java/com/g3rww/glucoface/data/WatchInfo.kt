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
        val hasPhoto: Boolean,
        /** A face slot uses PhotoComplicationService (the background photo can be drawn). */
        val photoSlot: Boolean,
    )

    private const val PREFS = "watch_info"
    private const val KEY_PHOTO_SLOTS = "photoSlots"

    /** Records which face slots use the photo source and tells the phone when that changes. */
    fun setPhotoSlot(context: Context, instanceId: Int, active: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val before = prefs.getStringSet(KEY_PHOTO_SLOTS, emptySet()).orEmpty()
        val after = if (active) before + instanceId.toString() else before - instanceId.toString()
        if (after == before) return
        prefs.edit().putStringSet(KEY_PHOTO_SLOTS, after).apply()
        runCatching { publish(context) }
    }

    private fun photoSlot(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_PHOTO_SLOTS, emptySet()).orEmpty().isNotEmpty()

    fun read(context: Context): Info {
        val pm = context.packageManager
        val app = pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        val face = runCatching {
            pm.getPackageInfo(DataPaths.FACE_PACKAGE, PackageManager.PackageInfoFlags.of(0)).longVersionCode
        }.getOrNull()
        return Info(app.versionName ?: "?", app.longVersionCode, face, FacePhoto.has(context), photoSlot(context))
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
            dataMap.putInt(DataPaths.KEY_PHOTO_SLOT, if (info.photoSlot) 1 else 0)
        }.asPutDataRequest()
        Wearable.getDataClient(context).putDataItem(request)
    }
}
