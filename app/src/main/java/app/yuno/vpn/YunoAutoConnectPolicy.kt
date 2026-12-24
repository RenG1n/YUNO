// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/** Restricts launch-time auto-connect to an explicit opt-in and the app-only route. */
internal object YunoAutoConnectPolicy {
    private val activeStates = setOf(
        "CONNECTING",
        "CONNECTED",
        "RECONNECTING",
        "DISCONNECTING"
    )

    fun shouldAutoConnect(
        enabled: Boolean,
        routingMode: VpnRoutingMode,
        currentState: String?
    ): Boolean =
        enabled &&
            routingMode == VpnRoutingMode.YUNO_ONLY &&
            currentState !in activeStates
}
