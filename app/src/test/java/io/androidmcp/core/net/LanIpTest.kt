package io.androidmcp.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanIpTest {
    @Test
    fun `wlan0 preferred over eth0`() {
        val ifaces = listOf(
            NetIface("eth0", listOf("192.168.50.3")),
            NetIface("wlan0", listOf("192.168.1.5")),
        )
        assertEquals("192.168.1.5", LanIp.pick(ifaces))
    }

    @Test
    fun `eth0 preferred over other interfaces`() {
        val ifaces = listOf(
            NetIface("tun0", listOf("10.1.2.3")),
            NetIface("eth0", listOf("192.168.2.7")),
        )
        assertEquals("192.168.2.7", LanIp.pick(ifaces))
    }

    @Test
    fun `falls back to first interface with site local address`() {
        val ifaces = listOf(
            NetIface("rmnet0", listOf("10.0.0.2")),
            NetIface("dummy0", listOf("10.9.9.9")),
        )
        assertEquals("10.0.0.2", LanIp.pick(ifaces))
    }

    @Test
    fun `interface name matching is case insensitive`() {
        val ifaces = listOf(NetIface("WLAN0", listOf("192.168.7.7")))
        assertEquals("192.168.7.7", LanIp.pick(ifaces))
    }

    @Test
    fun `interface without site local address is skipped`() {
        val ifaces = listOf(
            NetIface("wlan0", emptyList()),
            NetIface("eth0", listOf("192.168.3.9")),
        )
        assertEquals("192.168.3.9", LanIp.pick(ifaces))
    }

    @Test
    fun `returns null when no candidate exists`() {
        assertNull(LanIp.pick(emptyList()))
        assertNull(LanIp.pick(listOf(NetIface("wlan0", emptyList()), NetIface("eth0", emptyList()))))
    }

    @Test
    fun `current returns null or a dotted quad on jvm`() {
        val ip = LanIp.current()
        if (ip != null) {
            assertTrue(ip.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}")))
        }
    }
}
