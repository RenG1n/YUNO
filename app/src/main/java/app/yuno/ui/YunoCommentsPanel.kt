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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.snapshotFlow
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

private data class CommentsPaginationSnapshot(
    val lastVisibleIndex: Int,
    val totalItemsCount: Int,
    val nextToken: String?,
    val loading: Boolean,
    val loadingMore: Boolean,
    val hasError: Boolean,
    val hasComments: Boolean
)

internal fun mergeCommentPage(
    existing: List<VideoComment>,
    incoming: List<VideoComment>
): List<VideoComment> {
    val knownIds = existing.mapTo(mutableSetOf()) { it.id }
    return existing + incoming.filter { knownIds.add(it.id) }
}

internal fun nextCommentPageToken(current: String?, next: String?): String? =
    next?.takeUnless { it == current }

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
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
    val commentsListState = rememberLazyListState()

    suspend fun loadNextPage(token: String) {
        if (loadingMore) return
        loadingMore = true
        error = null
        try {
            when (val result = YunoVideoSource.getComments(videoId, token)) {
                is VideoSourceResult.Success -> {
                    comments = mergeCommentPage(comments, result.value.comments)
                    nextPageToken = nextCommentPageToken(token, result.value.nextPageToken)
                    if (result.value.totalCount != null) totalCount = result.value.totalCount
                }
                is VideoSourceResult.Failure -> error = result.message
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Не удалось загрузить следующие комментарии."
        } finally {
            loadingMore = false
        }
    }

    LaunchedEffect(videoId, retryVersion) {
        loading = true
        loadingMore = false
        disabled = false
        error = null
        comments = emptyList()
        nextPageToken = null
        totalCount = null
        try {
            when (val result = YunoVideoSource.getComments(videoId)) {
                is VideoSourceResult.Success -> {
                    comments = result.value.comments
                    nextPageToken = result.value.nextPageToken
                    totalCount = result.value.totalCount
                    disabled = result.value.commentsDisabled
                }
                is VideoSourceResult.Failure -> error = result.message
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Не удалось загрузить комментарии."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(videoId, retryVersion) {
        snapshotFlow {
            val layout = commentsListState.layoutInfo
            CommentsPaginationSnapshot(
                lastVisibleIndex = layout.visibleItemsInfo.lastOrNull()?.index ?: -1,
                totalItemsCount = layout.totalItemsCount,
                nextToken = nextPageToken,
                loading = loading,
                loadingMore = loadingMore,
                hasError = error != null || disabled,
                hasComments = comments.isNotEmpty()
            )
        }.distinctUntilChanged().collect { state ->
            val token = state.nextToken
            if (
                state.loading ||
                state.loadingMore ||
                state.hasError ||
                !state.hasComments ||
                token == null ||
                state.lastVisibleIndex < (state.totalItemsCount - 3).coerceAtLeast(0)
            ) {
                return@collect
            }
            loadNextPage(token)
        }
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
                state = commentsListState,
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
                                scope.launch { loadNextPage(token) }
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
