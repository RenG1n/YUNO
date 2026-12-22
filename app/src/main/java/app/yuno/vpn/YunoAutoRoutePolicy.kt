// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/**
 * Result of the automatic route decision. This policy is deliberately pure:
 * network probing and starting/stopping Xray belong to the service layer.
 */
internal enum class YunoAutoRoute {
    DIRECT,
    PROXY,
    WAIT_FOR_NETWORK,
    NO_USABLE_ROUTE
}

internal object YunoAutoRoutePolicy {
    fun decide(
        networkAvailable: Boolean,
        directYouTubeReachable: Boolean,
        proxyConfigured: Boolean
    ): YunoAutoRoute {
        if (!networkAvailable) return YunoAutoRoute.WAIT_FOR_NETWORK
        if (directYouTubeReachable) return YunoAutoRoute.DIRECT
        return if (proxyConfigured) YunoAutoRoute.PROXY else YunoAutoRoute.NO_USABLE_ROUTE
    }
}
