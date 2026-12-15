package com.g3rww.glucoface.sync

import android.content.Context
import com.g3rww.glucoface.shared.DataPaths
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/** APKs bundled in this app's assets (the watch app and the watch face) and how they are sent. */
object ApkAssets {

    /**
     * versionCode of a bundled APK, or null if this build doesn't carry it. Reads the
     * "<name>.version" file the build writes next to the APK, else parses the APK itself.
     */
    suspend fun versionOf(context: Context, asset: String): Long? = withContext(Dispatchers.IO) {
        if (!exists(context, asset)) return@withContext null
        runCatching {
            context.assets.open(asset.removeSuffix(".apk") + ".version").bufferedReader().use { it.readText().trim().toLong() }
        }.getOrNull()?.let { return@withContext it }
        val copy = File(context.cacheDir, "probe_$asset")
        try {
            context.assets.open(asset).use { input -> copy.outputStream().use { input.copyTo(it) } }
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(copy.path, 0)?.longVersionCode
        } catch (e: IOException) {
            null
        } finally {
            copy.delete()
        }
    }

    private fun exists(context: Context, asset: String): Boolean =
        runCatching { context.assets.open(asset).close() }.isSuccess

    /**
     * Streams [asset] to one watch over a Data Layer channel:
     * int format, long versionCode, [header] (optional extra fields), then the APK bytes.
     * The watch closes the channel once it has read everything.
     */
    suspend fun stream(
        context: Context,
        nodeId: String,
        path: String,
        asset: String,
        version: Long,
        header: (DataOutputStream) -> Unit = {},
    ): Unit = stream(context, nodeId, path, version, DataPaths.FACE_STREAM_FORMAT, { context.assets.open(asset) }, header)

    /** Like the asset version, for an APK built on the phone; [format] goes first. */
    suspend fun stream(
        context: Context,
        nodeId: String,
        path: String,
        version: Long,
        format: Int,
        source: () -> java.io.InputStream,
        header: (DataOutputStream) -> Unit = {},
    ): Unit = withContext(Dispatchers.IO) {
        val channelClient = Wearable.getChannelClient(context)
        val channel = channelClient.openChannel(nodeId, path).await()
        try {
            channelClient.getOutputStream(channel).await().use { raw ->
                DataOutputStream(BufferedOutputStream(raw)).use { out ->
                    out.writeInt(format)
                    out.writeLong(version)
                    header(out)
                    source().use { it.copyTo(out) }
                }
            }
        } catch (e: Exception) {
            runCatching { channelClient.close(channel).await() }
            throw e
        }
        Unit
    }
}
