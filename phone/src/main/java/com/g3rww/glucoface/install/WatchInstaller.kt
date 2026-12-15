package com.g3rww.glucoface.install

import android.content.Context
import com.g3rww.glucoface.shared.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * First install of the watch app, done by the phone app over the watch's Wireless debugging:
 * the same thing `adb pair`, `adb connect` and `adb install` do from a PC.
 *
 * After this one install the watch app updates itself from the phone (sync/AutoUpdater), so the
 * user can (and should) turn Wireless debugging off again.
 */
object WatchInstaller {

    const val WATCH_PACKAGE = "com.g3rww.glucoface"
    private const val APK_ASSET = "glucoface_wear.apk"

    sealed class Result {
        data object Installed : Result()
        /** The watch has GlucoFace signed with another key; it must be uninstalled first. */
        data object OtherKey : Result()
        data class Failed(val message: String) : Result()
    }

    /** Pairs with the code from the watch's "Pair new device" screen. */
    suspend fun pair(context: Context, host: String, port: Int, code: String) = withContext(Dispatchers.IO) {
        WatchAdb.get(context).pair(host, port, code.trim())
    }

    /** Connects to the watch's Wireless debugging port (not the pairing port). */
    suspend fun connect(context: Context, host: String, port: Int) = withContext(Dispatchers.IO) {
        val adb = WatchAdb.get(context)
        runCatching { adb.disconnect() }
        if (!adb.connect(host, port) && !adb.isConnected) throw IOException("The watch didn't accept the connection")
    }

    /** Installs the watch app this phone app carries; call after [connect]. */
    suspend fun installWatchApp(context: Context): Result = withContext(Dispatchers.IO) {
        val apk = File(context.cacheDir, "install_$APK_ASSET")
        try {
            context.assets.open(APK_ASSET).use { input -> apk.outputStream().use { input.copyTo(it) } }
        } catch (e: IOException) {
            return@withContext Result.Failed(tr("This phone app carries no watch app"))
        }
        try {
            val output = install(context, apk)
            when {
                "Success" in output -> Result.Installed
                "INSTALL_FAILED_UPDATE_INCOMPATIBLE" in output || "signatures do not match" in output -> Result.OtherKey
                else -> Result.Failed(output.trim().ifEmpty { tr("No answer from the watch") })
            }
        } finally {
            apk.delete()
        }
    }

    /** Removes GlucoFace from the watch (its settings and pushed face go with it). */
    suspend fun uninstallWatchApp(context: Context): Boolean = withContext(Dispatchers.IO) {
        "Success" in exec(context, "cmd package uninstall $WATCH_PACKAGE")
    }

    suspend fun disconnect(context: Context) = withContext(Dispatchers.IO) {
        runCatching { WatchAdb.get(context).disconnect() }
    }

    /** `pm install` reading the APK from stdin, like `adb install` does with exec:. */
    private fun install(context: Context, apk: File): String {
        val stream = WatchAdb.get(context).openStream("exec:cmd package install -r -S ${apk.length()}")
        stream.use { s ->
            s.openOutputStream().let { out ->
                apk.inputStream().use { it.copyTo(out, 64 * 1024) }
                out.flush()
            }
            return s.openInputStream().bufferedReader().readText()
        }
    }

    private fun exec(context: Context, command: String): String =
        WatchAdb.get(context).openStream("exec:$command").use { it.openInputStream().bufferedReader().readText() }
}
