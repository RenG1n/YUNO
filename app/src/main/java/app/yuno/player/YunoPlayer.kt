// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.player

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.yuno.ui.YunoVisual
import app.yuno.ui.yunoGlass

@Composable
fun YunoPlayer(
    streamUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
    onPlaybackError: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val trackSelector = remember(context) { DefaultTrackSelector(context) }
    val player = remember(context, streamUrl, trackSelector) {
        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
                playWhenReady = true
                if (!streamUrl.isNullOrBlank()) {
                    setMediaItem(MediaItem.fromUri(Uri.parse(streamUrl)))
                    prepare()
                }
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        onPlaybackError(error.localizedMessage ?: "Не удалось воспроизвести видео")
                    }
                })
            }
    }

    var speed by remember(player) { mutableFloatStateOf(1f) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    var subtitlesEnabled by remember(player) { mutableStateOf(true) }
    var selectedQuality by remember(player) { mutableStateOf<Int?>(null) }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    Column(
        modifier.fillMaxSize().background(YunoVisual.Background),
        verticalArrangement = Arrangement.Top
    ) {
        if (streamUrl.isNullOrBlank()) {
            Box(
                Modifier.fillMaxWidth().height(230.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Для воспроизведения нужен адрес видеопотока",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(18.dp))
                    .border(
                        1.dp,
                        Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x12FF557D))),
                        RoundedCornerShape(18.dp)
                    )
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            this.player = player
                            keepScreenOn = true
                            useController = true
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setControllerShowTimeoutMs(3_500)
                            setControllerHideOnTouch(true)
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        }
                    },
                    update = { it.player = player }
                )
            }
        }

        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)
                .yunoGlass(RoundedCornerShape(16.dp)).padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("СЕЙЧАС СМОТРИШЬ", color = YunoVisual.Accent, style = MaterialTheme.typography.labelSmall)
                Box {
                    TextButton(onClick = { speedMenuExpanded = true }) {
                        Text("Скорость · ${speed}×", color = YunoVisual.Text)
                    }
                    DropdownMenu(
                        expanded = speedMenuExpanded,
                        onDismissRequest = { speedMenuExpanded = false }
                    ) {
                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { value ->
                            DropdownMenuItem(
                                text = { Text(if (value == 1f) "Обычная · 1×" else "${value}×") },
                                onClick = {
                                    speed = value
                                    player.setPlaybackSpeed(value)
                                    speedMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box {
                    TextButton(onClick = { qualityMenuExpanded = true }) {
                        Text(
                            selectedQuality?.let { "Качество · до ${it}p" } ?: "Качество · Авто",
                            color = YunoVisual.Text
                        )
                    }
                    DropdownMenu(
                        expanded = qualityMenuExpanded,
                        onDismissRequest = { qualityMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Автоматически") },
                            onClick = {
                                selectedQuality = null
                                trackSelector.setParameters(
                                    trackSelector.buildUponParameters()
                                        .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                                        .build()
                                )
                                qualityMenuExpanded = false
                            }
                        )
                        listOf(2160, 1440, 1080, 720, 480, 360).forEach { height ->
                            DropdownMenuItem(
                                text = { Text("${height}p") },
                                onClick = {
                                    selectedQuality = height
                                    trackSelector.setParameters(
                                        trackSelector.buildUponParameters()
                                            .setMaxVideoSize(Int.MAX_VALUE, height)
                                            .build()
                                    )
                                    qualityMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                TextButton(
                    onClick = {
                        subtitlesEnabled = !subtitlesEnabled
                        player.trackSelectionParameters =
                            player.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
                                .build()
                    }
                ) {
                    Text(
                        if (subtitlesEnabled) "Субтитры · Вкл." else "Субтитры · Выкл.",
                        color = if (subtitlesEnabled) YunoVisual.Accent else YunoVisual.Muted
                    )
                }
            }

            Text(
                text = title,
                modifier = Modifier.padding(top = 5.dp),
                style = MaterialTheme.typography.titleLarge,
                color = YunoVisual.Text
            )
        }
    }
}
