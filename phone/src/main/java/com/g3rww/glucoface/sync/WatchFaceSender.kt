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

    /**
     * Sends the face to one watch; it answers with a DataPaths.FACE_RESULT message. The face
     * carries your photo (built on this phone, FacePhotoBuilder) when the "My photo" background
     * is on or the watch already has a photo face (keeps its signing key), and the watch app
     * can take one ([watchFacePhoto] non-null); otherwise the stock face goes.
     * Returns true when the photo face was sent.
     */
    suspend fun sendTo(context: Context, nodeId: String, watchFacePhoto: Long? = null): Boolean {
        val photo = FacePhotoBuilder.stamp(context)
        val wanted = FacePhotoBuilder.wantedStamp(context) != 0L || (watchFacePhoto ?: 0L) != 0L
        if (watchFacePhoto != null && photo != 0L && wanted) {
            val version = bundledVersion(context) ?: throw IOException("No watch face bundled in this build")
            val built = withContext(Dispatchers.Default) { FacePhotoBuilder.build(context) }
            try {
                ApkAssets.stream(context, nodeId, DataPaths.FACE_CHANNEL, version, DataPaths.FACE_STREAM_FORMAT_PHOTO,
                    { built.apk.inputStream() }) { out ->
                    out.writeLong(built.stamp)
                    val tokenBytes = built.token.toByteArray()
                    out.writeInt(tokenBytes.size)
                    out.write(tokenBytes)
                }
            } finally {
                built.apk.delete()
            }
            return true
        }
        sendStock(context, nodeId)
        return false
    }

    private suspend fun sendStock(context: Context, nodeId: String) {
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
