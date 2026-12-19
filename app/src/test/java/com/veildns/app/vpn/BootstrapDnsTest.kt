package com.veildns.app.vpn

import com.veildns.app.data.catalog.BuiltInProviders
import org.junit.Assert.assertTrue
import org.junit.Test

class BootstrapDnsTest {

    @Test
    fun `every built-in provider has bootstrap IP mapping for its DoH host`() {
        val bootstrapDns = BootstrapDns(BuiltInProviders.all)
        for (provider in BuiltInProviders.all) {
            val host = BootstrapDns.extractHost(provider.dohUrl)
            assertTrue("Missing host in ${provider.dohUrl}", !host.isNullOrBlank())
            assertTrue(
                "No bootstrap mapping for ${provider.name} ($host)",
                bootstrapDns.hasBootstrapForHost(host!!),
            )
            val resolved = bootstrapDns.lookup(host)
            assertTrue(
                "Resolved bootstrap list empty for ${provider.name}",
                resolved.isNotEmpty(),
            )
        }
    }
}
