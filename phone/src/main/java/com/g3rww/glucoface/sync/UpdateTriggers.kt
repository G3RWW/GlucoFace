package com.g3rww.glucoface.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.ui.VersionInfo
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** This phone app was just updated: bring the watch up to date too. */
class AppUpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AutoUpdater.check(context.applicationContext).forEach { Log.i("GlucoFaceAutoUpdate", it) }
                // Re-send the look in the current code layout (and the photo, if used).
                runCatching { WearSync.resendFace(context.applicationContext) }
            } catch (e: Exception) {
                Log.w("GlucoFaceAutoUpdate", "Auto update check failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * A watch reported new versions (it was updated, or the GlucoFace app was opened on it):
 * continue with whatever is still older, e.g. the face after the watch app.
 */
class WatchInfoListenerService : WearableListenerService() {
    override fun onDataChanged(dataEvents: DataEventBuffer) {
        // Listener callbacks run on a background thread; blocking keeps the service alive.
        runBlocking {
            runCatching { AutoUpdater.check(applicationContext) }
                .onSuccess { lines -> lines.forEach { Log.i("GlucoFaceAutoUpdate", it) } }
                .onFailure { Log.w("GlucoFaceAutoUpdate", "Auto update check failed", it) }
            runCatching { sendPhotoIfMissing() }.onFailure { Log.w("GlucoFace", "Photo resend failed", it) }
        }
    }

    /** A watch says it has no background photo while the style uses one: send it again. */
    private suspend fun sendPhotoIfMissing() {
        val store = PrefsStore(applicationContext)
        if (store.faceStyle().background != FaceStyle.BACKGROUND_PHOTO) return
        if (WearSync.photoFile(applicationContext).length() <= 0) return
        val watches = VersionInfo.watches(applicationContext)
        if (watches.any { !it.hasPhoto && it.appVersionCode >= PHOTO_REPORT_SINCE }) {
            WearSync.resendFace(applicationContext)
        }
    }

    private companion object {
        /** First watch app that reports whether it has the photo (older ones never say). */
        const val PHOTO_REPORT_SINCE = 21L
    }
}
