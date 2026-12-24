// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoAutoConnectPolicyTest {
    @Test fun disabledByDefaultDoesNotStartConnection() {
        assertFalse(
            YunoAutoConnectPolicy.shouldAutoConnect(
                enabled = false,
                routingMode = VpnRoutingMode.YUNO_ONLY,
                currentState = "DISCONNECTED",
                xrayRunning = false
            )
        )
    }

    @Test fun onlyAppOnlyRoutingCanAutoConnect() {
        assertTrue(
            YunoAutoConnectPolicy.shouldAutoConnect(
                enabled = true,
                routingMode = VpnRoutingMode.YUNO_ONLY,
                currentState = "DISCONNECTED",
                xrayRunning = false
            )
        )
        assertFalse(
            YunoAutoConnectPolicy.shouldAutoConnect(
                enabled = true,
                routingMode = VpnRoutingMode.SELECTED_APPS,
                currentState = "DISCONNECTED",
                xrayRunning = false
            )
        )
    }

    @Test fun doesNotStartOverAnAlreadyRunningXrayInstance() {
        assertFalse(
            YunoAutoConnectPolicy.shouldAutoConnect(
                enabled = true,
                routingMode = VpnRoutingMode.YUNO_ONLY,
                currentState = "CONNECTED",
                xrayRunning = true
            )
        )
    }

    @Test fun doesNotRestartAConnectionTransitionAlreadyInProgress() {
        listOf("CONNECTING", "RECONNECTING", "DISCONNECTING").forEach { state ->
            assertFalse(
                "Must not start while state is $state",
                YunoAutoConnectPolicy.shouldAutoConnect(
                    enabled = true,
                    routingMode = VpnRoutingMode.YUNO_ONLY,
                    currentState = state,
                    xrayRunning = false
                )
            )
        }
    }

    @Test fun retriesWhenPersistedConnectedStateHasNoRunningXray() {
        assertTrue(
            YunoAutoConnectPolicy.shouldAutoConnect(
                enabled = true,
                routingMode = VpnRoutingMode.YUNO_ONLY,
                currentState = "CONNECTED",
                xrayRunning = false
            )
        )
    }

    @Test fun permitsRetryAfterDisconnectedOrErrorState() {
        listOf("DISCONNECTED", "ERROR", null).forEach { state ->
            assertTrue(
                YunoAutoConnectPolicy.shouldAutoConnect(
                    enabled = true,
                    routingMode = VpnRoutingMode.YUNO_ONLY,
                    currentState = state,
                    xrayRunning = false
                )
            )
        }
    }
}
