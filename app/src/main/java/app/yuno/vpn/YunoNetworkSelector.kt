// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/**
 * Selects a physical network for Xray egress without treating an unvalidated
 * captive-portal network as preferable to a working connection.
 *
 * When multiple validated networks exist, keep the current interface to avoid
 * needless Xray restarts. If it disappears or loses validation, choose a
 * deterministic alternative.
 */
internal data class YunoNetworkCandidate<T>(
    val network: T,
    val interfaceName: String,
    val validated: Boolean
)

internal object YunoNetworkSelector {
    fun <T> select(
        candidates: List<YunoNetworkCandidate<T>>,
        currentInterfaceName: String?
    ): YunoNetworkCandidate<T>? {
        val usable = candidates.filter { candidate ->
            candidate.interfaceName.isNotBlank() &&
                !candidate.interfaceName.startsWith("tun", ignoreCase = true)
        }
        if (usable.isEmpty()) return null

        val validated = usable.filter(YunoNetworkCandidate<T>::validated)
        val preferredPool = validated.ifEmpty { usable }
        return preferredPool.firstOrNull { it.interfaceName == currentInterfaceName }
            ?: preferredPool.sortedBy { it.interfaceName }.first()
    }
}

/** Distinguishes an available underlay from one Android has validated for internet access. */
internal enum class YunoUnderlayReadiness {
    NO_NETWORK,
    WAITING_FOR_VALIDATION,
    READY
}

internal fun yunoUnderlayReadiness(
    networkAvailable: Boolean,
    validated: Boolean
): YunoUnderlayReadiness = when {
    !networkAvailable -> YunoUnderlayReadiness.NO_NETWORK
    !validated -> YunoUnderlayReadiness.WAITING_FOR_VALIDATION
    else -> YunoUnderlayReadiness.READY
}
