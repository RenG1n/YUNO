// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/** Pure retry policy shared by the VPN service and its unit tests. */
internal object YunoReconnectPolicy {
    const val DEFAULT_MAX_ATTEMPTS = 5
    const val MIN_ATTEMPTS = 1
    const val MAX_ATTEMPTS = 10

    fun maxAttempts(configured: Int): Int =
        configured.coerceIn(MIN_ATTEMPTS, MAX_ATTEMPTS)

    fun canRetry(completedAttempts: Int, maximumAttempts: Int): Boolean =
        completedAttempts < maxAttempts(maximumAttempts)

    fun retryDelayMillis(attemptIndex: Int): Long {
        val exponent = attemptIndex.coerceAtLeast(0).coerceAtMost(4)
        return (5_000L shl exponent).coerceAtMost(60_000L)
    }
}
