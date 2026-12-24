// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One local record of a profile connection or YouTube route check. */
data class YunoConnectionAttempt(
    val id: String,
    val profileName: String,
    val timestampMs: Long,
    val successful: Boolean,
    val latencyMs: Long?,
    val message: String
)

internal object YunoConnectionHistoryCodec {
    const val MAX_ENTRIES = 30

    fun encode(entries: List<YunoConnectionAttempt>): String =
        JSONArray().apply {
            entries.take(MAX_ENTRIES).forEach { entry ->
                put(
                    JSONObject()
                        .put("id", entry.id)
                        .put("profileName", entry.profileName)
                        .put("timestampMs", entry.timestampMs)
                        .put("successful", entry.successful)
                        .put("latencyMs", entry.latencyMs ?: JSONObject.NULL)
                        .put("message", entry.message)
                )
            }
        }.toString()

    fun decode(encoded: String?): List<YunoConnectionAttempt> = runCatching {
        val array = JSONArray(encoded ?: "[]")
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val profileName = item.optString("profileName").takeIf { it.isNotBlank() } ?: continue
                val timestamp = item.optLong("timestampMs", -1L).takeIf { it >= 0L } ?: continue
                val message = item.optString("message")
                val latency = if (item.isNull("latencyMs")) null
                    else item.optLong("latencyMs", -1L).takeIf { it >= 0L }
                add(
                    YunoConnectionAttempt(
                        id = id,
                        profileName = profileName,
                        timestampMs = timestamp,
                        successful = item.optBoolean("successful", false),
                        latencyMs = latency,
                        message = message
                    )
                )
                if (size >= MAX_ENTRIES) break
            }
        }
    }.getOrDefault(emptyList())

    fun newAttempt(
        profileName: String,
        successful: Boolean,
        message: String,
        latencyMs: Long?,
        timestampMs: Long = System.currentTimeMillis()
    ) = YunoConnectionAttempt(
        id = UUID.randomUUID().toString(),
        profileName = profileName,
        timestampMs = timestampMs,
        successful = successful,
        latencyMs = latencyMs,
        message = message.take(240)
    )
}

/** Device-local connection history. No server credentials or raw configs are stored. */
class YunoConnectionHistoryStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun all(): List<YunoConnectionAttempt> =
        YunoConnectionHistoryCodec.decode(preferences.getString(KEY_ENTRIES, null))

    fun record(
        profileName: String,
        successful: Boolean,
        message: String,
        latencyMs: Long? = null
    ): List<YunoConnectionAttempt> {
        val next = listOf(
            YunoConnectionHistoryCodec.newAttempt(profileName, successful, message, latencyMs)
        ) + all()
        val bounded = next.take(YunoConnectionHistoryCodec.MAX_ENTRIES)
        preferences.edit().putString(KEY_ENTRIES, YunoConnectionHistoryCodec.encode(bounded)).apply()
        return bounded
    }

    fun clear() {
        preferences.edit().remove(KEY_ENTRIES).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "yuno_connection_history"
        const val KEY_ENTRIES = "attempts"
    }
}
