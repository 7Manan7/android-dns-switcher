package com.veildns.app.data.model

data class DnsProvider(
    val id: String,
    val name: String,
    val description: String,
    val category: DnsCategory,
    val ipv4: List<String>,
    val ipv6: List<String>,
    val dohUrl: String,
    val isCustom: Boolean = false,
) {
    val hasIpv6: Boolean
        get() = ipv6.isNotEmpty()
}
