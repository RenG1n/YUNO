// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import app.yuno.data.model.VideoComment
import app.yuno.data.model.VideoSourceResult
import app.yuno.data.source.YunoVideoSource
import kotlinx.coroutines.launch

@Composable
fun YunoCommentsPanel(videoId: String, modifier: Modifier = Modifier) {
    var comments by remember(videoId) { mutableStateOf<List<VideoComment>>(emptyList()) }
    var nextPageToken by remember(videoId) { mutableStateOf<String?>(null) }
    var loading by remember(videoId) { mutableStateOf(true) }
    var loadingMore by remember(videoId) { mutableStateOf(false) }
    var disabled by remember(videoId) { mutableStateOf(false) }
    var error by remember(videoId) { mutableStateOf<String?>(null) }
    var totalCount by remember(videoId) { mutableStateOf<Int?>(null) }
    var retryVersion by remember(videoId) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(videoId, retryVersion) {
        loading = true
        disabled = false
        error = null
        comments = emptyList()
        nextPageToken = null
        totalCount = null
        when (val result = YunoVideoSource.getComments(videoId)) {
            is VideoSourceResult.Success -> {
                comments = result.value.comments
                nextPageToken = result.value.nextPageToken
                totalCount = result.value.totalCount
                disabled = result.value.commentsDisabled
            }
            is VideoSourceResult.Failure -> error = result.message
        }
        loading = false
    }

    Column(
        modifier = modifier.fillMaxWidth()
            .background(YunoVisual.Background)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                totalCount?.let { "Комментарии · ${it}" } ?: "Комментарии",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall
            )
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
        }
        when {
            loading && comments.isEmpty() -> Text("Загружаем комментарии…", color = YunoVisual.Muted)
            disabled -> Text("Автор отключил комментарии для этого видео.", color = YunoVisual.Muted)
            error != null && comments.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(error.orEmpty(), color = YunoVisual.Muted)
                Button(onClick = { retryVersion++ }) { Text("Повторить") }
            }
            comments.isEmpty() -> Text("Комментариев пока нет.", color = YunoVisual.Muted)
            else -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(comments, key = { it.id }) { comment ->
                    YunoCommentCard(comment)
                }
                if (error != null) {
                    item { Text(error.orEmpty(), color = YunoVisual.Muted) }
                }
                if (nextPageToken != null) {
                    item {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !loadingMore,
                            onClick = {
                                val token = nextPageToken ?: return@Button
                                scope.launch {
                                    loadingMore = true
                                    error = null
                                    try {
                                        when (val result = YunoVideoSource.getComments(videoId, token)) {
                                            is VideoSourceResult.Success -> {
                                                val known = comments.mapTo(mutableSetOf()) { it.id }
                                                comments = comments + result.value.comments.filter { known.add(it.id) }
                                                nextPageToken = result.value.nextPageToken?.takeUnless { it == token }
                                            }
                                            is VideoSourceResult.Failure -> error = result.message
                                        }
                                    } finally {
                                        loadingMore = false
                                    }
                                }
                            }
                        ) {
                            when {
                                loadingMore -> CircularProgressIndicator(modifier = Modifier.size(17.dp), strokeWidth = 2.dp)
                                error != null -> Text("Повторить загрузку")
                                else -> Text("Загрузить ещё")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YunoCommentCard(comment: VideoComment) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(YunoVisual.Surface)
            .padding(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (!comment.authorAvatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = comment.authorAvatarUrl,
                contentDescription = comment.authorName,
                modifier = Modifier.size(34.dp).clip(CircleShape),
                contentScale = ContentScale.Crop
            )
        } else {
            Spacer(Modifier.size(34.dp))
        }
        Column(Modifier.weight(1f).padding(start = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    comment.authorName,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
                if (comment.verifiedAuthor) {
                    Spacer(Modifier.size(5.dp))
                    Text("✓", color = YunoVisual.Accent, style = MaterialTheme.typography.labelSmall)
                }
                if (!comment.publishedText.isNullOrBlank()) {
                    Spacer(Modifier.size(7.dp))
                    Text(comment.publishedText, color = YunoVisual.Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            if (comment.pinned || comment.heartedByCreator) {
                Spacer(Modifier.height(3.dp))
                Text(
                    listOfNotNull(
                        if (comment.pinned) "Закреплён" else null,
                        if (comment.heartedByCreator) "♥ От автора" else null
                    ).joinToString(" · "),
                    color = YunoVisual.Accent,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(comment.text, style = MaterialTheme.typography.bodySmall)
            if (!comment.likeCountText.isNullOrBlank() || comment.replyCount != null) {
                Spacer(Modifier.height(4.dp))
                val details = listOfNotNull(
                    comment.likeCountText?.let { "♥ $it" },
                    comment.replyCount?.let { "Ответов: $it" }
                ).joinToString(" · ")
                Text(details, color = YunoVisual.Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
