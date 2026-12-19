package com.g3rww.glucoface.sync

import android.content.Context
import android.util.Log
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.UpdatePlan
import com.g3rww.glucoface.shared.i18n.tr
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
        if (nodes.isEmpty()) return listOf(tr("No watch with the GlucoFace watch app is connected."))
        val photo = FacePhotoBuilder.wantedStamp(context)
        val reports = runCatching { VersionInfo.watches(context) }.getOrDefault(emptyList()).associateBy { it.nodeId }

        return nodes.map { node ->
            val name = node.displayName
            val report = reports[node.id]
            val watch = report?.let { UpdatePlan.WatchVersions(it.appVersionCode, it.faceVersion, it.facePhoto) }
            try {
                when (UpdatePlan.next(bundledApp, bundledFace, watch, photo)) {
                    UpdatePlan.Step.SEND_APP -> {
                        // A watch that never reported is also asked to report, so the next check knows.
                        if (report == null) askToReport(context, node.id)
                        val has = report?.let { tr("has %1\$s", it.appVersionName) } ?: tr("hasn't reported its version")
                        if (allowed(context, "app", node.id, bundledApp!!.toString(), manual)) {
                            WatchAppSender.sendTo(context, node.id)
                            tr("%1\$s: sending watch app v%2\$s (%3\$s)…", name, bundledApp, has) + if (report == null) {
                                tr(" If the watch still shows the old app after a minute, that app is too old to update itself: install the watch app once (README, \"First install\").")
                            } else ""
                        } else {
                            tr("%1\$s: watch app v%2\$s already sent (%3\$s), waiting for the watch.", name, bundledApp, has)
                        }
                    }
                    UpdatePlan.Step.SEND_FACE ->
                        if (allowed(context, "face", node.id, "$bundledFace/$photo", manual)) {
                            if (WatchFaceSender.sendTo(context, node.id, report?.facePhoto)) {
                                tr("%1\$s: sending the watch face with your photo…", name)
                            } else {
                                tr("%1\$s: sending watch face v%2\$s…", name, bundledFace)
                            }
                        } else {
                            tr("%1\$s: watch face v%2\$s already sent, waiting for the watch.", name, bundledFace)
                        }
                    UpdatePlan.Step.WAIT_FOR_REPORT -> {
                        askToReport(context, node.id)
                        tr("%1\$s: asked the watch for its versions; try again in a minute.", name)
                    }
                    UpdatePlan.Step.NO_APP_BUNDLED ->
                        tr("%1\$s: watch face v%2\$s is up to date, but this phone build carries no watch app, so the watch app (%3\$s) can't be updated.", name, report?.faceVersion, report?.appVersionName)
                    UpdatePlan.Step.UP_TO_DATE ->
                        tr("%1\$s: up to date (watch app %2\$s, watch face v%3\$s).", name, report?.appVersionName, report?.faceVersion)
                }
            } catch (e: Throwable) {
                // Errors too (out of memory, a class the build left out): never close the app.
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "Updating $name failed", e)
                tr("%1\$s: sending failed: %2\$s", name, FacePhotoBuilder.describe(e))
            }
        }
    }

    /**
     * "Force update watch face": rebuild and resend the face to every connected watch, even when
     * it reports the same version. A watch app too old to take a forced face gets the watch app
     * first. Returns the phone's report, step by step; each watch answers with its own.
     */
    suspend fun forceFace(context: Context): List<String> {
        val nodes = Wearable.getCapabilityClient(context)
            .getCapability(DataPaths.WATCH_APP_CAPABILITY, CapabilityClient.FILTER_REACHABLE)
            .await().nodes
        if (nodes.isEmpty()) return listOf(tr("No watch with the GlucoFace watch app is connected."))
        val bundledApp = WatchAppSender.bundledVersion(context)
        val reports = runCatching { VersionInfo.watches(context) }.getOrDefault(emptyList()).associateBy { it.nodeId }
        val lines = mutableListOf<String>()
        for (node in nodes) {
            val report = reports[node.id]
            lines += "— ${node.displayName}"
            lines += report?.let {
                tr("Watch reports: watch app %1\$s, face %2\$s, photo %3\$s.", it.appVersionName,
                    it.faceVersion?.let { v -> "v$v" } ?: tr("not installed"),
                    if ((it.facePhoto ?: 0L) != 0L) tr("yes") else tr("no"))
            } ?: tr("The watch hasn't reported its versions yet.")
            try {
                if (report != null && bundledApp != null && report.appVersionCode < FORCE_NEEDS_APP && report.appVersionCode < bundledApp) {
                    WatchAppSender.sendTo(context, node.id)
                    lines += tr("Its watch app is too old for a forced face: sending watch app v%1\$s first. Press Force update again once it has updated (about a minute).", bundledApp)
                    continue
                }
                lines += WatchFaceSender.forceTo(context, node.id)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "Forced face update for ${node.displayName} failed", e)
                lines += tr("Sending failed: %1\$s", FacePhotoBuilder.describe(e))
            }
        }
        return lines
    }

    /** First watch app version that understands DataPaths.FACE_STREAM_FORMAT_FORCED (2.9). */
    private const val FORCE_NEEDS_APP = 31L

    /** The watch answers "sync" by publishing its versions (DataLayerListenerService). */
    private suspend fun askToReport(context: Context, nodeId: String) {
        runCatching {
            Wearable.getMessageClient(context).sendMessage(nodeId, DataPaths.COMMAND, DataPaths.CMD_SYNC.encodeToByteArray()).await()
        }
    }

    /** Avoids resending the same version to the same watch more than every 30 min. */
    private fun allowed(context: Context, what: String, nodeId: String, version: String, manual: Boolean): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "$what:$nodeId"
        val last = prefs.getString(key, null)?.split('@')
        val now = System.currentTimeMillis()
        val recentlySent = last != null && last[0] == version && now - last[1].toLong() < RETRY_AFTER_MS
        if (recentlySent && !manual) return false
        prefs.edit().putString(key, "$version@$now").apply()
        return true
    }
}
