// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class YunoAutoRoutePolicyTest {
    @Test
    fun waitsWhenNoPhysicalNetworkIsAvailable() {
        assertEquals(
            YunoAutoRoute.WAIT_FOR_NETWORK,
            YunoAutoRoutePolicy.decide(
                networkAvailable = false,
                directYouTubeReachable = false,
                proxyConfigured = true
            )
        )
    }

    @Test
    fun prefersDirectYouTubeWhenReachable() {
        assertEquals(
            YunoAutoRoute.DIRECT,
            YunoAutoRoutePolicy.decide(
                networkAvailable = true,
                directYouTubeReachable = true,
                proxyConfigured = true
            )
        )
    }

    @Test
    fun usesProxyOnlyWhenDirectRouteFailsAndConfigExists() {
        assertEquals(
            YunoAutoRoute.PROXY,
            YunoAutoRoutePolicy.decide(
                networkAvailable = true,
                directYouTubeReachable = false,
                proxyConfigured = true
            )
        )
    }

    @Test
    fun neverInventsFallbackWhenDirectAndProxyAreUnavailable() {
        assertEquals(
            YunoAutoRoute.NO_USABLE_ROUTE,
            YunoAutoRoutePolicy.decide(
                networkAvailable = true,
                directYouTubeReachable = false,
                proxyConfigured = false
            )
        )
    }
}
