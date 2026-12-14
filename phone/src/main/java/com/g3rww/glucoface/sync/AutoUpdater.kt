package com.g3rww.glucoface.sync

import android.content.Context
import android.util.Log
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.ui.VersionInfo
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/**
 * Keeps the watch in step with this phone app: compares what each watch reports (watch app +
 * watch face versions) with what this app carries, and sends whatever is older.
 *
 * Runs when this app was updated, when a watch reports new versions, and from the button.
 * The watch app goes first; once it has restarted and reported its new version, the next run
 * sends the face. A per-watch guard stops repeats if a watch keeps failing to install.
 */
object AutoUpdater {

    private const val TAG = "GlucoFaceAutoUpdate"
    private const val PREFS = "auto_update"
    private const val RETRY_AFTER_MS = 30 * 60 * 1000L

    /** @param manual true from the button: skip the retry guard. Returns one line per watch. */
    suspend fun check(context: Context, manual: Boolean = false): List<String> {
        val bundledApp = WatchAppSender.bundledVersion(context)
        val bundledFace = WatchFaceSender.bundledVersion(context)
        val nodes = Wearable.getCapabilityClient(context)
            .getCapability(DataPaths.WATCH_APP_CAPABILITY, CapabilityClient.FILTER_REACHABLE)
            .await().nodes
        if (nodes.isEmpty()) return listOf("No watch with the GlucoFace watch app is connected.")
        val reports = runCatching { VersionInfo.watches(context) }.getOrDefault(emptyList()).associateBy { it.nodeId }

        return nodes.map { node ->
            val name = node.displayName
            val report = reports[node.id]
            try {
                when {
                    // The watch hasn't reported its versions: either a watch app too old to report
                    // (and to update itself), or its report hasn't synced yet. Send the watch app
                    // anyway; one that can update itself installs it, an older one ignores it.
                    report == null -> when {
                        bundledApp != null && allowed(context, "app", node.id, bundledApp, manual) -> {
                            WatchAppSender.sendTo(context, node.id)
                            "$name: sending watch app v$bundledApp… If the watch still shows the old app after a " +
                                "minute, it is too old to update itself: install it once from Android Studio (wear)."
                        }
                        bundledApp != null -> "$name: watch app v$bundledApp already sent, waiting for the watch."
                        else -> "$name: waiting for the watch to report its versions."
                    }
                    bundledApp != null && report.appVersionCode < bundledApp ->
                        if (allowed(context, "app", node.id, bundledApp, manual)) {
                            WatchAppSender.sendTo(context, node.id)
                            "$name: sending watch app v$bundledApp (has ${report.appVersionCode})…"
                        } else {
                            "$name: watch app update v$bundledApp already sent, waiting for the watch."
                        }
                    bundledFace != null && (report.faceVersion ?: -1L) < bundledFace ->
                        if (allowed(context, "face", node.id, bundledFace, manual)) {
                            WatchFaceSender.sendTo(context, node.id)
                            "$name: sending watch face v$bundledFace…"
                        } else {
                            "$name: watch face v$bundledFace already sent, waiting for the watch."
                        }
                    bundledApp == null ->
                        "$name: watch face v${report.faceVersion} is up to date, but this phone build carries no " +
                            "watch app, so the watch app (${report.appVersionName}) can't be updated. Rebuild the phone app."
                    else -> "$name: up to date (watch app ${report.appVersionName}, watch face v${report.faceVersion})."
                }
            } catch (e: Exception) {
                Log.w(TAG, "Updating $name failed", e)
                "$name: sending failed: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    /** Avoids resending the same version to the same watch more than every 30 min. */
    private fun allowed(context: Context, what: String, nodeId: String, version: Long, manual: Boolean): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "$what:$nodeId"
        val last = prefs.getString(key, null)?.split('@')
        val now = System.currentTimeMillis()
        val recentlySent = last != null && last[0] == version.toString() && now - last[1].toLong() < RETRY_AFTER_MS
        if (recentlySent && !manual) return false
        prefs.edit().putString(key, "$version@$now").apply()
        return true
    }
}
