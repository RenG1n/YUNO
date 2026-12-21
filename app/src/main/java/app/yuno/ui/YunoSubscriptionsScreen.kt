// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonRemove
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
import app.yuno.data.model.Video
import app.yuno.data.model.VideoSourceResult
import app.yuno.data.source.YunoVideoSource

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

    LaunchedEffect(subscriptions) {
        feed = emptyList()
        errors = emptyList()
        if (subscriptions.isNotEmpty()) {
            loading = true
            val loaded = mutableListOf<Video>()
            val failed = mutableListOf<String>()
            subscriptions.forEach { channel ->
                when (val result = YunoVideoSource.getChannelVideos(channel.url)) {
                    is VideoSourceResult.Success -> loaded += result.value
                    is VideoSourceResult.Failure -> failed += "${channel.name}: ${result.message}"
                }
            }
            feed = loaded.distinctBy { it.id }
            errors = failed
            loading = false
        } else loading = false
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Подписки", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Локальная лента каналов, на которые ты подписался в YUNO.", color = YunoVisual.Muted)
        }
        if (subscriptions.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(18.dp)).padding(18.dp)) {
                    Text("Пока нет подписок", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(5.dp))
                    Text("Найди видео и нажми на значок подписки рядом с названием канала.", color = YunoVisual.Muted)
                }
            }
        } else {
            item { Text("Твои каналы · ${subscriptions.size}", fontWeight = FontWeight.Bold) }
            items(subscriptions, key = { it.url }) { channel ->
                Row(
                    Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(15.dp)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = channel.avatarUrl, contentDescription = channel.name,
                        modifier = Modifier.size(44.dp).clip(CircleShape), contentScale = ContentScale.Crop
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                        Text(channel.name, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.clickable { onChannelClick(channel) })
                        Text("Канал YouTube", color = YunoVisual.Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { onUnsubscribe(channel) }) {
                        Icon(Icons.Filled.PersonRemove, contentDescription = "Отписаться", tint = YunoVisual.Muted)
                    }
                }
            }
            item { Text("Новые видео", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) }
            if (loading) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(" Загружаем каналы…", color = YunoVisual.Muted)
                    }
                }
            } else if (feed.isEmpty()) {
                item { Text(errors.firstOrNull() ?: "У каналов пока нет доступных видео.", color = YunoVisual.Muted) }
            } else {
                items(feed, key = { "subscription-feed:${it.id}" }) { video ->
                    Row(
                        Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(15.dp)).padding(9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = video.thumbnailUrl, contentDescription = video.title,
                            modifier = Modifier.size(width = 124.dp, height = 78.dp).clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Column(Modifier.weight(1f).padding(start = 11.dp)) {
                            Text(video.title, maxLines = 2, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(video.channelName, color = YunoVisual.Muted, style = MaterialTheme.typography.labelSmall)
                            TextButton(onClick = { onVideoClick(video) }, contentPadding = PaddingValues(0.dp)) { Text("Смотреть") }
                        }
                    }
                }
            }
            if (errors.isNotEmpty() && feed.isNotEmpty()) {
                item { Text("Не удалось обновить некоторые каналы: ${errors.size}", color = Color(0xFFFFB36B)) }
            }
        }
    }
}
