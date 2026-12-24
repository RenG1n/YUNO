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
            require(profile.profileId.isNotBlank() && profile.profileId.length <= 160)
            require(profile.profileName.isNotBlank() && profile.profileName.length <= 160)
            require(profile.configJson.isNotBlank() && profile.configJson.length <= MAX_PROFILE_JSON_CHARS)
            val item = JSONObject()
                .put("id", profile.profileId)
                .put("name", profile.profileName)
                .put("config", profile.configJson)
            totalChars += item.toString().length + 1
            require(totalChars <= MAX_ENCODED_CHARS) { "Fallback profile list is too large." }
            array.put(item)
        }
        return array.toString()
    }

    fun decode(encoded: String?): List<YunoFallbackProfile> = runCatching {
        if (encoded.isNullOrBlank() || encoded.length > MAX_ENCODED_CHARS) return emptyList()
        val array = JSONArray(encoded)
        buildList {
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
