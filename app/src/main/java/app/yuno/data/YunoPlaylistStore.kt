// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import app.yuno.data.model.LocalVideoPlaylist
import app.yuno.data.model.Video
import java.util.UUID

/**
 * Device-local playlists. Stream URLs are deliberately not persisted: they
 * are temporary and are resolved again when the user starts playback.
 */
class YunoPlaylistStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<LocalVideoPlaylist> {
        val raw = preferences.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id")
                    val name = normalizeName(item.optString("name"))
                    if (id.isBlank() || name.isBlank()) continue
                    val videosJson = item.optJSONArray("videos") ?: JSONArray()
                    val videos = buildList {
                        for (videoIndex in 0 until videosJson.length()) {
                            videosJson.optJSONObject(videoIndex)?.toVideo()?.let(::add)
                        }
                    }.distinctBy { it.id }.take(MAX_VIDEOS_PER_PLAYLIST)
                    add(
                        LocalVideoPlaylist(
                            id = id,
                            name = name,
                            videos = videos,
                            createdAtMs = item.optLong("createdAtMs", 0L).coerceAtLeast(0L),
                            updatedAtMs = item.optLong("updatedAtMs", 0L).coerceAtLeast(0L)
                        )
                    )
                }
            }.sortedByDescending { it.updatedAtMs }.take(MAX_PLAYLISTS)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun create(name: String): LocalVideoPlaylist? {
        val normalized = normalizeName(name)
        if (normalized.isBlank() || normalized.length > MAX_NAME_LENGTH) return null
        val current = all()
        if (current.size >= MAX_PLAYLISTS) return null
        val now = System.currentTimeMillis()
        val playlist = LocalVideoPlaylist(
            id = UUID.randomUUID().toString(),
            name = normalized,
            videos = emptyList(),
            createdAtMs = now,
            updatedAtMs = now
        )
        write(listOf(playlist) + current)
        return playlist
    }

    @Synchronized
    fun addVideo(playlistId: String, video: Video): Boolean {
        if (playlistId.isBlank()) return false
        val current = all()
        val index = current.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val playlist = current[index]
        if (playlist.videos.any { it.id == video.id } ||
            playlist.videos.size >= MAX_VIDEOS_PER_PLAYLIST
        ) return false

        val updated = playlist.copy(
            videos = playlist.videos + video.withoutStreamUrl(),
            updatedAtMs = System.currentTimeMillis()
        )
        write(current.toMutableList().apply { set(index, updated) })
        return true
    }

    @Synchronized
    fun removeVideo(playlistId: String, videoId: String) {
        if (playlistId.isBlank() || videoId.isBlank()) return
        val current = all()
        val index = current.indexOfFirst { it.id == playlistId }
        if (index < 0) return
        val playlist = current[index]
        val updated = playlist.copy(
            videos = playlist.videos.filterNot { it.id == videoId },
            updatedAtMs = System.currentTimeMillis()
        )
        write(current.toMutableList().apply { set(index, updated) })
    }

    @Synchronized
    fun moveVideo(playlistId: String, videoId: String, delta: Int): Boolean {
        if (playlistId.isBlank() || videoId.isBlank() || delta !in -1..1 || delta == 0) return false
        val current = all()
        val playlistIndex = current.indexOfFirst { it.id == playlistId }
        if (playlistIndex < 0) return false
        val playlist = current[playlistIndex]
        val oldIndex = playlist.videos.indexOfFirst { it.id == videoId }
        if (oldIndex < 0) return false
        val newIndex = (oldIndex + delta).coerceIn(0, playlist.videos.lastIndex)
        if (newIndex == oldIndex) return false
        val reordered = playlist.videos.toMutableList()
        val video = reordered.removeAt(oldIndex)
        reordered.add(newIndex, video)
        val updated = playlist.copy(
            videos = reordered,
            updatedAtMs = System.currentTimeMillis()
        )
        write(current.toMutableList().apply { set(playlistIndex, updated) })
        return true
    }

    @Synchronized
    fun delete(playlistId: String) {
        if (playlistId.isBlank()) return
        write(all().filterNot { it.id == playlistId })
    }

    private fun write(playlists: List<LocalVideoPlaylist>) {
        val json = JSONArray()
        playlists.take(MAX_PLAYLISTS).forEach { playlist ->
            json.put(
                JSONObject()
                    .put("id", playlist.id)
                    .put("name", playlist.name)
                    .put("createdAtMs", playlist.createdAtMs)
                    .put("updatedAtMs", playlist.updatedAtMs)
                    .put("videos", JSONArray().apply {
                        playlist.videos.take(MAX_VIDEOS_PER_PLAYLIST).forEach { put(it.toJson()) }
                    })
            )
        }
        preferences.edit().putString(KEY_PLAYLISTS, json.toString()).apply()
    }

    private fun Video.withoutStreamUrl() = copy(streamUrl = null)

    private fun Video.toJson() = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("channelName", channelName)
        .put("thumbnailUrl", thumbnailUrl ?: JSONObject.NULL)
        .put("durationSeconds", durationSeconds ?: JSONObject.NULL)
        .put("viewCount", viewCount ?: JSONObject.NULL)
        .put("channelUrl", channelUrl ?: JSONObject.NULL)
        .put("channelAvatarUrl", channelAvatarUrl ?: JSONObject.NULL)

    private fun JSONObject.toVideo(): Video? {
        val id = optString("id")
        val title = optString("title")
        if (id.isBlank() || title.isBlank()) return null
        return runCatching {
            Video(
                id = id,
                title = title,
                channelName = optString("channelName"),
                thumbnailUrl = optNullableString("thumbnailUrl"),
                durationSeconds = optNullableLong("durationSeconds"),
                viewCount = optNullableLong("viewCount"),
                channelUrl = optNullableString("channelUrl"),
                channelAvatarUrl = optNullableString("channelAvatarUrl")
            )
        }.getOrNull()
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.optNullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else optLong(key).takeIf { it >= 0L }

    private fun normalizeName(value: String): String =
        value.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH)

    private companion object {
        const val PREFERENCES = "yuno_local_playlists_v1"
        const val KEY_PLAYLISTS = "playlists"
        const val MAX_PLAYLISTS = 20
        const val MAX_VIDEOS_PER_PLAYLIST = 100
        const val MAX_NAME_LENGTH = 60
    }
}
