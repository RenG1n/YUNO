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

    @Test fun defaultHealthCheckIntervalIsFortyFiveSeconds() {
        assertEquals(45, YunoRouteHealthPolicy.DEFAULT_CHECK_INTERVAL_SECONDS)
        assertEquals(45_000L, YunoRouteHealthPolicy.checkIntervalMillis(45))
    }

    @Test fun healthCheckIntervalIsClampedToSupportedRange() {
        assertEquals(15, YunoRouteHealthPolicy.normalizeCheckIntervalSeconds(-10))
        assertEquals(120, YunoRouteHealthPolicy.normalizeCheckIntervalSeconds(900))
        assertEquals(15_000L, YunoRouteHealthPolicy.checkIntervalMillis(0))
        assertEquals(120_000L, YunoRouteHealthPolicy.checkIntervalMillis(999))
    }

    @Test fun customHealthCheckIntervalsAreConvertedToMilliseconds() {
        assertEquals(30_000L, YunoRouteHealthPolicy.checkIntervalMillis(30))
        assertEquals(90_000L, YunoRouteHealthPolicy.checkIntervalMillis(90))
    }
}
