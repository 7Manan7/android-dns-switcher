package com.veildns.app.vpn

import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Blocking read loop over the TUN [ParcelFileDescriptor] on [Dispatchers.IO].
 * Dispatches concurrent DNS queries asynchronously using a bounded [Semaphore]
 * so slow lookups never head-of-line block other apps' DNS requests.
 */
class TunPacketLoop(
    private val tunInterface: ParcelFileDescriptor,
    private val dohResolver: DohResolver,
    private val dohUrl: String,
    private val onQueryLogged: (
        domain: String,
        qType: String,
        latencyMs: Long,
        status: String,
    ) -> Unit = { _, _, _, _ -> },
    private val maxConcurrentQueries: Int = 32,
) {
    private val running = AtomicBoolean(false)
    private val writeLock = Any()
    private val semaphore = Semaphore(maxConcurrentQueries)

    suspend fun run(scope: CoroutineScope) = withContext(Dispatchers.IO) {
        if (!running.compareAndSet(false, true)) return@withContext
        val input = FileInputStream(tunInterface.fileDescriptor)
        val output = FileOutputStream(tunInterface.fileDescriptor)
        val buffer = ByteArray(PACKET_BUFFER_SIZE)

        try {
            while (currentCoroutineContext().isActive && running.get()) {
                val readBytes = try {
                    input.read(buffer)
                } catch (e: IOException) {
                    if (!running.get()) break else break
                }

                if (readBytes <= 0) continue

                val parsed = IpUdpPacketCodec.parseDnsQueryPacket(buffer, readBytes) ?: continue
                scope.launch(Dispatchers.IO) {
                    semaphore.withPermit {
                        handleDnsPacket(parsed, output)
                    }
                }
            }
        } finally {
            running.set(false)
        }
    }

    private suspend fun handleDnsPacket(
        request: IpUdpPacketCodec.ParsedDnsPacket,
        output: FileOutputStream,
    ) {
        val question = IpUdpPacketCodec.parseQuestionInfo(request.dnsPayload)
        val startNs = System.nanoTime()
        val result = dohResolver.resolve(dohUrl, request.dnsPayload)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)

        result.onSuccess { dnsResponse ->
            val replyPacket = IpUdpPacketCodec.buildDnsReplyPacket(request, dnsResponse)
            try {
                synchronized(writeLock) {
                    if (running.get()) {
                        output.write(replyPacket)
                    }
                }
            } catch (_: IOException) {
                // TUN closed during write
            }
            if (question != null) {
                onQueryLogged(question.domain, question.qTypeLabel, elapsedMs, "OK")
            }
        }.onFailure { error ->
            if (question != null) {
                val reason = error.javaClass.simpleName.ifBlank { "ERR" }
                onQueryLogged(question.domain, question.qTypeLabel, elapsedMs, reason)
            }
        }
    }

    fun stop() {
        running.set(false)
    }

    companion object {
        private const val PACKET_BUFFER_SIZE = 32767
    }
}
