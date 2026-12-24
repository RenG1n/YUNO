// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/** Keeps transient YouTube route failures from switching profiles on a single missed probe. */
internal object YunoRouteHealthPolicy {
    const val CHECK_INTERVAL_MS = 45_000L
    const val FAILURES_BEFORE_FAILOVER = 2
    const val PROBE_TIMEOUT_MS = 7_000

    fun nextConsecutiveFailures(current: Int, reachable: Boolean): Int =
        if (reachable) 0 else (current + 1).coerceAtLeast(0)

    fun shouldFailover(consecutiveFailures: Int): Boolean =
        consecutiveFailures >= FAILURES_BEFORE_FAILOVER
}
