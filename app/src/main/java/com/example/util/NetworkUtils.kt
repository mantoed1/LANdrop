package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.model.LocalNetworkInfo
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

    private data class CandidateAddress(
        val ip: String,
        val ifaceName: String,
        val priority: Int,
        val isHotspot: Boolean
    )

    fun inspectLocalNetwork(context: Context): LocalNetworkInfo {
        val candidates = mutableListOf<CandidateAddress>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.orEmpty().lowercase()
                if (name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("rmnet") ||
                    name.startsWith("ccmni") || name.startsWith("dummy")
                ) {
                    continue
                }
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val isPrivate = addr.isSiteLocalAddress ||
                            ip.startsWith("192.168.") ||
                            ip.startsWith("10.") ||
                            ip.startsWith("172.")
                        if (!isPrivate) continue
                        val isHotspot = name.startsWith("ap") ||
                            name.startsWith("swlan") ||
                            name.contains("softap") ||
                            ip.startsWith("192.168.43.") ||
                            ip.startsWith("192.168.137.")
                        val priority = when {
                            name.startsWith("wlan") -> 1
                            isHotspot -> 2
                            name.startsWith("eth") -> 3
                            name.startsWith("en") -> 4
                            else -> 5
                        }
                        candidates.add(CandidateAddress(ip, iface.name, priority, isHotspot))
                    }
                }
            }
        }

        val sorted = candidates.sortedBy { it.priority }
        val primary = sorted.firstOrNull()

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeCaps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val hasWifiTransport = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasEthernetTransport = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true

        val label = when {
            primary == null -> "Tidak terhubung Wi-Fi / Hotspot"
            primary.isHotspot -> "Mobile Hotspot (${primary.ifaceName})"
            hasWifiTransport || primary.ifaceName.startsWith("wlan", true) -> "Wi-Fi Lokal (${primary.ifaceName})"
            hasEthernetTransport || primary.ifaceName.startsWith("eth", true) -> "LAN Ethernet (${primary.ifaceName})"
            else -> "Jaringan Lokal (${primary.ifaceName})"
        }

        return LocalNetworkInfo(
            primaryIp = primary?.ip,
            allIps = sorted.map { it.ip }.distinct(),
            interfaceLabel = label,
            isHotspot = primary?.isHotspot == true,
            isConnectedToLan = primary != null
        )
    }

    fun findBestMulticastInterface(): NetworkInterface? {
        return runCatching {
            val all = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            all.filter { iface ->
                iface.isUp && !iface.isLoopback && iface.supportsMulticast() &&
                    !iface.name.startsWith("rmnet", true) &&
                    !iface.name.startsWith("tun", true) &&
                    iface.inetAddresses.toList().any { it is Inet4Address && !it.isLoopbackAddress }
            }.minByOrNull { iface ->
                val n = iface.name.lowercase()
                when {
                    n.startsWith("wlan") -> 0
                    n.startsWith("ap") || n.startsWith("swlan") -> 1
                    n.startsWith("eth") -> 2
                    else -> 5
                }
            }
        }.getOrNull()
    }
}
