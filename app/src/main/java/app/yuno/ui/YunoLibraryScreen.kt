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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import app.yuno.data.model.LocalVideoPlaylist
import app.yuno.data.model.Video

private val LibraryMuted = Color(0xFF9B9BA6)
private val LibraryAccent = Color(0xFFFF557D)

@Composable
fun YunoLibraryScreen(
    history: List<Video>,
    saved: List<Video>,
    onVideoClick: (Video) -> Unit,
    onToggleSaved: (Video) -> Unit,
    onRemoveHistory: (Video) -> Unit,
    onClearHistory: () -> Unit,
    playlists: List<LocalVideoPlaylist> = emptyList(),
    onCreatePlaylist: (String) -> Boolean = { false },
    onDeletePlaylist: (String) -> Unit = {},
    onRemoveFromPlaylist: (String, String) -> Unit = { _, _ -> },
    onMovePlaylistVideo: (String, String, Int) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var createError by remember { mutableStateOf<String?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var playlistToDelete by remember { mutableStateOf<LocalVideoPlaylist?>(null) }
    val selectedPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Твоя библиотека", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("История, сохранённое и личные подборки на этом устройстве.", color = LibraryMuted)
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
                Text("Мои плейлисты · ${playlists.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = {
                    newPlaylistName = ""
                    createError = null
                    showCreatePlaylistDialog = true
                }) {
                    Text("Создать")
                }
            }
        }

        if (selectedPlaylist != null) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(selectedPlaylist.name, fontWeight = FontWeight.SemiBold)
                        Text("${selectedPlaylist.videos.size} видео", color = LibraryMuted, style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = { selectedPlaylistId = null }) { Text("К списку") }
                    IconButton(onClick = { playlistToDelete = selectedPlaylist }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Удалить плейлист", tint = LibraryMuted)
                    }
                }
            }
            if (selectedPlaylist.videos.isEmpty()) {
                item {
                    LibraryEmpty("Плейлист пока пуст", "Открой видео и нажми кнопку добавления в плейлист.")
                }
            } else {
                itemsIndexed(
                    selectedPlaylist.videos,
                    key = { _, video -> "playlist:${selectedPlaylist.id}:${video.id}" }
                ) { index, video ->
                    LibraryVideoRow(video, onClick = { onVideoClick(video) }, action = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = index > 0,
                                onClick = { onMovePlaylistVideo(selectedPlaylist.id, video.id, -1) }
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowUp,
                                    contentDescription = "Переместить выше",
                                    tint = if (index > 0) LibraryMuted else LibraryMuted.copy(alpha = 0.35f)
                                )
                            }
                            IconButton(
                                enabled = index < selectedPlaylist.videos.lastIndex,
                                onClick = { onMovePlaylistVideo(selectedPlaylist.id, video.id, 1) }
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowDown,
                                    contentDescription = "Переместить ниже",
                                    tint = if (index < selectedPlaylist.videos.lastIndex) LibraryMuted else LibraryMuted.copy(alpha = 0.35f)
                                )
                            }
                            IconButton(onClick = { onRemoveFromPlaylist(selectedPlaylist.id, video.id) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Убрать из плейлиста", tint = LibraryMuted)
                            }
                        }
                    })
                }
            }
        } else if (playlists.isEmpty()) {
            item {
                LibraryEmpty("Личных плейлистов пока нет", "Создай подборку или добавляй видео в неё прямо из плеера.")
            }
        } else {
            items(playlists, key = { "local-playlist:${it.id}" }) { playlist ->
                Row(
                    Modifier.fillMaxWidth()
                        .yunoGlass(RoundedCornerShape(14.dp))
                        .clickable { selectedPlaylistId = playlist.id }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            "${playlist.videos.size} видео",
                            color = LibraryMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    TextButton(onClick = { selectedPlaylistId = playlist.id }) { Text("Открыть") }
                    IconButton(onClick = { playlistToDelete = playlist }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Удалить плейлист", tint = LibraryMuted)
                    }
                }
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

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("Новый плейлист") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Подборка хранится только на этом устройстве.", color = LibraryMuted)
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it.take(60); createError = null },
                        singleLine = true,
                        label = { Text("Название") },
                        placeholder = { Text("Например, На выходные") }
                    )
                    createError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newPlaylistName.isNotBlank(),
                    onClick = {
                        if (onCreatePlaylist(newPlaylistName)) {
                            showCreatePlaylistDialog = false
                            newPlaylistName = ""
                        } else {
                            createError = "Не удалось создать плейлист. Проверь название или лимит подборок."
                        }
                    }
                ) { Text("Создать") }
            },
            dismissButton = { TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Отмена") } }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Очистить историю?") },
            text = { Text("История просмотров будет удалена с этого устройства. Сохранённые видео и плейлисты останутся.") },
            confirmButton = {
                TextButton(onClick = {
                    onClearHistory()
                    showClearDialog = false
                }) { Text("Очистить") }
            },
            dismissButton = { TextButton(onClick = { showClearDialog = false }) { Text("Отмена") } }
        )
    }

    playlistToDelete?.let { playlist ->
        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            title = { Text("Удалить плейлист?") },
            text = { Text("«${playlist.name}» и его список видео будут удалены.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeletePlaylist(playlist.id)
                    if (selectedPlaylistId == playlist.id) selectedPlaylistId = null
                    playlistToDelete = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { playlistToDelete = null }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun LibraryVideoRow(video: Video, onClick: () -> Unit, action: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(8.dp),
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
        Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(14.dp)).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = LibraryAccent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(6.dp))
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(description, color = LibraryMuted, style = MaterialTheme.typography.bodySmall)
    }
}
