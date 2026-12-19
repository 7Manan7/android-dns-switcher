package com.veildns.app.data.repository

import com.veildns.app.data.catalog.BuiltInProviders
import com.veildns.app.data.local.CustomDnsDao
import com.veildns.app.data.local.CustomDnsEntity
import com.veildns.app.data.model.DnsProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProviderRepository @Inject constructor(
    private val customDnsDao: CustomDnsDao,
) {
    val allProviders: Flow<List<DnsProvider>> = customDnsDao.observeAll().map { customEntities ->
        BuiltInProviders.all + customEntities.map { it.toDomain() }
    }

    suspend fun getAllSnapshot(): List<DnsProvider> {
        val custom = customDnsDao.getAll().map { it.toDomain() }
        return BuiltInProviders.all + custom
    }

    suspend fun getById(id: String): DnsProvider {
        BuiltInProviders.all.firstOrNull { it.id == id }?.let { return it }
        customDnsDao.getById(id)?.toDomain()?.let { return it }
        return BuiltInProviders.defaultProvider
    }

    suspend fun saveCustomProvider(
        id: String? = null,
        name: String,
        description: String = "",
        dohUrl: String,
        primaryIpv4: String = "",
        secondaryIpv4: String = "",
        primaryIpv6: String = "",
        secondaryIpv6: String = "",
    ): DnsProvider {
        val entity = CustomDnsEntity(
            id = id ?: "custom_${UUID.randomUUID()}",
            name = name.trim(),
            description = description.trim(),
            dohUrl = dohUrl.trim(),
            primaryIpv4 = primaryIpv4.trim(),
            secondaryIpv4 = secondaryIpv4.trim(),
            primaryIpv6 = primaryIpv6.trim(),
            secondaryIpv6 = secondaryIpv6.trim(),
            createdAtMs = System.currentTimeMillis(),
        )
        customDnsDao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun deleteCustomProvider(id: String) {
        customDnsDao.deleteById(id)
    }
}
