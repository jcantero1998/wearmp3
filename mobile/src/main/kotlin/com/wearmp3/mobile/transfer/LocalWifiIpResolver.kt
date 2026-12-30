package com.wearmp3.mobile.transfer

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface

object LocalWifiIpResolver {
    fun resolveLocalWifiIpv4(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            @Suppress("DEPRECATION")
            for (network in cm.allNetworks) {
                val capabilities = cm.getNetworkCapabilities(network) ?: continue
                if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
                val linkProperties = cm.getLinkProperties(network) ?: continue
                val ipv4 = linkProperties.linkAddresses
                    .mapNotNull { it.address as? Inet4Address }
                    .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                if (ipv4 != null) {
                    return ipv4.hostAddress
                }
            }
        }

        // Fallback: enumerate interfaces directly (handles hotspots or OEM quirks).
        return runCatching {
            val candidates = NetworkInterface.getNetworkInterfaces()
                ?.toList()
                .orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { iface ->
                    iface.inetAddresses.toList()
                        .filterIsInstance<Inet4Address>()
                        .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                        .map { iface.name.lowercase() to it }
                }

            val preferred = candidates.firstOrNull { (name, addr) ->
                name.startsWith("wlan") && addr.isSiteLocalAddress
            } ?: candidates.firstOrNull { (_, addr) ->
                addr.isSiteLocalAddress
            } ?: candidates.firstOrNull()

            preferred?.second?.hostAddress
        }.getOrNull()
    }
}
