// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/** Keeps transient YouTube route failures from switching profiles on a single missed probe. */
internal object YunoRouteHealthPolicy {
    const val DEFAULT_CHECK_INTERVAL_SECONDS = 45
    const val MIN_CHECK_INTERVAL_SECONDS = 15
    const val MAX_CHECK_INTERVAL_SECONDS = 120
    const val CHECK_INTERVAL_STEP_SECONDS = 15
    const val CHECK_INTERVAL_MS = DEFAULT_CHECK_INTERVAL_SECONDS * 1_000L
    const val FAILURES_BEFORE_FAILOVER = 2
    const val PROBE_TIMEOUT_MS = 7_000

    fun normalizeCheckIntervalSeconds(seconds: Int): Int =
        seconds.coerceIn(MIN_CHECK_INTERVAL_SECONDS, MAX_CHECK_INTERVAL_SECONDS)

    fun checkIntervalMillis(seconds: Int): Long =
        normalizeCheckIntervalSeconds(seconds) * 1_000L

    fun nextConsecutiveFailures(current: Int, reachable: Boolean): Int =
        if (reachable) 0 else (current + 1).coerceAtLeast(0)

    fun shouldFailover(consecutiveFailures: Int): Boolean =
        consecutiveFailures >= FAILURES_BEFORE_FAILOVER
}
