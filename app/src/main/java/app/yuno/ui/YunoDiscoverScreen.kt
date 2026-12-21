// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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

private data class DiscoverCategory(val title: String, val query: String)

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
    onChannelClick: (Video) -> Unit = {}
) {
    var selected by rememberSaveable { mutableStateOf(0) }
    var refreshVersion by remember { mutableStateOf(0) }
    var videos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var nextPageCursor by remember { mutableStateOf<ExtractorPageCursor?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(selected, refreshVersion) {
        loading = true
        loadingMore = false
        error = null
        videos = emptyList()
        nextPageCursor = null
        when (val result = YunoVideoSource.search(discoverCategories[selected].query)) {
            is VideoSourceResult.Success -> {
                videos = result.value.videos
                nextPageCursor = result.value.nextPageCursor
            }
            is VideoSourceResult.Failure -> error = result.message
        }
        loading = false
    }

    LazyColumn(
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
                    error != null -> Text(error.orEmpty(), color = YunoVisual.Muted)
                    videos.isEmpty() -> Text("По этой теме пока нет результатов.", color = YunoVisual.Muted)
                    else -> Text("Результаты YouTube по выбранной теме", color = YunoVisual.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        items(videos, key = { "discover:${discoverCategories[selected].title}:${it.id}" }) { video ->
            Box(Modifier.padding(horizontal = 16.dp)) {
                VideoResultCard(
                    video = video,
                    onClick = { onVideoClick(video) },
                    saved = isSaved(video),
                    onToggleSaved = { onToggleSaved(video) },
                    subscribed = isSubscribed(video),
                    onSubscribe = { onSubscribe(video) },
                    onChannelClick = { onChannelClick(video) }
                )
            }
        }
        if (!loading && error == null && videos.isNotEmpty() && nextPageCursor != null) {
            item {
                Button(
                    onClick = {
                        val requestedCategory = selected
                        val categoryQuery = discoverCategories[requestedCategory].query
                        val token = nextPageCursor ?: return@Button
                        scope.launch {
                            loadingMore = true
                            when (val result = YunoVideoSource.search(categoryQuery, token)) {
                                is VideoSourceResult.Success -> {
                                    if (selected == requestedCategory) {
                                        val known = videos.mapTo(mutableSetOf()) { it.id }
                                        videos = videos + result.value.videos.filter { known.add(it.id) }
                                        nextPageCursor = result.value.nextPageCursor
                                    }
                                }
                                is VideoSourceResult.Failure -> {
                                    if (selected == requestedCategory) error = result.message
                                }
                            }
                            if (selected == requestedCategory) loadingMore = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    enabled = !loadingMore
                ) {
                    if (loadingMore) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text("Загрузить ещё")
                }
            }
        }
    }
}
