// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoProxyRoutingTest {
    @Test
    fun activeRouteUsesOnlyLoopbackSocksProxy() {
        YunoProxyRouting.activateLocalProxy(10808)
        try {
            val selected = YunoProxyRouting.proxySelector
                .select(URI("https://www.youtube.com/watch?v=test"))

            assertEquals(1, selected.size)
            val proxy = selected.single()
            assertEquals(Proxy.Type.SOCKS, proxy.type())
            val endpoint = proxy.address() as InetSocketAddress
            assertEquals("127.0.0.1", endpoint.hostString)
            assertEquals(10808, endpoint.port)
        } finally {
            YunoProxyRouting.deactivateLocalProxy()
        }
    }

    @Test
    fun invalidLocalProxyPortIsRejected() {
        val failure = runCatching {
            YunoProxyRouting.activateLocalProxy(65_536)
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(null, YunoProxyRouting.activeProxyForTests())
    }

    @Test
    fun activeRouteDoesNotOfferDirectFallback() {
        YunoProxyRouting.activateLocalProxy(10808)
        try {
            val selected = YunoProxyRouting.proxySelector
                .select(URI("https://www.youtube.com"))

            assertTrue(selected.none { it == Proxy.NO_PROXY })
            assertEquals(1, selected.size)
            assertEquals(Proxy.Type.SOCKS, selected.single().type())
        } finally {
            YunoProxyRouting.deactivateLocalProxy()
        }
    }
}
