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
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Refresh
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
import app.yuno.data.source.YunoVideoSource
import kotlinx.coroutines.CancellationException

@Composable
fun YunoShortsScreen(modifier: Modifier = Modifier, onVideoSeen: (Video) -> Unit) {
    var videos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var nextPageToken by remember { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var paginationError by remember { mutableStateOf<String?>(null) }
    var paginationRetry by remember { mutableStateOf(0) }
    var seenPageTokens by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(refresh) {
        val requestedRefresh = refresh
        loading = true
        error = null
        paginationError = null
        loadingMore = false
        videos = emptyList()
        nextPageToken = null
        seenPageTokens = emptySet()
        try {
            when (val result = YunoVideoSource.search("youtube shorts #shorts короткие видео")) {
                is VideoSourceResult.Success -> if (refresh == requestedRefresh) {
                    videos = result.value.videos.filter { item ->
                        val seconds = item.durationSeconds
                        seconds != null && seconds in 1..180
                    }.distinctBy { it.id }
                    nextPageToken = result.value.nextPageToken
                    if (videos.isEmpty()) {
                        error = "Не удалось найти короткие ролики. Попробуй обновить ленту."
                    }
                }
                is VideoSourceResult.Failure -> if (refresh == requestedRefresh) {
                    error = result.message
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
                LaunchedEffect(
                    pagerState.currentPage,
                    videos.size,
                    nextPageToken,
                    paginationRetry,
                    refresh
                ) {
                    val token = nextPageToken
                    if (!loadingMore && token != null &&
                        pagerState.currentPage >= videos.size - 3
                    ) {
                        if (token in seenPageTokens) {
                            nextPageToken = null
                            paginationError = "Источник повторил курсор. Загрузка остановлена."
                            return@LaunchedEffect
                        }

                        val requestedRefresh = refresh
                        loadingMore = true
                        paginationError = null
                        seenPageTokens = seenPageTokens + token
                        try {
                            when (val result = YunoVideoSource.search(
                                "youtube shorts #shorts короткие видео",
                                token
                            )) {
                                is VideoSourceResult.Success -> if (
                                    refresh == requestedRefresh && nextPageToken == token
                                ) {
                                    val ids = videos.mapTo(mutableSetOf()) { it.id }
                                    val additions = result.value.videos.filter { item ->
                                        val seconds = item.durationSeconds
                                        seconds != null && seconds in 1..180 && ids.add(item.id)
                                    }
                                    videos = videos + additions
                                    val candidate = result.value.nextPageToken
                                    nextPageToken = candidate?.takeUnless {
                                        it == token || it in seenPageTokens
                                    }
                                    if (candidate != null && nextPageToken == null) {
                                        paginationError = "Похоже, это конец ленты Shorts."
                                    }
                                }
                                is VideoSourceResult.Failure -> if (
                                    refresh == requestedRefresh && nextPageToken == token
                                ) {
                                    seenPageTokens = seenPageTokens - token
                                    paginationError = result.message
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            seenPageTokens = seenPageTokens - token
                            throw cancelled
                        } catch (failure: Exception) {
                            if (refresh == requestedRefresh && nextPageToken == token) {
                                seenPageTokens = seenPageTokens - token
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
                    key = { index -> videos[index].id }
                ) { page ->
                    val video = videos[page]
                    YunoShortClip(video = video, active = pagerState.currentPage == page, onVideoSeen = onVideoSeen)
                }
                if (loadingMore || paginationError != null) {
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = 120.dp)
                            .background(Color(0xDD17171D), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (loadingMore) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.height(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFFFF557D)
                                )
                                Text(
                                    "  Загружаем следующие Shorts…",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        paginationError?.let { message ->
                            Text(
                                message,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall
                            )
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
private fun YunoShortClip(video: Video, active: Boolean, onVideoSeen: (Video) -> Unit) {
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
                        keepScreenOn = false
                    }
                },
                update = {
                    it.player = player
                    it.keepScreenOn = false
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
            Text(video.channelName, color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.bodyMedium)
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
        }
    }
}
