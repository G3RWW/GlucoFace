package com.g3rww.glucoface.sync

import android.content.Context
import com.g3rww.glucoface.shared.DataPaths
import java.io.IOException

/** The watch app bundled in this app; the watch installs it as a self-update (wear/update). */
object WatchAppSender {

    private const val APK_ASSET = "glucoface_wear.apk"

    suspend fun bundledVersion(context: Context): Long? = ApkAssets.versionOf(context, APK_ASSET)

    suspend fun sendTo(context: Context, nodeId: String) {
        val version = bundledVersion(context) ?: throw IOException("No watch app bundled in this build")
        ApkAssets.stream(context, nodeId, DataPaths.APP_CHANNEL, APK_ASSET, version)
    }
}
