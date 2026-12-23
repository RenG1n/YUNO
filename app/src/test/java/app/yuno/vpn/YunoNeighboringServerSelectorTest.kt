// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YunoNeighboringServerSelectorTest {
    private fun profile(name: String, server: String) = ProxyConfig(
        id = name, name = name, protocol = ProxyProtocol.VLESS,
        server = server, port = 443, username = "test-uuid", rawConfig = "{}"
    )

    @Test fun recognizesExplicitCountryLabelsAndCcTlds() {
        assertEquals(YunoServerCountry.NETHERLANDS,
            YunoNeighboringServerSelector.countryOf(profile("Amsterdam", "edge.example.com")))
        assertEquals(YunoServerCountry.POLAND,
            YunoNeighboringServerSelector.countryOf(profile("PL node", "edge.example.pl")))
    }

    @Test fun prefersConfiguredNeighborByStablePriority() {
        val poland = profile("Poland", "pl.example.net")
        val france = profile("France", "fr.example.net")
        val netherlands = profile("Netherlands", "nl.example.net")
        assertEquals(netherlands, YunoNeighboringServerSelector.select(listOf(poland, france, netherlands)))
    }

    @Test fun ignoresUnknownAndNonNeighboringCountries() {
        assertNull(YunoNeighboringServerSelector.countryOf(profile("Germany", "server.example.de")))
        assertNull(YunoNeighboringServerSelector.countryOf(profile("Russia", "server.example.ru")))
        assertEquals(0, YunoNeighboringServerSelector.candidates(
            listOf(profile("Russia", "server.example.ru"), profile("Unknown", "203.0.113.8"))
        ).size)
    }

    @Test fun returnsNullWhenNoNeighboringProfileExists() {
        assertNull(YunoNeighboringServerSelector.select(listOf(profile("Unknown", "203.0.113.8"))))
    }
}
