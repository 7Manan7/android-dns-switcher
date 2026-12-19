package com.veildns.app.vpn

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.nio.ByteBuffer

class IpUdpPacketCodecTest {

    @Test
    fun `buildAQuery and parseQuestionInfo round trip`() {
        val query = IpUdpPacketCodec.buildAQuery("example.com", txId = 0x1234)
        val info = IpUdpPacketCodec.parseQuestionInfo(query)
        assertNotNull(info)
        assertEquals("example.com", info!!.domain)
        assertEquals("A", info.qTypeLabel)
    }

    @Test
    fun `parseDnsQueryPacket handles IPv4 with dynamic IHL options`() {
        val dnsQuery = IpUdpPacketCodec.buildAQuery("cloudflare.com", txId = 0x2222)
        val srcIp = InetAddress.getByName("10.111.222.1").address
        val dstIp = InetAddress.getByName("10.111.222.2").address
        val options = byteArrayOf(0x01, 0x01, 0x01, 0x00) // 4-byte IPv4 options -> IHL = 6 (24 bytes)

        val packet = buildIpv4UdpPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = 54321,
            dstPort = 53,
            payload = dnsQuery,
            options = options,
        )

        val parsed = IpUdpPacketCodec.parseDnsQueryPacket(packet)
        assertTrue(parsed is IpUdpPacketCodec.ParsedDnsPacket.Ipv4)
        val v4 = parsed as IpUdpPacketCodec.ParsedDnsPacket.Ipv4
        assertArrayEquals(srcIp, v4.srcAddress)
        assertArrayEquals(dstIp, v4.dstAddress)
        assertEquals(54321, v4.srcPort)
        assertEquals(53, v4.dstPort)
        assertArrayEquals(dnsQuery, v4.dnsPayload)
    }

    @Test
    fun `buildDnsReplyPacket produces valid IPv4 header and UDP checksums`() {
        val dnsQuery = IpUdpPacketCodec.buildAQuery("example.com", txId = 0x3333)
        val fakeResponse = dnsQuery.copyOf().apply {
            this[2] = 0x81.toByte() // QR=1, RD=1
            this[3] = 0x80.toByte() // RA=1, NOERROR
        }

        val srcIp = InetAddress.getByName("10.111.222.1").address
        val dstIp = InetAddress.getByName("10.111.222.2").address
        val req = IpUdpPacketCodec.ParsedDnsPacket.Ipv4(
            srcAddress = srcIp,
            dstAddress = dstIp,
            srcPort = 41234,
            dstPort = 53,
            dnsPayload = dnsQuery,
        )

        val reply = IpUdpPacketCodec.buildDnsReplyPacket(req, fakeResponse)
        // Verify swapped IPs
        assertArrayEquals(dstIp, reply.copyOfRange(12, 16))
        assertArrayEquals(srcIp, reply.copyOfRange(16, 20))
        // Verify IPv4 header checksum validates to 0
        assertEquals(0, IpUdpPacketCodec.onesComplementChecksum(reply, 0, 20))
        // Verify swapped ports
        assertEquals(53, ((reply[20].toInt() and 0xFF) shl 8) or (reply[21].toInt() and 0xFF))
        assertEquals(41234, ((reply[22].toInt() and 0xFF) shl 8) or (reply[23].toInt() and 0xFF))
        // Verify UDP checksum validates to 0
        val udpLen = reply.size - 20
        assertEquals(
            0,
            IpUdpPacketCodec.computeIpv4UdpChecksum(dstIp, srcIp, reply, 20, udpLen),
        )
    }

    @Test
    fun `parseDnsQueryPacket and buildDnsReplyPacket work for IPv6`() {
        val dnsQuery = IpUdpPacketCodec.buildAQuery("quad9.net", txId = 0x4444)
        val srcIp = InetAddress.getByName("fd00:1:fd00:1::1").address
        val dstIp = InetAddress.getByName("fd00:1:fd00:1::2").address

        val packet = buildIpv6UdpPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = 51111,
            dstPort = 53,
            payload = dnsQuery,
        )

        val parsed = IpUdpPacketCodec.parseDnsQueryPacket(packet)
        assertTrue(parsed is IpUdpPacketCodec.ParsedDnsPacket.Ipv6)
        val v6 = parsed as IpUdpPacketCodec.ParsedDnsPacket.Ipv6
        assertArrayEquals(srcIp, v6.srcAddress)
        assertArrayEquals(dstIp, v6.dstAddress)
        assertArrayEquals(dnsQuery, v6.dnsPayload)

        val reply = IpUdpPacketCodec.buildDnsReplyPacket(v6, dnsQuery)
        assertArrayEquals(dstIp, reply.copyOfRange(8, 24))
        assertArrayEquals(srcIp, reply.copyOfRange(24, 40))
        val udpLen = reply.size - 40
        assertEquals(
            0,
            IpUdpPacketCodec.computeIpv6UdpChecksum(dstIp, srcIp, reply, 40, udpLen),
        )
    }

    @Test
    fun `parseDnsQueryPacket rejects non-53 port and truncated packets`() {
        val dnsQuery = IpUdpPacketCodec.buildAQuery("example.com")
        val srcIp = InetAddress.getByName("10.111.222.1").address
        val dstIp = InetAddress.getByName("10.111.222.2").address
        val nonDns = buildIpv4UdpPacket(srcIp, dstIp, 50000, 443, dnsQuery)

        assertNull(IpUdpPacketCodec.parseDnsQueryPacket(nonDns))
        assertNull(IpUdpPacketCodec.parseDnsQueryPacket(ByteArray(10)))
    }

    private fun buildIpv4UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
        options: ByteArray = ByteArray(0),
    ): ByteArray {
        require(options.size % 4 == 0)
        val ihlBytes = 20 + options.size
        val udpLen = 8 + payload.size
        val totalLen = ihlBytes + udpLen
        val buf = ByteBuffer.allocate(totalLen)
        buf.put(((4 shl 4) or (ihlBytes / 4)).toByte())
        buf.put(0)
        buf.putShort(totalLen.toShort())
        buf.putShort(0)
        buf.putShort(0)
        buf.put(64)
        buf.put(17)
        buf.putShort(0)
        buf.put(srcIp)
        buf.put(dstIp)
        if (options.isNotEmpty()) buf.put(options)
        buf.putShort(srcPort.toShort())
        buf.putShort(dstPort.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0)
        buf.put(payload)
        return buf.array()
    }

    private fun buildIpv6UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
    ): ByteArray {
        val udpLen = 8 + payload.size
        val buf = ByteBuffer.allocate(40 + udpLen)
        buf.putInt(0x60000000)
        buf.putShort(udpLen.toShort())
        buf.put(17) // UDP
        buf.put(64) // Hop limit
        buf.put(srcIp)
        buf.put(dstIp)
        buf.putShort(srcPort.toShort())
        buf.putShort(dstPort.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0)
        buf.put(payload)
        return buf.array()
    }
}
