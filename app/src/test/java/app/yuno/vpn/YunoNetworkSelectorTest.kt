// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoNetworkSelectorTest {


    @Test
    fun keepsCurrentAndroidNetworkWhileItRemainsValidated() {
        val selected = YunoNetworkSelector.selectNetwork(
            listOf("wifi" to true, "cellular" to true),
            currentNetwork = "cellular"
        )
        assertEquals("cellular", selected)
    }

    @Test
    fun switchesToValidatedAlternativeWhenCurrentNetworkIsUnvalidated() {
        val selected = YunoNetworkSelector.selectNetwork(
            listOf("wifi" to false, "cellular" to true),
            currentNetwork = "wifi"
        )
        assertEquals("cellular", selected)
    }

    @Test
    fun retainsCurrentNetworkWhileNoAlternativeIsValidated() {
        val selected = YunoNetworkSelector.selectNetwork(
            listOf("wifi" to false, "cellular" to false),
            currentNetwork = "cellular"
        )
        assertEquals("cellular", selected)
    }

    @Test
    fun choosesFirstValidatedNetworkWhenCurrentNetworkDisappears() {
        val selected = YunoNetworkSelector.selectNetwork(
            listOf("wifi" to true, "cellular" to true),
            currentNetwork = "ethernet"
        )
        assertEquals("wifi", selected)
    }

    @Test
    fun returnsNullWhenAllPhysicalNetworksDisappear() {
        assertNull(YunoNetworkSelector.selectNetwork(emptyList<Pair<String, Boolean>>(), "wifi"))
    }

    @Test
    fun validatedCapabilityWithoutInternetIsNotReady() {
        assertEquals(
            YunoUnderlayReadiness.NO_NETWORK,
            yunoUnderlayReadiness(networkAvailable = false, validated = true)
        )
    }

    @Test
    fun underlayReadinessWaitsForValidatedInternet() {
        assertEquals(
            YunoUnderlayReadiness.NO_NETWORK,
            yunoUnderlayReadiness(networkAvailable = false, validated = false)
        )
        assertEquals(
            YunoUnderlayReadiness.WAITING_FOR_VALIDATION,
            yunoUnderlayReadiness(networkAvailable = true, validated = false)
        )
        assertEquals(
            YunoUnderlayReadiness.READY,
            yunoUnderlayReadiness(networkAvailable = true, validated = true)
        )
    }

    @Test
    fun missingUnderlayMapsToExplicitEmptyNetworkList() {
        assertTrue(yunoUnderlyingNetworkList<String>(null).isEmpty())
    }

    @Test
    fun availableUnderlayMapsToSinglePreferredNetwork() {
        assertEquals(listOf("wifi"), yunoUnderlyingNetworkList("wifi"))
    }

    @Test
    fun keepsCurrentValidatedNetworkWhenSeveralAreAvailable() {
        val selected = YunoNetworkSelector.select(
            listOf(
                YunoNetworkCandidate("wifi", "wlan0", validated = true),
                YunoNetworkCandidate("cellular", "rmnet_data0", validated = true)
            ),
            currentInterfaceName = "rmnet_data0"
        )
        assertEquals("cellular", selected?.network)
    }

    @Test
    fun prefersValidatedNetworkOverCurrentUnvalidatedNetwork() {
        val selected = YunoNetworkSelector.select(
            listOf(
                YunoNetworkCandidate("wifi", "wlan0", validated = false),
                YunoNetworkCandidate("cellular", "rmnet_data0", validated = true)
            ),
            currentInterfaceName = "wlan0"
        )
        assertEquals("cellular", selected?.network)
    }

    @Test
    fun keepsCurrentNetworkWhenNoCandidateIsValidated() {
        val selected = YunoNetworkSelector.select(
            listOf(
                YunoNetworkCandidate("wifi", "wlan0", validated = false),
                YunoNetworkCandidate("cellular", "rmnet_data0", validated = false)
            ),
            currentInterfaceName = "wlan0"
        )
        assertEquals("wifi", selected?.network)
    }

    @Test
    fun ignoresTunInterfacesAndBlankNames() {
        val selected = YunoNetworkSelector.select(
            listOf(
                YunoNetworkCandidate("tun", "tun0", validated = true),
                YunoNetworkCandidate("blank", " ", validated = true)
            ),
            currentInterfaceName = null
        )
        assertNull(selected)
    }

    @Test
    fun choosesDeterministicInterfaceWhenNoCurrentNetworkExists() {
        val selected = YunoNetworkSelector.select(
            listOf(
                YunoNetworkCandidate("z", "zeta0", validated = true),
                YunoNetworkCandidate("a", "alpha0", validated = true)
            ),
            currentInterfaceName = null
        )
        assertEquals("a", selected?.network)
    }
}
