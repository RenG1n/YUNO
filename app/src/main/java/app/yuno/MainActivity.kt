// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.compose.ui.platform.LocalContext
import app.yuno.data.YunoLibraryStore
import app.yuno.data.YunoSubscriptionStore
import app.yuno.vpn.ProxyConfigStore
import app.yuno.vpn.VpnRoutingStore
import app.yuno.data.model.Video
import app.yuno.data.model.ChannelSubscription
import app.yuno.ui.YunoEmptyScreen
import app.yuno.ui.YunoDiscoverScreen
import app.yuno.ui.YunoLibraryScreen
import app.yuno.ui.YunoMiniPlayer
import app.yuno.ui.shouldShowMiniPlayer
import app.yuno.ui.shouldShowBottomNavigation
import app.yuno.ui.YunoChannelScreen
import app.yuno.ui.YunoSearchScreen
import app.yuno.ui.YunoShortsScreen
import app.yuno.ui.YunoSubscriptionsScreen
import app.yuno.ui.YunoWatchScreen
import app.yuno.ui.YunoVpnScreen
import app.yuno.ui.YunoVisual
import app.yuno.ui.YunoStartupSplash
import app.yuno.ui.LocalYunoLiquidGlassEnabled
import app.yuno.ui.YunoSettingsScreen
import app.yuno.ui.yunoGlass

private val YunoRed = YunoVisual.AccentDeep
private val YunoPink = YunoVisual.Accent
private val YunoBackground = YunoVisual.Background
private val YunoSurface = YunoVisual.Surface

private enum class YunoDestination(val label: String) {
    HOME("Главная"),
    SHORTS("Shorts"),
    SUBSCRIPTIONS("Подписки"),
    PROFILE("Вы"),
    SEARCH("Поиск"),
    VPN("VPN"),
    SETTINGS("Настройки")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent { YunoApp() }
    }
}

@androidx.compose.runtime.Composable
private fun YunoApp() {
    val context = LocalContext.current
    val sharedMediaPlayer = app.yuno.player.rememberYunoMediaController()
    val libraryStore = remember(context) { YunoLibraryStore(context) }
    val subscriptionStore = remember(context) { YunoSubscriptionStore(context) }
    val proxyConfigStore = remember(context) { ProxyConfigStore(context) }
    val vpnRoutingStore = remember(context) { VpnRoutingStore(context) }
    var subscriptions by remember(subscriptionStore) { mutableStateOf(subscriptionStore.all()) }
    var history by remember(libraryStore) { mutableStateOf(libraryStore.history()) }
    var saved by remember(libraryStore) { mutableStateOf(libraryStore.saved()) }
    var destination by remember { mutableStateOf(YunoDestination.HOME) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedVideo by remember { mutableStateOf<Video?>(null) }
    var miniPlayerVideo by remember { mutableStateOf<Video?>(null) }
    var selectedChannel by remember { mutableStateOf<ChannelSubscription?>(null) }
    var channelReturnVideo by remember { mutableStateOf<Video?>(null) }
    val settings = remember(context) { context.getSharedPreferences("yuno_settings", android.content.Context.MODE_PRIVATE) }
    var liquidGlassEnabled by remember(settings) {
        mutableStateOf(settings.getBoolean("liquid_glass_enabled", false))
    }
    var homeFeedReady by remember { mutableStateOf(false) }
    var splashMinimumElapsed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(650)
        splashMinimumElapsed = true
    }

    val shortsFeed = remember(libraryStore) { app.yuno.ui.ShortsFeedState(libraryStore.shortsFeedSnapshot()) }
    LaunchedEffect(shortsFeed.videos, shortsFeed.page, shortsFeed.nextPageCursor, shortsFeed.seenPageCursors) {
        libraryStore.saveShortsFeed(
            videos = shortsFeed.videos,
            page = shortsFeed.page,
            nextPageCursor = shortsFeed.nextPageCursor,
            seenPageCursors = shortsFeed.seenPageCursors
        )
    }
    var miniEnabled by remember { mutableStateOf(settings.getBoolean("mini_enabled", true)) }
    var background by remember { mutableStateOf(settings.getBoolean("background", false)) }
    var autoNext by remember { mutableStateOf(settings.getBoolean("auto_next", false)) }
    fun setAutoNext(enabled: Boolean) {
        autoNext = enabled
        settings.edit().putBoolean("auto_next", enabled).apply()
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Создать") },
            text = { Text("Загрузка и публикация видео пока не подключены. Функции записи видео здесь не будет.") },
            confirmButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Понятно")
                }
            }
        )
    }
    fun closeWatch() {
        val video = selectedVideo
        miniPlayerVideo = video?.takeIf { miniEnabled && sharedMediaPlayer?.currentMediaItem?.mediaId == it.id }
        if (miniPlayerVideo == null && destination != YunoDestination.SHORTS) {
            sharedMediaPlayer?.pause()
            sharedMediaPlayer?.clearMediaItems()
        }
        selectedVideo = null
    }
    fun openChannelFromWatch(video: Video) {
        val url = video.channelUrl?.takeIf { it.isNotBlank() } ?: return
        channelReturnVideo = selectedVideo
        sharedMediaPlayer?.pause()
        selectedVideo = null
        selectedChannel = ChannelSubscription(
            url,
            video.channelName.ifBlank { "Канал YouTube" },
            video.channelAvatarUrl
        )
    }
    androidx.activity.compose.BackHandler(selectedVideo != null || selectedChannel != null || destination != YunoDestination.HOME) {
        when {
            selectedVideo != null -> closeWatch()
            selectedChannel != null -> {
                selectedChannel = null
                selectedVideo = channelReturnVideo
                channelReturnVideo = null
            }
            else -> destination = YunoDestination.HOME
        }
    }
    DisposableEffect(context, sharedMediaPlayer, background) {
        val activity = context as MainActivity
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && !background && !activity.isChangingConfigurations) sharedMediaPlayer?.pause()
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    fun recordVideo(video: Video) {
        libraryStore.addToHistory(video)
        history = libraryStore.history()
    }

    fun openVideo(video: Video) {
        recordVideo(video)
        val player = sharedMediaPlayer
        val activeItem = player?.currentMediaItem
        if (player != null && activeItem != null && activeItem.mediaId != video.id) {
            val position = player.currentPosition.coerceAtLeast(0L)
            val duration = player.duration.takeIf { it > 0L } ?: 0L
            if (position > 0L && duration > 0L) {
                libraryStore.saveWatchProgress(activeItem.mediaId, position, duration)
            }
            runCatching { player.pause() }
        }
        miniPlayerVideo = null
        selectedVideo = video
    }

    fun toggleSaved(video: Video) {
        libraryStore.toggleSaved(video)
        saved = libraryStore.saved()
    }

    fun toggleSubscription(video: Video) {
        if (subscriptionStore.contains(video.channelUrl)) {
            video.channelUrl?.let(subscriptionStore::unsubscribe)
        } else {
            subscriptionStore.subscribe(video)
        }
        subscriptions = subscriptionStore.all()
    }

    CompositionLocalProvider(
        LocalYunoLiquidGlassEnabled provides liquidGlassEnabled,
    ) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            onSurface = YunoVisual.Text,
            onBackground = YunoVisual.Text,
            primary = YunoRed,
            secondary = YunoPink,
            background = YunoBackground,
            surface = YunoSurface
        )
    ) {
        if (selectedVideo != null) {
            YunoWatchScreen(
                video = selectedVideo!!,
                onBack = ::closeWatch,
                autoPlayNext = autoNext,
                onAutoPlayNextChange = ::setAutoNext,
                resumePositionMs = libraryStore.watchProgress(selectedVideo!!.id)?.positionMs ?: 0L,
                onPlaybackProgress = { videoId, positionMs, durationMs ->
                    libraryStore.saveWatchProgress(videoId, positionMs, durationMs)
                },
                mediaPlayer = sharedMediaPlayer,
                onVideoResolved = { selectedVideo = it },
                onChannelClick = ::openChannelFromWatch,
                onRelatedVideoClick = ::openVideo,
                isSubscribed = { subscriptionStore.contains(it.channelUrl) },
                onToggleSubscription = ::toggleSubscription,
                onShareVideo = { video ->
                    val url = if (video.id.startsWith("https://")) video.id else "https://www.youtube.com/watch?v=" + video.id
                    context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, url), null))
                }
            )
        } else if (selectedChannel != null) {
            val channel = selectedChannel!!
            YunoChannelScreen(
                channel = channel,
                subscribed = subscriptionStore.contains(channel.url),
                onBack = {
                    selectedChannel = null
                    selectedVideo = channelReturnVideo
                    channelReturnVideo = null
                },
                onToggleSubscription = {
                    if (subscriptionStore.contains(channel.url)) subscriptionStore.unsubscribe(channel.url)
                    else subscriptionStore.subscribe(Video(
                        id = "channel:${channel.url}", title = channel.name, channelName = channel.name,
                        thumbnailUrl = null, durationSeconds = null, viewCount = null,
                        channelUrl = channel.url, channelAvatarUrl = channel.avatarUrl
                    ))
                    subscriptions = subscriptionStore.all()
                },
                onVideoClick = ::openVideo
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = YunoBackground,
                bottomBar = {
                    if (shouldShowBottomNavigation(destination.name)) {
                        Column {
                            val miniVideo = miniPlayerVideo
                            if (miniVideo != null && shouldShowMiniPlayer(
                                    destination = destination.name,
                                    miniPlayerVideoId = miniVideo.id,
                                    currentMediaId = sharedMediaPlayer?.currentMediaItem?.mediaId
                                )
                            ) {
                                YunoMiniPlayer(
                                    video = miniVideo,
                                    player = sharedMediaPlayer,
                                    onExpand = {
                                        selectedVideo = miniVideo
                                        miniPlayerVideo = null
                                    },
                                    onClose = {
                                        runCatching {
                                            sharedMediaPlayer?.pause()
                                            sharedMediaPlayer?.clearMediaItems()
                                        }
                                        miniPlayerVideo = null
                                    }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 12.dp, vertical = 2.dp)
                                    .clip(RoundedCornerShape(34.dp))
                                    .background(Color(0xD91A1821))
                                    .then(
                                        if (liquidGlassEnabled) {
                                            Modifier.yunoGlass(
                                                RoundedCornerShape(34.dp),
                                                cornerRadius = 34.dp
                                            )
                                        } else Modifier
                                    )
                                    .padding(horizontal = 4.dp, vertical = 3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 2.dp, vertical = 0.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    val items: List<YunoDestination?> = listOf(
                                        YunoDestination.HOME,
                                        YunoDestination.SHORTS,
                                        null,
                                        YunoDestination.SUBSCRIPTIONS,
                                        YunoDestination.PROFILE,
                                        YunoDestination.SETTINGS
                                    )
                                    items.forEach { item ->
                                        val selected = item != null && destination == item
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(26.dp))
                                                .clickable {
                                                    if (item == null) showCreateDialog = true
                                                    else destination = item
                                                }
                                                .padding(horizontal = 1.dp, vertical = 2.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(36.dp)
                                                    .clip(RoundedCornerShape(28.dp))
                                                    .background(
                                                        if (selected) Color(0x665D536B)
                                                        else Color.Transparent
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                when (item) {
                                                    null -> Icon(
                                                        Icons.Filled.Add,
                                                        contentDescription = "Создать",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(27.dp)
                                                    )
                                                    YunoDestination.HOME -> Icon(
                                                        Icons.Filled.Home,
                                                        contentDescription = "Главная",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(26.dp)
                                                    )
                                                    YunoDestination.SHORTS -> YunoShortsGlyph(
                                                        modifier = Modifier.size(28.dp)
                                                    )
                                                    YunoDestination.SUBSCRIPTIONS -> Icon(
                                                        Icons.Filled.Subscriptions,
                                                        contentDescription = "Подписки",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(32.dp)
                                                    )
                                                    YunoDestination.PROFILE -> Box(
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(RoundedCornerShape(50))
                                                            .background(Color(0xFF83AEB5)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            "M",
                                                            color = Color.White,
                                                            fontSize = 19.sp,
                                                            fontWeight = FontWeight.Normal
                                                        )
                                                    }
                                                    YunoDestination.SETTINGS -> Icon(
                                                        Icons.Filled.Settings,
                                                        contentDescription = "Мод",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(32.dp)
                                                    )
                                                    else -> Unit
                                                }
                                            }
                                            Text(
                                                text = when (item) {
                                                    null -> "Создать"
                                                    YunoDestination.HOME -> "Главная"
                                                    YunoDestination.SHORTS -> "Shorts"
                                                    YunoDestination.SUBSCRIPTIONS -> "Подписки"
                                                    YunoDestination.PROFILE -> "Вы"
                                                    YunoDestination.SETTINGS -> "Мод"
                                                    else -> item.label
                                                },
                                                color = if (selected) Color.White else YunoVisual.Text,
                                                fontSize = 9.5.sp,
                                                lineHeight = 11.sp,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Column(Modifier.fillMaxSize().padding(innerPadding)) {
                    if (destination != YunoDestination.SEARCH && destination != YunoDestination.SHORTS) {
                        YunoTopBar(
                            onSearchClick = { destination = YunoDestination.SEARCH },
                            onVpnClick = { destination = YunoDestination.VPN }
                        )
                    }
                    when (destination) {
                        YunoDestination.HOME -> YunoDiscoverScreen(
                            history = history,
                            modifier = Modifier.weight(1f),
                            onVideoClick = ::openVideo,
                            onInitialLoadComplete = { homeFeedReady = true },
                            isSaved = { video -> saved.any { it.id == video.id } },
                            onToggleSaved = ::toggleSaved,
                            isSubscribed = { video -> subscriptionStore.contains(video.channelUrl) },
                            onSubscribe = ::toggleSubscription,
                            onChannelClick = { video ->
                                video.channelUrl?.let { url ->
                                    selectedChannel = ChannelSubscription(
                                        url, video.channelName.ifBlank { "Канал YouTube" }, video.channelAvatarUrl
                                    )
                                }
                            }
                        )
                        YunoDestination.SEARCH -> YunoSearchScreen(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            modifier = Modifier.weight(1f),
                            onVideoClick = ::openVideo,
                            isSaved = { video -> saved.any { it.id == video.id } },
                            onToggleSaved = ::toggleSaved,
                            isSubscribed = { video -> subscriptionStore.contains(video.channelUrl) },
                            onSubscribe = ::toggleSubscription,
                            onChannelClick = { video ->
                                video.channelUrl?.let { url ->
                                    selectedChannel = ChannelSubscription(
                                        url, video.channelName.ifBlank { "Канал YouTube" }, video.channelAvatarUrl
                                    )
                                }
                            }
                        )
                        YunoDestination.SHORTS -> YunoShortsScreen(
                            feed = shortsFeed,
                            modifier = Modifier.weight(1f),
                            onVideoSeen = ::recordVideo,
                            onVideoClick = ::openVideo,
                            isSubscribed = { video -> subscriptionStore.contains(video.channelUrl) },
                            onToggleSubscription = ::toggleSubscription,
                            onChannelClick = { video ->
                                video.channelUrl?.let { url ->
                                    selectedChannel = ChannelSubscription(
                                        url, video.channelName.ifBlank { "Канал YouTube" }, video.channelAvatarUrl
                                    )
                                }
                            },
                            mediaPlayer = sharedMediaPlayer
                        )
                        YunoDestination.SUBSCRIPTIONS -> YunoSubscriptionsScreen(
                            subscriptions = subscriptions,
                            onUnsubscribe = { channel ->
                                subscriptionStore.unsubscribe(channel.url)
                                subscriptions = subscriptionStore.all()
                            },
                            onVideoClick = ::openVideo,
                            onChannelClick = { selectedChannel = it },
                            modifier = Modifier.weight(1f)
                        )
                        YunoDestination.SETTINGS -> YunoSettingsScreen(
                            miniEnabled = miniEnabled,
                            onMiniChanged = { miniEnabled = it; settings.edit().putBoolean("mini_enabled", it).apply(); if (!it && miniPlayerVideo != null) { miniPlayerVideo = null; sharedMediaPlayer?.pause(); sharedMediaPlayer?.clearMediaItems() } },
                            background = background,
                            onBackgroundChanged = { background = it; settings.edit().putBoolean("background", it).apply() },
                            autoNext = autoNext, onAutoNextChanged = ::setAutoNext,
                            liquidGlassEnabled = liquidGlassEnabled,
                            onLiquidGlassChanged = { enabled ->
                                liquidGlassEnabled = enabled
                                settings.edit().putBoolean("liquid_glass_enabled", enabled).apply()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        YunoDestination.VPN -> YunoVpnScreen(
                            store = proxyConfigStore,
                            routingStore = vpnRoutingStore,
                            modifier = Modifier.weight(1f)
                        )
                        YunoDestination.PROFILE -> YunoLibraryScreen(
                            history = history,
                            saved = saved,
                            onVideoClick = ::openVideo,
                            onToggleSaved = ::toggleSaved,
                            onRemoveHistory = { video ->
                                libraryStore.removeHistory(video.id)
                                history = libraryStore.history()
                            },
                            onClearHistory = {
                                libraryStore.clearHistory()
                                history = emptyList()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            if (!homeFeedReady || !splashMinimumElapsed) {
                YunoStartupSplash()
            }
            }
        }
    }
    }
}

@androidx.compose.runtime.Composable
private fun YunoTopBar(onSearchClick: () -> Unit, onVpnClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier.matchParentSize().yunoGlass(RoundedCornerShape(18.dp), cornerRadius = 18.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.yuno_logo),
                contentDescription = "YUNO",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(width = 44.dp, height = 36.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text("YUNO", fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
        }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onVpnClick) {
                    Icon(Icons.Filled.VpnKey, contentDescription = "VPN")
                }
                IconButton(onClick = onSearchClick) {
                    Icon(Icons.Filled.Search, contentDescription = "Поиск")
                }
            }
        }
    }
}


@androidx.compose.runtime.Composable
private fun YunoShortsGlyph(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val ribbon = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.70f, h * 0.08f)
            cubicTo(w * 0.57f, h * 0.02f, w * 0.43f, h * 0.10f, w * 0.31f, h * 0.20f)
            lineTo(w * 0.12f, h * 0.35f)
            cubicTo(w * 0.03f, h * 0.43f, w * 0.08f, h * 0.56f, w * 0.21f, h * 0.56f)
            cubicTo(w * 0.28f, h * 0.56f, w * 0.34f, h * 0.52f, w * 0.40f, h * 0.48f)
            lineTo(w * 0.75f, h * 0.28f)
            cubicTo(w * 0.88f, h * 0.20f, w * 0.98f, h * 0.32f, w * 0.91f, h * 0.42f)
            cubicTo(w * 0.88f, h * 0.47f, w * 0.82f, h * 0.50f, w * 0.77f, h * 0.54f)
            lineTo(w * 0.30f, h * 0.81f)
            cubicTo(w * 0.17f, h * 0.89f, w * 0.03f, h * 0.80f, w * 0.09f, h * 0.67f)
            cubicTo(w * 0.12f, h * 0.61f, w * 0.17f, h * 0.59f, w * 0.23f, h * 0.56f)
        }
        drawPath(
            path = ribbon,
            color = Color.White,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = size.minDimension * 0.095f,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        )
    }
}
