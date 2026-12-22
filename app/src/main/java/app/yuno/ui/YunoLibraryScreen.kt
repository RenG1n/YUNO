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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import app.yuno.data.model.Video

private val LibraryMuted = Color(0xFF9B9BA6)
private val LibraryCard = Color(0xFF202027)
private val LibraryAccent = Color(0xFFFF557D)

@Composable
fun YunoLibraryScreen(
    history: List<Video>,
    saved: List<Video>,
    onVideoClick: (Video) -> Unit,
    onToggleSaved: (Video) -> Unit,
    onRemoveHistory: (Video) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }
    var selectedSection by remember { mutableStateOf("history") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(58.dp).clip(CircleShape).background(LibraryAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("Вы", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Локальная библиотека YUNO", color = LibraryMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedSection == "history",
                    onClick = { selectedSection = "history" },
                    label = { Text("История · ${history.size}") }
                )
                FilterChip(
                    selected = selectedSection == "saved",
                    onClick = { selectedSection = "saved" },
                    label = { Text("Сохранённое · ${saved.size}") }
                )
            }
        }
        if (selectedSection == "history") {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("История просмотров", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (history.isNotEmpty()) {
                        TextButton(onClick = { showClearDialog = true }) { Text("Очистить") }
                    }
                }
            }
            if (history.isEmpty()) {
                item { LibraryEmpty("История пока пуста", "Видео, которые ты откроешь, появятся здесь.") }
            } else {
                items(history, key = { "history:${it.id}" }) { video ->
                    LibraryVideoRow(video, onClick = { onVideoClick(video) }, action = {
                        IconButton(onClick = { onRemoveHistory(video) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Убрать из истории", tint = LibraryMuted)
                        }
                    })
                }
            }
        } else {
            item {
                Text("Сохранённые видео", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (saved.isEmpty()) {
                item { LibraryEmpty("Пока ничего не сохранено", "Нажимай на закладку рядом с видео, чтобы добавить его сюда.") }
            } else {
                items(saved, key = { "saved:${it.id}" }) { video ->
                    LibraryVideoRow(video, onClick = { onVideoClick(video) }, action = {
                        IconButton(onClick = { onToggleSaved(video) }) {
                            Icon(Icons.Filled.Bookmark, contentDescription = "Убрать из сохранённого", tint = LibraryAccent)
                        }
                    })
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Очистить историю?") },
            text = { Text("История просмотров будет удалена с этого устройства. Сохранённые видео останутся.") },
            confirmButton = {
                TextButton(onClick = {
                    onClearHistory()
                    showClearDialog = false
                }) { Text("Очистить") }
            },
            dismissButton = { TextButton(onClick = { showClearDialog = false }) { Text("Отмена") } }
        )
    }
}
@Composable
private fun LibraryVideoRow(video: Video, onClick: () -> Unit, action: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = video.thumbnailUrl,
            contentDescription = video.title,
            modifier = Modifier.size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(video.title, maxLines = 2, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                buildString {
                    append(video.channelName.ifBlank { "YouTube" })
                    video.viewCount?.let { append(" · ").append(formatLibraryCount(it)) }
                    formatUploadAge(video.uploadTimestampMs, video.uploadDateText)?.let { append(" · ").append(it) }
                },
                maxLines = 2,
                color = LibraryMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }
        action()
    }
}

@Composable
private fun LibraryEmpty(title: String, description: String) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(LibraryCard)
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = LibraryAccent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(6.dp))
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(description, color = LibraryMuted, style = MaterialTheme.typography.bodySmall)
    }
}

private fun formatLibraryCount(value: Long): String = when {
    value >= 1_000_000_000 -> "%.1f млрд".format(value / 1_000_000_000.0)
    value >= 1_000_000 -> "%.1f млн".format(value / 1_000_000.0)
    value >= 1_000 -> "%.1f тыс.".format(value / 1_000.0)
    else -> value.toString()
}
