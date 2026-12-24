// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/**
 * Resolver addresses shared by Android's VPN interface and Xray.
 *
 * Keeping one source of truth prevents the system resolver list from drifting
 * away from the DNS upstreams embedded in Xray configurations.
 */
internal object YunoDnsServers {
    val ipv4: List<String> = listOf(
        "1.1.1.1",
        "1.0.0.1"
    )

    val ipv6: List<String> = listOf(
        "2606:4700:4700::1111",
        "2606:4700:4700::1001"
    )

    val all: List<String> = ipv4 + ipv6
}
