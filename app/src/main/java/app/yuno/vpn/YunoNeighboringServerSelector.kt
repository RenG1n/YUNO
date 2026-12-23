// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

/**
 * Country metadata is inferred only from explicit labels or country-code
 * hostnames. IP addresses are intentionally not geolocated here: a server's
 * physical country cannot be proven from an arbitrary IP without trusted
 * provider metadata or a geolocation source.
 */
internal enum class YunoServerCountry(val code: String, val displayName: String) {
    GERMANY("DE", "Германия"),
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
        YunoServerCountry.DENMARK,
        YunoServerCountry.GERMANY
    )

    private val neighbors = mapOf(
        YunoServerCountry.GERMANY to setOf(
            YunoServerCountry.NETHERLANDS, YunoServerCountry.BELGIUM,
            YunoServerCountry.LUXEMBOURG, YunoServerCountry.FRANCE,
            YunoServerCountry.SWITZERLAND, YunoServerCountry.AUSTRIA,
            YunoServerCountry.CZECHIA, YunoServerCountry.POLAND,
            YunoServerCountry.DENMARK
        ),
        YunoServerCountry.NETHERLANDS to setOf(YunoServerCountry.GERMANY, YunoServerCountry.BELGIUM),
        YunoServerCountry.BELGIUM to setOf(YunoServerCountry.GERMANY, YunoServerCountry.NETHERLANDS, YunoServerCountry.LUXEMBOURG, YunoServerCountry.FRANCE),
        YunoServerCountry.LUXEMBOURG to setOf(YunoServerCountry.GERMANY, YunoServerCountry.BELGIUM, YunoServerCountry.FRANCE),
        YunoServerCountry.FRANCE to setOf(YunoServerCountry.GERMANY, YunoServerCountry.BELGIUM, YunoServerCountry.LUXEMBOURG, YunoServerCountry.SWITZERLAND),
        YunoServerCountry.SWITZERLAND to setOf(YunoServerCountry.GERMANY, YunoServerCountry.FRANCE, YunoServerCountry.AUSTRIA),
        YunoServerCountry.AUSTRIA to setOf(YunoServerCountry.GERMANY, YunoServerCountry.SWITZERLAND, YunoServerCountry.CZECHIA),
        YunoServerCountry.CZECHIA to setOf(YunoServerCountry.GERMANY, YunoServerCountry.AUSTRIA, YunoServerCountry.POLAND),
        YunoServerCountry.POLAND to setOf(YunoServerCountry.GERMANY, YunoServerCountry.CZECHIA, YunoServerCountry.DENMARK),
        YunoServerCountry.DENMARK to setOf(YunoServerCountry.GERMANY, YunoServerCountry.POLAND)
    )

    fun countryOf(config: ProxyConfig): YunoServerCountry? {
        val label = "${config.name} ${config.server}".lowercase()
        val explicit = listOf(
            YunoServerCountry.GERMANY to listOf("germany", "deutschland", "германи", "berlin", "frankfurt", "мюнхен"),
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
        return YunoServerCountry.entries.firstOrNull { country ->
            host.endsWith(".${country.code.lowercase()}")
        }
    }

    /** Sorted list of supported neighboring countries for the selected origin. */
    fun availableNeighborCountries(originCountry: YunoServerCountry): List<YunoServerCountry> =
        priority.filter { it in neighbors[originCountry].orEmpty() }

    /** Profiles matching one explicitly selected neighboring country. */
    fun candidatesInCountry(
        configs: List<ProxyConfig>,
        originCountry: YunoServerCountry,
        country: YunoServerCountry
    ): List<ProxyConfig> {
        if (country !in neighbors[originCountry].orEmpty()) return emptyList()
        return configs.filter { countryOf(it) == country }
            .sortedBy { it.name.lowercase() }
    }

    fun selectInCountry(
        configs: List<ProxyConfig>,
        originCountry: YunoServerCountry,
        country: YunoServerCountry
    ): ProxyConfig? = candidatesInCountry(configs, originCountry, country).firstOrNull()

    /** Only profiles in countries adjacent to the user's selected home country. */
    fun candidates(
        configs: List<ProxyConfig>,
        originCountry: YunoServerCountry,
        preferredCountry: YunoServerCountry? = null
    ): List<ProxyConfig> {
        val allowed = neighbors[originCountry].orEmpty()
        return configs.filter { countryOf(it) in allowed }
            .sortedWith(
                compareBy<ProxyConfig> { if (countryOf(it) == preferredCountry) 0 else 1 }
                    .thenBy { priority.indexOf(countryOf(it)) }
                    .thenBy { it.name.lowercase() }
            )
    }

    fun select(
        configs: List<ProxyConfig>,
        originCountry: YunoServerCountry,
        preferredCountry: YunoServerCountry? = null
    ): ProxyConfig? = candidates(configs, originCountry, preferredCountry).firstOrNull()
}
