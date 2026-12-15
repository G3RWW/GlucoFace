package com.g3rww.glucoface.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.sync.WatchCommands
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * First launch: until a GlucoFace watch app has reported to this phone, offer to set up the
 * watch. "Later" hides it for this run only; it comes back next time until a watch reports.
 */
object FirstLaunchSheet {

    private var shownThisRun = false

    fun maybeShow(host: MainActivity) {
        if (shownThisRun) return
        host.lifecycleScope.launch {
            delay(1200) // let the app settle (and a watch that is already set up report)
            if (shownThisRun || host.isFinishing) return@launch
            val watches = runCatching { VersionInfo.watches(host) }.getOrDefault(emptyList())
            if (watches.isNotEmpty()) return@launch
            shownThisRun = true
            show(host)
        }
    }

    private fun show(host: MainActivity) {
        val ui = host.ui
        val sheet = BottomSheetDialog(host)
        val body = ui.column(14).apply {
            setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(32))
            background = ui.box(Pal.LINE, Pal.BG)
            addView(View(host).apply { background = DotIcon("face", Pal.ACCENT, ui.dp(36)) },
                LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(ui.title(tr("Pair your watch")))
            addView(ui.text(
                tr("GlucoFace needs its small watch app on your Galaxy Watch. Install it once over Wi-Fi; after that this phone keeps the watch app and face up to date by itself."),
                15f, color = Pal.MUTED,
            ))
            addView(ui.primary(tr("Set up my watch"), "face") {
                sheet.dismiss()
                host.openOverlay(InstallPage(host))
            })
            addView(ui.outline(tr("It's already on my watch")) {
                sheet.dismiss()
                host.lifecycleScope.launch {
                    val n = runCatching { WatchCommands.send(host, DataPaths.CMD_SYNC) }.getOrDefault(0)
                    host.toast(
                        if (n > 0) tr("Found it. Your watch is reporting in.")
                        else tr("No watch with GlucoFace answered. Check Bluetooth, or tap Set up my watch."),
                    )
                }
            })
            addView(ui.text(tr("Later"), 14f, ui.sansBold, Pal.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(8), 0, ui.dp(8))
                isClickable = true
                setOnClickListener { sheet.dismiss() }
            })
        }
        sheet.setContentView(body)
        sheet.show()
    }
}
