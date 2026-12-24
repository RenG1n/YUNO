// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/** Restricts launch-time auto-connect to an explicit opt-in and the app-only route. */
internal object YunoAutoConnectPolicy {
    private val transitionalStates = setOf(
        "CONNECTING",
        "RECONNECTING",
        "DISCONNECTING"
    )

    fun shouldAutoConnect(
        enabled: Boolean,
        routingMode: VpnRoutingMode,
        currentState: String?,
        xrayRunning: Boolean
    ): Boolean =
        enabled &&
            routingMode == VpnRoutingMode.YUNO_ONLY &&
            !xrayRunning &&
            (currentState == null || currentState !in transitionalStates)
}
