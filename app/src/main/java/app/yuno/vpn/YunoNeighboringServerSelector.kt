// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/**
 * Country metadata is inferred only from explicit labels or country-code
 * hostnames. IP addresses are intentionally not geolocated here: a server's
 * physical country cannot be proven from an arbitrary IP without a trusted
 * geolocation source or provider metadata.
 */
internal enum class YunoServerCountry(val code: String, val displayName: String) {
    NETHERLANDS("NL", "Нидерланды"),
    BELGIUM("BE", "Бельгия"),
    LUXEMBOURG("LU", "Люксембург"),
    FRANCE("FR", "Франция"),
    SWITZERLAND("CH", "Швейцария"),
    AUSTRIA("AT", "Австрия"),
    CZECHIA("CZ", "Чехия"),
    POLAND("PL", "Польша"),
    DENMARK("DK", "Дания")
}

internal object YunoNeighboringServerSelector {
    private val priority = listOf(
        YunoServerCountry.NETHERLANDS,
        YunoServerCountry.BELGIUM,
        YunoServerCountry.LUXEMBOURG,
        YunoServerCountry.FRANCE,
        YunoServerCountry.SWITZERLAND,
        YunoServerCountry.AUSTRIA,
        YunoServerCountry.CZECHIA,
        YunoServerCountry.POLAND,
        YunoServerCountry.DENMARK
    )

    fun countryOf(config: ProxyConfig): YunoServerCountry? {
        val label = "${config.name} ${config.server}".lowercase()
        val explicit = listOf(
            YunoServerCountry.NETHERLANDS to listOf("netherlands", "nederland", "нидерланд", "holland", "амстердам", "роттердам"),
            YunoServerCountry.BELGIUM to listOf("belgium", "belgie", "бельги", "brussels", "брюссел"),
            YunoServerCountry.LUXEMBOURG to listOf("luxembourg", "люксембург"),
            YunoServerCountry.FRANCE to listOf("france", "франци", "paris", "марсель"),
            YunoServerCountry.SWITZERLAND to listOf("switzerland", "schweiz", "швейцар", "zurich", "geneva"),
            YunoServerCountry.AUSTRIA to listOf("austria", "österreich", "австри", "vienna", "wien", "вена"),
            YunoServerCountry.CZECHIA to listOf("czech", "česko", "чехи", "prague", "прага"),
            YunoServerCountry.POLAND to listOf("poland", "polska", "польш", "warsaw", "варшав"),
            YunoServerCountry.DENMARK to listOf("denmark", "danmark", "дани", "copenhagen", "копенгаген")
        )
        explicit.firstOrNull { (_, terms) -> terms.any(label::contains) }?.let { return it.first }

        val host = config.server.trimEnd('.').lowercase()
        return priority.firstOrNull { country ->
            host.endsWith(".${country.code.lowercase()}")
        }
    }

    /** Returns only profiles with recognizable neighboring-country metadata. */
    fun candidates(configs: List<ProxyConfig>): List<ProxyConfig> =
        configs.filter { countryOf(it) != null }
            .sortedWith(compareBy<ProxyConfig> { priority.indexOf(countryOf(it)) }.thenBy { it.name.lowercase() })

    fun select(configs: List<ProxyConfig>): ProxyConfig? = candidates(configs).firstOrNull()
}
