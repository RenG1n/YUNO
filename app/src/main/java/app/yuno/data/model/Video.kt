// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.data.model

data class Video(
    val id: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val viewCount: Long?,
    val streamUrl: String? = null,
    val channelUrl: String? = null,
    val channelAvatarUrl: String? = null,
    val uploadTimestampMs: Long? = null,
    val uploadDateText: String? = null,
    val isShortForm: Boolean = false,
    val description: String? = null,
    val likeCount: Long? = null,
    val uploaderSubscriberCount: Long? = null,
    val uploaderVerified: Boolean = false
) {
    init {
        require(id.isNotBlank()) { "Video id must not be blank" }
        require(title.isNotBlank()) { "Video title must not be blank" }
    }
}

data class VideoSearchPage(val videos: List<Video>, val nextPageCursor: ExtractorPageCursor? = null)

data class ChannelSubscription(val url: String, val name: String, val avatarUrl: String? = null) {
    init {
        require(url.isNotBlank()) { "Channel URL must not be blank" }
        require(name.isNotBlank()) { "Channel name must not be blank" }
    }
}

sealed interface VideoSourceResult<out T> {
    data class Success<T>(val value: T) : VideoSourceResult<T>
    data class Failure(val message: String, val cause: Throwable? = null) : VideoSourceResult<Nothing>
}

data class ChannelDetails(
    val name: String,
    val description: String,
    val subscriberCount: Long?,
    val avatarUrl: String?,
    val bannerUrl: String?,
    val verified: Boolean
)

data class ChannelVideoPage(
    val details: ChannelDetails,
    val videos: List<Video>,
    val nextPageCursor: ExtractorPageCursor? = null
)


data class VideoComment(
    val id: String,
    val authorName: String,
    val authorAvatarUrl: String?,
    val authorUrl: String?,
    val text: String,
    val publishedText: String?,
    val likeCountText: String?,
    val verifiedAuthor: Boolean,
    val pinned: Boolean,
    val heartedByCreator: Boolean,
    val replyCount: Int?
)

data class VideoCommentsPage(
    val comments: List<VideoComment>,
    val nextPageToken: String?,
    val totalCount: Int? = null,
    val commentsDisabled: Boolean = false
)


/** Serializable value representation of every NewPipe playlist continuation field. */
data class ExtractorPageCursor(
    val url: String,
    val id: String?,
    val ids: List<String>?,
    val cookies: Map<String, String>?,
    val bodyBase64: String?
)

data class PlaylistDetails(
    val title: String,
    val thumbnailUrl: String?,
    val description: String?,
    val uploaderName: String?,
    val uploaderUrl: String?,
    val uploaderAvatarUrl: String?,
    val videoCount: Long?
)

data class PlaylistVideoPage(
    val details: PlaylistDetails?,
    val videos: List<Video>,
    val nextPageCursor: ExtractorPageCursor?
)
