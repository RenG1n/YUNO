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
    RUSSIA("RU", "Россия"),
    NETHERLANDS("NL", "Нидерланды"),
    BELGIUM("BE", "Бельгия"),
    LUXEMBOURG("LU", "Люксембург"),
    FRANCE("FR", "Франция"),
    SWITZERLAND("CH", "Швейцария"),
    AUSTRIA("AT", "Австрия"),
    CZECHIA("CZ", "Чехия"),
    POLAND("PL", "Польша"),
    DENMARK("DK", "Дания"), ITALY("IT", "Италия"), LIECHTENSTEIN("LI", "Лихтенштейн"),
    SLOVAKIA("SK", "Словакия"), HUNGARY("HU", "Венгрия"), SLOVENIA("SI", "Словения"),
    CROATIA("HR", "Хорватия"), BOSNIA_HERZEGOVINA("BA", "Босния и Герцеговина"),
    SWEDEN("SE", "Швеция"), NORWAY("NO", "Норвегия"), FINLAND("FI", "Финляндия"),
    ESTONIA("EE", "Эстония"), LATVIA("LV", "Латвия"), LITHUANIA("LT", "Литва"),
    UKRAINE("UA", "Украина"), BELARUS("BY", "Беларусь"),
    KAZAKHSTAN("KZ", "Казахстан"), GEORGIA("GE", "Грузия"), AZERBAIJAN("AZ", "Азербайджан"),
    CHINA("CN", "Китай"), MONGOLIA("MN", "Монголия"), NORTH_KOREA("KP", "Северная Корея"),
    ROMANIA("RO", "Румыния"),
    BULGARIA("BG", "Болгария"), GREECE("GR", "Греция"), SERBIA("RS", "Сербия"),
    SPAIN("ES", "Испания"), PORTUGAL("PT", "Португалия"), UNITED_KINGDOM("UK", "Великобритания"),
    IRELAND("IE", "Ирландия"), UNITED_STATES("US", "США"), CANADA("CA", "Канада"), MEXICO("MX", "Мексика")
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
        YunoServerCountry.DENMARK, YunoServerCountry.ITALY, YunoServerCountry.LIECHTENSTEIN,
        YunoServerCountry.SLOVAKIA, YunoServerCountry.HUNGARY, YunoServerCountry.SLOVENIA,
        YunoServerCountry.CROATIA, YunoServerCountry.BOSNIA_HERZEGOVINA, YunoServerCountry.SWEDEN,
        YunoServerCountry.NORWAY, YunoServerCountry.FINLAND, YunoServerCountry.ESTONIA,
        YunoServerCountry.LATVIA, YunoServerCountry.LITHUANIA, YunoServerCountry.UKRAINE,
        YunoServerCountry.BELARUS, YunoServerCountry.ROMANIA, YunoServerCountry.BULGARIA,
        YunoServerCountry.GREECE, YunoServerCountry.SERBIA, YunoServerCountry.SPAIN,
        YunoServerCountry.PORTUGAL, YunoServerCountry.UNITED_KINGDOM, YunoServerCountry.IRELAND,
        YunoServerCountry.UNITED_STATES, YunoServerCountry.CANADA, YunoServerCountry.MEXICO,
        YunoServerCountry.GERMANY, YunoServerCountry.RUSSIA,
        YunoServerCountry.KAZAKHSTAN, YunoServerCountry.GEORGIA,
        YunoServerCountry.AZERBAIJAN, YunoServerCountry.CHINA,
        YunoServerCountry.MONGOLIA, YunoServerCountry.NORTH_KOREA
    )

    private val neighbors = mapOf(
        YunoServerCountry.GERMANY to setOf(
            YunoServerCountry.NETHERLANDS, YunoServerCountry.BELGIUM,
            YunoServerCountry.LUXEMBOURG, YunoServerCountry.FRANCE,
            YunoServerCountry.SWITZERLAND, YunoServerCountry.AUSTRIA,
            YunoServerCountry.CZECHIA, YunoServerCountry.POLAND,
            YunoServerCountry.DENMARK
        ),
        // Russia's land-border neighbors, including the Kaliningrad border with Poland.
        YunoServerCountry.RUSSIA to setOf(
            YunoServerCountry.NORWAY, YunoServerCountry.FINLAND,
            YunoServerCountry.ESTONIA, YunoServerCountry.LATVIA,
            YunoServerCountry.LITHUANIA, YunoServerCountry.POLAND,
            YunoServerCountry.BELARUS, YunoServerCountry.UKRAINE,
            YunoServerCountry.GEORGIA, YunoServerCountry.AZERBAIJAN,
            YunoServerCountry.KAZAKHSTAN, YunoServerCountry.CHINA,
            YunoServerCountry.MONGOLIA, YunoServerCountry.NORTH_KOREA
        ),
        YunoServerCountry.NETHERLANDS to setOf(YunoServerCountry.GERMANY, YunoServerCountry.BELGIUM),
        YunoServerCountry.BELGIUM to setOf(YunoServerCountry.GERMANY, YunoServerCountry.NETHERLANDS, YunoServerCountry.LUXEMBOURG, YunoServerCountry.FRANCE),
        YunoServerCountry.LUXEMBOURG to setOf(YunoServerCountry.GERMANY, YunoServerCountry.BELGIUM, YunoServerCountry.FRANCE),
        YunoServerCountry.FRANCE to setOf(YunoServerCountry.GERMANY, YunoServerCountry.BELGIUM, YunoServerCountry.LUXEMBOURG, YunoServerCountry.SWITZERLAND, YunoServerCountry.ITALY, YunoServerCountry.SPAIN),
        YunoServerCountry.SWITZERLAND to setOf(YunoServerCountry.GERMANY, YunoServerCountry.FRANCE, YunoServerCountry.AUSTRIA, YunoServerCountry.ITALY, YunoServerCountry.LIECHTENSTEIN),
        YunoServerCountry.AUSTRIA to setOf(YunoServerCountry.GERMANY, YunoServerCountry.SWITZERLAND, YunoServerCountry.CZECHIA, YunoServerCountry.ITALY, YunoServerCountry.LIECHTENSTEIN, YunoServerCountry.SLOVAKIA, YunoServerCountry.HUNGARY, YunoServerCountry.SLOVENIA),
        YunoServerCountry.CZECHIA to setOf(YunoServerCountry.GERMANY, YunoServerCountry.AUSTRIA, YunoServerCountry.POLAND),
        YunoServerCountry.POLAND to setOf(YunoServerCountry.GERMANY, YunoServerCountry.CZECHIA, YunoServerCountry.DENMARK),
        YunoServerCountry.DENMARK to setOf(YunoServerCountry.GERMANY, YunoServerCountry.POLAND, YunoServerCountry.SWEDEN),
        YunoServerCountry.ITALY to setOf(YunoServerCountry.FRANCE, YunoServerCountry.SWITZERLAND, YunoServerCountry.AUSTRIA, YunoServerCountry.SLOVENIA),
        YunoServerCountry.LIECHTENSTEIN to setOf(YunoServerCountry.SWITZERLAND, YunoServerCountry.AUSTRIA),
        YunoServerCountry.SLOVAKIA to setOf(YunoServerCountry.CZECHIA, YunoServerCountry.POLAND, YunoServerCountry.AUSTRIA, YunoServerCountry.HUNGARY, YunoServerCountry.UKRAINE),
        YunoServerCountry.HUNGARY to setOf(YunoServerCountry.AUSTRIA, YunoServerCountry.SLOVAKIA, YunoServerCountry.SLOVENIA, YunoServerCountry.CROATIA, YunoServerCountry.SERBIA, YunoServerCountry.ROMANIA, YunoServerCountry.UKRAINE),
        YunoServerCountry.SLOVENIA to setOf(YunoServerCountry.ITALY, YunoServerCountry.AUSTRIA, YunoServerCountry.HUNGARY, YunoServerCountry.CROATIA),
        YunoServerCountry.CROATIA to setOf(YunoServerCountry.SLOVENIA, YunoServerCountry.HUNGARY, YunoServerCountry.SERBIA, YunoServerCountry.BOSNIA_HERZEGOVINA),
        YunoServerCountry.BOSNIA_HERZEGOVINA to setOf(YunoServerCountry.CROATIA, YunoServerCountry.SERBIA),
        YunoServerCountry.SWEDEN to setOf(YunoServerCountry.NORWAY, YunoServerCountry.FINLAND, YunoServerCountry.DENMARK),
        YunoServerCountry.NORWAY to setOf(YunoServerCountry.SWEDEN, YunoServerCountry.FINLAND),
        YunoServerCountry.FINLAND to setOf(YunoServerCountry.SWEDEN, YunoServerCountry.NORWAY),
        YunoServerCountry.ESTONIA to setOf(YunoServerCountry.LATVIA, YunoServerCountry.FINLAND),
        YunoServerCountry.LATVIA to setOf(YunoServerCountry.ESTONIA, YunoServerCountry.LITHUANIA, YunoServerCountry.BELARUS),
        YunoServerCountry.LITHUANIA to setOf(YunoServerCountry.LATVIA, YunoServerCountry.POLAND, YunoServerCountry.BELARUS),
        YunoServerCountry.UKRAINE to setOf(YunoServerCountry.POLAND, YunoServerCountry.SLOVAKIA, YunoServerCountry.HUNGARY, YunoServerCountry.ROMANIA, YunoServerCountry.BELARUS),
        YunoServerCountry.BELARUS to setOf(YunoServerCountry.POLAND, YunoServerCountry.LITHUANIA, YunoServerCountry.LATVIA, YunoServerCountry.UKRAINE),
        YunoServerCountry.KAZAKHSTAN to setOf(YunoServerCountry.CHINA),
        YunoServerCountry.GEORGIA to emptySet(),
        YunoServerCountry.AZERBAIJAN to emptySet(),
        YunoServerCountry.CHINA to setOf(YunoServerCountry.KAZAKHSTAN, YunoServerCountry.MONGOLIA, YunoServerCountry.NORTH_KOREA),
        YunoServerCountry.MONGOLIA to setOf(YunoServerCountry.CHINA),
        YunoServerCountry.NORTH_KOREA to setOf(YunoServerCountry.CHINA),
        YunoServerCountry.ROMANIA to setOf(YunoServerCountry.UKRAINE, YunoServerCountry.HUNGARY, YunoServerCountry.SERBIA, YunoServerCountry.BULGARIA),
        YunoServerCountry.BULGARIA to setOf(YunoServerCountry.ROMANIA, YunoServerCountry.SERBIA, YunoServerCountry.GREECE),
        YunoServerCountry.GREECE to setOf(YunoServerCountry.BULGARIA),
        YunoServerCountry.SERBIA to setOf(YunoServerCountry.HUNGARY, YunoServerCountry.CROATIA, YunoServerCountry.BOSNIA_HERZEGOVINA, YunoServerCountry.BULGARIA, YunoServerCountry.ROMANIA),
        YunoServerCountry.SPAIN to setOf(YunoServerCountry.PORTUGAL, YunoServerCountry.FRANCE),
        YunoServerCountry.PORTUGAL to setOf(YunoServerCountry.SPAIN),
        YunoServerCountry.UNITED_KINGDOM to setOf(YunoServerCountry.IRELAND),
        YunoServerCountry.IRELAND to setOf(YunoServerCountry.UNITED_KINGDOM),
        YunoServerCountry.UNITED_STATES to setOf(YunoServerCountry.CANADA, YunoServerCountry.MEXICO),
        YunoServerCountry.CANADA to setOf(YunoServerCountry.UNITED_STATES),
        YunoServerCountry.MEXICO to setOf(YunoServerCountry.UNITED_STATES)
    )

    fun countryOf(
        config: ProxyConfig,
        countryOverrides: Map<String, YunoServerCountry> = emptyMap()
    ): YunoServerCountry? {
        countryOverrides[config.id]?.let { return it }
        val label = "${config.name} ${config.server}".lowercase()
        val explicit = listOf(
            YunoServerCountry.GERMANY to listOf("germany", "deutschland", "германи", "berlin", "frankfurt", "мюнхен"),
            YunoServerCountry.RUSSIA to listOf("russia", "russian", "росси", "россия", "москва", "moscow", "санкт-петербург", "saint petersburg", "новосибирск", "novosibirsk"),
            YunoServerCountry.NETHERLANDS to listOf("netherlands", "nederland", "нидерланд", "holland", "амстердам", "роттердам"),
            YunoServerCountry.BELGIUM to listOf("belgium", "belgie", "бельги", "brussels", "брюссел"),
            YunoServerCountry.LUXEMBOURG to listOf("luxembourg", "люксембург"),
            YunoServerCountry.FRANCE to listOf("france", "франци", "paris", "марсель"),
            YunoServerCountry.SWITZERLAND to listOf("switzerland", "schweiz", "швейцар", "zurich", "geneva"),
            YunoServerCountry.AUSTRIA to listOf("austria", "österreich", "австри", "vienna", "wien", "вена"),
            YunoServerCountry.CZECHIA to listOf("czech", "česko", "чехи", "prague", "прага"),
            YunoServerCountry.POLAND to listOf("poland", "polska", "польш", "warsaw", "варшав"),
            YunoServerCountry.DENMARK to listOf("denmark", "danmark", "дани", "copenhagen", "копенгаген"),
            YunoServerCountry.ITALY to listOf("italy", "italia", "итал", "rome", "milan", "рим", "милан"),
            YunoServerCountry.LIECHTENSTEIN to listOf("liechtenstein", "лихтенштейн"),
            YunoServerCountry.SLOVAKIA to listOf("slovakia", "slovensko", "словаки", "bratislava", "братислава"),
            YunoServerCountry.HUNGARY to listOf("hungary", "magyar", "венгр", "budapest", "будапешт"),
            YunoServerCountry.SLOVENIA to listOf("slovenia", "slovenija", "словени", "ljubljana", "любляна"),
            YunoServerCountry.CROATIA to listOf("croatia", "hrvatska", "хорват", "zagreb", "загреб"),
            YunoServerCountry.BOSNIA_HERZEGOVINA to listOf("bosnia", "bosna", "босни", "sarajevo", "сараево"),
            YunoServerCountry.SWEDEN to listOf("sweden", "sverige", "швеци", "stockholm", "стокгольм"),
            YunoServerCountry.NORWAY to listOf("norway", "norge", "норвег", "oslo", "осло"),
            YunoServerCountry.FINLAND to listOf("finland", "suomi", "финлян", "helsinki", "хельсинки"),
            YunoServerCountry.ESTONIA to listOf("estonia", "eesti", "эстони", "tallinn", "таллин"),
            YunoServerCountry.LATVIA to listOf("latvia", "latvija", "латви", "riga", "рига"),
            YunoServerCountry.LITHUANIA to listOf("lithuania", "lietuva", "литв", "vilnius", "вильнюс"),
            YunoServerCountry.UKRAINE to listOf("ukraine", "украин", "kyiv", "киев", "odesa", "одесса"),
            YunoServerCountry.BELARUS to listOf("belarus", "беларус", "минск", "minsk"),
            YunoServerCountry.KAZAKHSTAN to listOf("kazakhstan", "казахстан", "алматы", "almaty", "астана", "astana"),
            YunoServerCountry.GEORGIA to listOf("georgia", "საქართველო", "груз", "тбилиси", "tbilisi"),
            YunoServerCountry.AZERBAIJAN to listOf("azerbaijan", "азербайджан", "баку", "baku"),
            YunoServerCountry.CHINA to listOf("china", "китай", "beijing", "пекин", "shanghai", "шанхай"),
            YunoServerCountry.MONGOLIA to listOf("mongolia", "монгол", "улаанбаатар", "ulaanbaatar"),
            YunoServerCountry.NORTH_KOREA to listOf("north korea", "dprk", "северная корея", "кндр"),
            YunoServerCountry.ROMANIA to listOf("romania", "românia", "румын", "bucharest", "бухарест"),
            YunoServerCountry.BULGARIA to listOf("bulgaria", "българия", "болгари", "sofia", "софия"),
            YunoServerCountry.GREECE to listOf("greece", "ellada", "греци", "athens", "афины"),
            YunoServerCountry.SERBIA to listOf("serbia", "srbija", "серби", "belgrade", "белград"),
            YunoServerCountry.SPAIN to listOf("spain", "españa", "испани", "madrid", "мадрид"),
            YunoServerCountry.PORTUGAL to listOf("portugal", "португал", "lisbon", "лиссабон"),
            YunoServerCountry.UNITED_KINGDOM to listOf("united kingdom", "great britain", "britain", "великобрит", "london", "лондон"),
            YunoServerCountry.IRELAND to listOf("ireland", "éire", "ирланд", "dublin", "дублин"),
            YunoServerCountry.UNITED_STATES to listOf("united states", "usa", "сша", "america", "new york", "los angeles"),
            YunoServerCountry.CANADA to listOf("canada", "канада", "toronto", "монреаль", "montreal"),
            YunoServerCountry.MEXICO to listOf("mexico", "méxico", "мексик", "mexico city")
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
        country: YunoServerCountry,
        countryOverrides: Map<String, YunoServerCountry> = emptyMap()
    ): List<ProxyConfig> {
        if (country !in neighbors[originCountry].orEmpty()) return emptyList()
        return configs.filter { countryOf(it, countryOverrides) == country }
            .sortedBy { it.name.lowercase() }
    }

    fun selectInCountry(
        configs: List<ProxyConfig>,
        originCountry: YunoServerCountry,
        country: YunoServerCountry,
        countryOverrides: Map<String, YunoServerCountry> = emptyMap()
    ): ProxyConfig? = candidatesInCountry(configs, originCountry, country, countryOverrides).firstOrNull()

    /** Only profiles in countries adjacent to the user's selected home country. */
    fun candidates(
        configs: List<ProxyConfig>,
        originCountry: YunoServerCountry,
        preferredCountry: YunoServerCountry? = null,
        countryOverrides: Map<String, YunoServerCountry> = emptyMap()
    ): List<ProxyConfig> {
        val allowed = neighbors[originCountry].orEmpty()
        return configs.filter { countryOf(it, countryOverrides) in allowed }
            .sortedWith(
                compareBy<ProxyConfig> { if (countryOf(it, countryOverrides) == preferredCountry) 0 else 1 }
                    .thenBy { priority.indexOf(countryOf(it, countryOverrides)) }
                    .thenBy { it.name.lowercase() }
            )
    }

    fun select(
        configs: List<ProxyConfig>,
        originCountry: YunoServerCountry,
        preferredCountry: YunoServerCountry? = null,
        countryOverrides: Map<String, YunoServerCountry> = emptyMap()
    ): ProxyConfig? = candidates(configs, originCountry, preferredCountry, countryOverrides).firstOrNull()
}
