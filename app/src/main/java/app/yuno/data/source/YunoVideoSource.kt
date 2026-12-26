// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.data.source

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelExtractor
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import app.yuno.data.model.Video
import app.yuno.data.model.VideoSearchPage
import app.yuno.data.model.PlaylistPage
import app.yuno.data.model.VideoCommentsPage
import app.yuno.data.model.ChannelDetails
import app.yuno.data.model.ChannelVideoPage
import app.yuno.data.model.VideoSourceResult

object YunoVideoSource : VideoSource {
    @Volatile private var initialized = false

    @Synchronized
    private fun initialize() {
        if (initialized) return
        NewPipe.init(YunoNewPipeDownloader())
        initialized = true
    }

    override suspend fun search(query: String, pageToken: String?): VideoSourceResult<VideoSearchPage> =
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
                } else extractor.getPage(Page(pageToken))
                VideoSearchPage(page.items.mapNotNull { it as? StreamInfoItem }.map(::toVideo), page.nextPage?.url)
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
        pageToken: String?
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
                tabExtractor.getPage(Page(pageToken))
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
                nextPageToken = page.nextPage?.url
            )
        }.fold(
            onSuccess = { VideoSourceResult.Success(it) },
            onFailure = { VideoSourceResult.Failure(it.message ?: "Не удалось загрузить видео канала", it) }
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
                    streamUrl = streamUrl, channelUrl = info.uploaderUrl
                )
            }.fold(
                onSuccess = { VideoSourceResult.Success(it) },
                onFailure = { VideoSourceResult.Failure(it.message ?: "Не удалось подготовить видеопоток", it) }
            )
        }

    /** Playlist loading is intentionally unavailable until its extractor contract is verified. */
    suspend fun getPlaylist(
        playlistUrl: String,
        pageToken: String? = null
    ): VideoSourceResult<PlaylistPage> = VideoSourceResult.Failure(
        "Загрузка плейлистов пока не поддерживается. Обычный поиск и открытие отдельных видео доступны."
    )

    /** NewPipe Extractor 0.26.5 does not expose a stable comments API for this client. */
    suspend fun getComments(
        videoId: String,
        pageToken: String? = null
    ): VideoSourceResult<VideoCommentsPage> = VideoSourceResult.Failure(
        "Комментарии пока недоступны в текущей версии источника видео."
    )

    private fun toVideo(stream: StreamInfoItem) = Video(
        id = stream.url, title = stream.name.ifBlank { "Видео без названия" },
        channelName = stream.uploaderName.orEmpty(),
        thumbnailUrl = stream.thumbnails.firstOrNull()?.url,
        durationSeconds = stream.duration.takeIf { it >= 0 },
        viewCount = stream.viewCount.takeIf { it >= 0 },
        channelUrl = stream.uploaderUrl,
        channelAvatarUrl = stream.uploaderAvatars.firstOrNull()?.url
    )

    private fun normalizeVideoUrl(value: String): String =
        if (value.startsWith("http://") || value.startsWith("https://")) value
        else "https://www.youtube.com/watch?v=$value"
}
