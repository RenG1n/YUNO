// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data.model

/**
 * Metadata for a video shown by YUNO.
 *
 * streamUrl is optional because discovery providers may return metadata before
 * a playable stream has been resolved.
 */
data class Video(
    val id: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val viewCount: Long?,
    val streamUrl: String? = null
) {
    init {
        require(id.isNotBlank()) { "Video id must not be blank" }
        require(title.isNotBlank()) { "Video title must not be blank" }
    }
}

data class VideoSearchPage(
    val videos: List<Video>,
    val nextPageToken: String? = null
)

sealed interface VideoSourceResult<out T> {
    data class Success<T>(val value: T) : VideoSourceResult<T>
    data class Failure(val message: String, val cause: Throwable? = null) : VideoSourceResult<Nothing>
}
