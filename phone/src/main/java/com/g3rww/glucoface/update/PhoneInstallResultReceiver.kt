package com.g3rww.glucoface.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast

/** Outcome of a phone app self-update (PhoneUpdater). */
class PhoneInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (confirm != null) runCatching { context.startActivity(confirm) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // the app restarts as the new version
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit // the user said no
            else -> {
                val reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "unknown error"
                val text = if ("signature" in reason.lowercase() || "INCOMPATIBLE" in reason) {
                    "Update refused: this GlucoFace was built with a different key than the release. " +
                        "Uninstall it once and install the release APK from GitHub."
                } else {
                    "Update failed: $reason"
                }
                Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            }
        }
    }
}
