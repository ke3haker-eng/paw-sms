package com.paw.sms.bridge

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkAddressHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /**
     * Returns the local Wi-Fi IPv4 address if connected to Wi-Fi, or loopback 127.0.0.1
     * so ADB USB port forwarding still works offline/without Wi-Fi.
     * Never returns a cellular/public IP address.
     */
    fun getLocalBindAddress(): InetAddress {
        val wifiIp = findWifiIpv4Address()
        if (wifiIp != null) return wifiIp
        return InetAddress.getByName("127.0.0.1")
    }

    fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun isAllowedClientAddress(address: InetAddress): Boolean {
        return address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress
    }

    private fun findWifiIpv4Address(): InetAddress? {
        if (!isWifiConnected()) return null
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            interfaces
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .filter { iface ->
                    val n = iface.name.lowercase()
                    n.startsWith("wlan") || n.startsWith("wifi") || n.startsWith("eth")
                }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress && !it.isLoopbackAddress }
        } catch (_: Exception) {
            null
        }
    }
}
