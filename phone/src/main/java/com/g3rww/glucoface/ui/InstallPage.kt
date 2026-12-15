package com.g3rww.glucoface.ui

import android.text.InputType
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.install.AdbDiscovery
import com.g3rww.glucoface.install.WatchInstaller
import com.g3rww.glucoface.shared.i18n.tr
import kotlinx.coroutines.launch

/**
 * Face tab → "Install watch app": the one-time install of the watch app over the watch's
 * Wireless debugging (pair with a code, connect, install). Later updates go over Bluetooth.
 */
class InstallPage(host: MainActivity) : Page(host) {

    private val pairHost = address()
    private val pairPort = port()
    private val code = ui.input("", number = true).apply { hint = "123456" }
    private val connectHost = address()
    private val connectPort = port()
    private val status = ui.text("", 14f, color = Pal.MUTED)
    private lateinit var pairButton: TextView
    private lateinit var installButton: TextView
    private val discovery = AdbDiscovery(host) { s -> host.runOnUiThread { found(s) } }

    init {
        add(header(tr("Install watch app"), tr("Once per watch · over Wi-Fi")) { host.closeOverlay() })

        add(ui.card().apply {
            addView(ui.h2(tr("1 · On the watch")))
            addView(ui.text(
                tr("Settings → About watch → Software → tap Software version 5 times.\nThen Settings → Developer options: turn on ADB debugging and Wireless debugging.\nPhone and watch must be on the same Wi-Fi."),
                14f, color = Pal.MUTED,
            ))
        })

        add(ui.card().apply {
            addView(ui.h2(tr("2 · Pair")))
            addView(ui.text(tr("On the watch: Wireless debugging → Pair new device. The address fills in by itself; type the 6-digit code."), 14f, color = Pal.MUTED))
            addView(ui.row(8).apply {
                addView(ui.field(tr("IP address"), pairHost), ui.weight(2f))
                addView(ui.field(tr("Port"), pairPort), ui.weight(1f))
            })
            addView(ui.field(tr("Pairing code"), code))
            pairButton = ui.primary(tr("Pair")) { pair() }
            addView(pairButton)
        })

        add(ui.card().apply {
            addView(ui.h2(tr("3 · Install")))
            addView(ui.text(tr("The address shown on the watch's Wireless debugging screen (not the pairing one)."), 14f, color = Pal.MUTED))
            addView(ui.row(8).apply {
                addView(ui.field(tr("IP address"), connectHost), ui.weight(2f))
                addView(ui.field(tr("Port"), connectPort), ui.weight(1f))
            })
            installButton = ui.primary(tr("Install watch app")) { install() }
            addView(installButton)
        })

        add(status)
        add(ui.label(tr("Afterwards turn Wireless debugging off on the watch: it uses battery. The watch app then updates itself from this phone."), 12f))
    }

    override fun onShow() {
        discovery.start()
        say(tr("Looking for the watch on the Wi-Fi…"))
    }

    override fun onHide() {
        discovery.stop()
    }

    private fun address() = ui.input("", number = false).apply {
        hint = "192.168.1.20"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
    }

    private fun port() = ui.input("", number = true).apply { hint = "37000" }

    private fun found(s: AdbDiscovery.Service) {
        val (h, p) = if (s.type == AdbDiscovery.PAIRING) pairHost to pairPort else connectHost to connectPort
        h.setText(s.host)
        p.setText(s.port.toString())
        say(if (s.type == AdbDiscovery.PAIRING) tr("Found the watch's pairing screen.") else tr("Found the watch."))
    }

    private fun pair() {
        val h = pairHost.text.toString().trim()
        val p = pairPort.text.toString().toIntOrNull()
        val c = code.text.toString().trim()
        if (h.isEmpty() || p == null || c.length != 6) return say(tr("Fill in the address, port and 6-digit code."))
        pairButton.isEnabled = false
        say(tr("Pairing…"))
        host.lifecycleScope.launch {
            try {
                WatchInstaller.pair(host, h, p, c)
                if (connectHost.text.isNullOrBlank()) connectHost.setText(h)
                say(tr("Paired. Now tap Install watch app."))
            } catch (e: Exception) {
                say(tr("Pairing failed: %1\$s. Check the code is still shown on the watch and try again.", reason(e)))
            } finally {
                pairButton.isEnabled = true
            }
        }
    }

    private fun install(replaceOtherKey: Boolean = false) {
        val h = connectHost.text.toString().trim()
        val p = connectPort.text.toString().toIntOrNull()
        if (h.isEmpty() || p == null) return say(tr("Fill in the watch's address and port."))
        installButton.isEnabled = false
        say(tr("Connecting to the watch…"))
        host.lifecycleScope.launch {
            try {
                WatchInstaller.connect(host, h, p)
                if (replaceOtherKey) {
                    say(tr("Removing the old GlucoFace from the watch…"))
                    WatchInstaller.uninstallWatchApp(host)
                }
                say(tr("Sending the watch app (this takes a minute)…"))
                when (val r = WatchInstaller.installWatchApp(host)) {
                    WatchInstaller.Result.Installed -> {
                        say(tr("Installed. Turn Wireless debugging off on the watch. Next: Face → Update watch now."))
                        host.applySettings(store.settings(), quiet = true) // the new app gets the settings
                    }
                    WatchInstaller.Result.OtherKey -> askToReplace()
                    is WatchInstaller.Result.Failed -> say(tr("Install failed: %1\$s", r.message))
                }
            } catch (e: Exception) {
                say(tr("Couldn't reach the watch: %1\$s. If it asks to allow debugging, allow it and try again; otherwise pair first.", reason(e)))
            } finally {
                WatchInstaller.disconnect(host)
                installButton.isEnabled = true
            }
        }
    }

    private fun askToReplace() {
        say(tr("The watch has a GlucoFace signed with another key."))
        AlertDialog.Builder(host)
            .setTitle(tr("Replace GlucoFace on the watch?"))
            .setMessage(
                tr("The watch has a GlucoFace built with a different key (for example from Android Studio), so it can't be updated. Remove it and install this one? Its settings on the watch are reset; this phone sends them again."),
            )
            .setNegativeButton(tr("Cancel"), null)
            .setPositiveButton(tr("Replace")) { _, _ -> install(replaceOtherKey = true) }
            .show()
    }

    private fun say(text: String) {
        status.text = text
    }

    private fun reason(e: Exception) = e.message ?: e.javaClass.simpleName
}
