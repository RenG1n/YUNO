// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data

import android.content.Context
import org.json.JSONArray

/** Stores a short, private list of recent search queries on this device. */
class YunoSearchHistoryStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("yuno_search_history_v1", Context.MODE_PRIVATE)

    fun all(): List<String> {
        val raw = preferences.getString(KEY_QUERIES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList<String> {
                for (index in 0 until array.length()) {
                    val query = array.optString(index).trim()
                    if (query.isNotBlank() && none<String> { it.equals(query, ignoreCase = true) }) add(query)
                }
            }.take(MAX_QUERIES)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(value: String) {
        val query = value.trim().replace(Regex("\\s+"), " ").take(MAX_QUERY_LENGTH)
        if (query.length < MIN_QUERY_LENGTH) return
        val updated = (listOf(query) + all().filterNot { it.equals(query, ignoreCase = true) })
            .take(MAX_QUERIES)
        val array = JSONArray()
        updated.forEach { array.put(it) }
        preferences.edit().putString(KEY_QUERIES, array.toString()).apply()
    }

    @Synchronized
    fun remove(query: String) {
        val updated = all().filterNot { it.equals(query, ignoreCase = true) }
        val array = JSONArray()
        updated.forEach { array.put(it) }
        preferences.edit().putString(KEY_QUERIES, array.toString()).apply()
    }

    @Synchronized
    fun clear() {
        preferences.edit().remove(KEY_QUERIES).apply()
    }

    private companion object {
        const val KEY_QUERIES = "recent_queries"
        const val MAX_QUERIES = 12
        const val MAX_QUERY_LENGTH = 512
        const val MIN_QUERY_LENGTH = 2
    }
}
