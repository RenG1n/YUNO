// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import android.util.Rational
import androidx.activity.compose.BackHandler
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.yuno.vpn.YunoProxyRouting
import app.yuno.ui.YunoVisual
import app.yuno.ui.yunoGlass
import kotlinx.coroutines.delay

@Composable
fun YunoPlayer(
    streamUrl: String?,
    title: String,
    videoId: String,
    player: Player?,
    channelName: String? = null,
    modifier: Modifier = Modifier,
    initialPositionMs: Long = 0L,
    restartKey: Int = 0,
    onProgress: (String, Long, Long) -> Unit = { _, _, _ -> },
    onPlaybackError: (String) -> Unit = {},
    onPlaybackEnded: () -> Unit = {},
    onFullscreenChanged: (Boolean) -> Unit = {},
    isInPictureInPictureMode: Boolean = false
) {
    val context = LocalContext.current
    val hostActivity = remember(context) { context.findActivity() }
    val activePlayer = player
    val latestPlaybackError = rememberUpdatedState(onPlaybackError)
    val latestPlaybackEnded = rememberUpdatedState(onPlaybackEnded)
    val latestProgressCallback = rememberUpdatedState(onProgress)
    var audioLanguages by remember(activePlayer) { mutableStateOf<List<String>>(emptyList()) }
    var textLanguages by remember(activePlayer) { mutableStateOf<List<String>>(emptyList()) }
    var routeRevision by remember(activePlayer) { androidx.compose.runtime.mutableIntStateOf(0) }
    var routeRestartPositionMs by remember(activePlayer) { mutableStateOf<Long?>(null) }
    var routeRestartPlayWhenReady by remember(activePlayer) { mutableStateOf<Boolean?>(null) }

    if (activePlayer == null) {
        Box(
            modifier.fillMaxWidth().height(230.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text("Подключаем медиасессию…", color = Color.White)
        }
        return
    }

    LaunchedEffect(activePlayer, streamUrl, videoId, restartKey, routeRevision) {
        val url = streamUrl?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val uri = Uri.parse(url)
        val currentItem = activePlayer.currentMediaItem
        val sameItem = currentItem?.mediaId == videoId &&
            currentItem.localConfiguration?.uri == uri

        val routePosition = routeRestartPositionMs
        if (!sameItem || restartKey > 0 || routePosition != null ||
            activePlayer.playbackState == Player.STATE_ENDED
        ) {
            val item = MediaItem.Builder()
                .setMediaId(videoId)
                .setUri(uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(title)
                        .setArtist(channelName?.takeIf { it.isNotBlank() } ?: "YUNO")
                        .build()
                )
                .build()
            // Save the outgoing item before replacing it. The player is shared by
            // multiple screens, so its current item may outlive this composable.
            if (currentItem != null) {
                val previousPosition = activePlayer.currentPosition.coerceAtLeast(0L)
                val previousDuration = activePlayer.duration.takeIf { it > 0L } ?: 0L
                if (previousPosition > 0L && previousDuration > 0L) {
                    latestProgressCallback.value(
                        currentItem.mediaId,
                        previousPosition,
                        previousDuration
                    )
                }
            }
            val resumePosition = if (sameItem && routePosition != null) {
                routePosition
            } else {
                initialPositionMs
            }
            val shouldResumePlayback = routeRestartPlayWhenReady ?: true
            routeRestartPositionMs = null
            routeRestartPlayWhenReady = null
            activePlayer.setMediaItem(item, resumePosition.coerceAtLeast(0L))
            activePlayer.prepare()
            activePlayer.playWhenReady = shouldResumePlayback
        } else if (activePlayer.playbackState == Player.STATE_IDLE) {
            activePlayer.prepare()
            activePlayer.play()
        }
    }

    var speed by remember(activePlayer) { mutableFloatStateOf(1f) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    var audioMenuExpanded by remember { mutableStateOf(false) }
    var textMenuExpanded by remember { mutableStateOf(false) }
    var settingsMenuExpanded by remember { mutableStateOf(false) }
    var subtitlesEnabled by remember(activePlayer) { mutableStateOf(true) }
    var selectedQuality by remember(activePlayer) { mutableStateOf<Int?>(null) }
    var fullscreen by remember(activePlayer) { mutableStateOf(false) }
    var controlsVisible by remember(activePlayer, videoId) { mutableStateOf(true) }
    var uiIsPlaying by remember(activePlayer) { mutableStateOf(activePlayer.isPlaying) }
    var uiIsBuffering by remember(activePlayer) { mutableStateOf(activePlayer.playbackState == Player.STATE_BUFFERING) }
    var uiPositionMs by remember(activePlayer) { mutableStateOf(activePlayer.currentPosition.coerceAtLeast(0L)) }
    var uiDurationMs by remember(activePlayer) { mutableStateOf(activePlayer.duration.takeIf { it > 0L } ?: 0L) }
    var seekPreviewMs by remember(activePlayer) { mutableStateOf<Long?>(null) }
    val overlayInteraction = remember(activePlayer, videoId) { MutableInteractionSource() }

    LaunchedEffect(activePlayer) {
        while (true) {
            uiPositionMs = activePlayer.currentPosition.coerceAtLeast(0L)
            uiDurationMs = activePlayer.duration.takeIf { it > 0L } ?: 0L
            uiIsPlaying = activePlayer.isPlaying
            uiIsBuffering = activePlayer.playbackState == Player.STATE_BUFFERING
            delay(300L)
        }
    }

    val anySettingsMenuExpanded = settingsMenuExpanded || speedMenuExpanded ||
        qualityMenuExpanded || audioMenuExpanded || textMenuExpanded
    LaunchedEffect(controlsVisible, uiIsPlaying, anySettingsMenuExpanded) {
        if (controlsVisible && uiIsPlaying && !anySettingsMenuExpanded) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    BackHandler(enabled = fullscreen) { fullscreen = false }
    androidx.compose.runtime.LaunchedEffect(fullscreen) { onFullscreenChanged(fullscreen) }

    DisposableEffect(activePlayer, videoId) {
        val routeListener: () -> Unit = {
            if (activePlayer.currentMediaItem?.mediaId == videoId) {
                routeRestartPositionMs = activePlayer.currentPosition.coerceAtLeast(0L)
                routeRestartPlayWhenReady = activePlayer.playWhenReady
                routeRevision += 1
            }
        }
        YunoProxyRouting.addRouteListener(routeListener)
        onDispose { YunoProxyRouting.removeRouteListener(routeListener) }
    }

    DisposableEffect(activePlayer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                latestPlaybackError.value(error.localizedMessage ?: "Не удалось воспроизвести видео")
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) latestPlaybackEnded.value()
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                audioLanguages = tracks.groups
                    .filter { it.type == C.TRACK_TYPE_AUDIO }
                    .flatMap { group -> (0 until group.length).mapNotNull { group.getTrackFormat(it).language } }
                    .distinct()
                textLanguages = tracks.groups
                    .filter { it.type == C.TRACK_TYPE_TEXT }
                    .flatMap { group -> (0 until group.length).mapNotNull { group.getTrackFormat(it).language } }
                    .distinct()
            }
        }
        activePlayer.addListener(listener)
        onDispose {
            val itemId = activePlayer.currentMediaItem?.mediaId
            val position = activePlayer.currentPosition.coerceAtLeast(0L)
            val duration = activePlayer.duration.takeIf { it > 0L } ?: 0L
            if (!itemId.isNullOrBlank() && position > 0L && duration > 0L) {
                latestProgressCallback.value(itemId, position, duration)
            }
            activePlayer.removeListener(listener)
        }
    }

    LaunchedEffect(activePlayer, videoId) {
        while (true) {
            delay(5_000L)
            val itemId = activePlayer.currentMediaItem?.mediaId
            val position = activePlayer.currentPosition.coerceAtLeast(0L)
            val duration = activePlayer.duration.takeIf { it > 0L } ?: 0L
            if (!itemId.isNullOrBlank() && position > 0L && duration > 0L) {
                latestProgressCallback.value(itemId, position, duration)
            }
        }
    }

    if (isInPictureInPictureMode && !streamUrl.isNullOrBlank()) {
        AndroidView(
            modifier = Modifier.fillMaxSize().background(Color.Black),
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    this.player = activePlayer
                    keepScreenOn = true
                    useController = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setControllerShowTimeoutMs(2_500)
                    setControllerHideOnTouch(true)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
            },
            update = { it.player = activePlayer }
        )
        return
    }

    if (fullscreen && !streamUrl.isNullOrBlank()) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        this.player = activePlayer
                        keepScreenOn = true
                        useController = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setControllerShowTimeoutMs(3_500)
                        setControllerHideOnTouch(true)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    }
                },
                update = { it.player = activePlayer }
            )
            TextButton(
                onClick = { fullscreen = false },
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
            ) { Text("Выйти из полного экрана", color = Color.White) }
        }
        return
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
                            this.player = activePlayer
                            keepScreenOn = true
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        }
                    },
                    update = { it.player = activePlayer }
                )
                Box(
                    Modifier.fillMaxSize().clickable(
                        interactionSource = overlayInteraction,
                        indication = null
                    ) { controlsVisible = !controlsVisible }
                ) {
                    if (controlsVisible) {
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.62f),
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.72f)
                                    )
                                )
                            )
                        )
                        Row(
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hostActivity != null) {
                                TextButton(
                                    onClick = {
                                        val builder = PictureInPictureParams.Builder()
                                            .setAspectRatio(Rational(16, 9))
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            builder.setAutoEnterEnabled(true)
                                            builder.setSeamlessResizeEnabled(true)
                                        }
                                        hostActivity.enterPictureInPictureMode(builder.build())
                                    }
                                ) { Text("PiP", color = Color.White) }
                            }
                            IconButton(onClick = { fullscreen = true }) {
                                Icon(Icons.Filled.Fullscreen, contentDescription = "На весь экран", tint = Color.White)
                            }
                            Box {
                                IconButton(onClick = { settingsMenuExpanded = true }) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Настройки видео", tint = Color.White)
                                }
                                DropdownMenu(expanded = settingsMenuExpanded, onDismissRequest = { settingsMenuExpanded = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Скорость · ${speed}×") },
                                        onClick = { settingsMenuExpanded = false; speedMenuExpanded = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(selectedQuality?.let { "Качество · до ${it}p" } ?: "Качество · Авто") },
                                        onClick = { settingsMenuExpanded = false; qualityMenuExpanded = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Аудиодорожка") },
                                        onClick = { settingsMenuExpanded = false; audioMenuExpanded = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (subtitlesEnabled) "Субтитры · Вкл." else "Субтитры · Выкл.") },
                                        onClick = { settingsMenuExpanded = false; textMenuExpanded = true }
                                    )
                                }
                                DropdownMenu(expanded = speedMenuExpanded, onDismissRequest = { speedMenuExpanded = false }) {
                                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { value ->
                                        DropdownMenuItem(
                                            text = { Text(if (value == 1f) "Обычная · 1×" else "${value}×") },
                                            onClick = {
                                                speed = value
                                                activePlayer.setPlaybackSpeed(value)
                                                speedMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                                DropdownMenu(expanded = qualityMenuExpanded, onDismissRequest = { qualityMenuExpanded = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Автоматически") },
                                        onClick = {
                                            selectedQuality = null
                                            activePlayer.trackSelectionParameters = activePlayer.trackSelectionParameters.buildUpon()
                                                .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE).build()
                                            qualityMenuExpanded = false
                                        }
                                    )
                                    listOf(2160, 1440, 1080, 720, 480, 360).forEach { height ->
                                        DropdownMenuItem(
                                            text = { Text("${height}p") },
                                            onClick = {
                                                selectedQuality = height
                                                activePlayer.trackSelectionParameters = activePlayer.trackSelectionParameters.buildUpon()
                                                    .setMaxVideoSize(Int.MAX_VALUE, height).build()
                                                qualityMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                                DropdownMenu(expanded = audioMenuExpanded, onDismissRequest = { audioMenuExpanded = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Автоматически") },
                                        onClick = {
                                            activePlayer.trackSelectionParameters = activePlayer.trackSelectionParameters.buildUpon()
                                                .setPreferredAudioLanguage(null).build()
                                            audioMenuExpanded = false
                                        }
                                    )
                                    audioLanguages.forEach { language ->
                                        DropdownMenuItem(
                                            text = { Text(Locale.forLanguageTag(language).getDisplayLanguage(Locale.forLanguageTag(language)).ifBlank { language }) },
                                            onClick = {
                                                activePlayer.trackSelectionParameters = activePlayer.trackSelectionParameters.buildUpon()
                                                    .setPreferredAudioLanguage(language).build()
                                                audioMenuExpanded = false
                                            }
                                        )
                                    }
                                    if (audioLanguages.isEmpty()) {
                                        DropdownMenuItem(text = { Text("Нет доступных вариантов") }, onClick = { audioMenuExpanded = false })
                                    }
                                }
                                DropdownMenu(expanded = textMenuExpanded, onDismissRequest = { textMenuExpanded = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Выключить") },
                                        onClick = {
                                            subtitlesEnabled = false
                                            activePlayer.trackSelectionParameters = activePlayer.trackSelectionParameters.buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                                            textMenuExpanded = false
                                        }
                                    )
                                    textLanguages.forEach { language ->
                                        DropdownMenuItem(
                                            text = { Text(Locale.forLanguageTag(language).getDisplayLanguage(Locale.forLanguageTag(language)).ifBlank { language }) },
                                            onClick = {
                                                subtitlesEnabled = true
                                                activePlayer.trackSelectionParameters = activePlayer.trackSelectionParameters.buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                    .setPreferredTextLanguage(language).build()
                                                textMenuExpanded = false
                                            }
                                        )
                                    }
                                    if (textLanguages.isEmpty()) {
                                        DropdownMenuItem(text = { Text("Нет доступных дорожек") }, onClick = { textMenuExpanded = false })
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                activePlayer.seekTo((activePlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                controlsVisible = true
                            }) {
                                Icon(Icons.Filled.Replay10, contentDescription = "Назад на 10 секунд", tint = Color.White, modifier = Modifier.size(34.dp))
                            }
                            Box(
                                Modifier.size(58.dp).clip(CircleShape).background(Color.White)
                                    .clickable {
                                        if (activePlayer.isPlaying) activePlayer.pause() else activePlayer.play()
                                        controlsVisible = true
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (uiIsPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (uiIsPlaying) "Пауза" else "Воспроизвести",
                                    tint = Color.Black,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            IconButton(onClick = {
                                val maxPosition = activePlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                activePlayer.seekTo((activePlayer.currentPosition + 10_000L).coerceAtMost(maxPosition))
                                controlsVisible = true
                            }) {
                                Icon(Icons.Filled.Forward10, contentDescription = "Вперёд на 10 секунд", tint = Color.White, modifier = Modifier.size(34.dp))
                            }
                        }
                    }
                    if (uiIsBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center).size(28.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    }
                    if (controlsVisible) {
                        Column(
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            val sliderMax = uiDurationMs.coerceAtLeast(1L).toFloat()
                            val displayedPosition = (seekPreviewMs ?: uiPositionMs)
                                .coerceIn(0L, uiDurationMs.coerceAtLeast(1L)).toFloat()
                            Slider(
                                value = displayedPosition,
                                onValueChange = { seekPreviewMs = it.toLong() },
                                onValueChangeFinished = {
                                    seekPreviewMs?.let { target -> activePlayer.seekTo(target) }
                                    seekPreviewMs = null
                                },
                                enabled = uiDurationMs > 0L,
                                valueRange = 0f..sliderMax,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = YunoVisual.Accent,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.42f)
                                )
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(formatPlayerTime(seekPreviewMs ?: uiPositionMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                                Text(formatPlayerTime(uiDurationMs), color = Color.White.copy(alpha = 0.76f), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }


    }
}


private fun formatPlayerTime(positionMs: Long): String {
    val totalSeconds = positionMs.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
