package com.g3rww.glucoface.sync

import android.content.Context
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.i18n.tr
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
            val built = withContext(Dispatchers.IO) { FacePhotoBuilder.build(context) }
            sendBuilt(context, nodeId, built, DataPaths.FACE_STREAM_FORMAT_PHOTO)
            return true
        }
        sendStock(context, nodeId)
        return false
    }

    /**
     * "Force update watch face": builds the face again (with the photo when "My photo" is on)
     * and sends it so the watch reinstalls it even at the same version. When the photo build
     * fails the stock face goes instead, so the watch always ends up with a working face.
     * Returns the phone's side of the story, one line per step; the watch answers on its own
     * (DataPaths.FACE_RESULT).
     */
    suspend fun forceTo(context: Context, nodeId: String): List<String> {
        val lines = mutableListOf<String>()
        val version = bundledVersion(context) ?: throw IOException("No watch face bundled in this build")
        lines += tr("Phone carries watch face v%1\$s.", version)
        val wantsPhoto = FacePhotoBuilder.wantedStamp(context) != 0L
        if (wantsPhoto) {
            val started = System.currentTimeMillis()
            try {
                val built = withContext(Dispatchers.IO) { FacePhotoBuilder.build(context) }
                lines += tr("Built the face with your photo and validated it (%1\$s s).", (System.currentTimeMillis() - started) / 1000)
                sendBuilt(context, nodeId, built, DataPaths.FACE_STREAM_FORMAT_FORCED)
                lines += tr("Sent it to the watch; the watch reinstalls it now.")
                return lines
            } catch (e: FacePhotoBuilder.BuildFailed) {
                lines += tr("Building the face with your photo failed while %1\$s: %2\$s", e.step, e.message ?: "")
                lines += tr("Sending the face without the photo instead.")
            }
        } else {
            lines += tr("Background is not \"My photo\": sending the face as built.")
        }
        val token = withContext(Dispatchers.IO) {
            context.assets.open(TOKEN_ASSET).use { it.readBytes() }.decodeToString().trim()
        }
        ApkAssets.stream(context, nodeId, DataPaths.FACE_CHANNEL, version, DataPaths.FACE_STREAM_FORMAT_FORCED,
            { context.assets.open(APK_ASSET) }) { out ->
            out.writeLong(0L)
            val tokenBytes = token.toByteArray()
            out.writeInt(tokenBytes.size)
            out.write(tokenBytes)
        }
        lines += tr("Sent it to the watch; the watch reinstalls it now.")
        return lines
    }

    private suspend fun sendBuilt(context: Context, nodeId: String, built: FacePhotoBuilder.Built, format: Int) {
        val version = bundledVersion(context) ?: throw IOException("No watch face bundled in this build")
        try {
            ApkAssets.stream(context, nodeId, DataPaths.FACE_CHANNEL, version, format, { built.apk.inputStream() }) { out ->
                out.writeLong(built.stamp)
                val tokenBytes = built.token.toByteArray()
                out.writeInt(tokenBytes.size)
                out.write(tokenBytes)
            }
        } finally {
            built.apk.delete()
        }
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
