package com.g3rww.glucoface.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.g3rww.glucoface.shared.AppVersion
import com.g3rww.glucoface.shared.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates this phone app from the project's GitHub releases (no Play Store).
 *
 * - Checks the latest release at most twice a day, when the app is opened (no background work).
 * - Installs with a PackageInstaller session. Android asks once to allow installs from
 *   GlucoFace, then to confirm. The new phone app carries the new watch app and face, and
 *   updates the watch by itself (sync/AutoUpdater).
 * - Only an APK signed with the same key installs over this one: a build from Android Studio
 *   without the release key can't be updated this way (Android refuses, and we say so).
 */
object PhoneUpdater {

    private const val TAG = "GlucoFacePhoneUpdate"
    const val REPO = "G3RWW/GlucoFace"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"
    private const val LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val CHECK_EVERY_MS = 12 * 60 * 60 * 1000L
    private const val PREFS = "phone_update"

    data class Release(val version: String, val apkUrl: String, val size: Long, val pageUrl: String)

    fun installedVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"

    /**
     * A newer release than the installed app, or null. Uses the last result unless [force] or
     * the last check is over 12 h old. Network errors return the last known result.
     */
    suspend fun newerRelease(context: Context, force: Boolean = false): Release? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val due = force || System.currentTimeMillis() - prefs.getLong("checkedAt", 0L) > CHECK_EVERY_MS
        if (due) {
            try {
                val release = fetchLatest()
                prefs.edit()
                    .putLong("checkedAt", System.currentTimeMillis())
                    .putString("version", release?.version)
                    .putString("apkUrl", release?.apkUrl)
                    .putLong("size", release?.size ?: -1L)
                    .putString("pageUrl", release?.pageUrl)
                    .apply()
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed", e)
                if (force) throw e
            }
        }
        val version = prefs.getString("version", null) ?: return null
        val url = prefs.getString("apkUrl", null) ?: return null
        if (!AppVersion.isNewer(version, installedVersion(context))) return null
        return Release(version, url, prefs.getLong("size", -1L), prefs.getString("pageUrl", RELEASES_PAGE) ?: RELEASES_PAGE)
    }

    private suspend fun fetchLatest(): Release? = withContext(Dispatchers.IO) {
        val conn = (URL(LATEST).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty(tr("Accept"), "application/vnd.github+json")
            setRequestProperty("User-Agent", "GlucoFace-Android")
        }
        try {
            when (conn.responseCode) {
                404 -> return@withContext null // no release published yet
                200 -> Unit
                else -> throw IOException("GitHub answered ${conn.responseCode}")
            }
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                if (asset.getString("name").endsWith("-phone.apk")) {
                    return@withContext Release(
                        version = json.getString("tag_name").removePrefix("v"),
                        apkUrl = asset.getString("browser_download_url"),
                        size = asset.optLong("size", -1L),
                        pageUrl = json.optString("html_url", RELEASES_PAGE),
                    )
                }
            }
            null
        } finally {
            conn.disconnect()
        }
    }

    /** False until the user allows installs from GlucoFace; [openInstallPermission] asks. */
    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /**
     * Streams the release APK straight into an install session, then commits it; Android shows
     * its confirmation (PhoneInstallResultReceiver). [progress] gets 0..1, or -1 if the size is unknown.
     */
    suspend fun downloadAndInstall(context: Context, release: Release, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "GlucoFace-Android")
                }
                try {
                    if (conn.responseCode != 200) throw IOException("Download failed (${conn.responseCode})")
                    val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.size
                    session.openWrite("base.apk", 0, total).use { out ->
                        conn.inputStream.use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var done = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                done += n
                                progress(if (total > 0) done.toFloat() / total else -1f)
                            }
                        }
                        session.fsync(out)
                    }
                } finally {
                    conn.disconnect()
                }
                val result = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    Intent(context, PhoneInstallResultReceiver::class.java),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT, // installer adds the status extras
                )
                session.commit(result.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
    }
}
