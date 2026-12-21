// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.data.source

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Base64
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelExtractor
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import app.yuno.data.model.Video
import app.yuno.data.model.VideoSearchPage
import app.yuno.data.model.ChannelDetails
import app.yuno.data.model.ChannelVideoPage
import app.yuno.data.model.VideoComment
import app.yuno.data.model.VideoCommentsPage
import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.model.PlaylistDetails
import app.yuno.data.model.PlaylistVideoPage
import app.yuno.data.model.VideoSourceResult

object YunoVideoSource : VideoSource {
    @Volatile private var initialized = false

    @Synchronized
    private fun initialize() {
        if (initialized) return
        NewPipe.init(YunoNewPipeDownloader())
        initialized = true
    }

    override suspend fun search(query: String, pageToken: ExtractorPageCursor?): VideoSourceResult<VideoSearchPage> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext VideoSourceResult.Success(VideoSearchPage(emptyList()))
            runCatching {
                initialize()
                val extractor = ServiceList.YouTube.getSearchExtractor(
                    ServiceList.YouTube.searchQHFactory.fromQuery(query)
                )
                val page = if (pageToken.isNullOrBlank()) {
                    extractor.fetchPage()
                    extractor.initialPage
                } else extractor.getPage(pageToken.toNewPipePage())
                VideoSearchPage(
                    videos = page.items.mapNotNull { it as? StreamInfoItem }.map(::toVideo),
                    nextPageCursor = toExtractorCursor(page.nextPage)
                )
            }.fold(
                onSuccess = { VideoSourceResult.Success(it) },
                onFailure = { VideoSourceResult.Failure(it.message ?: "Не удалось получить результаты YouTube", it) }
            )
        }

    override suspend fun getTrending(region: String, pageToken: String?): VideoSourceResult<VideoSearchPage> =
        VideoSourceResult.Failure("Общая страница «В тренде» больше не поддерживается YouTube. Подключим отдельные актуальные подборки.")

    override suspend fun getRelated(videoId: String): VideoSourceResult<List<Video>> =
        withContext(Dispatchers.IO) {
            runCatching {
                initialize()
                StreamInfo.getInfo(normalizeVideoUrl(videoId)).relatedItems
                    .mapNotNull { it as? StreamInfoItem }.map(::toVideo)
            }.fold(
                onSuccess = { VideoSourceResult.Success(it) },
                onFailure = { VideoSourceResult.Failure(it.message ?: "Не удалось загрузить похожие видео", it) }
            )
        }

    suspend fun getChannelVideos(channelUrl: String): VideoSourceResult<List<Video>> =
        when (val result = getChannelVideoPage(channelUrl, null)) {
            is VideoSourceResult.Success -> VideoSourceResult.Success(result.value.videos)
            is VideoSourceResult.Failure -> result
        }

    suspend fun getChannelVideoPage(
        channelUrl: String,
        pageToken: ExtractorPageCursor?
    ): VideoSourceResult<ChannelVideoPage> = withContext(Dispatchers.IO) {
        runCatching {
            initialize()
            val channelExtractor: ChannelExtractor = ServiceList.YouTube.getChannelExtractor(channelUrl)
            channelExtractor.fetchPage()
            val tabs = channelExtractor.tabs
            val videosTab = tabs.firstOrNull { tab ->
                tab.contentFilters.any { filter -> filter.equals("videos", ignoreCase = true) }
            } ?: tabs.firstOrNull()
                ?: throw IllegalStateException("У этого канала не найдена вкладка с видео")
            val tabExtractor = ServiceList.YouTube.getChannelTabExtractor(videosTab)
            val page = if (pageToken.isNullOrBlank()) {
                tabExtractor.fetchPage()
                tabExtractor.initialPage
            } else {
                tabExtractor.getPage(pageToken.toNewPipePage())
            }
            val avatar = channelExtractor.avatars.firstOrNull()?.url
            val details = ChannelDetails(
                name = channelExtractor.name.ifBlank { "Канал YouTube" },
                description = channelExtractor.description.orEmpty(),
                subscriberCount = channelExtractor.subscriberCount.takeIf { it >= 0 },
                avatarUrl = avatar,
                bannerUrl = channelExtractor.banners.firstOrNull()?.url,
                verified = channelExtractor.isVerified
            )
            ChannelVideoPage(
                details = details,
                videos = page.items.mapNotNull { it as? StreamInfoItem }.map { item ->
                    toVideo(item).copy(
                        channelUrl = channelUrl,
                        channelAvatarUrl = avatar ?: item.uploaderAvatars.firstOrNull()?.url
                    )
                },
                nextPageCursor = toExtractorCursor(page.nextPage)
            )
        }.fold(
            onSuccess = { VideoSourceResult.Success(it) },
            onFailure = { VideoSourceResult.Failure(it.message ?: "Не удалось загрузить видео канала", it) }
        )
    }

    suspend fun getPlaylist(
        playlistUrl: String,
        cursor: ExtractorPageCursor? = null
    ): VideoSourceResult<PlaylistVideoPage> = withContext(Dispatchers.IO) {
        runCatching {
            initialize()
            val normalizedUrl = normalizePlaylistUrl(playlistUrl)
            require(isYouTubePlaylistUrl(normalizedUrl)) {
                "Вставь ссылку YouTube-плейлиста с параметром list=."
            }
            if (cursor == null) {
                val info = PlaylistInfo.getInfo(ServiceList.YouTube, normalizedUrl)
                PlaylistVideoPage(
                    details = PlaylistDetails(
                        title = info.name.ifBlank { "Плейлист YouTube" },
                        thumbnailUrl = info.thumbnails.firstOrNull()?.url,
                        description = info.description?.content?.takeIf { it.isNotBlank() },
                        uploaderName = info.uploaderName?.takeIf { it.isNotBlank() },
                        uploaderUrl = info.uploaderUrl?.takeIf { it.isNotBlank() },
                        uploaderAvatarUrl = info.uploaderAvatars.firstOrNull()?.url,
                        videoCount = info.streamCount.takeIf { it >= 0L }
                    ),
                    videos = info.relatedItems.orEmpty().map(::toVideo),
                    nextPageCursor = toExtractorCursor(info.nextPage)
                )
            } else {
                val nextPage = PlaylistInfo.getMoreItems(
                    ServiceList.YouTube,
                    normalizedUrl,
                    cursor.toNewPipePage()
                )
                PlaylistVideoPage(
                    details = null,
                    videos = nextPage.items.map(::toVideo),
                    nextPageCursor = toExtractorCursor(nextPage.nextPage)
                )
            }
        }.fold(
            onSuccess = { VideoSourceResult.Success(it) },
            onFailure = {
                VideoSourceResult.Failure(
                    it.message ?: "Не удалось загрузить плейлист YouTube",
                    it
                )
            }
        )
    }

    private fun normalizePlaylistUrl(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun isYouTubePlaylistUrl(value: String): Boolean {
        val uri = runCatching { android.net.Uri.parse(value.trim()) }.getOrNull()
            ?: return false
        if (uri.scheme != "https" && uri.scheme != "http") return false
        val host = uri.host?.lowercase() ?: return false
        val isYouTubeHost = host == "youtube.com" ||
            host == "www.youtube.com" ||
            host == "m.youtube.com" ||
            host == "music.youtube.com"
        return isYouTubeHost &&
            (uri.getQueryParameter("list")?.isNotBlank() == true)
    }

    private fun toExtractorCursor(page: Page?): ExtractorPageCursor? {
        val pageUrl = page?.url?.takeIf { it.isNotBlank() } ?: return null
        return ExtractorPageCursor(
            url = pageUrl,
            id = page.id,
            ids = page.ids,
            cookies = page.cookies,
            bodyBase64 = page.body?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        )
    }

    private fun ExtractorPageCursor.toNewPipePage(): Page {
        val body = bodyBase64?.let { Base64.decode(it, Base64.NO_WRAP) }
        return Page(url, id, ids, cookies, body)
    }

    suspend fun getComments(
        videoId: String,
        pageToken: String? = null
    ): VideoSourceResult<VideoCommentsPage> = withContext(Dispatchers.IO) {
        runCatching {
            initialize()
            val videoUrl = normalizeVideoUrl(videoId)
            if (pageToken.isNullOrBlank()) {
                val info = CommentsInfo.getInfo(ServiceList.YouTube, videoUrl)
                    ?: throw IllegalStateException("Комментарии для этого видео не поддерживаются.")
                VideoCommentsPage(
                    comments = info.relatedItems.orEmpty().map(::toComment),
                    nextPageToken = info.nextPage?.id,
                    totalCount = info.commentsCount.takeIf { it > 0 },
                    commentsDisabled = info.isCommentsDisabled
                )
            } else {
                val page = CommentsInfo.getMoreItems(
                    ServiceList.YouTube,
                    videoUrl,
                    Page(null, pageToken)
                )
                VideoCommentsPage(
                    comments = page.items.map(::toComment),
                    nextPageToken = page.nextPage?.id
                )
            }
        }.fold(
            onSuccess = { VideoSourceResult.Success(it) },
            onFailure = {
                VideoSourceResult.Failure(
                    it.message ?: "Не удалось загрузить комментарии YouTube",
                    it
                )
            }
        )
    }

    private fun toComment(item: CommentsInfoItem): VideoComment {
        val rawId = item.commentId.orEmpty().ifBlank { item.url.orEmpty() }
        val rawLikes = item.likeCount
        val likesText = item.textualLikeCount?.takeIf { it.isNotBlank() }
            ?: rawLikes.takeIf { it >= 0 }?.let { it.toString() }
        return VideoComment(
            id = rawId.ifBlank { "${item.uploaderName.orEmpty()}:${item.textualUploadDate.orEmpty()}:${item.commentText.content.hashCode()}" },
            authorName = item.uploaderName.orEmpty().ifBlank { "Пользователь YouTube" },
            authorAvatarUrl = item.uploaderAvatars.firstOrNull()?.url,
            authorUrl = item.uploaderUrl?.takeIf { it.isNotBlank() },
            text = item.commentText.content,
            publishedText = item.textualUploadDate?.takeIf { it.isNotBlank() },
            likeCountText = likesText,
            verifiedAuthor = item.isUploaderVerified,
            pinned = item.isPinned,
            heartedByCreator = item.isHeartedByUploader,
            replyCount = item.replyCount.takeIf { it > 0 }
        )
    }

    override suspend fun resolveStream(videoId: String): VideoSourceResult<Video> =
        withContext(Dispatchers.IO) {
            runCatching {
                initialize()
                val info = StreamInfo.getInfo(normalizeVideoUrl(videoId))
                val progressive = info.videoStreams.filter { !it.isVideoOnly && it.isUrl }
                    .maxByOrNull { it.height }?.content
                val streamUrl = when {
                    !info.hlsUrl.isNullOrBlank() -> info.hlsUrl
                    !progressive.isNullOrBlank() -> progressive
                    !info.dashMpdUrl.isNullOrBlank() -> info.dashMpdUrl
                    else -> throw IllegalStateException("YouTube не предоставил совместимый видеопоток для этого ролика")
                }
                Video(
                    id = videoId, title = info.name.ifBlank { "Видео YouTube" },
                    channelName = info.uploaderName.orEmpty(),
                    thumbnailUrl = info.thumbnails.firstOrNull()?.url,
                    durationSeconds = info.duration.takeIf { it >= 0 },
                    viewCount = info.viewCount.takeIf { it >= 0 },
                    streamUrl = streamUrl,
                    channelUrl = info.uploaderUrl,
                    uploadTimestampMs = info.uploadDate?.instant?.toEpochMilli(),
                    uploadDateText = info.textualUploadDate,
                    isShortForm = info.isShortFormContent,
                    description = info.description.content.takeIf { it.isNotBlank() },
                    likeCount = info.likeCount.takeIf { it >= 0L },
                    uploaderSubscriberCount = info.uploaderSubscriberCount.takeIf { it >= 0L },
                    uploaderVerified = info.isUploaderVerified,
                    channelAvatarUrl = info.uploaderAvatars.firstOrNull()?.url
                )
            }.fold(
                onSuccess = { VideoSourceResult.Success(it) },
                onFailure = { VideoSourceResult.Failure(it.message ?: "Не удалось подготовить видеопоток", it) }
            )
        }

    private fun toVideo(stream: StreamInfoItem) = Video(
        id = stream.url, title = stream.name.ifBlank { "Видео без названия" },
        channelName = stream.uploaderName.orEmpty(),
        thumbnailUrl = stream.thumbnails.firstOrNull()?.url,
        durationSeconds = stream.duration.takeIf { it >= 0 },
        viewCount = stream.viewCount.takeIf { it >= 0 },
        channelUrl = stream.uploaderUrl,
        channelAvatarUrl = stream.uploaderAvatars.firstOrNull()?.url,
        uploadTimestampMs = stream.uploadDate?.instant?.toEpochMilli(),
        uploadDateText = stream.textualUploadDate,
        isShortForm = stream.isShortFormContent
    )

    private fun normalizeVideoUrl(value: String): String =
        if (value.startsWith("http://") || value.startsWith("https://")) value
        else "https://www.youtube.com/watch?v=$value"
}
