// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import coil.compose.AsyncImage
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.yuno.data.model.Video
import app.yuno.data.model.VideoSourceResult
import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.source.YunoVideoSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import androidx.compose.runtime.snapshotFlow

private data class DiscoverCategory(val title: String, val query: String)

private data class DiscoverPaginationSnapshot(
    val lastVisibleIndex: Int,
    val totalItemsCount: Int,
    val cursor: ExtractorPageCursor?,
    val loading: Boolean,
    val loadingMore: Boolean,
    val pageError: String?,
    val initialError: String?,
    val hasVideos: Boolean
)

private val discoverCategories = listOf(
    DiscoverCategory("Для вас", "популярные интересные видео"),
    DiscoverCategory("Игры", "игры игровые новости прохождения"),
    DiscoverCategory("Технологии", "технологии гаджеты обзоры"),
    DiscoverCategory("Музыка", "новая музыка клипы"),
    DiscoverCategory("Наука", "наука технологии космос"),
    DiscoverCategory("Развлечения", "развлекательные видео юмор")
)

@Composable
fun YunoDiscoverScreen(
    history: List<Video>,
    modifier: Modifier = Modifier,
    onVideoClick: (Video) -> Unit,
    isSaved: (Video) -> Boolean,
    onToggleSaved: (Video) -> Unit,
    isSubscribed: (Video) -> Boolean,
    onSubscribe: (Video) -> Unit,
    onChannelClick: (Video) -> Unit = {},
    onInitialLoadComplete: () -> Unit = {}
) {
    var selected by rememberSaveable { mutableStateOf(0) }
    var refreshVersion by remember { mutableStateOf(0) }
    var videos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var nextPageCursor by remember { mutableStateOf<ExtractorPageCursor?>(null) }
    var seenPageCursors by remember { mutableStateOf<Set<ExtractorPageCursor>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var initialLoadCompleted by remember { mutableStateOf(false) }
    val feedListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(selected, refreshVersion) {
        loading = true
        loadingMore = false
        error = null
        pageError = null
        videos = emptyList()
        nextPageCursor = null
        seenPageCursors = emptySet()
        try {
            when (val result = YunoVideoSource.search(discoverCategories[selected].query)) {
                is VideoSourceResult.Success -> {
                    videos = result.value.videos
                    nextPageCursor = result.value.nextPageCursor
                }
                is VideoSourceResult.Failure -> error = result.message
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Не удалось загрузить ленту. Проверь подключение и повтори попытку."
        } finally {
            loading = false
        }
        if (!initialLoadCompleted) {
            initialLoadCompleted = true
            onInitialLoadComplete()
        }
    }

    LaunchedEffect(selected, refreshVersion) {
        snapshotFlow {
            val layout = feedListState.layoutInfo
            DiscoverPaginationSnapshot(
                lastVisibleIndex = layout.visibleItemsInfo.lastOrNull()?.index ?: -1,
                totalItemsCount = layout.totalItemsCount,
                cursor = nextPageCursor,
                loading = loading,
                loadingMore = loadingMore,
                pageError = pageError,
                initialError = error,
                hasVideos = videos.isNotEmpty()
            )
        }.distinctUntilChanged().collect { state ->
            if (
                state.loading ||
                state.loadingMore ||
                state.initialError != null ||
                state.pageError != null ||
                !state.hasVideos ||
                state.cursor == null ||
                state.lastVisibleIndex < (state.totalItemsCount - 4).coerceAtLeast(0)
            ) {
                return@collect
            }

            val requestedCategory = selected
            val categoryQuery = discoverCategories[requestedCategory].query
            val token = state.cursor
            loadingMore = true
            seenPageCursors = seenPageCursors + token
            pageError = null
            try {
                when (val result = YunoVideoSource.search(categoryQuery, token)) {
                    is VideoSourceResult.Success -> if (selected == requestedCategory) {
                        val known = videos.mapTo(mutableSetOf()) { it.id }
                        videos = videos + result.value.videos.filter { known.add(it.id) }
                        nextPageCursor = nextShortsPageCursor(
                            current = token,
                            candidate = result.value.nextPageCursor,
                            visited = seenPageCursors
                        )
                    }
                    is VideoSourceResult.Failure -> if (selected == requestedCategory) {
                        pageError = result.message
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (selected == requestedCategory) {
                    pageError = failure.message ?: "Не удалось загрузить следующую страницу."
                }
            } finally {
                if (selected == requestedCategory) loadingMore = false
            }
        }
    }

    LazyColumn(
        state = feedListState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Главная", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { refreshVersion++ }, enabled = !loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Обновить ленту", tint = YunoVisual.Accent)
                    }
                }
                Text("Открывай новые видео и продолжай просмотр.", color = YunoVisual.Muted)
                Spacer(Modifier.height(14.dp))
                Text("Категории", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(discoverCategories.size) { index ->
                        FilterChip(
                            selected = selected == index,
                            onClick = { selected = index },
                            label = { Text(discoverCategories[index].title) }
                        )
                    }
                }
            }
        }
        if (history.isNotEmpty()) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("Продолжить просмотр", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    VideoResultCard(
                        video = history.first(),
                        onClick = { onVideoClick(history.first()) },
                        saved = isSaved(history.first()),
                        onToggleSaved = { onToggleSaved(history.first()) },
                        subscribed = isSubscribed(history.first()),
                        onSubscribe = { onSubscribe(history.first()) },
                        onChannelClick = { onChannelClick(history.first()) }
                    )
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(discoverCategories[selected].title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                when {
                    loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = YunoVisual.Accent)
                        Spacer(Modifier.size(10.dp))
                        Text("Загружаем видео YouTube…", color = YunoVisual.Muted)
                    }
                    error != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(error.orEmpty(), color = YunoVisual.Muted)
                        Button(
                            onClick = { refreshVersion++ },
                            enabled = !loading
                        ) {
                            Text("Повторить загрузку")
                        }
                    }
                    videos.isEmpty() -> Text("По этой теме пока нет результатов.", color = YunoVisual.Muted)
                    else -> Text("Результаты YouTube по выбранной теме", color = YunoVisual.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (videos.isNotEmpty()) {
            item(key = "discover-featured:${discoverCategories[selected].title}:${videos.first().id}") {
                FeaturedFeedCard(
                    video = videos.first(),
                    saved = isSaved(videos.first()),
                    onClick = { onVideoClick(videos.first()) },
                    onToggleSaved = { onToggleSaved(videos.first()) }
                )
            }
        }
        items(videos.drop(1).chunked(2), key = { pair -> "discover-grid:${discoverCategories[selected].title}:${pair.first().id}" }) { pair ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { video ->
                    CompactFeedCard(
                        video = video,
                        saved = isSaved(video),
                        onClick = { onVideoClick(video) },
                        onToggleSaved = { onToggleSaved(video) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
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
                    Text("  Загружаем новые видео…", color = YunoVisual.Muted)
                }
            }
        }
        if (pageError != null && nextPageCursor != null) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(pageError.orEmpty(), color = YunoVisual.Muted, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = {
                            val requestedCategory = selected
                            val categoryQuery = discoverCategories[requestedCategory].query
                            val token = nextPageCursor ?: return@Button
                            if (loadingMore) return@Button
                            scope.launch {
                                if (selected != requestedCategory) return@launch
                                loadingMore = true
                                pageError = null
                                seenPageCursors = seenPageCursors + token
                                try {
                                    when (val result = YunoVideoSource.search(categoryQuery, token)) {
                                        is VideoSourceResult.Success -> if (selected == requestedCategory) {
                                            val known = videos.mapTo(mutableSetOf()) { it.id }
                                            videos = videos + result.value.videos.filter { known.add(it.id) }
                                            nextPageCursor = nextShortsPageCursor(
                                                current = token,
                                                candidate = result.value.nextPageCursor,
                                                visited = seenPageCursors
                                            )
                                        }
                                        is VideoSourceResult.Failure -> if (selected == requestedCategory) {
                                            pageError = result.message
                                        }
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    if (selected == requestedCategory) {
                                        pageError = failure.message ?: "Не удалось загрузить следующую страницу."
                                    }
                                } finally {
                                    if (selected == requestedCategory) loadingMore = false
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


@Composable
private fun FeaturedFeedCard(
    video: Video,
    saved: Boolean,
    onClick: () -> Unit,
    onToggleSaved: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .yunoGlass(RoundedCornerShape(20.dp), cornerRadius = 20.dp)
            .clickable(onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().height(204.dp)) {
            if (!video.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(Modifier.fillMaxSize().background(YunoVisual.SurfaceHighlight))
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC000000)).padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(video.durationSeconds?.let { formatDuration(it) } ?: "▶", color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(video.title, color = YunoVisual.Text, fontWeight = FontWeight.SemiBold, maxLines = 2)
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(video.channelName.ifBlank { null }, video.viewCount?.let(::formatViews), formatUploadAge(video.uploadTimestampMs, video.uploadDateText)).joinToString(" · "),
                    color = YunoVisual.Muted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            IconButton(onClick = onToggleSaved) {
                Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, contentDescription = if (saved) "Убрать из сохранённого" else "Сохранить видео", tint = if (saved) YunoVisual.Accent else YunoVisual.Muted)
            }
        }
    }
}

@Composable
private fun CompactFeedCard(
    video: Video,
    saved: Boolean,
    onClick: () -> Unit,
    onToggleSaved: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.yunoGlass(RoundedCornerShape(16.dp), cornerRadius = 16.dp)
            .clickable(onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().height(112.dp)) {
            if (!video.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(Modifier.fillMaxSize().background(YunoVisual.SurfaceHighlight))
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xCC000000)).padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(video.durationSeconds?.let { formatDuration(it) } ?: "▶", color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = onToggleSaved, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, contentDescription = if (saved) "Убрать из сохранённого" else "Сохранить видео", tint = if (saved) YunoVisual.Accent else Color.White)
            }
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(video.title, color = YunoVisual.Text, fontWeight = FontWeight.SemiBold, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Text(video.channelName.ifBlank { "YouTube" }, color = YunoVisual.Muted, maxLines = 1, style = MaterialTheme.typography.labelSmall)
            Text(
                listOfNotNull(video.viewCount?.let(::formatViews), formatUploadAge(video.uploadTimestampMs, video.uploadDateText)).joinToString(" · "),
                color = YunoVisual.Muted,
                maxLines = 1,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainingSeconds = seconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, remainingSeconds)
    else "%d:%02d".format(minutes, remainingSeconds)
}

private fun formatViews(views: Long): String = when {
    views >= 1_000_000 -> "%.1f млн".format(views / 1_000_000.0)
    views >= 1_000 -> "%.1f тыс.".format(views / 1_000.0)
    else -> views.toString()
}
