package io.androidmcp.core.net

import java.net.Inet4Address
import java.net.NetworkInterface

data class NetIface(val name: String, val ipv4SiteLocal: List<String>)

object LanIp {

    fun pick(ifaces: List<NetIface>): String? {
        for (preferred in listOf("wlan0", "eth0")) {
            val match = ifaces.firstOrNull { it.name.equals(preferred, ignoreCase = true) && it.ipv4SiteLocal.isNotEmpty() }
            if (match != null) return match.ipv4SiteLocal.first()
        }
        return ifaces.firstOrNull { it.ipv4SiteLocal.isNotEmpty() }?.ipv4SiteLocal?.first()
    }

    fun current(): String? = runCatching {
        val candidates = NetworkInterface.getNetworkInterfaces().toList()
            .filter { !it.isLoopback }
            .map { ni ->
                NetIface(
                    name = ni.name,
                    ipv4SiteLocal = ni.inetAddresses.toList()
                        .filterIsInstance<Inet4Address>()
                        .filter { it.isSiteLocalAddress }
                        .mapNotNull { it.hostAddress },
                )
            }
        pick(candidates)
    }.getOrNull()
}
