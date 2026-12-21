// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import app.yuno.data.model.ChannelSubscription
import app.yuno.data.model.Video

/** Device-local subscriptions; this is separate from a Google/YouTube account subscription. */
class YunoSubscriptionStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("yuno_subscriptions_v1", Context.MODE_PRIVATE)

    fun all(): List<ChannelSubscription> = readAll()

    @Synchronized
    fun subscribe(video: Video): Boolean {
        val url = video.channelUrl?.takeIf { it.isNotBlank() } ?: return false
        val current = readAll()
        if (current.any { it.url == url }) return false
        val updated = listOf(ChannelSubscription(url, video.channelName.ifBlank { "Канал YouTube" }, video.channelAvatarUrl)) + current
        write(updated.take(MAX_SUBSCRIPTIONS))
        return true
    }

    @Synchronized fun unsubscribe(channelUrl: String) {
        write(readAll().filterNot { it.url == channelUrl })
    }

    fun contains(channelUrl: String?): Boolean =
        !channelUrl.isNullOrBlank() && readAll().any { it.url == channelUrl }

    private fun readAll(): List<ChannelSubscription> {
        val raw = preferences.getString(KEY_CHANNELS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val url = item.optString("url")
                    val name = item.optString("name")
                    if (url.isNotBlank() && name.isNotBlank()) {
                        add(ChannelSubscription(url, name, item.optString("avatar").takeIf(String::isNotBlank)))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun write(channels: List<ChannelSubscription>) {
        val array = JSONArray()
        channels.forEach { array.put(JSONObject().put("url", it.url).put("name", it.name).put("avatar", it.avatarUrl.orEmpty())) }
        preferences.edit().putString(KEY_CHANNELS, array.toString()).apply()
    }

    private companion object {
        const val KEY_CHANNELS = "channels"
        const val MAX_SUBSCRIPTIONS = 500
    }
}
