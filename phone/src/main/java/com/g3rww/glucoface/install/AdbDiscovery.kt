package com.g3rww.glucoface.install

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.net.NetworkInterface

/**
 * Finds a watch's Wireless debugging services on the Wi-Fi (mDNS), so the user doesn't have to
 * type IP addresses and ports:
 *   _adb-tls-pairing._tcp  only while the watch shows "Pair new device" (the code screen)
 *   _adb-tls-connect._tcp  while Wireless debugging is on
 * Services on this phone itself (if its own Wireless debugging is on) are ignored.
 */
class AdbDiscovery(context: Context, private val onFound: (Service) -> Unit) {

    data class Service(val type: String, val host: String, val port: Int)

    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()

    /** Safe to call again while running (e.g. from onResume). */
    fun start() {
        if (listeners.isNotEmpty()) return
        for (type in listOf(PAIRING, CONNECT)) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onServiceLost(info: NsdServiceInfo) {}
                override fun onServiceFound(info: NsdServiceInfo) = resolve(info, type)
            }
            listeners += listener
            runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
        }
    }

    fun stop() {
        for (l in listeners) runCatching { nsd.stopServiceDiscovery(l) }
        listeners.clear()
    }

    @Suppress("DEPRECATION") // resolveService still works; its replacement needs API 34
    private fun resolve(info: NsdServiceInfo, type: String) {
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceResolved(resolved: NsdServiceInfo) {
                val host = resolved.host?.hostAddress ?: return
                if (host in localAddresses()) return
                onFound(Service(type, host, resolved.port))
            }
        })
    }

    private fun localAddresses(): Set<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.mapNotNull { it.hostAddress }.toSet()
    }.getOrDefault(emptySet())

    companion object {
        const val PAIRING = "_adb-tls-pairing._tcp"
        const val CONNECT = "_adb-tls-connect._tcp"
    }
}
