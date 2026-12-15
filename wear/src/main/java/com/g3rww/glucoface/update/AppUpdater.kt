package com.g3rww.glucoface.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.util.Log
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.i18n.tr
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File

/**
 * Lets the watch app update itself from an APK the phone app carries, without the Play Store.
 *
 * - The first update needs the user once: Android asks to allow installs from GlucoFace and to
 *   confirm. That prompt can only appear while the app is open, so the APK is kept as a pending
 *   update and the status screen shows "Install update".
 * - Once GlucoFace has installed itself, it is its own installer of record and later updates run
 *   silently in the background (Android 12+ USER_ACTION_NOT_REQUIRED).
 */
object AppUpdater {

    private const val TAG = "GlucoFaceUpdate"
    private const val PREFS = "app_update"
    private const val KEY_PENDING_VERSION = "pendingVersion"

    private fun pendingFile(context: Context) = File(context.filesDir, "update/glucoface_wear.apk")

    fun installedVersion(context: Context): Long =
        context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0)).longVersionCode

    /** Version of a downloaded update waiting to be installed, or null. */
    fun pendingVersion(context: Context): Long? {
        val version = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_PENDING_VERSION, -1L)
        return version.takeIf { it > installedVersion(context) && pendingFile(context).exists() }
    }

    fun clearPending(context: Context) {
        pendingFile(context).delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_PENDING_VERSION).apply()
    }

    /** True once GlucoFace installed itself: Android then allows updates without asking. */
    private fun canUpdateSilently(context: Context): Boolean {
        val pm = context.packageManager
        val installer = runCatching { pm.getInstallSourceInfo(context.packageName).installingPackageName }.getOrNull()
        return installer == context.packageName && pm.canRequestPackageInstalls()
    }

    suspend fun receive(context: Context, channel: ChannelClient.Channel) {
        val channelClient = Wearable.getChannelClient(context)
        val file = pendingFile(context).apply { parentFile?.mkdirs() }
        val message = try {
            val version = channelClient.getInputStream(channel).await().use { raw ->
                DataInputStream(BufferedInputStream(raw)).use { input ->
                    val format = input.readInt()
                    require(format == DataPaths.FACE_STREAM_FORMAT) { "Unsupported transfer format $format, update both apps" }
                    val version = input.readLong()
                    file.outputStream().use { input.copyTo(it) }
                    version
                }
            }
            val current = installedVersion(context)
            when {
                version <= current -> {
                    file.delete()
                    tr("Watch app already up to date (version %1\$s).", current)
                }
                else -> {
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putLong(KEY_PENDING_VERSION, version).apply()
                    if (canUpdateSilently(context)) {
                        install(context)
                        tr("Updating watch app to version %1\$s…", version)
                    } else {
                        tr("Watch app update (version %1\$s) is on the watch. Open GlucoFace on the watch and tap \"Install update\" (needed once).", version)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Receiving watch app update failed", e)
            file.delete()
            tr("Watch app update failed: %1\$s", e.message ?: e.javaClass.simpleName)
        } finally {
            runCatching { channelClient.close(channel).await() }
        }
        Status.send(context, message, channel.nodeId)
    }

    /**
     * Installs the pending APK with a PackageInstaller session. Called in the background when a
     * silent update is allowed, or from the status screen (which can show Android's prompts).
     */
    fun install(context: Context) {
        val file = pendingFile(context)
        if (!file.exists()) return
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val result = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, AppInstallResultReceiver::class.java),
                // Mutable: the installer adds the status extras.
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            session.commit(result.intentSender)
        }
        Log.i(TAG, "Committed install session $sessionId (${file.length()} bytes)")
    }
}
