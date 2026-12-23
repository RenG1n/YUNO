// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.vpn

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Process-local HTTP proxy routing for YUNO-only mode.
 *
 * The selector is installed once for this Android app process. While the local
 * Xray SOCKS endpoint is active, HTTP clients in this process use it; otherwise
 * the previously configured system selector is preserved.
 */
/**
 * Restore the loopback guard after process death when YUNO-only routing had
 * been requested. The guard deliberately remains active until explicit stop.
 */
internal fun shouldRestoreLocalProxyGuard(
    mode: VpnRoutingMode,
    persistedState: String?
): Boolean =
    mode == VpnRoutingMode.YUNO_ONLY && persistedState in setOf(
        YunoVpnService.STATE_CONNECTING,
        YunoVpnService.STATE_CONNECTED,
        YunoVpnService.STATE_RECONNECTING,
        YunoVpnService.STATE_ERROR
    )

object YunoProxyRouting {
    @Volatile
    private var activeProxy: Proxy? = null

    @Volatile
    private var previousSelector: ProxySelector? = null

    private val routeListeners = CopyOnWriteArraySet<() -> Unit>()

    /** True while the process must keep HTTP traffic pinned to the local SOCKS endpoint. */
    val isLocalProxyActive: Boolean
        get() = activeProxy != null

    val proxySelector: ProxySelector = object : ProxySelector() {
        override fun select(uri: URI): List<Proxy> {
            activeProxy?.let { return listOf(it) }
            return previousSelector?.let { selector ->
                runCatching { selector.select(uri) }.getOrNull()
                    ?.takeIf { it.isNotEmpty() }
            } ?: listOf(Proxy.NO_PROXY)
        }

        override fun connectFailed(uri: URI, socketAddress: SocketAddress, failure: IOException) {
            // Do not fall back to a direct connection when the local proxy fails.
            if (activeProxy == null) {
                runCatching { previousSelector?.connectFailed(uri, socketAddress, failure) }
            }
        }
    }

    @Synchronized
    fun installProcessProxySelector(): Boolean {
        if (ProxySelector.getDefault() === proxySelector) return true
        previousSelector = ProxySelector.getDefault()
        return runCatching {
            ProxySelector.setDefault(proxySelector)
            ProxySelector.getDefault() === proxySelector
        }.getOrDefault(false)
    }

    fun activateLocalProxy(port: Int, notifyClients: Boolean = true) {
        require(port in 1..65535) { "Некорректный локальный SOCKS-порт." }
        val nextProxy = Proxy(
            Proxy.Type.SOCKS,
            InetSocketAddress(LOCAL_HOST, port)
        )
        if (activeProxy == nextProxy) return
        activeProxy = nextProxy
        // Install the fail-closed selector and evict any old direct sockets
        // immediately, but defer player restart until Xray has opened SOCKS.
        notifyRouteChanged(notifyClients)
    }

    fun deactivateLocalProxy() {
        if (activeProxy == null) return
        activeProxy = null
        notifyRouteChanged()
    }

    /** Invalidate pooled requests after the underlying Android network changes. */
    fun refreshActiveRoute() {
        if (activeProxy != null) notifyRouteChanged()
    }

    fun addRouteListener(listener: () -> Unit) {
        routeListeners += listener
    }

    fun removeRouteListener(listener: () -> Unit) {
        routeListeners -= listener
    }

    private fun notifyRouteChanged(notifyClients: Boolean = true) {
        // Prevent a pooled direct connection from surviving a route switch.
        YunoHttpClient.invalidateConnections()
        if (notifyClients) {
            routeListeners.forEach { listener ->
                runCatching { listener() }
            }
        }
    }

    private const val LOCAL_HOST = "127.0.0.1"
}
