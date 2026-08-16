package io.androidmcp.core.shizuku

import org.junit.Assert.assertEquals
import org.junit.Test

class NetStatsParserTest {

    private val fixture = """
Active interfaces:
  iface=wlan0 ident=[{type=WIFI, subType=COMBINED, ...}]
Active UID interfaces:
  iface=wlan0 ident=[{type=WIFI, subType=COMBINED, ...}]
Stats since boot:
...
  1000:
    meterered=false
  Uid: 10123
    set=DEFAULT tag=0x0
      rxBytes=2048 rxPackets=3 txBytes=4096 txPackets=5
    set=FOREGROUND tag=0x0
      rxBytes=100 rxPackets=1 txBytes=200 txPackets=1
  Uid: 0
    set=DEFAULT tag=0x0
      rxBytes=10 rxPackets=1 txBytes=20 txPackets=1
"""

    @Test
    fun `parse sums multiple sets within uid block`() {
        val result = NetStatsParser.parse(fixture)
        assertEquals(2, result.size)
        assertEquals(2148L to 4296L, result[10123])
        assertEquals(10L to 20L, result[0])
    }

    @Test
    fun `parse flushes on block switch`() {
        val result = NetStatsParser.parse(fixture)
        assertEquals(10L to 20L, result[0])
        assertEquals(2148L, result[10123]!!.first)
        assertEquals(4296L, result[10123]!!.second)
    }

    @Test
    fun `parse accumulates repeated uid blocks`() {
        val text = """
  Uid: 10123
    set=DEFAULT tag=0x0
      rxBytes=100 rxPackets=1 txBytes=200 txPackets=1
  Uid: 10123
    set=DEFAULT tag=0x0
      rxBytes=50 rxPackets=1 txBytes=60 txPackets=1
"""
        val result = NetStatsParser.parse(text)
        assertEquals(1, result.size)
        assertEquals(150L to 260L, result[10123])
    }

    @Test
    fun `parse ignores lines outside uid blocks`() {
        val text = """
rxBytes=999 txBytes=999
  Uid: 5
    set=DEFAULT tag=0x0
      rxBytes=7 rxPackets=1 txBytes=8 txPackets=1
"""
        val result = NetStatsParser.parse(text)
        assertEquals(1, result.size)
        assertEquals(7L to 8L, result[5])
    }

    @Test
    fun `parse returns empty map for empty input`() {
        assertEquals(0, NetStatsParser.parse("").size)
        assertEquals(0, NetStatsParser.parse("   \nrxBytes=1\n").size)
    }

    @Test
    fun `parse ignores uid block with no byte lines`() {
        val text = """
  Uid: 42
    set=DEFAULT tag=0x0
      rxPackets=1 txPackets=1
"""
        val result = NetStatsParser.parse(text)
        assertEquals(1, result.size)
        assertEquals(0L to 0L, result[42])
    }
}
