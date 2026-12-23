// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoReconnectPolicyTest {
    @Test fun clampsConfiguredAttemptsToSupportedRange() {
        assertEquals(1, YunoReconnectPolicy.maxAttempts(0))
        assertEquals(7, YunoReconnectPolicy.maxAttempts(7))
        assertEquals(10, YunoReconnectPolicy.maxAttempts(99))
    }

    @Test fun retryCountStopsAtConfiguredMaximum() {
        assertTrue(YunoReconnectPolicy.canRetry(0, 3))
        assertTrue(YunoReconnectPolicy.canRetry(2, 3))
        assertFalse(YunoReconnectPolicy.canRetry(3, 3))
    }

    @Test fun retryDelayUsesBoundedExponentialBackoff() {
        assertEquals(5_000L, YunoReconnectPolicy.retryDelayMillis(0))
        assertEquals(10_000L, YunoReconnectPolicy.retryDelayMillis(1))
        assertEquals(20_000L, YunoReconnectPolicy.retryDelayMillis(2))
        assertEquals(40_000L, YunoReconnectPolicy.retryDelayMillis(3))
        assertEquals(60_000L, YunoReconnectPolicy.retryDelayMillis(4))
        assertEquals(60_000L, YunoReconnectPolicy.retryDelayMillis(8))
    }
}
