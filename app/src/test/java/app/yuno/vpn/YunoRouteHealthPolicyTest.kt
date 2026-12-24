// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoRouteHealthPolicyTest {
    @Test fun requiresTwoConsecutiveFailuresBeforeFailover() {
        assertFalse(YunoRouteHealthPolicy.shouldFailover(0))
        assertFalse(YunoRouteHealthPolicy.shouldFailover(1))
        assertTrue(YunoRouteHealthPolicy.shouldFailover(2))
    }

    @Test fun successfulProbeResetsConsecutiveFailureCount() {
        assertEquals(0, YunoRouteHealthPolicy.nextConsecutiveFailures(1, true))
        assertEquals(2, YunoRouteHealthPolicy.nextConsecutiveFailures(1, false))
    }
}
