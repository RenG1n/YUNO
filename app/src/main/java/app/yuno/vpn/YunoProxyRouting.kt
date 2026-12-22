// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.vpn

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

/**
 * Process-local HTTP proxy routing for YUNO-only mode.
 *
 * The selector is installed once for this Android app process. While the local
 * Xray SOCKS endpoint is active, HTTP clients in this process use it; otherwise
 * the previously configured system selector is preserved.
 */
object YunoProxyRouting {
    @Volatile
    private var activeProxy: Proxy? = null

    @Volatile
    private var previousSelector: ProxySelector? = null

    @Volatile
    private var installed = false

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
        if (ProxySelector.getDefault() === proxySelector) {
            installed = true
            return true
        }
        previousSelector = ProxySelector.getDefault()
        return runCatching {
            ProxySelector.setDefault(proxySelector)
            installed = ProxySelector.getDefault() === proxySelector
            installed
        }.getOrDefault(false)
    }

    fun isProcessProxySelectorInstalled(): Boolean =
        installed && ProxySelector.getDefault() === proxySelector

    fun activateLocalProxy(port: Int) {
        require(port in 1..65535) { "Некорректный локальный SOCKS-порт." }
        activeProxy = Proxy(
            Proxy.Type.SOCKS,
            InetSocketAddress(LOCAL_HOST, port)
        )
    }

    fun deactivateLocalProxy() {
        activeProxy = null
    }

    internal fun activeProxyForTests(): Proxy? = activeProxy

    private const val LOCAL_HOST = "127.0.0.1"
}
