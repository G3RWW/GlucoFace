package com.g3rww.glucoface.sync

import android.content.Context
import com.g3rww.glucoface.shared.DataPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * The watch face bundled in this app (validated at build time, see buildSrc). The GlucoFace watch
 * app installs or updates it with Watch Face Push; no Play Store, no watch debugging.
 */
object WatchFaceSender {

    private const val APK_ASSET = "glucoface_watchface.apk"
    private const val TOKEN_ASSET = "glucoface_watchface_token.txt"

    suspend fun bundledVersion(context: Context): Long? = ApkAssets.versionOf(context, APK_ASSET)

    /** Sends the face to one watch; it answers with a DataPaths.FACE_RESULT message. */
    suspend fun sendTo(context: Context, nodeId: String) {
        val version = bundledVersion(context) ?: throw IOException("No watch face bundled in this build")
        val token = withContext(Dispatchers.IO) {
            context.assets.open(TOKEN_ASSET).use { it.readBytes() }.decodeToString().trim()
        }
        ApkAssets.stream(context, nodeId, DataPaths.FACE_CHANNEL, APK_ASSET, version) { out ->
            val tokenBytes = token.toByteArray()
            out.writeInt(tokenBytes.size)
            out.write(tokenBytes)
        }
    }
}
