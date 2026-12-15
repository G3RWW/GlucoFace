package com.g3rww.glucoface.facepush

import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.wear.watchfacepush.WatchFacePushManagerFactory
import com.g3rww.glucoface.data.WatchInfo
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.i18n.tr
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File

/**
 * Receives the watch face APK streamed by the phone app and installs or updates it with the
 * Watch Face Push API (Wear OS 6+). The outcome goes back to the phone as a short message.
 *
 * Stream format (DataPaths.FACE_STREAM_FORMAT = 1):
 *   int format, long versionCode, int tokenLength, byte[token] (UTF-8), then APK bytes to EOF.
 */
object WatchFaceInstaller {

    private const val TAG = "GlucoFaceFacePush"

    suspend fun receiveAndInstall(context: Context, channel: ChannelClient.Channel) {
        val channelClient = Wearable.getChannelClient(context)
        val apk = File(context.cacheDir, "incoming_watchface.apk")
        val message = try {
            val (version, token) = channelClient.getInputStream(channel).await().use { raw ->
                DataInputStream(BufferedInputStream(raw)).use { input ->
                    val format = input.readInt()
                    require(format == DataPaths.FACE_STREAM_FORMAT) { "Unsupported transfer format $format, update both apps" }
                    val version = input.readLong()
                    val token = ByteArray(input.readInt()).also { input.readFully(it) }.decodeToString()
                    apk.outputStream().use { input.copyTo(it) }
                    version to token
                }
            }
            install(context, apk, token, version)
        } catch (e: Exception) {
            Log.w(TAG, "Watch face install failed", e)
            tr("Watch face install failed: %1\$s", describe(e))
        } finally {
            apk.delete()
            runCatching { channelClient.close(channel).await() }
        }
        runCatching { WatchInfo.publish(context) }
        reply(context, channel.nodeId, message)
    }

    /**
     * Exception class, error code and cause, so "an error occurred" becomes something actionable.
     * The error code is read reflectively because its accessor differs between library versions.
     */
    private fun describe(e: Throwable): String {
        val code = runCatching { e.javaClass.getMethod("getErrorCode").invoke(e) }.getOrNull()
        return buildString {
            append(e.javaClass.simpleName)
            if (code != null) append(tr(" (error code ")).append(code).append(')')
            e.message?.let { append(": ").append(it) }
            e.cause?.let { append(tr(" | cause: ")).append(it.javaClass.simpleName).append(": ").append(it.message) }
        }
    }

    private suspend fun install(context: Context, apk: File, token: String, version: Long): String {
        if (Build.VERSION.SDK_INT < 36) return tr("This watch needs Wear OS 6 for watch face updates.")
        val manager = WatchFacePushManagerFactory.createWatchFacePushManager(context)
        // Slot ids are not stable: always read the current state right before using one.
        val state = manager.listWatchFaces()
        val ours = state.installedWatchFaceDetails.firstOrNull { it.packageName == DataPaths.FACE_PACKAGE }
        Log.i(
            TAG,
            tr("Installing v%1\$s (%2\$s bytes). Free slots: %3\$s, installed: ", version, apk.length(), state.remainingSlotCount) +
                state.installedWatchFaceDetails.joinToString { "${it.packageName} v${it.versionCode}" },
        )

        ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            return when {
                ours != null && ours.versionCode.toLong() >= version ->
                    tr("Watch face already up to date (version %1\$s).", ours.versionCode)
                ours != null -> {
                    manager.updateWatchFace(ours.slotId, fd, token)
                    tr("Watch face updated to version %1\$s.", version)
                }
                state.remainingSlotCount > 0 -> {
                    manager.addWatchFace(fd, token)
                    tr("Watch face installed (version %1\$s). Long-press the face → + → GlucoFace.", version)
                }
                else -> {
                    // Wear OS 6 gives each app one slot; reuse it.
                    val slot = state.installedWatchFaceDetails.first()
                    manager.updateWatchFace(slot.slotId, fd, token)
                    tr("Watch face installed (version %1\$s), replacing %2\$s.", version, slot.packageName)
                }
            }
        }
    }

    private suspend fun reply(context: Context, nodeId: String, message: String) {
        runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(nodeId, DataPaths.FACE_RESULT, message.toByteArray())
                .await()
        }.onFailure { Log.w(TAG, "Could not report result to phone: $message", it) }
    }
}
