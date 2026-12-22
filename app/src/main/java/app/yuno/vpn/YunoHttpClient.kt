// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.vpn

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * A single OkHttp client for image loading and Media3.
 *
 * The proxy selector is dynamic, but OkHttp can pool a socket created under a
 * previous route. YunoProxyRouting invalidates this client's calls and idle
 * sockets whenever the active route changes.
 */
object YunoHttpClient {
    private val clientDelegate = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient.Builder()
            .proxySelector(YunoProxyRouting.proxySelector)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    val client: OkHttpClient
        get() = clientDelegate.value

    internal fun invalidateConnections() {
        if (!clientDelegate.isInitialized()) return
        val current = clientDelegate.value
        current.dispatcher.cancelAll()
        current.connectionPool.evictAll()
    }
}
