// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAddAlt1
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import app.yuno.data.model.Video

@Composable
fun YunoVideoInfoPanel(
    video: Video,
    modifier: Modifier = Modifier,
    onChannelClick: (() -> Unit)? = null,
    subscribed: Boolean = false,
    onToggleSubscription: (() -> Unit)? = null,
    onShareVideo: (() -> Unit)? = null,
    onCommentsClick: (() -> Unit)? = null,
    relatedVideos: List<Video> = emptyList(),
    relatedLoading: Boolean = false,
    relatedError: String? = null,
    onRetryRelated: () -> Unit = {},
    autoPlayNext: Boolean = false,
    onAutoPlayNextChange: (Boolean) -> Unit = {},
    onRelatedVideoClick: (Video) -> Unit = {}
) {
    var expanded by remember(video.id) { mutableStateOf(false) }
    CompositionLocalProvider(LocalContentColor provides YunoVisual.Text) {
        Column(
            modifier = modifier.fillMaxWidth()
                .background(YunoVisual.Background)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    video.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3
                )
                Spacer(Modifier.height(5.dp))
                val stats = listOfNotNull(
                    video.viewCount?.let { "${formatVideoCount(it)} просмотров" },
                    video.likeCount?.let { "${formatVideoCount(it)} отметок нравится" },
                    formatUploadAge(video.uploadTimestampMs, video.uploadDateText)
                ).joinToString(" · ")
                if (stats.isNotBlank()) {
                    Text(stats, color = YunoVisual.Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable(enabled = onChannelClick != null) { onChannelClick?.invoke() },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!video.channelAvatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = video.channelAvatarUrl,
                            contentDescription = video.channelName,
                            modifier = Modifier.size(38.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Column(Modifier.weight(1f).padding(start = 9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(video.channelName.ifBlank { "Канал YouTube" }, fontWeight = FontWeight.SemiBold)
                            if (video.uploaderVerified) {
                                Text("  ✓", color = YunoVisual.Accent, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        video.uploaderSubscriberCount?.let { count ->
                            Text(
                                "${formatVideoCount(count)} подписчиков",
                                color = YunoVisual.Muted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (onToggleSubscription != null && !video.channelUrl.isNullOrBlank()) {
                        TextButton(
                            onClick = onToggleSubscription,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                if (subscribed) Icons.Filled.PersonRemove else Icons.Filled.PersonAddAlt1,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (subscribed) "Вы подписаны" else "Подписаться")
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { onShareVideo?.invoke() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Поделиться")
                    }
                    if (onCommentsClick != null) {
                        TextButton(
                            onClick = onCommentsClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Filled.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Комментарии")
                        }
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Автовоспроизведение", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Следующее похожее видео запустится автоматически",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Switch(checked = autoPlayNext, onCheckedChange = onAutoPlayNextChange)
                }
            }
            item {
                Text("Следующее видео", fontWeight = FontWeight.SemiBold)
                when {
                    relatedLoading -> Text("Подбираем похожие видео…", color = YunoVisual.Muted, style = MaterialTheme.typography.bodySmall)
                    relatedError != null -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(relatedError.orEmpty(), color = YunoVisual.Muted, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onRetryRelated) { Text("Повторить загрузку рекомендаций") }
                    }
                    relatedVideos.isEmpty() -> Text("Пока нет доступных рекомендаций.", color = YunoVisual.Muted, style = MaterialTheme.typography.bodySmall)
                    else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        relatedVideos.take(8).forEach { related ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { onRelatedVideoClick(related) },
                                verticalAlignment = Alignment.Top
                            ) {
                                AsyncImage(
                                    model = related.thumbnailUrl,
                                    contentDescription = related.title,
                                    modifier = Modifier.size(width = 136.dp, height = 76.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Column(Modifier.weight(1f).padding(start = 11.dp)) {
                                    Text(
                                        related.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2
                                    )
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        related.channelName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = YunoVisual.Muted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(YunoVisual.Surface)
                        .padding(12.dp)
                ) {
                    Text("Описание", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    val description = video.description?.takeIf { it.isNotBlank() }
                    if (description == null) {
                        Text("Описание не предоставлено.", color = YunoVisual.Muted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(
                            description,
                            color = YunoVisual.Text,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = if (expanded) Int.MAX_VALUE else 5
                        )
                        if (description.length > 220) {
                            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                                Text(if (expanded) "Свернуть" else "Показать полностью", color = YunoVisual.Accent)
                            }
                        }
                    }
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
