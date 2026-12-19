package com.veildns.app.vpn

import com.veildns.app.data.catalog.BuiltInProviders
import com.veildns.app.data.model.DnsProvider
import okhttp3.Dns
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * Custom OkHttp [Dns] implementation that prevents DNS resolution loops by mapping
 * built-in and custom DoH hostnames directly to their hardcoded IPv4/IPv6 addresses.
 */
class BootstrapDns(
    providers: List<DnsProvider> = BuiltInProviders.all,
) : Dns {

    private val hostMap = ConcurrentHashMap<String, List<InetAddress>>()

    init {
        providers.forEach(::registerProvider)
    }

    fun registerProvider(provider: DnsProvider) {
        val host = extractHost(provider.dohUrl) ?: return
        val addresses = (provider.ipv4 + provider.ipv6)
            .mapNotNull { ip -> runCatching { InetAddress.getByName(ip) }.getOrNull() }
        if (addresses.isNotEmpty()) {
            hostMap[host.lowercase()] = addresses
        }
    }

    fun preResolveHost(host: String) {
        val key = host.lowercase()
        if (hostMap.containsKey(key)) return
        val resolved = runCatching { Dns.SYSTEM.lookup(host) }.getOrNull()
        if (!resolved.isNullOrEmpty()) {
            hostMap[key] = resolved
        }
    }

    fun hasBootstrapForHost(host: String): Boolean =
        hostMap.containsKey(host.lowercase())

    override fun lookup(hostname: String): List<InetAddress> {
        val key = hostname.lowercase()
        hostMap[key]?.takeIf { it.isNotEmpty() }?.let { return it }

        // If hostname is already a literal IP address, return it directly.
        if (isIpLiteral(hostname)) {
            return listOf(InetAddress.getByName(hostname))
        }

        // Fall back to system DNS when available, or known Cloudflare/Google bootstrap hosts.
        return try {
            Dns.SYSTEM.lookup(hostname)
        } catch (primary: UnknownHostException) {
            FALLBACK_BOOTSTRAP_IPS
                .mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
                .takeIf { it.isNotEmpty() }
                ?: throw primary
        }
    }

    private fun isIpLiteral(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.contains(':') || trimmed.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))
    }

    companion object {
        private val FALLBACK_BOOTSTRAP_IPS = listOf("1.1.1.1", "1.0.0.1", "8.8.8.8", "8.8.4.4")

        fun extractHost(url: String): String? =
            runCatching { URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
