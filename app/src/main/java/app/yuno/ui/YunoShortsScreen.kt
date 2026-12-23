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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.yuno.data.model.Video
import app.yuno.data.model.VideoSourceResult
import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.source.YunoVideoSource

@Composable
fun YunoShortsScreen(
    modifier: Modifier = Modifier,
    onVideoSeen: (Video) -> Unit,
    onVideoClick: (Video) -> Unit = {},
    isSubscribed: (Video) -> Boolean = { false },
    onToggleSubscription: (Video) -> Unit = {},
    onChannelClick: (Video) -> Unit = {}
) {
    var videos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var nextPageCursor by remember { mutableStateOf<ExtractorPageCursor?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var paginationError by remember { mutableStateOf<String?>(null) }
    var paginationRetry by remember { mutableStateOf(0) }

    LaunchedEffect(refresh) {
        loading = true
        error = null
        paginationError = null
        loadingMore = false
        videos = emptyList()
        nextPageCursor = null
        try {
            when (val result = YunoVideoSource.search("youtube shorts #shorts короткие видео")) {
                is VideoSourceResult.Success -> {
                    videos = result.value.videos.filter { it.isShortForm }.distinctBy { it.id }
                    nextPageCursor = result.value.nextPageCursor
                    if (videos.isEmpty()) error = "Не удалось найти короткие ролики. Попробуй обновить ленту."
                }
                is VideoSourceResult.Failure -> error = result.message
            }
        } finally {
            loading = false
        }
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        when {
            loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = Color(0xFFFF557D))
            videos.isEmpty() -> Column(
                modifier = Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(error ?: "Короткие видео пока недоступны", color = Color.White)
                IconButton(onClick = { refresh++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Обновить", tint = Color.White)
                }
            }
            else -> {
                val pagerState = rememberPagerState(pageCount = { videos.size })
                LaunchedEffect(pagerState.currentPage, videos.size, nextPageCursor, paginationRetry, refresh) {
                    if (!loadingMore && nextPageCursor != null && pagerState.currentPage >= videos.size - 3) {
                        val token = nextPageCursor ?: return@LaunchedEffect
                        val requestedRefresh = refresh
                        loadingMore = true
                        paginationError = null
                        try {
                            when (val result = YunoVideoSource.search("youtube shorts #shorts короткие видео", token)) {
                                is VideoSourceResult.Success -> if (
                                    refresh == requestedRefresh && nextPageCursor == token
                                ) {
                                    val ids = videos.mapTo(mutableSetOf()) { it.id }
                                    val additions = result.value.videos.filter { item ->
                                        item.isShortForm && ids.add(item.id)
                                    }
                                    videos = videos + additions
                                    nextPageCursor = result.value.nextPageCursor?.takeUnless { it == token }
                                }
                                is VideoSourceResult.Failure -> if (
                                    refresh == requestedRefresh && nextPageCursor == token
                                ) {
                                    paginationError = result.message
                                }
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            if (refresh == requestedRefresh && nextPageCursor == token) {
                                paginationError = failure.message ?: "Не удалось загрузить следующие Shorts."
                            }
                        } finally {
                            loadingMore = false
                        }
                    }
                }
                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    key = { index -> videos[index].id }
                ) { page ->
                    val video = videos[page]
                    YunoShortClip(
                        video = video,
                        active = pagerState.currentPage == page,
                        onVideoSeen = onVideoSeen,
                        subscribed = isSubscribed(video),
                        onToggleSubscription = { onToggleSubscription(video) },
                        onOpenVideo = { onVideoClick(video) },
                        onChannelClick = { onChannelClick(video) }
                    )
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
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFFFF557D))
                                Text("  Загружаем Shorts…", color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        paginationError?.let { message ->
                            Text(message, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 3)
                            TextButton(onClick = { paginationRetry++ }) {
                                Text("Повторить загрузку", color = Color.White)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.align(Alignment.TopStart).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent)))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("YUNO SHORTS", color = Color.White, fontWeight = FontWeight.Black)
                    Text("${pagerState.currentPage + 1} / ${videos.size}", color = Color.White.copy(alpha = 0.8f))
                }
            }
        }
    }
}

@Composable
private fun YunoShortClip(
    video: Video,
    active: Boolean,
    onVideoSeen: (Video) -> Unit,
    subscribed: Boolean,
    onToggleSubscription: () -> Unit,
    onOpenVideo: () -> Unit,
    onChannelClick: () -> Unit
) {
    val context = LocalContext.current
    var streamUrl by remember(video.id) { mutableStateOf<String?>(null) }
    var error by remember(video.id) { mutableStateOf<String?>(null) }
    var loading by remember(video.id) { mutableStateOf(true) }
    var retry by remember(video.id) { mutableStateOf(0) }
    var paused by remember(video.id) { mutableStateOf(false) }
    var muted by remember(video.id) { mutableStateOf(false) }

    LaunchedEffect(video.id, active) {
        if (active) onVideoSeen(video)
    }

    LaunchedEffect(video.id, retry, active) {
        if (!active) return@LaunchedEffect
        loading = true
        error = null
        streamUrl = null
        when (val result = YunoVideoSource.resolveStream(video.id)) {
            is VideoSourceResult.Success -> streamUrl = result.value.streamUrl
            is VideoSourceResult.Failure -> error = result.message
        }
        loading = false
    }

    val player = remember(context, video.id, streamUrl) {
        streamUrl?.let { url ->
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(url))
                repeatMode = Player.REPEAT_MODE_OFF
                playWhenReady = active
                prepare()
            }
        }
    }

    LaunchedEffect(player, active, paused, muted) {
        player?.volume = if (muted) 0f else 1f
        player?.playWhenReady = active && !paused
    }

    DisposableEffect(player) {
        onDispose { player?.release() }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF09090D))) {
        if (player != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        this.player = player
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        keepScreenOn = active
                    }
                },
                update = {
                    it.player = player
                    it.keepScreenOn = active
                }
            )
        } else if (loading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = Color(0xFFFF557D))
        } else if (error != null) {
            Column(modifier = Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error.orEmpty(), color = Color.White)
                IconButton(onClick = { retry++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Повторить", tint = Color.White)
                }
            }
        }

        Box(Modifier.fillMaxSize().clickable(enabled = player != null) {
            paused = !paused
        })

        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000))))
                .padding(start = 18.dp, end = 76.dp, top = 42.dp, bottom = 28.dp)
        ) {
            Text(video.title, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                video.channelName,
                color = Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.clickable(enabled = !video.channelUrl.isNullOrBlank()) { onChannelClick() }
            )
            Text("Короткое видео · ${video.durationSeconds ?: 0} сек.", color = Color.White.copy(alpha = 0.65f), style = MaterialTheme.typography.labelSmall)
        }

        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(onClick = { paused = !paused }, modifier = Modifier.background(Color(0x66000000), CircleShape)) {
                Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, contentDescription = if (paused) "Продолжить" else "Пауза", tint = Color.White)
            }
            IconButton(onClick = { muted = !muted }, modifier = Modifier.background(Color(0x66000000), CircleShape)) {
                Icon(if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp, contentDescription = if (muted) "Включить звук" else "Выключить звук", tint = Color.White)
            }
            IconButton(onClick = onToggleSubscription, modifier = Modifier.background(Color(0x66000000), CircleShape), enabled = !video.channelUrl.isNullOrBlank()) {
                Icon(
                    if (subscribed) Icons.Filled.PersonRemove else Icons.Filled.PersonAddAlt1,
                    contentDescription = if (subscribed) "Отписаться от канала" else "Подписаться на канал",
                    tint = Color.White
                )
            }
            IconButton(onClick = onOpenVideo, modifier = Modifier.background(Color(0x66000000), CircleShape)) {
                Icon(Icons.Filled.OpenInFull, contentDescription = "Открыть обычный просмотр", tint = Color.White)
            }
        }
    }
}
