package com.g3rww.glucoface.facepush

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.wear.watchfacepush.WatchFacePushManagerFactory
import com.g3rww.glucoface.R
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
 * Stream format 1: int format, long versionCode, int tokenLength, byte[token] (UTF-8), APK to EOF.
 * Stream format 2: the same with a long photo stamp after versionCode. A non-zero stamp means
 * the phone built its photo into the face and signed it with its own key (phone FacePhotoBuilder).
 */
object WatchFaceInstaller {

    private const val TAG = "GlucoFaceFacePush"
    private const val SET_ACTIVE = "com.google.wear.permission.SET_PUSHED_WATCH_FACE_AS_ACTIVE"

    suspend fun receiveAndInstall(context: Context, channel: ChannelClient.Channel) {
        val channelClient = Wearable.getChannelClient(context)
        val apk = File(context.cacheDir, "incoming_watchface.apk")
        val message = try {
            val incoming = channelClient.getInputStream(channel).await().use { raw ->
                DataInputStream(BufferedInputStream(raw)).use { input ->
                    val format = input.readInt()
                    require(format in DataPaths.FACE_STREAM_FORMAT..DataPaths.FACE_STREAM_FORMAT_FORCED) {
                        "Unsupported transfer format $format, update both apps"
                    }
                    val version = input.readLong()
                    val photo = if (format != DataPaths.FACE_STREAM_FORMAT) input.readLong() else 0L
                    val token = ByteArray(input.readInt()).also { input.readFully(it) }.decodeToString()
                    apk.outputStream().use { input.copyTo(it) }
                    Incoming(version, photo, token, forced = format == DataPaths.FACE_STREAM_FORMAT_FORCED)
                }
            }
            if (incoming.forced) forceInstall(context, apk, incoming) else install(context, apk, incoming)
        } catch (e: Throwable) {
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
    fun describe(e: Throwable): String {
        val code = runCatching { e.javaClass.getMethod("getErrorCode").invoke(e) }.getOrNull()
        return buildString {
            append(e.javaClass.simpleName)
            if (code != null) append(tr(" (error code ")).append(code).append(')')
            e.message?.let { append(": ").append(it) }
            e.cause?.let { append(tr(" | cause: ")).append(it.javaClass.simpleName).append(": ").append(it.message) }
        }
    }

    private class Incoming(val version: Long, val photo: Long, val token: String, val forced: Boolean = false)

    /**
     * "Force update watch face" from the phone: install this face whatever version the watch
     * has. Same or lower version: remove and add (an update needs a higher version). Answers
     * with each step and the end state, so a face that won't show can be traced.
     */
    private suspend fun forceInstall(context: Context, apk: File, incoming: Incoming): String {
        if (Build.VERSION.SDK_INT < 36) return tr("This watch needs Wear OS 6 for watch face updates.")
        val manager = WatchFacePushManagerFactory.createWatchFacePushManager(context)
        val lines = mutableListOf<String>()
        val state = manager.listWatchFaces()
        val ours = state.installedWatchFaceDetails.firstOrNull { it.packageName == DataPaths.FACE_PACKAGE }
        lines += tr("Watch: received face v%1\$s (%2\$s KB%3\$s).", incoming.version, apk.length() / 1024,
            if (incoming.photo != 0L) tr(", with your photo") else "")
        lines += if (ours == null) tr("Watch: GlucoFace face was not installed; free slots: %1\$s.", state.remainingSlotCount)
        else tr("Watch: had GlucoFace face v%1\$s, active: %2\$s.", ours.versionCode,
            if (runCatching { manager.isWatchFaceActive(DataPaths.FACE_PACKAGE) }.getOrDefault(false)) tr("yes") else tr("no"))
        fun open() = ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY)
        when {
            ours != null && ours.versionCode < incoming.version -> try {
                open().use { manager.updateWatchFace(ours.slotId, it, incoming.token) }
                lines += tr("Watch: updated in place.")
            } catch (e: Exception) {
                lines += tr("Watch: update in place failed (%1\$s), reinstalling.", describe(e))
                lines += reinstall(context, manager, ours.slotId, apk, incoming.token)
            }
            ours != null -> lines += reinstall(context, manager, ours.slotId, apk, incoming.token)
            state.remainingSlotCount > 0 -> {
                open().use { manager.addWatchFace(it, incoming.token) }
                lines += tr("Watch: installed. Long-press the face → + → GlucoFace.")
            }
            else -> {
                val slot = state.installedWatchFaceDetails.first()
                open().use { manager.updateWatchFace(slot.slotId, it, incoming.token) }
                lines += tr("Watch: installed, replacing %1\$s.", slot.packageName)
            }
        }
        WatchInfo.setFacePhoto(context, incoming.photo)
        val after = runCatching { manager.listWatchFaces().installedWatchFaceDetails.firstOrNull { it.packageName == DataPaths.FACE_PACKAGE } }.getOrNull()
        val active = runCatching { manager.isWatchFaceActive(DataPaths.FACE_PACKAGE) }.getOrDefault(false)
        lines += if (after == null) tr("Watch: GlucoFace face is NOT installed now.")
        else tr("Watch: GlucoFace face v%1\$s installed, active: %2\$s.", after.versionCode, if (active) tr("yes") else tr("no"))
        return lines.joinToString("\n")
    }

    private suspend fun install(context: Context, apk: File, incoming: Incoming): String {
        if (Build.VERSION.SDK_INT < 36) return tr("This watch needs Wear OS 6 for watch face updates.")
        val version = incoming.version
        val manager = WatchFacePushManagerFactory.createWatchFacePushManager(context)
        // Slot ids are not stable: always read the current state right before using one.
        val state = manager.listWatchFaces()
        val ours = state.installedWatchFaceDetails.firstOrNull { it.packageName == DataPaths.FACE_PACKAGE }
        val photoNow = WatchInfo.read(context).facePhoto
        Log.i(
            TAG,
            "Installing v$version (${apk.length()} bytes, photo ${incoming.photo}). Free slots: ${state.remainingSlotCount}, installed: " +
                state.installedWatchFaceDetails.joinToString { "${it.packageName} v${it.versionCode}" },
        )

        fun open() = ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY)
        val message = when {
            ours != null && ours.versionCode >= version && incoming.photo == photoNow ->
                return tr("Watch face already up to date (version %1\$s).", ours.versionCode)
            ours != null -> try {
                open().use { manager.updateWatchFace(ours.slotId, it, incoming.token) }
                if (incoming.photo != 0L) tr("Watch face updated with your photo.") else tr("Watch face updated to version %1\$s.", version)
            } catch (e: Exception) {
                // A face signed with another key can't be updated in place: the stock face is
                // signed at build time, a photo face on the phone. Remove it and add the new one.
                Log.w(TAG, "Update failed, reinstalling", e)
                reinstall(context, manager, ours.slotId, apk, incoming.token)
            }
            state.remainingSlotCount > 0 -> {
                open().use { manager.addWatchFace(it, incoming.token) }
                tr("Watch face installed (version %1\$s). Long-press the face → + → GlucoFace.", version)
            }
            else -> {
                // Wear OS 6 gives each app one slot; reuse it.
                val slot = state.installedWatchFaceDetails.first()
                open().use { manager.updateWatchFace(slot.slotId, it, incoming.token) }
                tr("Watch face installed (version %1\$s), replacing %2\$s.", version, slot.packageName)
            }
        }
        WatchInfo.setFacePhoto(context, incoming.photo)
        return message
    }

    /**
     * Removes our face and adds the new one; if that add fails, puts the stock face (in this
     * app's assets) back so the watch is never left without GlucoFace. Makes it the active face
     * again when it was and the watch allows it.
     */
    private suspend fun reinstall(
        context: Context,
        manager: androidx.wear.watchfacepush.WatchFacePushManager,
        slotId: String,
        apk: File,
        token: String,
    ): String {
        val wasActive = runCatching { manager.isWatchFaceActive(DataPaths.FACE_PACKAGE) }.getOrDefault(false)
        manager.removeWatchFace(slotId)
        val added = try {
            ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use { manager.addWatchFace(it, token) }
        } catch (e: Exception) {
            Log.w(TAG, "Adding the new face failed, restoring the stock face", e)
            restoreStockFace(context, manager)
            WatchInfo.setFacePhoto(context, 0L)
            throw e
        }
        val active = wasActive && runCatching {
            context.checkSelfPermission(SET_ACTIVE) == PackageManager.PERMISSION_GRANTED &&
                run { manager.setWatchFaceAsActive(added.slotId); true }
        }.getOrDefault(false)
        return if (active || !wasActive) {
            tr("Watch face reinstalled with its new signature. Complications you changed are back to their defaults.")
        } else {
            tr("Watch face reinstalled with its new signature. Pick it again: long-press the face → GlucoFace. Complications you changed are back to their defaults.")
        }
    }

    private suspend fun restoreStockFace(context: Context, manager: androidx.wear.watchfacepush.WatchFacePushManager) {
        runCatching {
            val stock = File(context.cacheDir, "stock_watchface.apk")
            context.assets.open("default_watchface.apk").use { input -> stock.outputStream().use { input.copyTo(it) } }
            try {
                ParcelFileDescriptor.open(stock, ParcelFileDescriptor.MODE_READ_ONLY).use {
                    manager.addWatchFace(it, context.getString(R.string.default_wf_token))
                }
            } finally {
                stock.delete()
            }
        }.onFailure { Log.w(TAG, "Couldn't restore the stock face", it) }
    }

    private suspend fun reply(context: Context, nodeId: String, message: String) {
        runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(nodeId, DataPaths.FACE_RESULT, message.toByteArray())
                .await()
        }.onFailure { Log.w(TAG, "Could not report result to phone: $message", it) }
    }
}
