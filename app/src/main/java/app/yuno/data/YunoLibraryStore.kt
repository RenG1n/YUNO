// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import app.yuno.data.model.Video
import app.yuno.data.model.ExtractorPageCursor

/**
 * Small, private on-device library. No account or network is required.
 * History is newest-first and bounded to avoid unbounded preference growth.
 */
class YunoLibraryStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("yuno_library_v1", Context.MODE_PRIVATE)

    fun history(): List<Video> = readVideos(KEY_HISTORY)

    /**
     * Restores the last Shorts feed after process recreation. Stream URLs are not
     * cached; each visible clip resolves a fresh playable URL when needed.
     */
    fun shortsFeedSnapshot(): ShortsFeedSnapshot = synchronized(SHORTS_FEED_LOCK) {
        val root = runCatching {
            JSONObject(preferences.getString(KEY_SHORTS_META, null) ?: "{}")
        }.getOrElse { JSONObject() }
        ShortsFeedSnapshot(
            videos = readVideos(KEY_SHORTS_FEED),
            page = root.optInt("page", 0).coerceAtLeast(0),
            nextPageCursor = cursorFromJson(root.optJSONObject("nextPageCursor")),
            seenPageCursors = cursorSetFromJson(root.optJSONArray("seenPageCursors"))
        )
    }

    fun saveShortsFeed(
        videos: List<Video>,
        page: Int,
        nextPageCursor: ExtractorPageCursor?,
        seenPageCursors: Set<ExtractorPageCursor>
    ) = synchronized(SHORTS_FEED_LOCK) {
        val windowStart = shortsFeedWindowStart(videos.size, page, MAX_SHORTS_FEED)
        val savedVideos = videos.drop(windowStart).take(MAX_SHORTS_FEED)
        writeVideos(KEY_SHORTS_FEED, savedVideos)
        val savedPage = if (savedVideos.isEmpty()) 0 else (page - windowStart).coerceIn(savedVideos.indices)
        val boundedSeen = seenPageCursors.toList().takeLast(MAX_SHORTS_SEEN_CURSORS)
        val metadata = JSONObject()
            .put("page", savedPage)
            .put("nextPageCursor", nextPageCursor?.let { cursorToJson(it) } ?: JSONObject.NULL)
            .put("seenPageCursors", JSONArray().apply {
                boundedSeen.forEach { put(cursorToJson(it)) }
            })
        preferences.edit().putString(KEY_SHORTS_META, metadata.toString()).apply()
    }

    private fun cursorToJson(cursor: ExtractorPageCursor): JSONObject =
        JSONObject()
            .put("url", cursor.url)
            .put("id", cursor.id ?: JSONObject.NULL)
            .put("ids", cursor.ids?.let { JSONArray(it) } ?: JSONObject.NULL)
            .put("cookies", cursor.cookies?.let { values ->
                JSONObject().apply { values.forEach { (key, value) -> put(key, value) } }
            } ?: JSONObject.NULL)
            .put("bodyBase64", cursor.bodyBase64 ?: JSONObject.NULL)

    private fun JSONObject.optNullableString(key: String): String? =
        nullableCursorString(
            hasKey = has(key),
            isNull = isNull(key),
            value = if (has(key) && !isNull(key)) optString(key) else null
        )

    private fun cursorFromJson(item: JSONObject?): ExtractorPageCursor? {
        item ?: return null
        val url = item.optString("url").takeIf { it.isNotBlank() } ?: return null
        val ids = item.optJSONArray("ids")?.let { array ->
            buildList { for (index in 0 until array.length()) add(array.optString(index)) }
        }
        val cookies = item.optJSONObject("cookies")?.let { values ->
            buildMap {
                val keys = values.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, values.optString(key))
                }
            }
        }
        return ExtractorPageCursor(
            url = url,
            id = item.optNullableString("id"),
            ids = ids,
            cookies = cookies,
            bodyBase64 = item.optNullableString("bodyBase64")
        )
    }

    private fun cursorSetFromJson(array: JSONArray?): Set<ExtractorPageCursor> {
        array ?: return emptySet()
        return buildSet {
            for (index in 0 until array.length()) {
                cursorFromJson(array.optJSONObject(index))?.let { add(it) }
            }
        }
    }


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
        const val MAX_SHORTS_FEED = 60
        const val MAX_SHORTS_SEEN_CURSORS = 24
        const val KEY_SHORTS_FEED = "shorts_feed_v1"
        const val KEY_SHORTS_META = "shorts_feed_meta_v1"
        val SHORTS_FEED_LOCK = Any()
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

/**
 * Converts an optional cursor string from JSON without turning JSON null into the
 * literal string "null". Kept pure so edge cases can be covered by local unit tests.
 */
internal fun nullableCursorString(hasKey: Boolean, isNull: Boolean, value: String?): String? =
    if (!hasKey || isNull) null else value?.takeIf { it.isNotBlank() }

/** A bounded, process-death-safe snapshot of the Shorts feed. */
data class ShortsFeedSnapshot(
    val videos: List<Video> = emptyList(),
    val page: Int = 0,
    val nextPageCursor: ExtractorPageCursor? = null,
    val seenPageCursors: Set<ExtractorPageCursor> = emptySet()
)

/**
 * Chooses a bounded Shorts window that still contains the currently visible clip.
 * The returned value is the first source index to persist.
 */
internal fun shortsFeedWindowStart(videoCount: Int, currentPage: Int, maxItems: Int): Int {
    if (videoCount <= 0 || maxItems <= 0 || videoCount <= maxItems) return 0
    val safePage = currentPage.coerceIn(0, videoCount - 1)
    val maxStart = videoCount - maxItems
    return (safePage - maxItems / 2).coerceIn(0, maxStart)
}
