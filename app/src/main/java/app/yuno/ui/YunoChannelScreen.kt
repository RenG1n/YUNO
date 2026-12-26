// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.PersonAddAlt1
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import app.yuno.data.model.ChannelDetails
import app.yuno.data.model.ChannelSubscription
import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.model.Video
import app.yuno.data.model.VideoSourceResult
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import androidx.compose.runtime.snapshotFlow
import app.yuno.data.source.YunoVideoSource

private data class ChannelPaginationSnapshot(
    val lastVisibleIndex: Int,
    val totalItemsCount: Int,
    val cursor: ExtractorPageCursor?,
    val loading: Boolean,
    val loadingMore: Boolean,
    val initialError: String?,
    val moreError: String?,
    val hasVideos: Boolean
)

@Composable
fun YunoChannelScreen(
    channel: ChannelSubscription,
    subscribed: Boolean,
    onBack: () -> Unit,
    onToggleSubscription: () -> Unit,
    onVideoClick: (Video) -> Unit,
    modifier: Modifier = Modifier
) {
    var videos by remember(channel.url) { mutableStateOf<List<Video>>(emptyList()) }
    var details by remember(channel.url) { mutableStateOf<ChannelDetails?>(null) }
    var loading by remember(channel.url) { mutableStateOf(true) }
    var error by remember(channel.url) { mutableStateOf<String?>(null) }
    var refreshVersion by remember(channel.url) { mutableStateOf(0) }
    var nextPageCursor by remember(channel.url) { mutableStateOf<ExtractorPageCursor?>(null) }
    var seenPageCursors by remember(channel.url) { mutableStateOf<Set<ExtractorPageCursor>>(emptySet()) }
    var loadingMore by remember(channel.url) { mutableStateOf(false) }
    var moreError by remember(channel.url) { mutableStateOf<String?>(null) }
    var descriptionExpanded by remember(channel.url) { mutableStateOf(false) }
    val channelListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(channel.url, refreshVersion) {
        loading = true
        error = null
        videos = emptyList()
        details = null
        nextPageCursor = null
        seenPageCursors = emptySet()
        loadingMore = false
        moreError = null
        try {
            when (val result = YunoVideoSource.getChannelVideoPage(channel.url, null)) {
                is VideoSourceResult.Success -> { details = result.value.details; videos = result.value.videos; nextPageCursor = result.value.nextPageCursor }
                is VideoSourceResult.Failure -> error = result.message
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Не удалось загрузить канал. Попробуй обновить страницу."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(channel.url, refreshVersion) {
        snapshotFlow {
            val layout = channelListState.layoutInfo
            ChannelPaginationSnapshot(
                lastVisibleIndex = layout.visibleItemsInfo.lastOrNull()?.index ?: -1,
                totalItemsCount = layout.totalItemsCount,
                cursor = nextPageCursor,
                loading = loading,
                loadingMore = loadingMore,
                initialError = error,
                moreError = moreError,
                hasVideos = videos.isNotEmpty()
            )
        }.distinctUntilChanged().collect { state ->
            if (
                state.loading ||
                state.loadingMore ||
                state.initialError != null ||
                state.moreError != null ||
                !state.hasVideos ||
                state.cursor == null ||
                state.lastVisibleIndex < (state.totalItemsCount - 4).coerceAtLeast(0)
            ) {
                return@collect
            }

            val requestedUrl = channel.url
            val token = state.cursor
            loadingMore = true
            seenPageCursors = seenPageCursors + token
            moreError = null
            try {
                when (val result = YunoVideoSource.getChannelVideoPage(requestedUrl, token)) {
                    is VideoSourceResult.Success -> if (channel.url == requestedUrl) {
                        val known = videos.mapTo(mutableSetOf()) { it.id }
                        videos = videos + result.value.videos.filter { known.add(it.id) }
                        nextPageCursor = nextShortsPageCursor(
                            current = token,
                            candidate = result.value.nextPageCursor,
                            visited = seenPageCursors
                        )
                    }
                    is VideoSourceResult.Failure -> if (channel.url == requestedUrl) {
                        moreError = result.message
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (channel.url == requestedUrl) {
                    moreError = failure.message ?: "Не удалось загрузить следующие видео."
                }
            } finally {
                if (channel.url == requestedUrl) loadingMore = false
            }
        }
    }

    LazyColumn(
        state = channelListState,
        modifier = modifier.fillMaxSize().background(YunoVisual.Background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
                }
                Text("Канал", color = YunoVisual.Text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = { refreshVersion++ }, enabled = !loading) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Обновить канал", tint = YunoVisual.Accent)
                }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(20.dp)).padding(16.dp),
            ) {
                details?.bannerUrl?.let { banner ->
                    AsyncImage(
                        model = banner,
                        contentDescription = "Баннер канала",
                        modifier = Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(14.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.height(16.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = details?.avatarUrl ?: channel.avatarUrl,
                        contentDescription = channel.name,
                        modifier = Modifier.size(88.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(
                            details?.name ?: channel.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = YunoVisual.Text,
                            maxLines = 2
                        )
                        if (details?.verified == true) {
                            Text("✓ Подтверждённый канал", color = YunoVisual.Accent, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(
                            details?.subscriberCount?.let { "${String.format("%,d", it).replace(',', ' ')} подписчиков" }
                                ?: "Канал YouTube",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                details?.description
                    ?.replace("\r\n", "\n")
                    ?.replace(Regex("\\n{3,}"), "\n\n")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }?.let { description ->
                    Spacer(Modifier.height(12.dp))
                    Text(
                        description,
                        color = YunoVisual.Muted,
                        maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3
                    )
                    if (description.length > 150) {
                        Text(
                            if (descriptionExpanded) "Свернуть" else "Ещё",
                            color = YunoVisual.Accent,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.clickable { descriptionExpanded = !descriptionExpanded }
                                .padding(top = 5.dp)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onToggleSubscription) {
                    Icon(
                        if (subscribed) Icons.Filled.PersonRemove else Icons.Filled.PersonAddAlt1,
                        contentDescription = null
                    )
                    Text(if (subscribed) "  Отписаться" else "  Подписаться")
                }
            }
        }
        item {
            Text("Видео канала", color = YunoVisual.Text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (loading) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Text("  Загружаем видео…", color = YunoVisual.Muted)
                }
            }
        } else if (error != null) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error.orEmpty(), color = YunoVisual.Muted)
                    OutlinedButton(onClick = { refreshVersion++ }) { Text("Повторить") }
                }
            }
        } else if (videos.isEmpty()) {
            item { Text("Видео пока не найдены.", color = YunoVisual.Muted) }
        } else {
            items(videos, key = { it.id }) { video ->
                Column(
                    Modifier.fillMaxWidth()
                        .yunoGlass(RoundedCornerShape(14.dp))
                        .padding(8.dp)
                ) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onVideoClick(video) }
                    ) {
                        AsyncImage(
                            model = video.thumbnailUrl,
                            contentDescription = video.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        video.durationSeconds?.takeIf { it > 0 }?.let { duration ->
                            val hours = duration / 3600
                            val minutes = (duration % 3600) / 60
                            val seconds = duration % 60
                            Text(
                                if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
                                else "%d:%02d".format(minutes, seconds),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.BottomEnd)
                                    .padding(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.78f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        AsyncImage(
                            model = video.channelAvatarUrl ?: details?.avatarUrl ?: channel.avatarUrl,
                            contentDescription = video.channelName,
                            modifier = Modifier.size(38.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Column(Modifier.weight(1f).padding(start = 11.dp)) {
                            Text(
                                video.title,
                                color = YunoVisual.Text,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                modifier = Modifier.clickable { onVideoClick(video) }
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                buildString {
                                    append(video.channelName.ifBlank { channel.name })
                                    video.viewCount?.let { append(" · ").append(formatChannelCount(it)) }
                                    formatUploadAge(video.uploadTimestampMs, video.uploadDateText)?.let { append(" · ").append(it) }
                                },
                                color = YunoVisual.Muted,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
            if (loadingMore) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = YunoVisual.Accent)
                        Text("  Загружаем видео…", color = YunoVisual.Muted)
                    }
                }
            }
            if (moreError != null && nextPageCursor != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(moreError.orEmpty(), color = YunoVisual.Muted)
                        Button(
                            onClick = {
                                val token = nextPageCursor ?: return@Button
                                if (loadingMore) return@Button
                                val requestedUrl = channel.url
                                scope.launch {
                                    if (channel.url != requestedUrl) return@launch
                                    loadingMore = true
                                    moreError = null
                                    seenPageCursors = seenPageCursors + token
                                    try {
                                        when (val result = YunoVideoSource.getChannelVideoPage(requestedUrl, token)) {
                                            is VideoSourceResult.Success -> if (channel.url == requestedUrl) {
                                                val known = videos.mapTo(mutableSetOf()) { it.id }
                                                videos = videos + result.value.videos.filter { known.add(it.id) }
                                                nextPageCursor = nextShortsPageCursor(
                                                    current = token,
                                                    candidate = result.value.nextPageCursor,
                                                    visited = seenPageCursors
                                                )
                                            }
                                            is VideoSourceResult.Failure -> if (channel.url == requestedUrl) {
                                                moreError = result.message
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        if (channel.url == requestedUrl) {
                                            moreError = failure.message ?: "Не удалось загрузить следующие видео."
                                        }
                                    } finally {
                                        if (channel.url == requestedUrl) loadingMore = false
                                    }
                                }
                            },
                            enabled = !loadingMore
                        ) {
                            Text("Повторить загрузку")
                        }
                    }
                }
            }
        }
    }
}

private fun formatChannelCount(value: Long): String = when {
    value >= 1_000_000_000 -> "%.1f млрд".format(value / 1_000_000_000.0)
    value >= 1_000_000 -> "%.1f млн".format(value / 1_000_000.0)
    value >= 1_000 -> "%.1f тыс.".format(value / 1_000.0)
    else -> value.toString()
}
