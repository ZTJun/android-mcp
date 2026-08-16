package io.androidmcp.core.shizuku

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcNetParserTest {

    private val fixture = """
  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
   0: 0100007F:1F90 0100007F:0F62 01 00000000:00000000 00:00000000 00000000 10123        0 12345 1 0000000000000000 20 4 30 10 -1
"""

    @Test
    fun `parse decodes ipv4 little endian address and ports`() {
        val conns = ProcNetParser.parse(fixture)
        assertEquals(1, conns.size)
        val c = conns[0]
        assertEquals("127.0.0.1", c.localAddr)
        assertEquals(8080, c.localPort)
        assertEquals("127.0.0.1", c.remoteAddr)
        assertEquals(3938, c.remotePort)
        assertEquals("ESTABLISHED", c.state)
        assertEquals(10123, c.uid)
    }

    @Test
    fun `parse decodes ipv6 four group address`() {
        val line = "   0: 0000000000000000FFFF000001000007:1F90 0100007F:0035 0A 00000000:00000000 00:00000000 00000000 0 0 123 1 0000000000000000 20 4 30 10 -1"
        val conns = ProcNetParser.parse(line)
        assertEquals(1, conns.size)
        assertEquals("0000:0000:0000:0000:FFFF:0000:0100:0007", conns[0].localAddr)
        assertEquals(8080, conns[0].localPort)
        assertEquals("127.0.0.1", conns[0].remoteAddr)
        assertEquals(53, conns[0].remotePort)
        assertEquals("LISTEN", conns[0].state)
        assertEquals(0, conns[0].uid)
    }

    @Test
    fun `parse ignores title and non data lines`() {
        val text = """
Active connections (only servers)
Proto Recv-Q Send-Q Local Address           Foreign Address         State       User       Inode
${fixture}
  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
garbage line without enough columns
"""
        val conns = ProcNetParser.parse(text)
        assertEquals(1, conns.size)
        assertEquals(8080, conns[0].localPort)
    }

    @Test
    fun `parse returns empty list for empty or blank input`() {
        assertEquals(0, ProcNetParser.parse("").size)
        assertEquals(0, ProcNetParser.parse("   \n  \n").size)
    }

    @Test
    fun `parse passes through unknown state hex`() {
        val line = "   0: 0100007F:0050 0100007F:1234 FF 00000000:00000000 00:00000000 00000000 10123 0 1 1 0000000000000000 20 4 30 10 -1"
        val conns = ProcNetParser.parse(line)
        assertEquals("FF", conns[0].state)
    }

    @Test
    fun `parse handles lowercase hex`() {
        val line = "   0: 0100007f:1f90 0100007f:0f62 01 00000000:00000000 00:00000000 00000000 10123 0 1 1 0000000000000000 20 4 30 10 -1"
        val conns = ProcNetParser.parse(line)
        assertEquals(8080, conns[0].localPort)
        assertEquals("127.0.0.1", conns[0].localAddr)
    }
}
