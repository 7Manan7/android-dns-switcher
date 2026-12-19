package com.veildns.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.veildns.app.data.model.DnsCategory
import com.veildns.app.data.model.DnsProvider

@Entity(tableName = "custom_dns_providers")
data class CustomDnsEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val dohUrl: String,
    val primaryIpv4: String,
    val secondaryIpv4: String,
    val primaryIpv6: String,
    val secondaryIpv6: String,
    val createdAtMs: Long,
) {
    fun toDomain(): DnsProvider = DnsProvider(
        id = id,
        name = name,
        description = description.ifBlank { "Custom DNS resolver" },
        category = DnsCategory.CUSTOM,
        ipv4 = listOfNotNull(
            primaryIpv4.trim().takeIf { it.isNotEmpty() },
            secondaryIpv4.trim().takeIf { it.isNotEmpty() },
        ),
        ipv6 = listOfNotNull(
            primaryIpv6.trim().takeIf { it.isNotEmpty() },
            secondaryIpv6.trim().takeIf { it.isNotEmpty() },
        ),
        dohUrl = dohUrl.trim(),
        isCustom = true,
    )
}
