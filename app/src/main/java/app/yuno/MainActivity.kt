// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import app.yuno.ui.YunoChannelScreen
import app.yuno.ui.YunoSearchScreen
import app.yuno.ui.YunoShortsScreen
import app.yuno.ui.YunoSubscriptionsScreen
import app.yuno.ui.YunoWatchScreen
import app.yuno.ui.YunoVpnScreen
import app.yuno.ui.YunoVisual
import app.yuno.ui.LocalYunoLiquidGlassEnabled
import app.yuno.ui.YunoSettingsScreen
import app.yuno.ui.yunoGlass
import app.yuno.ui.LocalYunoSky
import com.skydoves.cloudy.rememberSky
import com.skydoves.cloudy.sky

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
    val yunoSky = rememberSky()
    val sharedMediaPlayer = app.yuno.player.rememberYunoMediaController()
    val libraryStore = remember(context) { YunoLibraryStore(context) }
    val subscriptionStore = remember(context) { YunoSubscriptionStore(context) }
    val proxyConfigStore = remember(context) { ProxyConfigStore(context) }
    val vpnRoutingStore = remember(context) { VpnRoutingStore(context) }
    var subscriptions by remember(subscriptionStore) { mutableStateOf(subscriptionStore.all()) }
    var history by remember(libraryStore) { mutableStateOf(libraryStore.history()) }
    var saved by remember(libraryStore) { mutableStateOf(libraryStore.saved()) }
    var destination by remember { mutableStateOf(YunoDestination.HOME) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedVideo by remember { mutableStateOf<Video?>(null) }
    var miniPlayerVideo by remember { mutableStateOf<Video?>(null) }
    var selectedChannel by remember { mutableStateOf<ChannelSubscription?>(null) }
    var channelReturnVideo by remember { mutableStateOf<Video?>(null) }
    val settings = remember(context) { context.getSharedPreferences("yuno_settings", android.content.Context.MODE_PRIVATE) }
    var liquidGlassEnabled by remember(settings) { mutableStateOf(settings.getBoolean("liquid_glass_enabled", true)) }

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
        LocalYunoSky provides yunoSky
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
            Box(modifier = Modifier.fillMaxSize().sky(yunoSky)) {
            Scaffold(
                containerColor = YunoBackground,
                bottomBar = {
                    if (destination != YunoDestination.SEARCH && destination != YunoDestination.SHORTS) {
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
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .yunoGlass(RoundedCornerShape(100.dp))
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    val items = listOf(
                                        YunoDestination.HOME to Icons.Filled.Home,
                                        YunoDestination.SHORTS to Icons.Filled.Bolt,
                                        YunoDestination.SUBSCRIPTIONS to Icons.Filled.Subscriptions,
                                        YunoDestination.PROFILE to Icons.Filled.AccountCircle,
                                        YunoDestination.SETTINGS to Icons.Filled.Settings
                                    )
                                    items.forEach { (item, icon) ->
                                        val selected = destination == item
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(26.dp))
                                                .clickable { destination = item }
                                                .padding(horizontal = 1.dp, vertical = 2.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 66.dp, height = 58.dp)
                                                    .clip(RoundedCornerShape(30.dp))
                                                    .background(
                                                        if (selected) Color(0x665D536B)
                                                        else Color.Transparent
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    icon,
                                                    contentDescription = item.label,
                                                    tint = if (selected) Color.White else YunoVisual.Text,
                                                    modifier = Modifier.size(34.dp)
                                                )
                                            }
                                            Text(
                                                text = when (item) {
                                                    YunoDestination.HOME -> "Главная"
                                                    YunoDestination.SHORTS -> "Shorts"
                                                    YunoDestination.SUBSCRIPTIONS -> "Подписки"
                                                    YunoDestination.PROFILE -> "Вы"
                                                    YunoDestination.SETTINGS -> "Мод"
                                                    else -> item.label
                                                },
                                                color = if (selected) Color.White else YunoVisual.Text,
                                                fontSize = 12.sp,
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
                            onSettingsClick = { destination = YunoDestination.SETTINGS }
                        )
                    }
                    when (destination) {
                        YunoDestination.HOME -> YunoDiscoverScreen(
                            history = history,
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
            }
        }
    }
    }
}

@androidx.compose.runtime.Composable
private fun YunoTopBar(onSearchClick: () -> Unit, onSettingsClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).yunoGlass(RoundedCornerShape(18.dp)).padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
                    .background(YunoVisual.accentBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
            }
            Spacer(Modifier.width(10.dp))
            Text("YUNO", fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onSettingsClick) {
                Icon(Icons.Filled.Settings, contentDescription = "Настройки")
            }
            IconButton(onClick = onSearchClick) {
                Icon(Icons.Filled.Search, contentDescription = "Поиск")
            }
        }
    }
}
