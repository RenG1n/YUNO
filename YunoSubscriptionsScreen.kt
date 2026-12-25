// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import app.yuno.data.model.ChannelSubscription
import app.yuno.data.model.ChannelVideoPage
import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.model.Video
import app.yuno.data.model.VideoSourceResult
import app.yuno.data.source.YunoVideoSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

private data class SubscriptionPaginationSnapshot(
    val lastVisibleIndex: Int,
    val totalItemsCount: Int,
    val cursorUrls: Set<String>,
    val loading: Boolean,
    val loadingMore: Boolean,
    val pageError: String?,
    val hasVideos: Boolean
)

@Composable
fun YunoSubscriptionsScreen(
    subscriptions: List<ChannelSubscription>,
    onUnsubscribe: (ChannelSubscription) -> Unit,
    onVideoClick: (Video) -> Unit,
    onChannelClick: (ChannelSubscription) -> Unit,
    modifier: Modifier = Modifier
) {
    var feed by remember { mutableStateOf<List<Video>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var refreshVersion by remember { mutableStateOf(0) }
    var manageSubscriptions by remember { mutableStateOf(false) }
    var nextPageCursors by remember { mutableStateOf<Map<String, ExtractorPageCursor>>(emptyMap()) }
    var seenPageCursors by remember { mutableStateOf<Map<String, Set<ExtractorPageCursor>>>(emptyMap()) }
    var loadingMore by remember { mutableStateOf(false) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var pageErrorChannelUrl by remember { mutableStateOf<String?>(null) }
    var nextChannelStartIndex by remember { mutableStateOf(0) }
    var lastAutomaticViewport by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val feedListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    suspend fun loadNextPage(channel: ChannelSubscription, cursor: ExtractorPageCursor) {
        if (loadingMore) return
        loadingMore = true
        pageError = null
        pageErrorChannelUrl = null
        seenPageCursors = seenPageCursors + (channel.url to (seenPageCursors[channel.url].orEmpty() + cursor))
        try {
            when (val result = YunoVideoSource.getChannelVideoPage(channel.url, cursor)) {
                is VideoSourceResult.Success -> if (subscriptions.any { it.url == channel.url }) {
                    feed = mergeSubscriptionFeed(feed, result.value.videos)
                    val nextCursor = result.value.nextPageCursor?.takeUnless {
                        it == cursor || it in seenPageCursors[channel.url].orEmpty()
                    }
                    nextPageCursors = if (nextCursor == null) {
                        nextPageCursors - channel.url
                    } else {
                        nextPageCursors + (channel.url to nextCursor)
                    }
                }
                is VideoSourceResult.Failure -> if (subscriptions.any { it.url == channel.url }) {
                    pageError = result.message
                    pageErrorChannelUrl = channel.url
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (subscriptions.any { it.url == channel.url }) {
                pageError = failure.message ?: "Не удалось загрузить следующую страницу подписок."
                pageErrorChannelUrl = channel.url
            }
        } finally {
            loadingMore = false
        }
    }

    LaunchedEffect(subscriptions, refreshVersion) {
        errors = emptyList()
        feed = emptyList()
        nextPageCursors = emptyMap()
        seenPageCursors = emptyMap()
        loadingMore = false
        pageError = null
        pageErrorChannelUrl = null
        nextChannelStartIndex = 0
        lastAutomaticViewport = null
        feedListState.scrollToItem(0)

        if (subscriptions.isNotEmpty()) {
            loading = true
            try {
                // Fetch the first page in batches of three channels to cap network
                // concurrency, while keeping a continuation cursor for each channel.
                val results = mutableListOf<Pair<ChannelSubscription, VideoSourceResult<ChannelVideoPage>>>()
                subscriptions.chunked(3).forEach { batch ->
                    val batchResults = coroutineScope {
                        batch.map { channel ->
                            async {
                                channel to YunoVideoSource.getChannelVideoPage(channel.url, null)
                            }
                        }.awaitAll()
                    }
                    results += batchResults
                }

                val loaded = mutableListOf<Video>()
                val failed = mutableListOf<String>()
                val cursors = linkedMapOf<String, ExtractorPageCursor>()
                results.forEach { (channel, result) ->
                    when (result) {
                        is VideoSourceResult.Success -> {
                            loaded += result.value.videos
                            result.value.nextPageCursor?.let { cursors[channel.url] = it }
                        }
                        is VideoSourceResult.Failure -> failed += "${channel.name}: ${result.message}"
                    }
                }
                feed = mergeSubscriptionFeed(emptyList(), loaded)
                nextPageCursors = cursors
                errors = failed
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                errors = listOf(failure.message ?: "Не удалось загрузить ленту подписок.")
            } finally {
                loading = false
            }
        } else {
            loading = false
        }
    }

    LaunchedEffect(subscriptions, refreshVersion) {
        snapshotFlow {
            val layout = feedListState.layoutInfo
            SubscriptionPaginationSnapshot(
                lastVisibleIndex = layout.visibleItemsInfo.lastOrNull()?.index ?: -1,
                totalItemsCount = layout.totalItemsCount,
                cursorUrls = nextPageCursors.keys.toSet(),
                loading = loading,
                loadingMore = loadingMore,
                pageError = pageError,
                hasVideos = feed.isNotEmpty()
            )
        }.distinctUntilChanged().collect { state ->
            if (
                state.loading ||
                state.loadingMore ||
                state.pageError != null ||
                !state.hasVideos ||
                state.cursorUrls.isEmpty() ||
                state.lastVisibleIndex < (state.totalItemsCount - 4).coerceAtLeast(0)
            ) {
                return@collect
            }

            val viewport = state.lastVisibleIndex to state.totalItemsCount
            if (lastAutomaticViewport == viewport) return@collect

            val index = nextSubscriptionIndex(
                subscriptions,
                state.cursorUrls,
                nextChannelStartIndex
            ) ?: return@collect
            val channel = subscriptions[index]
            val cursor = nextPageCursors[channel.url] ?: return@collect
            lastAutomaticViewport = viewport
            nextChannelStartIndex = (index + 1) % subscriptions.size
            loadNextPage(channel, cursor)
        }
    }

    LazyColumn(
        state = feedListState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Подписки",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text("Локальная лента каналов, на которые ты подписался в YUNO.", color = YunoVisual.Muted)
        }
        if (subscriptions.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(YunoVisual.Surface)
                        .padding(18.dp)
                ) {
                    Text("Пока нет подписок", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(5.dp))
                    Text("Найди видео и нажми «Подписаться» у нужного канала. Новые ролики появятся здесь.", color = YunoVisual.Muted)
                }
            }
        } else {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Каналы", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { manageSubscriptions = !manageSubscriptions }) {
                        Text(if (manageSubscriptions) "Готово" else "Изменить")
                    }
                }
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(subscriptions, key = { "sub-chip:${it.url}" }) { channel ->
                        Column(
                            Modifier.width(68.dp).clickable { onChannelClick(channel) },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AsyncImage(
                                model = channel.avatarUrl,
                                contentDescription = channel.name,
                                modifier = Modifier.size(56.dp).clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                channel.name,
                                maxLines = 2,
                                minLines = 2,
                                style = MaterialTheme.typography.labelSmall,
                                color = YunoVisual.Text
                            )
                        }
                    }
                }
            }
            if (manageSubscriptions) {
                items(subscriptions, key = { "manage-sub:${it.url}" }) { channel ->
                    Row(
                        Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = channel.avatarUrl,
                            contentDescription = channel.name,
                            modifier = Modifier.size(42.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(channel.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("Подписка YUNO", color = YunoVisual.Muted, style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { onUnsubscribe(channel) }) {
                            Icon(Icons.Filled.PersonRemove, contentDescription = "Отписаться", tint = YunoVisual.Muted)
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Новые видео", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { refreshVersion++ }, enabled = !loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Обновить ленту", tint = YunoVisual.Muted)
                    }
                }
            }
            if (loading) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(if (feed.isEmpty()) " Загружаем каналы…" else " Обновляем ленту…", color = YunoVisual.Muted)
                    }
                }
            }
            if (errors.isNotEmpty() && !loading) {
                item {
                    Column(
                        Modifier.fillMaxWidth()
                            .yunoGlass(RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Не удалось обновить ${errors.size} канал(ов)",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(
                            onClick = { refreshVersion++ },
                            contentPadding = PaddingValues(0.dp)
                        ) { Text("Повторить загрузку") }
                    }
                }
            }
            if (feed.isEmpty() && !loading) {
                item { Text(errors.firstOrNull() ?: "У каналов пока нет доступных видео.", color = YunoVisual.Muted) }
            } else if (feed.isNotEmpty()) {
                items(feed, key = { "subscription-feed:${it.id}" }) { video ->
                    Column(Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(14.dp)).padding(8.dp)) {
                        AsyncImage(
                            model = video.thumbnailUrl,
                            contentDescription = video.title,
                            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onVideoClick(video) },
                            contentScale = ContentScale.Crop
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(top = 9.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            AsyncImage(
                                model = video.channelAvatarUrl,
                                contentDescription = video.channelName,
                                modifier = Modifier.size(38.dp).clip(CircleShape)
                                    .clickable(enabled = !video.channelUrl.isNullOrBlank()) {
                                        video.channelUrl?.let { url ->
                                            onChannelClick(ChannelSubscription(
                                                url,
                                                video.channelName.ifBlank { "Канал YouTube" },
                                                video.channelAvatarUrl
                                            ))
                                        }
                                    },
                                contentScale = ContentScale.Crop
                            )
                            Column(Modifier.weight(1f).padding(start = 11.dp)) {
                                Text(
                                    video.title,
                                    maxLines = 2,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { onVideoClick(video) }
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    buildString {
                                        append(video.channelName.ifBlank { "YouTube" })
                                        video.viewCount?.let { append(" · ").append(formatVideoCount(it)) }
                                        formatUploadAge(video.uploadTimestampMs, video.uploadDateText)?.let { append(" · ").append(it) }
                                    },
                                    color = YunoVisual.Muted,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2,
                                    modifier = Modifier.clickable(enabled = !video.channelUrl.isNullOrBlank()) {
                                        video.channelUrl?.let { url ->
                                            onChannelClick(ChannelSubscription(
                                                url,
                                                video.channelName.ifBlank { "Канал YouTube" },
                                                video.channelAvatarUrl
                                            ))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
            if (loadingMore) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("  Загружаем новые видео…", color = YunoVisual.Muted)
                    }
                }
            }
            if (pageError != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(pageError.orEmpty(), color = YunoVisual.Muted, style = MaterialTheme.typography.bodySmall)
                        val failedChannel = subscriptions.firstOrNull { it.url == pageErrorChannelUrl }
                        val failedCursor = failedChannel?.let { nextPageCursors[it.url] }
                        TextButton(
                            onClick = {
                                if (failedChannel != null && failedCursor != null) {
                                    scope.launch { loadNextPage(failedChannel, failedCursor) }
                                }
                            },
                            enabled = !loadingMore && failedChannel != null && failedCursor != null,
                            contentPadding = PaddingValues(0.dp)
                        ) { Text("Повторить загрузку") }
                    }
                }
            }
        }
    }
}

private fun formatVideoCount(value: Long): String = when {
    value >= 1_000_000_000 -> "%.1f млрд".format(value / 1_000_000_000.0)
    value >= 1_000_000 -> "%.1f млн".format(value / 1_000_000.0)
    value >= 1_000 -> "%.1f тыс.".format(value / 1_000.0)
    else -> value.toString()
}
