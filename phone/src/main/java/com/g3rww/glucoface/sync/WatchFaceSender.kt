package com.g3rww.glucoface.sync

import android.content.Context
import com.g3rww.glucoface.shared.DataPaths
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/**
 * Sends the watch face bundled in this app (validated at build time, see buildSrc) to the
 * GlucoFace watch app, which installs or updates it with Watch Face Push. No Play Store and
 * no watch debugging needed: updating the phone app is enough to update the face.
 */
object WatchFaceSender {

    private const val APK_ASSET = "glucoface_watchface.apk"
    private const val TOKEN_ASSET = "glucoface_watchface_token.txt"

    /** versionCode of the bundled face, or null if this build carries none. */
    suspend fun bundledVersion(context: Context): Long? = withContext(Dispatchers.IO) {
        val copy = File(context.cacheDir, "bundled_watchface.apk")
        try {
            context.assets.open(APK_ASSET).use { input -> copy.outputStream().use { input.copyTo(it) } }
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(copy.path, 0)?.longVersionCode
        } catch (e: IOException) {
            null
        } finally {
            copy.delete()
        }
    }

    /**
     * Streams the face to every reachable watch that has the GlucoFace watch app.
     * Returns the names of those watches (empty = none reachable). Each watch answers with a
     * DataPaths.FACE_RESULT message.
     */
    suspend fun send(context: Context): List<String> = withContext(Dispatchers.IO) {
        val version = bundledVersion(context) ?: throw IOException("No watch face bundled in this build")
        val token = context.assets.open(TOKEN_ASSET).use { it.readBytes() }.decodeToString().trim()
        val nodes = Wearable.getCapabilityClient(context)
            .getCapability(DataPaths.WATCH_APP_CAPABILITY, CapabilityClient.FILTER_REACHABLE)
            .await().nodes
        val channelClient = Wearable.getChannelClient(context)
        for (node in nodes) {
            val channel = channelClient.openChannel(node.id, DataPaths.FACE_CHANNEL).await()
            try {
                channelClient.getOutputStream(channel).await().use { raw ->
                    DataOutputStream(BufferedOutputStream(raw)).use { out ->
                        out.writeInt(DataPaths.FACE_STREAM_FORMAT)
                        out.writeLong(version)
                        val tokenBytes = token.toByteArray()
                        out.writeInt(tokenBytes.size)
                        out.write(tokenBytes)
                        context.assets.open(APK_ASSET).use { it.copyTo(out) }
                    }
                }
                // The watch closes the channel once it has read everything.
            } catch (e: Exception) {
                runCatching { channelClient.close(channel).await() }
                throw e
            }
        }
        nodes.map { it.displayName }
    }
}
