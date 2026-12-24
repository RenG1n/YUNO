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

    @Test fun recognizesGermanyAndNeighboringCountries() {
        assertEquals(YunoServerCountry.GERMANY,
            YunoNeighboringServerSelector.countryOf(profile("Frankfurt", "edge.example.com")))
        assertEquals(YunoServerCountry.POLAND,
            YunoNeighboringServerSelector.countryOf(profile("PL node", "edge.example.pl")))
    }

    @Test fun selectsOnlyCountriesAdjacentToSelectedOrigin() {
        val germany = profile("Germany", "de.example.net")
        val poland = profile("Poland", "pl.example.net")
        val netherlands = profile("Netherlands", "nl.example.net")
        assertEquals(listOf(netherlands, poland),
            YunoNeighboringServerSelector.candidates(
                listOf(germany, poland, netherlands), YunoServerCountry.GERMANY
            ))
        assertEquals(listOf(germany),
            YunoNeighboringServerSelector.candidates(
                listOf(germany, poland, netherlands), YunoServerCountry.NETHERLANDS
            ))
        assertEquals(netherlands,
            YunoNeighboringServerSelector.select(
                listOf(germany, poland, netherlands), YunoServerCountry.GERMANY
            ))
    }

    @Test fun manualCountrySelectionReturnsOnlyThatNeighborCountry() {
        val poland = profile("Poland", "edge.example.pl")
        val netherlands = profile("Netherlands", "edge.example.nl")
        val france = profile("France", "edge.example.fr")
        assertEquals(
            listOf(france),
            YunoNeighboringServerSelector.candidatesInCountry(
                listOf(poland, netherlands, france),
                YunoServerCountry.GERMANY,
                YunoServerCountry.FRANCE
            )
        )
        assertEquals(
            france,
            YunoNeighboringServerSelector.selectInCountry(
                listOf(poland, netherlands, france),
                YunoServerCountry.GERMANY,
                YunoServerCountry.FRANCE
            )
        )
        assertEquals(
            emptyList<ProxyConfig>(),
            YunoNeighboringServerSelector.candidatesInCountry(
                listOf(profile("Russia", "node.example.ru")),
                YunoServerCountry.GERMANY,
                YunoServerCountry.POLAND
            )
        )
    }

    @Test fun preferredNeighborCountryMovesItsProfilesToTheFront() {
        val poland = profile("Poland", "edge.example.pl")
        val netherlands = profile("Netherlands", "edge.example.nl")
        val france = profile("France", "edge.example.fr")
        assertEquals(
            listOf(france, netherlands, poland),
            YunoNeighboringServerSelector.candidates(
                listOf(poland, netherlands, france),
                YunoServerCountry.GERMANY,
                YunoServerCountry.FRANCE
            )
        )
        assertEquals(
            listOf(
                YunoServerCountry.NETHERLANDS,
                YunoServerCountry.BELGIUM,
                YunoServerCountry.LUXEMBOURG,
                YunoServerCountry.FRANCE,
                YunoServerCountry.SWITZERLAND,
                YunoServerCountry.AUSTRIA,
                YunoServerCountry.CZECHIA,
                YunoServerCountry.POLAND,
                YunoServerCountry.DENMARK
            ),
            YunoNeighboringServerSelector.availableNeighborCountries(YunoServerCountry.GERMANY)
        )
    }

    @Test fun excludesRussiaAndUnknownProfiles() {
        val russia = profile("Russia", "server.example.ru")
        val unknown = profile("Unknown", "203.0.113.8")
        assertNull(YunoNeighboringServerSelector.countryOf(russia))
        assertEquals(emptyList<ProxyConfig>(),
            YunoNeighboringServerSelector.candidates(listOf(russia, unknown), YunoServerCountry.GERMANY))
    }

    @Test fun supportsNeighborSelectionOutsideCentralEurope() {
        val canada = profile("Toronto", "edge.example.ca")
        val mexico = profile("Mexico City", "edge.example.mx")
        val usa = profile("US East", "edge.example.us")
        assertEquals(listOf(canada, mexico), YunoNeighboringServerSelector.candidates(listOf(usa, mexico, canada), YunoServerCountry.UNITED_STATES))
        assertEquals(listOf(usa), YunoNeighboringServerSelector.candidates(listOf(usa, mexico, canada), YunoServerCountry.CANADA))
        assertEquals(listOf(YunoServerCountry.CANADA, YunoServerCountry.MEXICO), YunoNeighboringServerSelector.availableNeighborCountries(YunoServerCountry.UNITED_STATES))
    }

    @Test fun recognizesMoreEuropeanServerCountries() {
        assertEquals(YunoServerCountry.ITALY, YunoNeighboringServerSelector.countryOf(profile("Milan", "edge.example.it")))
        assertEquals(listOf(YunoServerCountry.ITALY), YunoNeighboringServerSelector.availableNeighborCountries(YunoServerCountry.SWITZERLAND).filter { it == YunoServerCountry.ITALY })
    }

    @Test fun returnsNullWhenNoNeighboringProfileExists() {
        assertNull(YunoNeighboringServerSelector.select(
            listOf(profile("Russia", "server.example.ru")), YunoServerCountry.GERMANY
        ))
    }
}
