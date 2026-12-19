package com.g3rww.glucoface.sync

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.g3rww.glucoface.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The photo face build (FacePhotoBuilder, then the send) as an app-wide background job, not tied
 * to the Face screen: leaving the app no longer stops it, and the watch keeps showing the current
 * face until the new one arrives. A newer photo cancels a build still running. If Android ends the
 * app meanwhile, the next update check (UpdateTriggers) builds it, because the wanted photo is saved.
 */
object PhotoBuild {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @Synchronized
    fun start(context: Context) {
        val app = context.applicationContext
        job?.cancel()
        job = scope.launch {
            val message = try {
                AutoUpdater.check(app, manual = true).joinToString("\n")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                app.getString(R.string.face_send_failed, FacePhotoBuilder.describe(e))
            }
            if (message.isNotBlank()) Handler(Looper.getMainLooper()).post {
                Toast.makeText(app, message, Toast.LENGTH_LONG).show()
            }
        }
    }
}
