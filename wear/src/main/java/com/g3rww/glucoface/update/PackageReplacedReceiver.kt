package com.g3rww.glucoface.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.g3rww.glucoface.data.FaceCatchUp
import com.g3rww.glucoface.data.WatchInfo
import com.g3rww.glucoface.shared.i18n.tr

/** Runs in the new version right after an update: clean up and report the new version. */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        AppUpdater.clearPending(context)
        WatchInfo.publish(context)
        FaceCatchUp.runInBackground(context)
        Status.send(context, tr("Watch app updated to version %1\$s.", AppUpdater.installedVersion(context)))
    }
}
