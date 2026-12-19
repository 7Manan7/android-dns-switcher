package com.veildns.app.vpn

import android.net.VpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * Delegating [SocketFactory] that calls [VpnService.protect] on every created socket
 * before connection so DoH traffic never loops back into the TUN interface.
 */
class ProtectingSocketFactory(
    private val vpnService: VpnService,
    private val delegate: SocketFactory = getDefault(),
) : SocketFactory() {

    private fun protect(socket: Socket): Socket {
        vpnService.protect(socket)
        return socket
    }

    override fun createSocket(): Socket = protect(delegate.createSocket())

    override fun createSocket(host: String?, port: Int): Socket =
        protect(delegate.createSocket(host, port))

    override fun createSocket(
        host: String?,
        port: Int,
        localHost: InetAddress?,
        localPort: Int,
    ): Socket = protect(delegate.createSocket(host, port, localHost, localPort))

    override fun createSocket(host: InetAddress?, port: Int): Socket =
        protect(delegate.createSocket(host, port))

    override fun createSocket(
        address: InetAddress?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int,
    ): Socket = protect(delegate.createSocket(address, port, localAddress, localPort))
}

/**
 * Executes RFC 8484 DNS-over-HTTPS queries via HTTP/2 POST using OkHttp 4.x.
 */
class DohResolver(
    vpnService: VpnService,
    bootstrapDns: BootstrapDns,
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(bootstrapDns)
        .socketFactory(ProtectingSocketFactory(vpnService))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .build()

    suspend fun resolve(dohUrl: String, query: ByteArray): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(dohUrl)
                    .header("Accept", DNS_MESSAGE_MEDIA_TYPE)
                    .post(query.toRequestBody(MEDIA_TYPE))
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("DoH HTTP ${response.code}: ${response.message}")
                    }
                    response.body?.bytes()
                        ?.takeIf { it.isNotEmpty() }
                        ?: throw IOException("Empty DoH response body")
                }
            }
        }

    fun shutdown() {
        val httpClient = client
        Thread(
            {
                runCatching { httpClient.dispatcher.cancelAll() }
                runCatching { httpClient.connectionPool.evictAll() }
                runCatching { httpClient.dispatcher.executorService.shutdown() }
            },
            "veildns-doh-shutdown",
        ).apply {
            isDaemon = true
            start()
        }
    }

    companion object {
        const val DNS_MESSAGE_MEDIA_TYPE = "application/dns-message"
        private val MEDIA_TYPE = DNS_MESSAGE_MEDIA_TYPE.toMediaType()
    }
}
