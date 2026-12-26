// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PersonAddAlt1
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.model.Video
import app.yuno.data.ShortsFeedSnapshot
import app.yuno.data.model.VideoSourceResult
import app.yuno.data.source.YunoVideoSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val SHORTS_QUERY = "youtube shorts #shorts короткие видео"

class ShortsFeedState(snapshot: ShortsFeedSnapshot = ShortsFeedSnapshot()) {
    var videos by mutableStateOf(snapshot.videos)
    var nextPageCursor by mutableStateOf(snapshot.nextPageCursor)
    var seenPageCursors by mutableStateOf(snapshot.seenPageCursors)
    var page by mutableIntStateOf(snapshot.page)
}

@Composable
fun YunoShortsScreen(
    feed: ShortsFeedState,
    modifier: Modifier = Modifier,
    onVideoSeen: (Video) -> Unit,
    onVideoClick: (Video) -> Unit = {},
    isSubscribed: (Video) -> Boolean = { false },
    onToggleSubscription: (Video) -> Unit = {},
    onChannelClick: (Video) -> Unit = {},
    mediaPlayer: Player? = null,
    shouldKeepPlaybackInMiniPlayer: (Video) -> Boolean = { false }
) {

    var loading by remember { mutableStateOf(true) }
    val keepPlaybackInMiniPlayer by rememberUpdatedState(shouldKeepPlaybackInMiniPlayer)
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }


    var loadingMore by remember { mutableStateOf(false) }
    var paginationError by remember { mutableStateOf<String?>(null) }
    var paginationRetry by remember { mutableStateOf(0) }

    LaunchedEffect(refresh) {
        if (refresh == 0 && feed.videos.isNotEmpty()) { loading = false; return@LaunchedEffect }
        feed.page = 0
        val requestedRefresh = refresh
        loading = true
        error = null
        paginationError = null
        loadingMore = false
        feed.videos = emptyList()
        feed.nextPageCursor = null
        feed.seenPageCursors = emptySet()
        try {
            when (val result = YunoVideoSource.search(SHORTS_QUERY)) {
                is VideoSourceResult.Success -> {
                    if (refresh == requestedRefresh) {
                        var collected = mergeShortsPage(emptyList(), result.value.videos)
                        var cursor = result.value.nextPageCursor
                        var visited = emptySet<ExtractorPageCursor>()
                        var scannedPages = 0

                        // Search results can contain ordinary videos even for a
                        // Shorts query. Scan a few continuation pages before
                        // declaring the feed empty, but keep startup bounded.
                        while (collected.isEmpty() && cursor != null && scannedPages < 3) {
                            currentCoroutineContext().ensureActive()
                            val token = cursor
                            if (token in visited) break
                            visited = visited + token
                            when (val page = YunoVideoSource.search(SHORTS_QUERY, token)) {
                                is VideoSourceResult.Success -> {
                                    collected = mergeShortsPage(collected, page.value.videos)
                                    cursor = nextShortsPageCursor(
                                        current = token,
                                        candidate = page.value.nextPageCursor,
                                        visited = visited
                                    )
                                }
                                is VideoSourceResult.Failure -> {
                                    if (collected.isEmpty()) error = page.message
                                    cursor = null
                                }
                            }
                            scannedPages++
                        }

                        if (refresh == requestedRefresh) {
                            feed.videos = collected
                            // Persist cursors consumed while skipping ordinary videos during
                            // the initial Shorts scan, so restored pagination cannot revisit them.
                            feed.seenPageCursors = mergeShortsSeenPageCursors(
                                feed.seenPageCursors,
                                visited
                            )
                            feed.nextPageCursor = cursor
                            if (feed.videos.isEmpty() && error == null) {
                                error = "Не удалось найти короткие ролики. Попробуй обновить ленту."
                            }
                        }
                    }
                }
                is VideoSourceResult.Failure -> {
                    if (refresh == requestedRefresh) error = result.message
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (refresh == requestedRefresh) {
                error = failure.message ?: "Не удалось загрузить ленту Shorts."
            }
        } finally {
            if (refresh == requestedRefresh) loading = false
        }
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        when {
            loading -> CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = Color(0xFFFF557D)
            )
            feed.videos.isEmpty() -> Column(
                modifier = Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    error ?: "Короткие видео пока недоступны",
                    color = Color.White
                )
                TextButton(onClick = { refresh++ }) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = Color.White
                    )
                    Text("  Повторить загрузку", color = Color.White)
                }
            }
            else -> {
                val pagerState = rememberPagerState(initialPage = feed.page.coerceIn(feed.videos.indices), pageCount = { feed.videos.size })

                LaunchedEffect(pagerState.currentPage) { feed.page = pagerState.currentPage }

                val activeVideo = feed.videos.getOrNull(pagerState.currentPage)
                var handoffToWatchScreen by remember(activeVideo?.id) {
                    mutableStateOf(false)
                }

                LaunchedEffect(activeVideo?.id) {
                    activeVideo?.let(onVideoSeen)
                }

                var clipLoading by remember(activeVideo?.id) { mutableStateOf(activeVideo != null) }
                var clipError by remember(activeVideo?.id) { mutableStateOf<String?>(null) }
                var playbackRetry by remember(activeVideo?.id) { mutableStateOf(0) }
                var playing by remember(mediaPlayer, activeVideo?.id) {
                    mutableStateOf(
                        mediaPlayer?.let { player ->
                            player.currentMediaItem?.mediaId == activeVideo?.id &&
                                player.isPlaying
                        } == true
                    )
                }
                val shortsBaseVolume = remember(mediaPlayer) { mediaPlayer?.volume ?: 1f }
                var muted by remember(mediaPlayer) { mutableStateOf(shortsBaseVolume <= 0f) }
                // Read the latest selected clip after a suspend call; an older
                // stream response must never replace the clip now on screen.
                val latestActiveVideoId by rememberUpdatedState(activeVideo?.id)

                LaunchedEffect(activeVideo?.id, mediaPlayer, playbackRetry) {
                    val requestedVideo = activeVideo ?: return@LaunchedEffect
                    val player = mediaPlayer
                    clipLoading = true
                    clipError = null

                    if (player == null) {
                        // The MediaSession connection is still being established.
                        // Show the dedicated connection message instead of a
                        // playback spinner before a player is actually available.
                        clipLoading = false
                        return@LaunchedEffect
                    }

                    try {
                        // Stop the previous Shorts item immediately. The same
                        // service-owned player is used by normal watch playback.
                        // Keep these calls inside the guarded block: Media3 can
                        // reject commands while the shared session is transitioning.
                        if (playbackRetry == 0 && player.currentMediaItem?.mediaId == requestedVideo.id && player.playerError == null && player.playbackState != Player.STATE_IDLE) {
                            clipLoading = player.playbackState == Player.STATE_BUFFERING
                            return@LaunchedEffect
                        }
                        player.pause()
                        player.clearMediaItems()
                        val result = YunoVideoSource.resolveStream(requestedVideo.id)
                        // LaunchedEffect cancellation is the primary guard. The
                        // explicit checks also protect against a source that returns
                        // after a blocking extractor call finishes late.
                        currentCoroutineContext().ensureActive()
                        if (!shouldApplyShortsPlaybackResult(
                                requestedVideoId = requestedVideo.id,
                                activeVideoId = latestActiveVideoId
                            )
                        ) return@LaunchedEffect

                        when (result) {
                            is VideoSourceResult.Success -> {
                                val streamUrl = result.value.streamUrl
                                if (streamUrl.isNullOrBlank()) {
                                    clipError = "Для этого Shorts не удалось получить видеопоток."
                                    clipLoading = false
                                } else {
                                    val item = MediaItem.Builder()
                                        .setMediaId(requestedVideo.id)
                                        .setUri(streamUrl)
                                        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(android.net.Uri.parse(streamUrl)).build())
                                        .setMediaMetadata(
                                            MediaMetadata.Builder()
                                                .setTitle(requestedVideo.title)
                                                .setArtist(requestedVideo.channelName)
                                                .build()
                                        )
                                        .build()
                                    player.repeatMode = Player.REPEAT_MODE_OFF
                                    if (player.isCommandAvailable(Player.COMMAND_SET_VOLUME)) {
                                        player.volume = if (muted) 0f else shortsBaseVolume
                                    }
                                    player.setMediaItem(item)
                                    player.prepare()
                                    player.play()
                                }
                            }
                            is VideoSourceResult.Failure -> {
                                clipError = result.message
                                clipLoading = false
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        clipError = failure.message ?: "Не удалось запустить Shorts."
                        clipLoading = false
                    }
                }

                LaunchedEffect(mediaPlayer, muted, shortsBaseVolume) {
                    mediaPlayer?.let { player ->
                        if (player.isCommandAvailable(Player.COMMAND_SET_VOLUME)) {
                            player.volume = if (muted) 0f else shortsBaseVolume
                        }
                    }
                }

                // Shorts mute is temporary: preserve the service player's volume
                // from before entering this screen and restore it only when leaving.
                DisposableEffect(mediaPlayer) {
                    val player = mediaPlayer
                    val originalVolume = player?.volume
                    onDispose {
                        if (player != null && originalVolume != null &&
                            player.isCommandAvailable(Player.COMMAND_SET_VOLUME)
                        ) {
                            runCatching { player.volume = originalVolume }
                        }
                    }
                }

                DisposableEffect(mediaPlayer, activeVideo?.id) {
                    val player = mediaPlayer
                    val requestedId = activeVideo?.id
                    if (player == null || requestedId == null) {
                        onDispose { }
                    } else {
                        val listener = object : Player.Listener {
                            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                                val isCurrentItem = mediaItem?.mediaId == requestedId
                                playing = isCurrentItem && player.isPlaying
                                if (isCurrentItem) {
                                    clipLoading = player.playbackState == Player.STATE_BUFFERING
                                } else {
                                    clipLoading = false
                                }
                            }

                            override fun onIsPlayingChanged(isPlaying: Boolean) {
                                if (player.currentMediaItem?.mediaId == requestedId) {
                                    playing = isPlaying
                                }
                            }

                            override fun onPlaybackStateChanged(playbackState: Int) {
                                if (player.currentMediaItem?.mediaId != requestedId) return
                                when (playbackState) {
                                    Player.STATE_BUFFERING -> clipLoading = true
                                    Player.STATE_READY -> clipLoading = false
                                    Player.STATE_ENDED -> {
                                        clipLoading = false
                                        playing = false
                                    }
                                }
                            }

                            override fun onPlayerError(playbackException: PlaybackException) {
                                if (player.currentMediaItem?.mediaId == requestedId) {
                                    clipError = playbackException.localizedMessage
                                        ?: "Не удалось воспроизвести Shorts."
                                    clipLoading = false
                                    playing = false
                                }
                            }
                        }
                        player.addListener(listener)
                        val isCurrentItem = player.currentMediaItem?.mediaId == requestedId
                        playing = player.isPlaying && isCurrentItem
                        // The player can reach READY before this listener is attached
                        // (for example after a fast stream resolve). Synchronize the
                        // loading overlay with the current state so it cannot stick.
                        if (isCurrentItem) {
                            clipLoading = player.playbackState == Player.STATE_BUFFERING
                        }
                        onDispose { player.removeListener(listener) }
                    }
                }

                DisposableEffect(mediaPlayer, activeVideo?.id) {
                    val player = mediaPlayer
                    val requestedId = activeVideo?.id
                    onDispose {
                        if (player != null && requestedId != null &&
                            player.currentMediaItem?.mediaId == requestedId
                        ) {
                            // The standard watch screen takes ownership of the same
                            // service player. Do not clear the active item during the
                            // navigation handoff; the watch screen receives its stream URL.
                            if (shouldClearShortsPlaybackOnDispose(
                                    requestedVideoId = requestedId,
                                    miniPlayerVideoId = activeVideo
                                        ?.takeIf(keepPlaybackInMiniPlayer)?.id,
                                    handingOffToWatchScreen = handoffToWatchScreen
                                )
                            ) {
                                runCatching { player.pause() }
                                runCatching { player.clearMediaItems() }
                            }
                        }
                    }
                }

                LaunchedEffect(
                    pagerState.currentPage,
                    feed.videos.size,
                    feed.nextPageCursor,
                    paginationRetry,
                    refresh
                ) {
                    if (!loadingMore && feed.nextPageCursor != null &&
                        pagerState.currentPage >= feed.videos.size - 3
                    ) {
                        val token = feed.nextPageCursor ?: return@LaunchedEffect
                        val requestedRefresh = refresh
                        loadingMore = true
                        feed.seenPageCursors = feed.seenPageCursors + token
                        paginationError = null
                        try {
                            when (val result = YunoVideoSource.search(SHORTS_QUERY, token)) {
                                is VideoSourceResult.Success -> if (
                                    refresh == requestedRefresh && feed.nextPageCursor == token
                                ) {
                                    feed.videos = mergeShortsPage(feed.videos, result.value.videos)
                                    feed.nextPageCursor = nextShortsPageCursor(
                                        current = token,
                                        candidate = result.value.nextPageCursor,
                                        visited = feed.seenPageCursors
                                    )
                                }
                                is VideoSourceResult.Failure -> if (
                                    refresh == requestedRefresh && feed.nextPageCursor == token
                                ) {
                                    paginationError = result.message
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            if (refresh == requestedRefresh && feed.nextPageCursor == token) {
                                paginationError = failure.message
                                    ?: "Не удалось загрузить следующие Shorts."
                            }
                        } finally {
                            if (refresh == requestedRefresh) loadingMore = false
                        }
                    }
                }

                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    key = { index -> feed.videos[index].id }
                ) { page ->
                    val video = feed.videos[page]
                    val active = pagerState.currentPage == page
                    Box(Modifier.fillMaxSize().background(Color(0xFF09090D))) {
                        if (active && mediaPlayer != null &&
                            mediaPlayer.currentMediaItem?.mediaId == video.id
                        ) {
                            val activePlayer = mediaPlayer
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { viewContext ->
                                    PlayerView(viewContext).apply {
                                        player = activePlayer
                                        useController = false
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        // Let the playback preferences decide whether audio continues
                                        // after the display turns off; do not pin the screen awake here.
                                        keepScreenOn = false
                                    }
                                },
                                update = {
                                    it.player = activePlayer
                                    it.keepScreenOn = false
                                },
                                onRelease = { view ->
                                    // Release the page's surface without pausing the shared player.
                                    view.player = null
                                }
                            )
                        }

                        if (active && clipLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.align(Alignment.Center),
                                color = Color(0xFFFF557D)
                            )
                        }

                        if (active && clipError != null) {
                            Column(
                                modifier = Modifier.align(Alignment.Center)
                                    .padding(horizontal = 24.dp, vertical = 18.dp)
                                    .background(Color(0xDD17171D), RoundedCornerShape(14.dp))
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(clipError.orEmpty(), color = Color.White)
                                TextButton(onClick = { playbackRetry++ }) {
                                    Text("Повторить", color = Color.White)
                                }
                            }
                        }

                        if (active && mediaPlayer == null && clipError == null) {
                            Text(
                                "Подключаем медиаплеер…",
                                modifier = Modifier.align(Alignment.Center),
                                color = Color.White
                            )
                        }

                        Box(
                            Modifier.fillMaxSize().clickable(
                                enabled = active && mediaPlayer?.let { player ->
                                    player.currentMediaItem?.mediaId == video.id &&
                                        canToggleYunoPlayback(player)
                                } == true
                            ) {
                                mediaPlayer?.takeIf { player ->
                                    player.currentMediaItem?.mediaId == video.id &&
                                        canToggleYunoPlayback(player)
                                }?.let(::toggleYunoPlayback)
                            }
                        )

                        Column(
                            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color(0xDD000000))
                                    )
                                )
                                .padding(start = 18.dp, end = 76.dp, top = 42.dp, bottom = 28.dp)
                        ) {
                            Text(
                                video.title,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                video.channelName,
                                color = Color.White.copy(alpha = 0.82f),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.clickable(
                                    enabled = !video.channelUrl.isNullOrBlank()
                                ) { onChannelClick(video) }
                            )
                            Text(
                                "Короткое видео · " + (video.durationSeconds ?: 0) + " сек.",
                                color = Color.White.copy(alpha = 0.65f),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        Column(
                            modifier = Modifier.align(Alignment.BottomEnd)
                                .padding(end = 12.dp, bottom = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    mediaPlayer?.takeIf { player ->
                                        player.currentMediaItem?.mediaId == video.id &&
                                            canToggleYunoPlayback(player)
                                    }?.let(::toggleYunoPlayback)
                                },
                                modifier = Modifier.background(Color(0x66000000), CircleShape),
                                enabled = active && mediaPlayer?.let { player ->
                                    player.currentMediaItem?.mediaId == video.id &&
                                        canToggleYunoPlayback(player)
                                } == true
                            ) {
                                Icon(
                                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = when {
                                        playing -> "Пауза"
                                        mediaPlayer?.let { player ->
                                            player.currentMediaItem?.mediaId == video.id &&
                                                player.playbackState == Player.STATE_ENDED
                                        } == true -> "Повторить"
                                        else -> "Продолжить"
                                    },
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = { muted = !muted },
                                modifier = Modifier.background(Color(0x66000000), CircleShape),
                                enabled = active &&
                                    mediaPlayer?.isCommandAvailable(Player.COMMAND_SET_VOLUME) == true
                            ) {
                                Icon(
                                    if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                    contentDescription = if (muted) "Включить звук" else "Выключить звук",
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = { onToggleSubscription(video) },
                                modifier = Modifier.background(Color(0x66000000), CircleShape),
                                enabled = !video.channelUrl.isNullOrBlank()
                            ) {
                                Icon(
                                    if (isSubscribed(video)) Icons.Filled.PersonRemove
                                    else Icons.Filled.PersonAddAlt1,
                                    contentDescription = if (isSubscribed(video)) {
                                        "Отписаться от канала"
                                    } else {
                                        "Подписаться на канал"
                                    },
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = {
                                    // Reuse the stream already playing in Shorts when
                                    // opening the standard watch screen. This avoids a
                                    // second extractor resolve and an unnecessary player reload.
                                    val activeStreamUrl = mediaPlayer
                                        ?.takeIf { it.currentMediaItem?.mediaId == video.id }
                                        ?.currentMediaItem
                                        ?.let { it.localConfiguration?.uri ?: it.requestMetadata.mediaUri }
                                        ?.toString()
                                    handoffToWatchScreen = true
                                    onVideoClick(
                                        if (!activeStreamUrl.isNullOrBlank()) {
                                            video.copy(streamUrl = activeStreamUrl)
                                        } else {
                                            video
                                        }
                                    )
                                },
                                modifier = Modifier.background(Color(0x66000000), CircleShape),
                                enabled = active
                            ) {
                                Icon(
                                    Icons.Filled.OpenInFull,
                                    contentDescription = "Открыть обычный просмотр",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                if (loadingMore || paginationError != null) {
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = 150.dp)
                            .background(Color(0xDD17171D), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (loadingMore) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFFFF557D)
                                )
                                Text(
                                    "  Загружаем Shorts…",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        paginationError?.let { message ->
                            Text(
                                message,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 3
                            )
                            TextButton(onClick = { paginationRetry++ }) {
                                Text("Повторить загрузку", color = Color.White)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.align(Alignment.TopStart).fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x99000000), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("YUNO SHORTS", color = Color.White, fontWeight = FontWeight.Black)
                    Text(
                        (pagerState.currentPage + 1).toString() + " / " + feed.videos.size,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }

}
