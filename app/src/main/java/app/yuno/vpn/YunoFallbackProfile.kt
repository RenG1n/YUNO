// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.json.JSONArray
import org.json.JSONObject

/** A volatile, in-memory-only alternative profile passed to the local proxy service. */
data class YunoFallbackProfile(
    val profileId: String,
    val profileName: String,
    val configJson: String
)

internal object YunoFallbackProfileCodec {
    const val MAX_PROFILES = 8
    private const val MAX_PROFILE_JSON_CHARS = 64_000
    private const val MAX_ENCODED_CHARS = 512_000

    fun encode(profiles: List<YunoFallbackProfile>): String {
        val array = JSONArray()
        var totalChars = 2
        profiles.take(MAX_PROFILES).forEach { profile ->
            if (profile.profileId.isBlank() || profile.profileId.length > 160) return@forEach
            if (profile.profileName.isBlank() || profile.profileName.length > 160) return@forEach
            if (profile.configJson.isBlank() || profile.configJson.length > MAX_PROFILE_JSON_CHARS) return@forEach
            val item = JSONObject()
                .put("id", profile.profileId)
                .put("name", profile.profileName)
                .put("config", profile.configJson)
            val itemLength = item.toString().length + 1
            if (totalChars + itemLength > MAX_ENCODED_CHARS) return@forEach
            totalChars += itemLength
            array.put(item)
        }
        return array.toString()
    }

    fun decode(encoded: String?): List<YunoFallbackProfile> = runCatching {
        if (encoded.isNullOrBlank() || encoded.length > MAX_ENCODED_CHARS) return emptyList()
        val array = JSONArray(encoded)
        buildList<YunoFallbackProfile> {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() && it.length <= 160 } ?: continue
                val name = item.optString("name").takeIf { it.isNotBlank() && it.length <= 160 } ?: continue
                val config = item.optString("config").takeIf {
                    it.isNotBlank() && it.length <= MAX_PROFILE_JSON_CHARS
                } ?: continue
                if (none { it.profileId == id }) add(YunoFallbackProfile(id, name, config))
                if (size >= MAX_PROFILES) break
            }
        }
    }.getOrDefault(emptyList())
}
