package com.veildns.app.vpn

import com.veildns.app.data.model.DnsProvider
import com.veildns.app.data.model.ProtocolMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Benchmarks DNS providers in parallel with a 2.5s timeout using a lightweight
 * A-record query for `example.com`.
 */
@Singleton
class LatencyTester @Inject constructor(
    @Named("latency") private val okHttpClient: OkHttpClient,
    private val bootstrapDns: BootstrapDns,
) {
    suspend fun testAll(
        providers: List<DnsProvider>,
        mode: ProtocolMode,
        onResult: (providerId: String, latencyMs: Long?) -> Unit = { _, _ -> },
    ): Map<String, Long?> = coroutineScope {
        val semaphore = Semaphore(MAX_PARALLEL_PROBES)
        providers.map { provider ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val latency = probe(provider, mode)
                    onResult(provider.id, latency)
                    provider.id to latency
                }
            }
        }.awaitAll().toMap()
    }

    suspend fun probe(provider: DnsProvider, mode: ProtocolMode): Long? =
        withTimeoutOrNull(TIMEOUT_MS) {
            when (mode) {
                ProtocolMode.DOH -> probeDoh(provider)
                ProtocolMode.PLAIN_UDP -> probeUdp(provider)
            }
        }

    private suspend fun probeDoh(provider: DnsProvider): Long? = withContext(Dispatchers.IO) {
        if (provider.dohUrl.isBlank()) return@withContext null
        bootstrapDns.registerProvider(provider)
        val queryBytes = IpUdpPacketCodec.buildAQuery(PROBE_DOMAIN)
        val request = Request.Builder()
            .url(provider.dohUrl)
            .header("Accept", DohResolver.DNS_MESSAGE_MEDIA_TYPE)
            .post(queryBytes.toRequestBody(MEDIA_TYPE))
            .build()

        runCatching {
            val startNs = System.nanoTime()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val body = response.body?.bytes()
                if (body == null || body.isEmpty()) return@runCatching null
                ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            }
        }.getOrNull()
    }

    private suspend fun probeUdp(provider: DnsProvider): Long? = withContext(Dispatchers.IO) {
        val serverIp = provider.ipv4.firstOrNull() ?: provider.ipv6.firstOrNull() ?: return@withContext null
        val queryBytes = IpUdpPacketCodec.buildAQuery(PROBE_DOMAIN)

        runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = TIMEOUT_MS.toInt()
                val address = InetAddress.getByName(serverIp)
                val sendPacket = DatagramPacket(queryBytes, queryBytes.size, address, IpUdpPacketCodec.DNS_PORT)
                val receiveBuffer = ByteArray(512)
                val receivePacket = DatagramPacket(receiveBuffer, receiveBuffer.size)

                val startNs = System.nanoTime()
                socket.send(sendPacket)
                socket.receive(receivePacket)
                if (receivePacket.length < 12) return@runCatching null
                ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            }
        }.getOrNull()
    }

    companion object {
        private const val PROBE_DOMAIN = "example.com"
        private const val TIMEOUT_MS = 2500L
        private const val MAX_PARALLEL_PROBES = 8
        private val MEDIA_TYPE = DohResolver.DNS_MESSAGE_MEDIA_TYPE.toMediaType()
    }
}
