// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data.source

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import app.yuno.data.model.Video
import app.yuno.data.model.VideoSearchPage
import app.yuno.data.model.VideoSourceResult

/**
 * Real YouTube discovery and stream resolver backed by NewPipe Extractor.
 * Extractor calls are blocking, so every public operation runs on Dispatchers.IO.
 */
object YunoVideoSource : VideoSource {
    @Volatile
    private var initialized = false

    @Synchronized
    private fun initialize() {
        if (initialized) return
        NewPipe.init(YunoNewPipeDownloader())
        initialized = true
    }

    override suspend fun search(
        query: String,
        pageToken: String?
    ): VideoSourceResult<VideoSearchPage> = withContext(Dispatchers.IO) {
        if (query.isBlank()) {
            return@withContext VideoSourceResult.Success(VideoSearchPage(emptyList()))
        }
        runCatching {
            initialize()
            val service = ServiceList.YouTube
            val extractor = service.getSearchExtractor(service.searchQHFactory.fromQuery(query))
            val page = if (pageToken.isNullOrBlank()) {
                extractor.fetchPage()
                extractor.initialPage
            } else {
                extractor.getPage(Page(pageToken))
            }
            VideoSearchPage(
                videos = page.items.mapNotNull { item ->
                    val stream = item as? StreamInfoItem ?: return@mapNotNull null
                    val url = stream.url ?: return@mapNotNull null
                    val thumbnail = stream.thumbnails.firstOrNull()?.url
                    Video(
                        id = url,
                        title = stream.name.ifBlank { "Видео без названия" },
                        channelName = stream.uploaderName.orEmpty(),
                        thumbnailUrl = thumbnail,
                        durationSeconds = stream.duration.takeIf { it >= 0 },
                        viewCount = stream.viewCount.takeIf { it >= 0 }
                    )
                },
                nextPageToken = page.nextPage?.url
            )
        }.fold(
            onSuccess = { VideoSourceResult.Success(it) },
            onFailure = {
                VideoSourceResult.Failure(
                    it.message ?: "Не удалось получить результаты YouTube",
                    it
                )
            }
        )
    }

    override suspend fun getTrending(
        region: String,
        pageToken: String?
    ): VideoSourceResult<VideoSearchPage> = withContext(Dispatchers.IO) {
        // YouTube removed its general Trending page. Returning search results as trending
        // would be misleading, so this is deliberately reported as unavailable for now.
        VideoSourceResult.Failure(
            "Общая страница «В тренде» больше не поддерживается YouTube. " +
                "Подключим отдельные актуальные подборки."
        )
    }

    override suspend fun getRelated(videoId: String): VideoSourceResult<List<Video>> =
        withContext(Dispatchers.IO) {
            runCatching {
                initialize()
                val info = StreamInfo.getInfo(normalizeVideoUrl(videoId))
                info.relatedItems.mapNotNull { item ->
                    val stream = item as? StreamInfoItem ?: return@mapNotNull null
                    val url = stream.url ?: return@mapNotNull null
                    Video(
                        id = url,
                        title = stream.name.ifBlank { "Видео без названия" },
                        channelName = stream.uploaderName.orEmpty(),
                        thumbnailUrl = stream.thumbnails.firstOrNull()?.url,
                        durationSeconds = stream.duration.takeIf { it >= 0 },
                        viewCount = stream.viewCount.takeIf { it >= 0 }
                    )
                }
            }.fold(
                onSuccess = { VideoSourceResult.Success(it) },
                onFailure = {
                    VideoSourceResult.Failure(
                        it.message ?: "Не удалось загрузить похожие видео",
                        it
                    )
                }
            )
        }

    override suspend fun resolveStream(videoId: String): VideoSourceResult<Video> =
        withContext(Dispatchers.IO) {
            runCatching {
                initialize()
                val info = StreamInfo.getInfo(normalizeVideoUrl(videoId))
                val progressive = info.videoStreams
                    .filter { !it.isVideoOnly && it.isUrl }
                    .maxByOrNull { it.height }
                    ?.content
                val streamUrl = when {
                    !info.hlsUrl.isNullOrBlank() -> info.hlsUrl
                    !progressive.isNullOrBlank() -> progressive
                    !info.dashMpdUrl.isNullOrBlank() -> info.dashMpdUrl
                    else -> throw IllegalStateException(
                        "YouTube не предоставил совместимый видеопоток для этого ролика"
                    )
                }
                Video(
                    id = videoId,
                    title = info.name.ifBlank { "Видео YouTube" },
                    channelName = info.uploaderName.orEmpty(),
                    thumbnailUrl = info.thumbnails.firstOrNull()?.url,
                    durationSeconds = info.duration.takeIf { it >= 0 },
                    viewCount = info.viewCount.takeIf { it >= 0 },
                    streamUrl = streamUrl
                )
            }.fold(
                onSuccess = { VideoSourceResult.Success(it) },
                onFailure = {
                    VideoSourceResult.Failure(
                        it.message ?: "Не удалось подготовить видеопоток",
                        it
                    )
                }
            )
        }

    private fun normalizeVideoUrl(value: String): String =
        if (value.startsWith("http://") || value.startsWith("https://")) {
            value
        } else {
            "https://www.youtube.com/watch?v=$value"
        }
}
