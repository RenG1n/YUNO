// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.data.model

/** NewPipe continuation URLs are opaque; keep them unchanged between page requests. */
typealias ExtractorPageCursor = String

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
    val likeCount: Long? = null,
    val uploaderVerified: Boolean = false,
    val uploaderSubscriberCount: Long? = null,
    val description: String? = null,
    val isShortForm: Boolean = false
) {
    init {
        require(id.isNotBlank()) { "Video id must not be blank" }
        require(title.isNotBlank()) { "Video title must not be blank" }
    }
}

data class VideoSearchPage(val videos: List<Video>, val nextPageToken: String? = null) {
    val nextPageCursor: ExtractorPageCursor? get() = nextPageToken
}

/** Playlist metadata shown by the search screen when a playlist URL is entered. */
data class PlaylistDetails(
    val title: String,
    val thumbnailUrl: String? = null,
    val uploaderName: String? = null,
    val videoCount: Int? = null,
    val description: String? = null
)

data class PlaylistPage(
    val details: PlaylistDetails,
    val videos: List<Video>,
    val nextPageToken: String? = null
) {
    val nextPageCursor: ExtractorPageCursor? get() = nextPageToken
}

/** Comment model reserved for providers that expose a supported comments endpoint. */
data class VideoComment(
    val id: String,
    val authorName: String,
    val text: String,
    val authorAvatarUrl: String? = null,
    val verifiedAuthor: Boolean = false,
    val publishedText: String? = null,
    val pinned: Boolean = false,
    val heartedByCreator: Boolean = false,
    val likeCountText: String? = null,
    val replyCount: Int? = null
)

data class VideoCommentsPage(
    val comments: List<VideoComment>,
    val nextPageToken: String? = null,
    val totalCount: Int? = null,
    val commentsDisabled: Boolean = false
)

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
    val nextPageToken: String? = null
) {
    val nextPageCursor: ExtractorPageCursor? get() = nextPageToken
}
