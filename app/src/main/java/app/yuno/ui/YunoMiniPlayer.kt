// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.yuno.data.model.Video

/** Whether the current item can be played, paused, or replayed with available commands. */
internal fun canToggleYunoPlayback(player: Player): Boolean =
    player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE) &&
        (player.playbackState != Player.STATE_ENDED ||
            player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))

/** Resume playback from the beginning when the current item has already ended. */
internal fun toggleYunoPlayback(player: Player) {
    if (!canToggleYunoPlayback(player)) return

    if (player.isPlaying) {
        player.pause()
        return
    }

    if (player.playbackState == Player.STATE_ENDED) {
        player.seekTo(0L)
    }
    player.play()
}

/** Compact, right-aligned in-app video surface shown above the bottom navigation. */
@Composable
fun YunoMiniPlayer(
    video: Video,
    player: Player?,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (player == null) return
    var isCurrentVideo by remember(player, video.id) {
        mutableStateOf(player.currentMediaItem?.mediaId == video.id)
    }
    var isPlaying by remember(player, video.id) {
        mutableStateOf(isCurrentVideo && player.isPlaying)
    }
    var isBuffering by remember(player, video.id) {
        mutableStateOf(
            isCurrentVideo && player.playbackState == Player.STATE_BUFFERING
        )
    }
    DisposableEffect(player, video.id) {
        fun isShowingThisVideo(): Boolean =
            player.currentMediaItem?.mediaId == video.id

        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val isCurrentItem = mediaItem?.mediaId == video.id
                isCurrentVideo = isCurrentItem
                isPlaying = isCurrentItem && player.isPlaying
                isBuffering = isCurrentItem &&
                    player.playbackState == Player.STATE_BUFFERING
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (isShowingThisVideo()) isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (isShowingThisVideo()) {
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_ENDED) {
                        isPlaying = false
                    }
                }
            }

            override fun onPlayerError(playbackException: PlaybackException) {
                if (isShowingThisVideo()) {
                    // A failed stream must not leave the mini-player's spinner visible.
                    isBuffering = false
                    isPlaying = false
                }
            }
        }
        player.addListener(listener)
        val isCurrentItem = isShowingThisVideo()
        isCurrentVideo = isCurrentItem
        isPlaying = isCurrentItem && player.isPlaying
        isBuffering = isCurrentItem && player.playbackState == Player.STATE_BUFFERING
        onDispose { player.removeListener(listener) }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(maxWidth * 0.53f)
                .align(Alignment.CenterEnd)
                .aspectRatio(16f / 9f)
                // Keep a one-dp glass rim visible around the opaque native video surface.
                .yunoGlass(RoundedCornerShape(16.dp))
                .padding(1.dp)
        ) {
            AndroidView(
                modifier = Modifier.matchParentSize()
                    .clip(RoundedCornerShape(14.dp)),
                factory = { context ->
                    PlayerView(context).apply {
                        this.player = player
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = false
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { view ->
                    view.player = player
                    view.keepScreenOn = false
                },
                onRelease = { view ->
                    // Detach only this UI surface; the service-owned player keeps running.
                    view.player = null
                }
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(enabled = isCurrentVideo, onClick = onExpand)
            )
            if (isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).padding(10.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (isCurrentVideo &&
                            canToggleYunoPlayback(player)
                        ) {
                            toggleYunoPlayback(player)
                        }
                    },
                    enabled = isCurrentVideo &&
                        canToggleYunoPlayback(player)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = when {
                            isPlaying -> "Пауза"
                            isCurrentVideo && player.playbackState == Player.STATE_ENDED -> "Повторить"
                            else -> "Продолжить"
                        },
                        tint = Color.White
                    )
                }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Закрыть мини-плеер",
                        tint = Color.White
                    )
                }
            }
        }
    }
}
