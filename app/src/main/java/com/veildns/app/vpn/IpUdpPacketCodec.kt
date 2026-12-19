package com.veildns.app.vpn

import java.nio.ByteBuffer
import kotlin.random.Random

/**
 * Pure Kotlin IPv4/IPv6 + UDP packet codec for DNS-only TUN interception.
 * Zero Android framework dependencies so it can run directly in JVM unit tests.
 */
object IpUdpPacketCodec {

    private const val IP_PROTOCOL_UDP = 17
    private const val UDP_HEADER_SIZE = 8
    private const val IPV6_HEADER_SIZE = 40
    const val DNS_PORT = 53

    sealed class ParsedDnsPacket {
        abstract val srcPort: Int
        abstract val dstPort: Int
        abstract val dnsPayload: ByteArray

        data class Ipv4(
            val srcAddress: ByteArray,
            val dstAddress: ByteArray,
            override val srcPort: Int,
            override val dstPort: Int,
            override val dnsPayload: ByteArray,
        ) : ParsedDnsPacket()

        data class Ipv6(
            val srcAddress: ByteArray,
            val dstAddress: ByteArray,
            override val srcPort: Int,
            override val dstPort: Int,
            override val dnsPayload: ByteArray,
        ) : ParsedDnsPacket()
    }

    data class DnsQuestionInfo(
        val domain: String,
        val qTypeLabel: String,
    )

    /**
     * Parses a raw IP packet read from TUN. Returns null if the packet is truncated,
     * non-UDP, or not targeting UDP port 53.
     */
    fun parseDnsQueryPacket(packet: ByteArray, length: Int = packet.size): ParsedDnsPacket? {
        if (length < 20 || length > packet.size) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> parseIpv4UdpDns(packet, length)
            6 -> parseIpv6UdpDns(packet, length)
            else -> null
        }
    }

    private fun parseIpv4UdpDns(packet: ByteArray, length: Int): ParsedDnsPacket.Ipv4? {
        val ihlBytes = (packet[0].toInt() and 0x0F) * 4
        if (ihlBytes < 20 || length < ihlBytes + UDP_HEADER_SIZE) return null

        val totalLength = readU16(packet, 2)
        val effectiveLength = if (totalLength in (ihlBytes + UDP_HEADER_SIZE)..length) totalLength else length

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != IP_PROTOCOL_UDP) return null

        val srcPort = readU16(packet, ihlBytes)
        val dstPort = readU16(packet, ihlBytes + 2)
        if (dstPort != DNS_PORT) return null

        val udpLength = readU16(packet, ihlBytes + 4)
        val payloadOffset = ihlBytes + UDP_HEADER_SIZE
        val payloadLength = udpLength - UDP_HEADER_SIZE
        if (payloadLength <= 0 || payloadOffset + payloadLength > effectiveLength) return null

        return ParsedDnsPacket.Ipv4(
            srcAddress = packet.copyOfRange(12, 16),
            dstAddress = packet.copyOfRange(16, 20),
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = packet.copyOfRange(payloadOffset, payloadOffset + payloadLength),
        )
    }

    private fun parseIpv6UdpDns(packet: ByteArray, length: Int): ParsedDnsPacket.Ipv6? {
        if (length < IPV6_HEADER_SIZE + UDP_HEADER_SIZE) return null

        val payloadLenField = readU16(packet, 4)
        val nextHeader = packet[6].toInt() and 0xFF
        if (nextHeader != IP_PROTOCOL_UDP) return null

        val srcPort = readU16(packet, IPV6_HEADER_SIZE)
        val dstPort = readU16(packet, IPV6_HEADER_SIZE + 2)
        if (dstPort != DNS_PORT) return null

        val udpLength = readU16(packet, IPV6_HEADER_SIZE + 4)
        val dnsOffset = IPV6_HEADER_SIZE + UDP_HEADER_SIZE
        val dnsLength = udpLength - UDP_HEADER_SIZE
        if (dnsLength <= 0 || dnsOffset + dnsLength > length) return null
        if (payloadLenField > 0 && payloadLenField < udpLength) return null

        return ParsedDnsPacket.Ipv6(
            srcAddress = packet.copyOfRange(8, 24),
            dstAddress = packet.copyOfRange(24, 40),
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength),
        )
    }

    /**
     * Wraps a raw DNS wire response into a valid IPv4/UDP or IPv6/UDP reply packet,
     * swapping source/destination IPs and ports and recomputing checksums.
     */
    fun buildDnsReplyPacket(request: ParsedDnsPacket, dnsResponse: ByteArray): ByteArray =
        when (request) {
            is ParsedDnsPacket.Ipv4 -> buildIpv4UdpReply(request, dnsResponse)
            is ParsedDnsPacket.Ipv6 -> buildIpv6UdpReply(request, dnsResponse)
        }

    private fun buildIpv4UdpReply(
        request: ParsedDnsPacket.Ipv4,
        dnsResponse: ByteArray,
    ): ByteArray {
        val ipHeaderLen = 20
        val udpLen = UDP_HEADER_SIZE + dnsResponse.size
        val totalLen = ipHeaderLen + udpLen
        val packet = ByteArray(totalLen)

        // IPv4 header
        packet[0] = 0x45.toByte() // Version 4, IHL 5 (20 bytes)
        packet[1] = 0x00 // DSCP/ECN
        writeU16(packet, 2, totalLen)
        writeU16(packet, 4, 0) // Identification
        writeU16(packet, 6, 0x4000) // Don't Fragment
        packet[8] = 64 // TTL
        packet[9] = IP_PROTOCOL_UDP.toByte()
        writeU16(packet, 10, 0) // Header checksum placeholder

        // Swap source and destination IPs
        System.arraycopy(request.dstAddress, 0, packet, 12, 4)
        System.arraycopy(request.srcAddress, 0, packet, 16, 4)

        // Compute IPv4 header checksum
        val ipChecksum = onesComplementChecksum(packet, 0, ipHeaderLen)
        writeU16(packet, 10, ipChecksum)

        // UDP header (swap source and destination ports)
        writeU16(packet, ipHeaderLen, request.dstPort)
        writeU16(packet, ipHeaderLen + 2, request.srcPort)
        writeU16(packet, ipHeaderLen + 4, udpLen)
        writeU16(packet, ipHeaderLen + 6, 0) // UDP checksum placeholder

        // Copy DNS response payload
        System.arraycopy(dnsResponse, 0, packet, ipHeaderLen + UDP_HEADER_SIZE, dnsResponse.size)

        // Compute UDP checksum over IPv4 pseudo-header + UDP header + payload
        val udpChecksum = computeIpv4UdpChecksum(
            srcIp = request.dstAddress,
            dstIp = request.srcAddress,
            udpSegment = packet,
            udpOffset = ipHeaderLen,
            udpLength = udpLen,
        )
        writeU16(packet, ipHeaderLen + 6, if (udpChecksum == 0) 0xFFFF else udpChecksum)

        return packet
    }

    private fun buildIpv6UdpReply(
        request: ParsedDnsPacket.Ipv6,
        dnsResponse: ByteArray,
    ): ByteArray {
        val udpLen = UDP_HEADER_SIZE + dnsResponse.size
        val totalLen = IPV6_HEADER_SIZE + udpLen
        val packet = ByteArray(totalLen)

        // IPv6 header
        packet[0] = 0x60.toByte() // Version 6
        packet[1] = 0x00
        packet[2] = 0x00
        packet[3] = 0x00
        writeU16(packet, 4, udpLen) // Payload length
        packet[6] = IP_PROTOCOL_UDP.toByte() // Next header
        packet[7] = 64 // Hop limit

        // Swap source and destination IPv6 addresses
        System.arraycopy(request.dstAddress, 0, packet, 8, 16)
        System.arraycopy(request.srcAddress, 0, packet, 24, 16)

        // UDP header (swap ports)
        writeU16(packet, IPV6_HEADER_SIZE, request.dstPort)
        writeU16(packet, IPV6_HEADER_SIZE + 2, request.srcPort)
        writeU16(packet, IPV6_HEADER_SIZE + 4, udpLen)
        writeU16(packet, IPV6_HEADER_SIZE + 6, 0)

        // DNS payload
        System.arraycopy(dnsResponse, 0, packet, IPV6_HEADER_SIZE + UDP_HEADER_SIZE, dnsResponse.size)

        // UDP checksum (mandatory for IPv6)
        val udpChecksum = computeIpv6UdpChecksum(
            srcIp = request.dstAddress,
            dstIp = request.srcAddress,
            udpSegment = packet,
            udpOffset = IPV6_HEADER_SIZE,
            udpLength = udpLen,
        )
        writeU16(packet, IPV6_HEADER_SIZE + 6, if (udpChecksum == 0) 0xFFFF else udpChecksum)

        return packet
    }

    /**
     * Computes standard RFC 1071 16-bit one's complement checksum.
     */
    fun onesComplementChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }

    fun computeIpv4UdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        udpSegment: ByteArray,
        udpOffset: Int,
        udpLength: Int,
    ): Int {
        val pseudo = ByteBuffer.allocate(12 + udpLength)
        pseudo.put(srcIp, 0, 4)
        pseudo.put(dstIp, 0, 4)
        pseudo.put(0)
        pseudo.put(IP_PROTOCOL_UDP.toByte())
        pseudo.putShort(udpLength.toShort())
        pseudo.put(udpSegment, udpOffset, udpLength)
        val bytes = pseudo.array()
        return onesComplementChecksum(bytes, 0, bytes.size)
    }

    fun computeIpv6UdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        udpSegment: ByteArray,
        udpOffset: Int,
        udpLength: Int,
    ): Int {
        val pseudo = ByteBuffer.allocate(40 + udpLength)
        pseudo.put(srcIp, 0, 16)
        pseudo.put(dstIp, 0, 16)
        pseudo.putInt(udpLength)
        pseudo.put(0)
        pseudo.put(0)
        pseudo.put(0)
        pseudo.put(IP_PROTOCOL_UDP.toByte())
        pseudo.put(udpSegment, udpOffset, udpLength)
        val bytes = pseudo.array()
        return onesComplementChecksum(bytes, 0, bytes.size)
    }

    /**
     * Parses the first question section of a DNS wire query for optional local logging.
     */
    fun parseQuestionInfo(dnsMessage: ByteArray): DnsQuestionInfo? {
        if (dnsMessage.size < 12) return null
        val qdCount = readU16(dnsMessage, 4)
        if (qdCount < 1) return null

        val labels = mutableListOf<String>()
        var offset = 12
        var jumped = false
        var endOffset = -1
        var guard = 0

        while (offset < dnsMessage.size && guard < 128) {
            guard++
            val len = dnsMessage[offset].toInt() and 0xFF
            if (len == 0) {
                if (!jumped) endOffset = offset + 1
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (offset + 1 >= dnsMessage.size) return null
                val ptr = ((len and 0x3F) shl 8) or (dnsMessage[offset + 1].toInt() and 0xFF)
                if (!jumped) {
                    endOffset = offset + 2
                    jumped = true
                }
                offset = ptr
            } else {
                offset++
                if (offset + len > dnsMessage.size) return null
                labels.add(String(dnsMessage, offset, len, Charsets.US_ASCII))
                offset += len
            }
        }

        if (labels.isEmpty() || endOffset < 0 || endOffset + 2 > dnsMessage.size) return null
        val qType = readU16(dnsMessage, endOffset)
        val qTypeLabel = when (qType) {
            1 -> "A"
            28 -> "AAAA"
            5 -> "CNAME"
            15 -> "MX"
            16 -> "TXT"
            65 -> "HTTPS"
            64 -> "SVCB"
            33 -> "SRV"
            12 -> "PTR"
            else -> "TYPE$qType"
        }
        return DnsQuestionInfo(domain = labels.joinToString("."), qTypeLabel = qTypeLabel)
    }

    /**
     * Builds a minimal RFC 1035 DNS A-record query message (used by LatencyTester).
     */
    fun buildAQuery(domain: String, txId: Int = Random.nextInt(1, 0xFFFF)): ByteArray {
        val labels = domain.trim('.').split('.').filter { it.isNotEmpty() }
        val qNameLength = labels.sumOf { it.length + 1 } + 1
        val buffer = ByteBuffer.allocate(12 + qNameLength + 4)

        // Header
        buffer.putShort(txId.toShort())
        buffer.putShort(0x0100.toShort()) // Standard query, Recursion Desired (RD=1)
        buffer.putShort(1) // QDCOUNT
        buffer.putShort(0) // ANCOUNT
        buffer.putShort(0) // NSCOUNT
        buffer.putShort(0) // ARCOUNT

        // QNAME
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            buffer.put(bytes.size.toByte())
            buffer.put(bytes)
        }
        buffer.put(0) // Root terminator

        buffer.putShort(1) // QTYPE = A
        buffer.putShort(1) // QCLASS = IN
        return buffer.array()
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun writeU16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }
}
