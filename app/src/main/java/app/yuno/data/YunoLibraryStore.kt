// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import app.yuno.data.model.Video

/**
 * Small, private on-device library. No account or network is required.
 * History is newest-first and bounded to avoid unbounded preference growth.
 */
class YunoLibraryStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("yuno_library_v1", Context.MODE_PRIVATE)

    fun history(): List<Video> = readVideos(KEY_HISTORY)

    fun saved(): List<Video> = readVideos(KEY_SAVED)

    fun watchProgress(videoId: String): VideoProgress? =
        synchronized(PROGRESS_LOCK) {
            if (videoId.isBlank()) return@synchronized null
            val raw = preferences.getString(KEY_PROGRESS, null) ?: return@synchronized null
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return@synchronized null
            val item = root.optJSONObject(videoId) ?: return@synchronized null
            val position = item.optLong("positionMs", 0L)
            if (position < MIN_RESUME_POSITION_MS) return@synchronized null
            VideoProgress(
                positionMs = position,
                durationMs = item.optLong("durationMs", 0L).takeIf { it > 0L },
                updatedAtMs = item.optLong("updatedAtMs", 0L)
            )
        }

    fun saveWatchProgress(videoId: String, positionMs: Long, durationMs: Long) {
        // Each store instance (Activity and playback Service) shares this process-wide lock.
        // This keeps the JSON read-modify-write transaction from losing another video's update.
        synchronized(PROGRESS_LOCK) {
            // Live streams have no stable duration and should not create resume points.
            if (videoId.isBlank() || positionMs < 0L || durationMs <= 0L) return
            val raw = preferences.getString(KEY_PROGRESS, null)
            val root = runCatching { JSONObject(raw ?: "{}") }.getOrElse { JSONObject() }

            val isNearlyComplete = positionMs.toDouble() / durationMs.toDouble() >= COMPLETION_RATIO
            if (isNearlyComplete) {
                root.remove(videoId)
                preferences.edit().putString(KEY_PROGRESS, root.toString()).apply()
                return
            }

            root.put(
                videoId,
                JSONObject()
                    .put("positionMs", positionMs)
                    .put("durationMs", durationMs)
                    .put("updatedAtMs", System.currentTimeMillis())
            )

            val keys = mutableListOf<String>()
            val iterator = root.keys()
            while (iterator.hasNext()) keys += iterator.next()
            if (keys.size > MAX_PROGRESS_ITEMS) {
                keys.sortedBy { root.optJSONObject(it)?.optLong("updatedAtMs", 0L) ?: 0L }
                    .take(keys.size - MAX_PROGRESS_ITEMS)
                    .forEach(root::remove)
            }
            preferences.edit().putString(KEY_PROGRESS, root.toString()).apply()
        }
    }

    fun clearWatchProgress(videoId: String) {
        synchronized(PROGRESS_LOCK) {
            if (videoId.isBlank()) return
            val raw = preferences.getString(KEY_PROGRESS, null) ?: return
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return
            root.remove(videoId)
            preferences.edit().putString(KEY_PROGRESS, root.toString()).apply()
        }
    }

    @Synchronized
    fun addToHistory(video: Video) {
        val updated = (listOf(video) + history().filterNot { it.id == video.id }).take(MAX_HISTORY)
        writeVideos(KEY_HISTORY, updated)
    }

    @Synchronized
    fun toggleSaved(video: Video): Boolean {
        val current = saved()
        val alreadySaved = current.any { it.id == video.id }
        val updated = if (alreadySaved) current.filterNot { it.id == video.id }
            else listOf(video) + current
        writeVideos(KEY_SAVED, updated.take(MAX_SAVED))
        return !alreadySaved
    }

    @Synchronized
    fun updateVideoMetadata(video: Video) {
        if (video.id.isBlank()) return
        val updatedHistory = history().map { existing -> if (existing.id == video.id) video else existing }
        val updatedSaved = saved().map { existing -> if (existing.id == video.id) video else existing }
        writeVideos(KEY_HISTORY, updatedHistory)
        writeVideos(KEY_SAVED, updatedSaved)
    }

    @Synchronized
    fun removeHistory(videoId: String) {
        writeVideos(KEY_HISTORY, history().filterNot { it.id == videoId })
    }

    @Synchronized
    fun clearHistory() {
        preferences.edit().remove(KEY_HISTORY).apply()
    }

    private fun readVideos(key: String): List<Video> {
        val raw = preferences.getString(key, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id")
                    val title = item.optString("title")
                    if (id.isBlank() || title.isBlank()) continue
                    add(
                        Video(
                            id = id,
                            title = title,
                            channelName = item.optString("channel"),
                            thumbnailUrl = item.optString("thumbnail").takeIf { it.isNotBlank() },
                            durationSeconds = item.takeLongOrNull("duration"),
                            viewCount = item.takeLongOrNull("views"),
                            channelUrl = item.optString("channelUrl").takeIf { it.isNotBlank() },
                            channelAvatarUrl = item.optString("channelAvatar").takeIf { it.isNotBlank() },
                            uploadTimestampMs = item.takeLongOrNull("uploadTimestampMs"),
                            uploadDateText = item.optString("uploadDateText").takeIf { it.isNotBlank() },
                            isShortForm = item.optBoolean("isShortForm", false),
                            description = item.optString("description").takeIf { it.isNotBlank() },
                            likeCount = item.takeLongOrNull("likeCount"),
                            uploaderSubscriberCount = item.takeLongOrNull("uploaderSubscriberCount"),
                            uploaderVerified = item.optBoolean("uploaderVerified", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeVideos(key: String, videos: List<Video>) {
        val array = JSONArray()
        videos.forEach { video ->
            array.put(
                JSONObject()
                    .put("id", video.id)
                    .put("title", video.title)
                    .put("channel", video.channelName)
                    .put("thumbnail", video.thumbnailUrl.orEmpty())
                    .put("duration", video.durationSeconds ?: JSONObject.NULL)
                    .put("views", video.viewCount ?: JSONObject.NULL)
                    .put("channelUrl", video.channelUrl.orEmpty())
                    .put("channelAvatar", video.channelAvatarUrl.orEmpty())
                    .put("uploadTimestampMs", video.uploadTimestampMs ?: JSONObject.NULL)
                    .put("uploadDateText", video.uploadDateText.orEmpty())
                    .put("isShortForm", video.isShortForm)
                    .put("description", video.description.orEmpty())
                    .put("likeCount", video.likeCount ?: JSONObject.NULL)
                    .put("uploaderSubscriberCount", video.uploaderSubscriberCount ?: JSONObject.NULL)
                    .put("uploaderVerified", video.uploaderVerified)
            )
        }
        preferences.edit().putString(key, array.toString()).apply()
    }

    private fun JSONObject.takeLongOrNull(key: String): Long? =
        if (isNull(key) || !has(key)) null else optLong(key).takeIf { it >= 0 }

    private companion object {
        const val KEY_HISTORY = "watch_history"
        const val KEY_SAVED = "saved_videos"
        const val KEY_PROGRESS = "watch_progress"
        const val MAX_HISTORY = 100
        const val MAX_SAVED = 250
        const val MAX_PROGRESS_ITEMS = 100
        const val MIN_RESUME_POSITION_MS = 5_000L
        const val COMPLETION_RATIO = 0.95
        val PROGRESS_LOCK = Any()
    }
}


data class VideoProgress(
    val positionMs: Long,
    val durationMs: Long?,
    val updatedAtMs: Long
)
