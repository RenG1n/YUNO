// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PersonAddAlt1
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.yuno.data.model.Video
import app.yuno.data.model.PlaylistDetails
import app.yuno.data.model.ExtractorPageCursor
 import app.yuno.data.model.VideoSearchPage
import app.yuno.data.model.VideoSourceResult
import app.yuno.data.source.YunoVideoSource
import app.yuno.player.YunoPlayer
import androidx.media3.common.Player

private val YunoAccent = Color(0xFFFF557D)
private val CardSurface = Color(0xFF202027)
private val MutedText = Color(0xFF9B9BA6)

@Composable
fun YunoHomeScreen(
    history: List<Video>,
    modifier: Modifier = Modifier,
    onVideoClick: (Video) -> Unit,
    isSaved: (Video) -> Boolean,
    onToggleSaved: (Video) -> Unit,
    isSubscribed: (Video) -> Boolean = { false },
    onSubscribe: (Video) -> Unit = {},
    onChannelClick: (Video) -> Unit = {}
) {
    var related by remember { mutableStateOf<List<Video>>(emptyList()) }
    var relatedError by remember { mutableStateOf<String?>(null) }
    var loadingRelated by remember { mutableStateOf(false) }
    var relatedRetryVersion by remember { mutableStateOf(0) }
    val latestVideo = history.firstOrNull()

    LaunchedEffect(latestVideo?.id, relatedRetryVersion) {
        related = emptyList()
        relatedError = null
        if (latestVideo != null) {
            loadingRelated = true
            try {
                when (val result = YunoVideoSource.getRelated(latestVideo.id)) {
                    is VideoSourceResult.Success -> related = result.value
                    is VideoSourceResult.Failure -> relatedError = result.message
                }
            } finally {
                loadingRelated = false
            }
        } else {
            loadingRelated = false
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("Главная", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Продолжай смотреть и находи похожие видео.",
                    color = MutedText,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        if (latestVideo != null) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("Продолжить просмотр", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    VideoResultCard(
                        video = latestVideo,
                        onClick = { onVideoClick(latestVideo) },
                        saved = isSaved(latestVideo),
                        onToggleSaved = { onToggleSaved(latestVideo) },
                        subscribed = isSubscribed(latestVideo),
                        onSubscribe = { onSubscribe(latestVideo) }
                    )
                }
            }
        } else {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        .yunoGlass(RoundedCornerShape(18.dp))
                        .padding(18.dp)
                ) {
                    Text("Добро пожаловать в YUNO", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    Text("Найди первое видео через поиск. История и рекомендации появятся здесь.", color = MutedText)
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Похожие видео", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                when {
                    latestVideo == null -> Text("Открой видео, чтобы получить рекомендации по теме.", color = MutedText)
                    loadingRelated -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = YunoAccent)
                        Spacer(Modifier.width(10.dp))
                        Text("Загружаем рекомендации…", color = MutedText)
                    }
                    related.isNotEmpty() -> Unit
                    relatedError != null -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(relatedError.orEmpty(), color = MutedText)
                        TextButton(
                            onClick = { relatedRetryVersion++ },
                            enabled = !loadingRelated
                        ) { Text("Повторить загрузку рекомендаций") }
                    }
                    else -> Text("Пока нет доступных рекомендаций для этого видео.", color = MutedText)
                }
            }
        }
        items(related, key = { "related:${it.id}" }) { video ->
            Box(Modifier.padding(horizontal = 16.dp)) {
                VideoResultCard(
                    video = video,
                    onClick = { onVideoClick(video) },
                    saved = isSaved(video),
                    onToggleSaved = { onToggleSaved(video) },
                    subscribed = isSubscribed(video),
                    onSubscribe = { onSubscribe(video) }
                )
            }
        }
    }
}

@Composable
fun YunoSearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onVideoClick: (Video) -> Unit,
    isSaved: (Video) -> Boolean,
    onToggleSaved: (Video) -> Unit,
    isSubscribed: (Video) -> Boolean = { false },
    onSubscribe: (Video) -> Unit = {},
    onChannelClick: (Video) -> Unit = {},
    recentQueries: List<String> = emptyList(),
    onRecentQueryClick: (String) -> Unit = {},
    onClearRecentQueries: () -> Unit = {},
    onSearchSucceeded: (String) -> Unit = {}
) {
    var videos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var nextPageCursor by remember { mutableStateOf<ExtractorPageCursor?>(null) }
    var seenSearchCursors by remember { mutableStateOf<Set<ExtractorPageCursor>>(emptySet()) }
    var cursorQuery by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val searchListState = rememberLazyListState()
    var playlistDetails by remember { mutableStateOf<PlaylistDetails?>(null) }
    var playlistNextPage by remember { mutableStateOf<ExtractorPageCursor?>(null) }
    var seenPlaylistCursors by remember { mutableStateOf<Set<ExtractorPageCursor>>(emptySet()) }
    var playlistLoadingMore by remember { mutableStateOf(false) }
    var playlistMoreError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(query) {
        snapshotFlow {
            val layout = searchListState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(
                lastVisible to layout.totalItemsCount,
                nextPageCursor,
                loadingMore to ((playlistDetails != null) to (pageError to cursorQuery))
            )
        }.distinctUntilChanged().collect { state ->
            val (position, cursor, flags) = state
            val (isLoading, playlistAndError) = flags
            val (isPlaylist, errorAndOwner) = playlistAndError
            val (currentPageError, cursorOwner) = errorAndOwner
            val (lastVisible, totalItems) = position

            if (
                query.isBlank() ||
                cursorOwner != query.trim() ||
                isPlaylist ||
                currentPageError != null ||
                isLoading ||
                cursor == null ||
                lastVisible < (totalItems - 4).coerceAtLeast(0)
            ) {
                return@collect
            }

            val requestedQuery = query.trim()
            loadingMore = true
            seenSearchCursors = seenSearchCursors + cursor
            pageError = null
            try {
                when (val result = YunoVideoSource.search(requestedQuery, cursor)) {
                    is VideoSourceResult.Success -> if (query.trim() == requestedQuery) {
                        val knownIds = videos.mapTo(mutableSetOf()) { it.id }
                        videos = videos + result.value.videos.filter { knownIds.add(it.id) }
                        nextPageCursor = nextShortsPageCursor(
                            current = cursor,
                            candidate = result.value.nextPageCursor,
                            visited = seenSearchCursors
                        )
                    }
                    is VideoSourceResult.Failure -> if (query.trim() == requestedQuery) {
                        pageError = result.message
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (query.trim() == requestedQuery) {
                    pageError = failure.message ?: "Не удалось загрузить следующую страницу."
                }
            } finally {
                loadingMore = false
            }
        }
    }

    LaunchedEffect(query) {
        snapshotFlow {
            val layout = searchListState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(
                lastVisible to layout.totalItemsCount,
                playlistNextPage,
                playlistLoadingMore to (playlistMoreError to cursorQuery)
            )
        }.distinctUntilChanged().collect { state ->
            val (position, cursor, flags) = state
            val (isLoadingMore, errorAndOwner) = flags
            val (currentError, cursorOwner) = errorAndOwner
            val (lastVisible, totalItems) = position
            if (
                query.isBlank() ||
                cursorOwner != query.trim() ||
                playlistDetails == null ||
                isLoadingMore ||
                currentError != null ||
                cursor == null ||
                lastVisible < (totalItems - 4).coerceAtLeast(0)
            ) {
                return@collect
            }

            val requestedUrl = query.trim()
            val token = cursor
            playlistLoadingMore = true
            seenPlaylistCursors = seenPlaylistCursors + token
            playlistMoreError = null
            try {
                when (val result = YunoVideoSource.getPlaylist(requestedUrl, token)) {
                    is VideoSourceResult.Success -> if (query.trim() == requestedUrl) {
                        val known = videos.mapTo(mutableSetOf()) { it.id }
                        videos = videos + result.value.videos.filter { known.add(it.id) }
                        playlistNextPage = nextShortsPageCursor(
                            current = token,
                            candidate = result.value.nextPageCursor,
                            visited = seenPlaylistCursors
                        )
                    }
                    is VideoSourceResult.Failure -> if (query.trim() == requestedUrl) {
                        playlistMoreError = result.message
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (query.trim() == requestedUrl) {
                    playlistMoreError = failure.message ?: "Не удалось загрузить следующую страницу плейлиста."
                }
            } finally {
                playlistLoadingMore = false
            }
        }
    }

    LaunchedEffect(query) {
        if (query.isBlank()) {
            cursorQuery = null
            searchListState.scrollToItem(0)
            videos = emptyList()
            nextPageCursor = null
            seenSearchCursors = emptySet()
            playlistDetails = null
            playlistNextPage = null
            seenPlaylistCursors = emptySet()
            playlistMoreError = null
            pageError = null
            loadingMore = false
            error = null
            loading = false
        } else {
            val requestedQuery = query.trim()
            cursorQuery = null
            searchListState.scrollToItem(0)
            delay(450)
            loading = true
            error = null
            pageError = null
            loadingMore = false
            videos = emptyList()
            nextPageCursor = null
            seenSearchCursors = emptySet()
            playlistDetails = null
            playlistNextPage = null
            seenPlaylistCursors = emptySet()
            playlistMoreError = null
            val requestContext = currentCoroutineContext()
            if (isYouTubePlaylistUrl(requestedQuery)) {
                val result = YunoVideoSource.getPlaylist(requestedQuery)
                requestContext.ensureActive()
                if (query.trim() != requestedQuery) return@LaunchedEffect
                when (result) {
                    is VideoSourceResult.Success -> {
                        cursorQuery = requestedQuery
                        playlistDetails = result.value.details
                        videos = result.value.videos
                        playlistNextPage = result.value.nextPageCursor
                        error = if (videos.isEmpty()) "В этом плейлисте пока нет доступных видео." else null
                        if (videos.isNotEmpty()) onSearchSucceeded(requestedQuery)
                    }
                    is VideoSourceResult.Failure -> {
                        videos = emptyList()
                        error = result.message
                    }
                }
            } else {
                val directVideoId = extractYouTubeVideoId(requestedQuery)
                if (directVideoId != null) {
                    val result = YunoVideoSource.resolveStream(directVideoId)
                    requestContext.ensureActive()
                    if (query.trim() != requestedQuery) return@LaunchedEffect
                    when (result) {
                        is VideoSourceResult.Success -> {
                            onQueryChange("")
                            onVideoClick(result.value)
                        }
                        is VideoSourceResult.Failure -> {
                            videos = emptyList()
                            error = result.message
                        }
                    }
                } else {
                    val result = YunoVideoSource.search(requestedQuery)
                    requestContext.ensureActive()
                    if (query.trim() != requestedQuery) return@LaunchedEffect
                    when (result) {
                        is VideoSourceResult.Success -> {
                            cursorQuery = requestedQuery
                            videos = result.value.videos
                            nextPageCursor = result.value.nextPageCursor
                            error = if (videos.isEmpty()) "По этому запросу ничего не найдено." else null
                            if (videos.isNotEmpty()) onSearchSucceeded(requestedQuery)
                        }
                        is VideoSourceResult.Failure -> {
                            videos = emptyList()
                            error = result.message
                        }
                    }
                }
            }
            if (query.trim() == requestedQuery) loading = false
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            "Поиск",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 12.dp, bottom = 16.dp)
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, tint = MutedText)
            },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Очистить поиск")
                    }
                }
            },
            placeholder = { Text("Поиск видео и каналов") }
        )
        Spacer(Modifier.height(16.dp))
        when {
            query.isBlank() -> {
                if (recentQueries.isEmpty()) {
                    Text("Введи название видео, канала или тему.", color = MutedText)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Недавние запросы", fontWeight = FontWeight.SemiBold)
                            androidx.compose.material3.TextButton(onClick = onClearRecentQueries) {
                                Text("Очистить", color = MutedText)
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(recentQueries, key = { it }) { recent ->
                                FilterChip(
                                    selected = false,
                                    onClick = { onRecentQueryClick(recent) },
                                    label = { Text(recent, maxLines = 1) }
                                )
                            }
                        }
                    }
                }
            }
            loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = YunoAccent)
            }
            error != null -> Text(error.orEmpty(), color = MutedText)
            playlistDetails != null -> LazyColumn(
                state = searchListState,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    Column(
                        Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(18.dp)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        playlistDetails?.thumbnailUrl?.let { imageUrl ->
                            AsyncImage(
                                model = imageUrl,
                                contentDescription = playlistDetails?.title,
                                modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(13.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Text(
                            playlistDetails?.title.orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        playlistDetails?.let { details ->
                            val subtitle = listOfNotNull(
                                details.uploaderName,
                                details.videoCount?.let { "${it} видео" }
                            ).joinToString(" · ")
                            if (subtitle.isNotBlank()) {
                                Text(subtitle, color = MutedText, style = MaterialTheme.typography.labelMedium)
                            }
                            details.description?.takeIf { it.isNotBlank() }?.let { description ->
                                Text(description, color = MutedText, maxLines = 5, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                items(videos, key = { "playlist:${it.id}" }) { video ->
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
                if (playlistLoadingMore) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = YunoAccent)
                            Text("  Загружаем плейлист…", color = MutedText)
                        }
                    }
                }
                if (playlistMoreError != null && playlistNextPage != null) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(playlistMoreError.orEmpty(), color = MutedText)
                            TextButton(
                                onClick = {
                                    val cursor = playlistNextPage ?: return@TextButton
                                    val requestedUrl = query.trim()
                                    if (playlistLoadingMore || cursorQuery != requestedUrl) return@TextButton
                                    scope.launch {
                                        if (query.trim() != requestedUrl) return@launch
                                        playlistLoadingMore = true
                                        playlistMoreError = null
                                        seenPlaylistCursors = seenPlaylistCursors + cursor
                                        try {
                                            when (val result = YunoVideoSource.getPlaylist(requestedUrl, cursor)) {
                                                is VideoSourceResult.Success -> if (query.trim() == requestedUrl) {
                                                    val known = videos.mapTo(mutableSetOf()) { it.id }
                                                    videos = videos + result.value.videos.filter { known.add(it.id) }
                                                    playlistNextPage = nextShortsPageCursor(
                                                        current = cursor,
                                                        candidate = result.value.nextPageCursor,
                                                        visited = seenPlaylistCursors
                                                    )
                                                }
                                                is VideoSourceResult.Failure -> if (query.trim() == requestedUrl) {
                                                    playlistMoreError = result.message
                                                }
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            if (query.trim() == requestedUrl) {
                                                playlistMoreError = failure.message ?: "Не удалось загрузить следующую страницу плейлиста."
                                            }
                                        } finally {
                                            playlistLoadingMore = false
                                        }
                                    }
                                },
                                enabled = !playlistLoadingMore
                            ) { Text("Повторить загрузку") }
                        }
                    }
                }
            }
            else -> LazyColumn(
                state = searchListState,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(videos, key = { it.id }) { video ->
                    VideoResultCard(video = video, onClick = { onVideoClick(video) }, saved = isSaved(video), onToggleSaved = { onToggleSaved(video) }, subscribed = isSubscribed(video), onSubscribe = { onSubscribe(video) }, onChannelClick = { onChannelClick(video) })
                }
                if (loadingMore) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("  Загружаем видео…", color = MutedText)
                        }
                    }
                }
                if (pageError != null) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(pageError.orEmpty(), color = MutedText)
                            TextButton(onClick = {
                                val requestedQuery = query.trim()
                                val token = nextPageCursor ?: return@TextButton
                                if (loadingMore || cursorQuery != requestedQuery) return@TextButton
                                scope.launch {
                                    if (query.trim() != requestedQuery) return@launch
                                    loadingMore = true
                                    pageError = null
                                    seenSearchCursors = seenSearchCursors + token
                                    try {
                                        when (val result = YunoVideoSource.search(requestedQuery, token)) {
                                            is VideoSourceResult.Success -> if (query.trim() == requestedQuery) {
                                                val knownIds = videos.mapTo(mutableSetOf()) { it.id }
                                                videos = videos + result.value.videos.filter { knownIds.add(it.id) }
                                                nextPageCursor = nextShortsPageCursor(
                                                    current = token,
                                                    candidate = result.value.nextPageCursor,
                                                    visited = seenSearchCursors
                                                )
                                            }
                                            is VideoSourceResult.Failure -> if (query.trim() == requestedQuery) pageError = result.message
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        if (query.trim() == requestedQuery) {
                                            pageError = failure.message ?: "Не удалось загрузить следующую страницу."
                                        }
                                    } finally {
                                        loadingMore = false
                                    }
                                }
                            }) { Text("Повторить загрузку") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VideoResultCard(video: Video, onClick: () -> Unit, saved: Boolean, onToggleSaved: () -> Unit, subscribed: Boolean, onSubscribe: () -> Unit, onChannelClick: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth()
            .yunoGlass(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF44313B), Color(0xFF25232B)))),
            contentAlignment = Alignment.Center
        ) {
            if (!video.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = YunoAccent)
            }
            video.durationSeconds?.let { duration ->
                Text(
                    formatDuration(duration),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (!video.channelAvatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.channelAvatarUrl,
                    contentDescription = video.channelName,
                    modifier = Modifier.size(38.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(CardSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MutedText)
                }
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    video.title,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append(video.channelName.ifBlank { "YouTube" })
                        video.viewCount?.let { append(" · ").append(formatViews(it)) }
                        formatUploadAge(video.uploadTimestampMs, video.uploadDateText)?.let { append(" · ").append(it) }
                    },
                    color = MutedText,
                    maxLines = 2,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = if (onChannelClick != null && !video.channelUrl.isNullOrBlank()) {
                        Modifier.clickable { onChannelClick() }
                    } else Modifier
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onToggleSaved, modifier = Modifier.size(38.dp)) {
                    Icon(
                        if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = if (saved) "Убрать из сохранённого" else "Сохранить видео",
                        tint = if (saved) YunoAccent else MutedText
                    )
                }
                if (!video.channelUrl.isNullOrBlank()) {
                    IconButton(onClick = onSubscribe, modifier = Modifier.size(38.dp)) {
                        Icon(
                            if (subscribed) Icons.Filled.PersonRemove else Icons.Filled.PersonAddAlt1,
                            contentDescription = if (subscribed) "Отписаться от канала" else "Подписаться на канал",
                            tint = if (subscribed) YunoAccent else MutedText
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun YunoWatchScreen(
    video: Video,
    onBack: () -> Unit,
    resumePositionMs: Long = 0L,
    onPlaybackProgress: (String, Long, Long) -> Unit = { _, _, _ -> },
    onVideoResolved: (Video) -> Unit = {},
    onChannelClick: (Video) -> Unit = {},
    isSubscribed: (Video) -> Boolean = { false },
    onToggleSubscription: (Video) -> Unit = {},
    onShareVideo: (Video) -> Unit = {},
    autoPlayNext: Boolean = false,
    onAutoPlayNextChange: (Boolean) -> Unit = {},
    onRelatedVideoClick: (Video) -> Unit = {},
    inPictureInPictureMode: Boolean = false,
    mediaPlayer: Player? = null
) {
    var resolvedVideo by remember(video.id) { mutableStateOf<Video?>(null) }
    var error by remember(video.id) { mutableStateOf<String?>(null) }
    var loading by remember(video.id) { mutableStateOf(true) }
    var retryCount by remember(video.id) { mutableStateOf(0) }
    var playerFullscreen by remember(video.id) { mutableStateOf(false) }
    var commentsVisible by remember(video.id) { mutableStateOf(false) }
    var relatedVideos by remember(video.id) { mutableStateOf<List<Video>>(emptyList()) }
    var relatedLoading by remember(video.id) { mutableStateOf(true) }
    var relatedError by remember(video.id) { mutableStateOf<String?>(null) }
    var relatedRetryCount by remember(video.id) { mutableStateOf(0) }

    LaunchedEffect(video.id, relatedRetryCount) {
        relatedLoading = true
        relatedVideos = emptyList()
        relatedError = null
        try {
            when (val result = YunoVideoSource.getRelated(video.id)) {
                is VideoSourceResult.Success -> relatedVideos = result.value
                is VideoSourceResult.Failure -> relatedError = result.message
            }
        } finally {
            relatedLoading = false
        }
    }

    LaunchedEffect(video.id, retryCount) {
        loading = true
        error = null
        resolvedVideo = null
        if (retryCount == 0 && !video.streamUrl.isNullOrBlank()) {
            resolvedVideo = video
            onVideoResolved(video)
        } else {
            when (val result = YunoVideoSource.resolveStream(video.id)) {
                is VideoSourceResult.Success -> {
                    resolvedVideo = result.value
                    onVideoResolved(result.value)
                }
                is VideoSourceResult.Failure -> error = result.message
            }
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(YunoVisual.Background)) {
        if (!playerFullscreen && !inPictureInPictureMode) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
                }
                Text("Просмотр", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(
                    onClick = { commentsVisible = !commentsVisible },
                    enabled = !loading && error == null
                ) {
                    Icon(
                        Icons.Filled.Forum,
                        contentDescription = if (commentsVisible) "Скрыть комментарии" else "Открыть комментарии",
                        tint = if (commentsVisible) YunoVisual.Accent else YunoVisual.Muted
                    )
                }
            }
            if (resumePositionMs >= 10_000L) {
                Text(
                    "Продолжаем с ${formatPlaybackPosition(resumePositionMs)}",
                    color = MutedText,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
                )
            }
        }
        when {
            loading -> Box(Modifier.fillMaxWidth().height(230.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = YunoAccent)
            }
            error != null -> Column(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(error.orEmpty(), color = MutedText)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { retryCount++ }) { Text("Повторить") }
            }
            resolvedVideo?.streamUrl != null -> {
                YunoPlayer(
                    streamUrl = resolvedVideo?.streamUrl,
                    title = resolvedVideo?.title ?: video.title,
                    videoId = video.id,
                    player = mediaPlayer,
                    channelName = resolvedVideo?.channelName ?: video.channelName,
                    modifier = when {
                        inPictureInPictureMode -> Modifier.fillMaxSize()
                        playerFullscreen -> Modifier.weight(1f)
                        else -> Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    },
                    initialPositionMs = resumePositionMs,
                    restartKey = retryCount,
                    onProgress = onPlaybackProgress,
                    onPlaybackError = { error = it },
                    onPlaybackEnded = {
                        if (autoPlayNext) relatedVideos.firstOrNull()?.let(onRelatedVideoClick)
                    },
                    isInPictureInPictureMode = inPictureInPictureMode,
                    onFullscreenChanged = {
                        playerFullscreen = it
                        if (it) commentsVisible = false
                    }
                )
                if (!playerFullscreen && !inPictureInPictureMode) {
                    if (commentsVisible) {
                        YunoCommentsPanel(
                            videoId = video.id,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        YunoVideoInfoPanel(
                            video = resolvedVideo ?: video,
                            modifier = Modifier.weight(0.38f),
                            onChannelClick = {
                                val active = resolvedVideo ?: video
                                if (!active.channelUrl.isNullOrBlank()) onChannelClick(active)
                            },
                            subscribed = isSubscribed(resolvedVideo ?: video),
                            onToggleSubscription = { onToggleSubscription(resolvedVideo ?: video) },
                            onShareVideo = { onShareVideo(resolvedVideo ?: video) },
                            onCommentsClick = { commentsVisible = true },
                            relatedVideos = relatedVideos,
                            relatedLoading = relatedLoading,
                            relatedError = relatedError,
                            onRetryRelated = { relatedRetryCount++ },
                            autoPlayNext = autoPlayNext,
                            onAutoPlayNextChange = onAutoPlayNextChange,
                            onRelatedVideoClick = onRelatedVideoClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun YunoEmptyScreen(
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(68.dp).clip(RoundedCornerShape(22.dp)).background(CardSurface),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = YunoAccent, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(description, color = MutedText, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun normalizedYouTubeUri(value: String): android.net.Uri? {
    val trimmed = value.trim()
    val candidate = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
        trimmed
    } else {
        "https://$trimmed"
    }
    return runCatching { android.net.Uri.parse(candidate) }.getOrNull()
}

private fun isYouTubePlaylistUrl(value: String): Boolean {
    val uri = normalizedYouTubeUri(value) ?: return false
    val host = uri.host?.lowercase() ?: return false
    val validHost = host == "youtube.com" || host == "www.youtube.com" ||
        host == "m.youtube.com" || host == "music.youtube.com"
    val hasPlaylistId = !uri.getQueryParameter("list").isNullOrBlank()
    return validHost && hasPlaylistId && uri.getQueryParameter("v").isNullOrBlank() &&
        uri.path?.trimEnd('/') == "/playlist"
}

private fun extractYouTubeVideoId(value: String): String? {
    val uri = normalizedYouTubeUri(value) ?: return null
    val host = uri.host?.lowercase() ?: return null
    val isYouTubeHost = host == "youtube.com" || host == "www.youtube.com" ||
        host == "m.youtube.com" || host == "music.youtube.com"
    val candidate = when {
        host == "youtu.be" -> uri.pathSegments.firstOrNull()
        isYouTubeHost && uri.path == "/watch" -> uri.getQueryParameter("v")
        isYouTubeHost && uri.pathSegments.size >= 2 &&
            uri.pathSegments.first() in setOf("shorts", "live", "embed") -> uri.pathSegments[1]
        else -> null
    } ?: return null
    return candidate.takeIf { it.matches(Regex("[A-Za-z0-9_-]{6,20}")) }
}

private fun formatPlaybackPosition(positionMs: Long): String {
    val totalSeconds = (positionMs / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

private fun formatDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainingSeconds = seconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, remainingSeconds)
    else "%d:%02d".format(minutes, remainingSeconds)
}

private fun formatViews(views: Long): String = when {
    views >= 1_000_000 -> "%.1f млн просмотров".format(views / 1_000_000.0)
    views >= 1_000 -> "%.1f тыс. просмотров".format(views / 1_000.0)
    else -> "$views просмотров"
}