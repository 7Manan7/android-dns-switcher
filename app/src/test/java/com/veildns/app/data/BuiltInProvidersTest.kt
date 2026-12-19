package com.veildns.app.data

import com.veildns.app.data.catalog.BuiltInProviders
import com.veildns.app.data.model.DnsCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInProvidersTest {

    @Test
    fun `catalog has exactly 23 unique built-in providers with valid categories`() {
        val all = BuiltInProviders.all
        assertEquals(23, all.size)
        assertEquals(23, all.map { it.id }.toSet().size)

        assertEquals(6, all.count { it.category == DnsCategory.FAST })
        assertEquals(6, all.count { it.category == DnsCategory.AD_BLOCK })
        assertEquals(4, all.count { it.category == DnsCategory.SECURITY })
        assertEquals(7, all.count { it.category == DnsCategory.FAMILY })

        all.forEach { provider ->
            assertTrue("Invalid DoH URL for ${provider.name}", provider.dohUrl.startsWith("https://"))
            assertTrue("Missing IPv4 for ${provider.name}", provider.ipv4.isNotEmpty())
        }

        val familyShield = all.first { it.id == "opendns_familyshield" }
        assertTrue(familyShield.ipv6.isEmpty())
    }
}
