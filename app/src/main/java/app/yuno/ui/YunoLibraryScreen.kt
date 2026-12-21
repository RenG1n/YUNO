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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.AlertDialog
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Твоя библиотека", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("История просмотров и видео, сохранённые на этом устройстве.", color = LibraryMuted)
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Сохранённое · ${saved.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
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
        item {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("История · ${history.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(LibraryCard).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = video.thumbnailUrl,
            contentDescription = video.title,
            modifier = Modifier.size(width = 112.dp, height = 72.dp).clip(RoundedCornerShape(9.dp)),
            contentScale = ContentScale.Crop
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(video.title, maxLines = 2, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(video.channelName.ifBlank { "YouTube" }, maxLines = 1, color = LibraryMuted, style = MaterialTheme.typography.labelSmall)
        }
        action()
    }
}

@Composable
private fun LibraryEmpty(title: String, description: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(LibraryCard).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = LibraryAccent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(6.dp))
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(description, color = LibraryMuted, style = MaterialTheme.typography.bodySmall)
    }
}
