package com.g3rww.glucoface.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/** Result of an app self-update install session. */
class AppInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android wants a confirmation (first update, or allow "install unknown apps").
                // Works when the status screen is open; otherwise the update stays pending there.
                val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val shown = confirm != null && runCatching { context.startActivity(confirm) }.isSuccess
                if (!shown) {
                    Status.send(context, "Open GlucoFace on the watch and tap \"Install update\" to confirm.")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // the new version reports itself (PackageReplacedReceiver)
            else -> {
                val reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "unknown error"
                AppUpdater.clearPending(context)
                val signedDifferently = "signature" in reason.lowercase() || "INCOMPATIBLE" in reason
                Status.send(
                    context,
                    if (signedDifferently) {
                        "Watch app update refused: it is signed with a different key than the GlucoFace app on the " +
                            "watch (for example a build from another PC, or the switch to official releases). " +
                            "Uninstall GlucoFace on the watch once, then install the watch app again."
                    } else {
                        "Watch app update failed: $reason"
                    },
                )
            }
        }
    }
}
