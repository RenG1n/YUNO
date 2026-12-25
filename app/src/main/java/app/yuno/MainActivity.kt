// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import app.yuno.data.YunoLibraryStore
import app.yuno.data.YunoSearchHistoryStore
import app.yuno.data.YunoPlaybackPreferences
import app.yuno.data.YunoSubscriptionStore
import app.yuno.vpn.ProxyConfigStore
import app.yuno.vpn.VpnRoutingStore
import app.yuno.vpn.XrayConfigBuilder
import app.yuno.vpn.YunoLocalProxyService
import app.yuno.vpn.YunoVpnService
import app.yuno.vpn.YunoAutoConnectPolicy
import app.yuno.vpn.YunoXrayRuntime
import androidx.core.content.ContextCompat
import app.yuno.data.model.Video
import app.yuno.data.model.ChannelSubscription
import app.yuno.ui.YunoEmptyScreen
import app.yuno.ui.YunoDiscoverScreen
import app.yuno.ui.YunoLibraryScreen
import app.yuno.ui.YunoChannelScreen
import app.yuno.ui.YunoSearchScreen
import app.yuno.ui.YunoShortsScreen
import app.yuno.ui.YunoSubscriptionsScreen
import app.yuno.ui.YunoWatchScreen
import app.yuno.ui.YunoMiniPlayer
import app.yuno.ui.shouldShowMiniPlayer
import app.yuno.ui.YunoStartupSplash
import app.yuno.ui.YunoVpnScreen
import app.yuno.ui.YunoVisual
import app.yuno.ui.LocalYunoLiquidGlassEnabled
import app.yuno.ui.yunoGlass
import app.yuno.player.rememberYunoMediaController

private val YunoRed = YunoVisual.AccentDeep
private val YunoPink = YunoVisual.Accent
private val YunoBackground = YunoVisual.Background
private val YunoSurface = YunoVisual.Surface

private enum class YunoDestination(val label: String) {
    HOME("Главная"),
    SHORTS("Shorts"),
    SUBSCRIPTIONS("Подписки"),
    PROFILE("Вы"),
    SETTINGS("Настройки"),
    SEARCH("Поиск"),
    VPN("VPN")
}

class MainActivity : ComponentActivity() {
    var isInPipMode by mutableStateOf(false)
        private set
    var pendingSharedUrl by mutableStateOf<String?>(null)
        private set
    var pendingSharedConfig by mutableStateOf<String?>(null)
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(13, 13, 17)
        window.navigationBarColor = android.graphics.Color.rgb(13, 13, 17)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        pendingSharedUrl = extractYouTubeUrl(intent)
        pendingSharedConfig = if (pendingSharedUrl == null) extractVpnImportText(intent) else null
        setContent {
            YunoApp(
                isInPictureInPictureMode = isInPipMode,
                sharedUrl = pendingSharedUrl,
                onSharedUrlConsumed = { pendingSharedUrl = null },
                sharedImportText = pendingSharedConfig,
                onSharedImportConsumed = { pendingSharedConfig = null }
            )
        }
    }

    override fun onStop() {
        if (!isInPipMode) {
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            val preferences = YunoPlaybackPreferences(this)
            if (app.yuno.player.YunoPlaybackDeparturePolicy.shouldPause(
                    isInteractive = powerManager.isInteractive,
                    stopWhenAppLeaves = preferences.stopWhenAppLeaves(),
                    keepPlayingWithScreenOff = preferences.keepPlayingWithScreenOff()
                )
            ) {
                app.yuno.player.YunoPlaybackService.pauseFromActivity(this)
            }
        }
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingSharedUrl = extractYouTubeUrl(intent)
        pendingSharedConfig = if (pendingSharedUrl == null) extractVpnImportText(intent) else null
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }
}

@androidx.compose.runtime.Composable
private fun YunoApp(
    isInPictureInPictureMode: Boolean,
    sharedUrl: String?,
    onSharedUrlConsumed: () -> Unit,
    sharedImportText: String?,
    onSharedImportConsumed: () -> Unit
) {
    val context = LocalContext.current
    val mediaController = rememberYunoMediaController()
    val libraryStore = remember(context) { YunoLibraryStore(context) }
    val searchHistoryStore = remember(context) { YunoSearchHistoryStore(context) }
    val playbackPreferences = remember(context) { YunoPlaybackPreferences(context) }
    val subscriptionStore = remember(context) { YunoSubscriptionStore(context) }
    val proxyConfigStore = remember(context) { ProxyConfigStore(context) }
    val vpnRoutingStore = remember(context) { VpnRoutingStore(context) }
    var subscriptions by remember(subscriptionStore) { mutableStateOf(subscriptionStore.all()) }
    var history by remember(libraryStore) { mutableStateOf(libraryStore.history()) }
    var saved by remember(libraryStore) { mutableStateOf(libraryStore.saved()) }
    var recentSearches by remember(searchHistoryStore) { mutableStateOf(searchHistoryStore.all()) }
    var autoPlayNext by remember(playbackPreferences) { mutableStateOf(playbackPreferences.autoPlayNext()) }
    var stopWhenAppLeaves by remember(playbackPreferences) { mutableStateOf(playbackPreferences.stopWhenAppLeaves()) }
    var keepPlayingWithScreenOff by remember(playbackPreferences) { mutableStateOf(playbackPreferences.keepPlayingWithScreenOff()) }
    var liquidGlassEnabled by remember(playbackPreferences) { mutableStateOf(playbackPreferences.liquidGlassEnabled()) }
    var homeFeedReady by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        val connectionPreferences = context.getSharedPreferences(
            "yuno_connection_preferences",
            android.content.Context.MODE_PRIVATE
        )
        if (!connectionPreferences.getBoolean("auto_connect_on_launch", false)) {
            return@LaunchedEffect
        }

        val statePreferences = context.getSharedPreferences(
            YunoVpnService.STATE_PREFS,
            android.content.Context.MODE_PRIVATE
        )
        val currentState = statePreferences.getString(
            YunoVpnService.KEY_STATE,
            YunoVpnService.STATE_DISCONNECTED
        )
        val xrayRunning = YunoXrayRuntime.isRunning()
        if (!YunoAutoConnectPolicy.shouldAutoConnect(
                enabled = true,
                routingMode = vpnRoutingStore.mode(),
                currentState = currentState,
                xrayRunning = xrayRunning
            )
        ) {
            return@LaunchedEffect
        }

        val selectedId = connectionPreferences.getString("selected_config_id", null)
            ?.takeIf { it.isNotBlank() }
            ?: return@LaunchedEffect
        val selectedConfig = proxyConfigStore.all()
            .firstOrNull { it.id == selectedId }
            ?: return@LaunchedEffect
        val localConfig = runCatching {
            XrayConfigBuilder.buildLocalProxy(selectedConfig)
        }.getOrElse {
            return@LaunchedEffect
        }

        val serviceIntent = Intent(context, YunoLocalProxyService::class.java).apply {
            action = YunoLocalProxyService.ACTION_START
            putExtra(YunoLocalProxyService.EXTRA_CONFIG_JSON, localConfig)
            putExtra(YunoLocalProxyService.EXTRA_PROFILE_ID, selectedConfig.id)
            putExtra(YunoLocalProxyService.EXTRA_PROFILE_NAME, selectedConfig.name)
            putExtra(
                YunoLocalProxyService.EXTRA_LOCAL_PROXY_PORT,
                XrayConfigBuilder.LOCAL_PROXY_PORT
            )
        }
        runCatching {
            ContextCompat.startForegroundService(context, serviceIntent)
        }
    }
    val destinationSaver = remember {
        Saver<YunoDestination, String>(
            save = { it.name },
            restore = { saved -> runCatching { YunoDestination.valueOf(saved) }.getOrDefault(YunoDestination.HOME) }
        )
    }
    val videoSaver = remember {
        Saver<Video?, Bundle>(
            save = { video ->
                Bundle().apply {
                    video?.let {
                        putString("id", it.id)
                        putString("title", it.title)
                        putString("channelName", it.channelName)
                        putString("thumbnailUrl", it.thumbnailUrl)
                        putLong("durationSeconds", it.durationSeconds ?: Long.MIN_VALUE)
                        putLong("viewCount", it.viewCount ?: Long.MIN_VALUE)
                        putString("streamUrl", it.streamUrl)
                        putString("channelUrl", it.channelUrl)
                        putString("channelAvatarUrl", it.channelAvatarUrl)
                        putLong("uploadTimestampMs", it.uploadTimestampMs ?: Long.MIN_VALUE)
                        putString("uploadDateText", it.uploadDateText)
                        putBoolean("isShortForm", it.isShortForm)
                        putString("description", it.description)
                        putLong("likeCount", it.likeCount ?: Long.MIN_VALUE)
                        putLong("uploaderSubscriberCount", it.uploaderSubscriberCount ?: Long.MIN_VALUE)
                        putBoolean("uploaderVerified", it.uploaderVerified)
                    }
                }
            },
            restore = { state ->
                val id = state.getString("id")
                if (id.isNullOrBlank()) null else Video(
                    id = id,
                    title = state.getString("title").orEmpty(),
                    channelName = state.getString("channelName").orEmpty(),
                    thumbnailUrl = state.getString("thumbnailUrl"),
                    durationSeconds = state.getLong("durationSeconds").takeUnless { it == Long.MIN_VALUE },
                    viewCount = state.getLong("viewCount").takeUnless { it == Long.MIN_VALUE },
                    streamUrl = state.getString("streamUrl"),
                    channelUrl = state.getString("channelUrl"),
                    channelAvatarUrl = state.getString("channelAvatarUrl"),
                    uploadTimestampMs = state.getLong("uploadTimestampMs").takeUnless { it == Long.MIN_VALUE },
                    uploadDateText = state.getString("uploadDateText"),
                    isShortForm = state.getBoolean("isShortForm"),
                    description = state.getString("description"),
                    likeCount = state.getLong("likeCount").takeUnless { it == Long.MIN_VALUE },
                    uploaderSubscriberCount = state.getLong("uploaderSubscriberCount").takeUnless { it == Long.MIN_VALUE },
                    uploaderVerified = state.getBoolean("uploaderVerified")
                )
            }
        )
    }
    val channelSaver = remember {
        Saver<ChannelSubscription?, Bundle>(
            save = { channel ->
                Bundle().apply {
                    channel?.let {
                        putString("url", it.url)
                        putString("name", it.name)
                        putString("avatarUrl", it.avatarUrl)
                    }
                }
            },
            restore = { state ->
                val url = state.getString("url")
                val name = state.getString("name")
                if (url.isNullOrBlank() || name.isNullOrBlank()) null
                else ChannelSubscription(url, name, state.getString("avatarUrl"))
            }
        )
    }
    var destination by rememberSaveable(stateSaver = destinationSaver) { mutableStateOf(YunoDestination.HOME) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedVideo by rememberSaveable(stateSaver = videoSaver) { mutableStateOf<Video?>(null) }
    var miniPlayerVideo by rememberSaveable(stateSaver = videoSaver) { mutableStateOf<Video?>(null) }
    var selectedChannel by rememberSaveable(stateSaver = channelSaver) { mutableStateOf<ChannelSubscription?>(null) }
    var pendingVpnImportText by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = selectedVideo != null || selectedChannel != null || destination != YunoDestination.HOME) {
        when {
            selectedVideo != null -> selectedVideo = null
            selectedChannel != null -> selectedChannel = null
            else -> destination = YunoDestination.HOME
        }
    }

    androidx.compose.runtime.LaunchedEffect(sharedImportText) {
        sharedImportText?.takeIf { it.isNotBlank() }?.let { importText ->
            selectedVideo = null
            selectedChannel = null
            pendingVpnImportText = importText
            destination = YunoDestination.VPN
            onSharedImportConsumed()
        }
    }

    androidx.compose.runtime.LaunchedEffect(sharedUrl) {
        sharedUrl?.takeIf { it.isNotBlank() }?.let { url ->
            selectedVideo = null
            selectedChannel = null
            searchQuery = url
            destination = YunoDestination.SEARCH
            onSharedUrlConsumed()
        }
    }

    fun recordVideo(video: Video) {
        libraryStore.addToHistory(video)
        history = libraryStore.history()
    }

    fun openVideo(video: Video) {
        recordVideo(video)
        miniPlayerVideo = video
        selectedVideo = video
    }

    fun toggleSaved(video: Video) {
        libraryStore.toggleSaved(video)
        saved = libraryStore.saved()
    }

    fun recordSearch(query: String) {
        searchHistoryStore.add(query)
        recentSearches = searchHistoryStore.all()
    }

    fun clearRecentSearches() {
        searchHistoryStore.clear()
        recentSearches = emptyList()
    }

    fun setAutoPlayNext(enabled: Boolean) {
        playbackPreferences.setAutoPlayNext(enabled)
        autoPlayNext = enabled
    }

    fun toggleSubscription(video: Video) {
        if (subscriptionStore.contains(video.channelUrl)) {
            video.channelUrl?.let(subscriptionStore::unsubscribe)
        } else {
            subscriptionStore.subscribe(video)
        }
        subscriptions = subscriptionStore.all()
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = YunoRed,
            secondary = YunoPink,
            background = YunoBackground,
            surface = YunoSurface,
            onBackground = YunoVisual.Text,
            onSurface = YunoVisual.Text,
            onSurfaceVariant = YunoVisual.Muted
        )
    ) {
        CompositionLocalProvider(
            LocalYunoLiquidGlassEnabled provides liquidGlassEnabled,
            LocalContentColor provides YunoVisual.Text
        ) {
        Box(Modifier.fillMaxSize()) {
        if (selectedVideo != null) {
            val activeVideo = selectedVideo!!
            YunoWatchScreen(
                video = activeVideo,
                onBack = { selectedVideo = null },
                resumePositionMs = libraryStore.watchProgress(activeVideo.id)?.positionMs ?: 0L,
                onPlaybackProgress = { progressVideoId, positionMs, durationMs ->
                    libraryStore.saveWatchProgress(progressVideoId, positionMs, durationMs)
                },
                onVideoResolved = { resolved ->
                    libraryStore.updateVideoMetadata(resolved)
                    history = libraryStore.history()
                    saved = libraryStore.saved()
                },
                isSubscribed = { video -> subscriptionStore.contains(video.channelUrl) },
                onToggleSubscription = ::toggleSubscription,
                onShareVideo = { video ->
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=${video.id}")
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Поделиться видео"))
                },
                onChannelClick = { channelVideo ->
                    val url = channelVideo.channelUrl
                    if (!url.isNullOrBlank()) {
                        selectedChannel = ChannelSubscription(
                            url = url,
                            name = channelVideo.channelName.ifBlank { "Канал YouTube" },
                            avatarUrl = channelVideo.channelAvatarUrl
                        )
                        selectedVideo = null
                    }
                },
                autoPlayNext = autoPlayNext,
                onAutoPlayNextChange = ::setAutoPlayNext,
                onRelatedVideoClick = ::openVideo,
                inPictureInPictureMode = isInPictureInPictureMode,
                mediaPlayer = mediaController
            )
        } else if (selectedChannel != null) {
            val channel = selectedChannel!!
            YunoChannelScreen(
                channel = channel,
                subscribed = subscriptionStore.contains(channel.url),
                onBack = { selectedChannel = null },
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
            Scaffold(
                containerColor = if (liquidGlassEnabled) Color.Transparent else YunoBackground,
                bottomBar = {
                    if (destination != YunoDestination.SEARCH && destination != YunoDestination.SHORTS) {
                        NavigationBar(
                                modifier = if (liquidGlassEnabled) Modifier.yunoGlass(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) else Modifier,
                                containerColor = if (liquidGlassEnabled) Color.Transparent else YunoBackground,
                                tonalElevation = 0.dp
                            ) {
                                val items = listOf(
                                    YunoDestination.HOME to Icons.Filled.Home,
                                    YunoDestination.SHORTS to Icons.Filled.PlayArrow,
                                    YunoDestination.SUBSCRIPTIONS to Icons.Filled.Subscriptions,
                                    YunoDestination.PROFILE to Icons.Filled.AccountCircle,
                                    YunoDestination.VPN to Icons.Filled.Shield
                                )
                                items.forEach { (item, icon) ->
                                    NavigationBarItem(
                                        selected = destination == item,
                                        onClick = { destination = item },
                                        icon = {
                                            Icon(
                                                icon,
                                                contentDescription = item.label,
                                                modifier = Modifier.size(23.dp)
                                            )
                                        },
                                        label = {
                                            Text(
                                                item.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        },
                                        alwaysShowLabel = true,
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = YunoVisual.Accent,
                                            selectedTextColor = YunoVisual.Text,
                                            indicatorColor = YunoVisual.SurfaceRaised,
                                            unselectedIconColor = YunoVisual.Muted,
                                            unselectedTextColor = YunoVisual.Muted
                                        )
                                    )
                                }
                            }
                    }
                }
            ) { innerPadding ->
                Box(Modifier.fillMaxSize().padding(innerPadding)) {
                    Column(Modifier.fillMaxSize()) {
                    if (destination != YunoDestination.SEARCH && destination != YunoDestination.SHORTS) {
                        YunoTopBar(
                            onSearchClick = { destination = YunoDestination.SEARCH },
                            onSettingsClick = { destination = if (destination == YunoDestination.SETTINGS) YunoDestination.HOME else YunoDestination.SETTINGS }
                        )
                    }
                    when (destination) {
                        YunoDestination.HOME -> YunoDiscoverScreen(
                            history = history,
                            modifier = Modifier.weight(1f),
                            onInitialLoadComplete = { homeFeedReady = true },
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
                            recentQueries = recentSearches,
                            onRecentQueryClick = { searchQuery = it },
                            onClearRecentQueries = ::clearRecentSearches,
                            onSearchSucceeded = ::recordSearch,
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
                            modifier = Modifier.weight(1f),
                            onVideoSeen = { video ->
                                recordVideo(video)
                                miniPlayerVideo = video
                            },
                            onVideoClick = ::openVideo,
                            isSubscribed = { video -> subscriptionStore.contains(video.channelUrl) },
                            onToggleSubscription = ::toggleSubscription,
                            mediaPlayer = mediaController,
                            shouldKeepPlaybackInMiniPlayer = { video -> miniPlayerVideo?.id == video.id },
                            onChannelClick = { video ->
                                video.channelUrl?.let { url ->
                                    selectedChannel = ChannelSubscription(
                                        url = url,
                                        name = video.channelName.ifBlank { "Канал YouTube" },
                                        avatarUrl = video.channelAvatarUrl
                                    )
                                }
                            }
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
                        YunoDestination.VPN -> YunoVpnScreen(
                            store = proxyConfigStore,
                            routingStore = vpnRoutingStore,
                            initialImportText = pendingVpnImportText,
                            onInitialImportConsumed = { pendingVpnImportText = null },
                            modifier = Modifier.weight(1f)
                        )
                        YunoDestination.SETTINGS -> YunoModSettingsScreen(
                            autoPlayNext = autoPlayNext,
                            onAutoPlayNextChange = ::setAutoPlayNext,
                            stopWhenAppLeaves = stopWhenAppLeaves,
                            onStopWhenAppLeavesChange = { enabled ->
                                playbackPreferences.setStopWhenAppLeaves(enabled)
                                stopWhenAppLeaves = enabled
                            },
                            keepPlayingWithScreenOff = keepPlayingWithScreenOff,
                            onKeepPlayingWithScreenOffChange = { enabled ->
                                playbackPreferences.setKeepPlayingWithScreenOff(enabled)
                                keepPlayingWithScreenOff = enabled
                            },
                            liquidGlassEnabled = liquidGlassEnabled,
                            onLiquidGlassChange = { enabled ->
                                playbackPreferences.setLiquidGlassEnabled(enabled)
                                liquidGlassEnabled = enabled
                            },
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
                    val miniVideo = miniPlayerVideo
                    if (shouldShowMiniPlayer(
                            destination = destination.name,
                            miniPlayerVideoId = miniVideo?.id,
                            currentMediaId = mediaController?.currentMediaItem?.mediaId
                        )
                    ) {
                        val visibleMiniVideo = requireNotNull(miniVideo)
                        YunoMiniPlayer(
                            video = visibleMiniVideo,
                            player = mediaController,
                            onExpand = { selectedVideo = visibleMiniVideo },
                            onClose = {
                                runCatching { mediaController?.pause() }
                                runCatching { mediaController?.clearMediaItems() }
                                miniPlayerVideo = null
                            },
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    }
                }
            }
        }
        if (!homeFeedReady && destination == YunoDestination.HOME && selectedVideo == null) {
            YunoStartupSplash()
        }
        }
        }
    }
}

private fun extractSharedText(intent: Intent?): String? = when (intent?.action) {
    Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
    Intent.ACTION_VIEW -> intent.dataString
    else -> null
}

private fun extractVpnImportText(intent: Intent?): String? {
    val rawText = extractSharedText(intent)?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (extractYouTubeUrl(intent) != null) return null
    val firstDataLine = rawText.lineSequence()
        .map(String::trim)
        .firstOrNull { it.isNotBlank() && !it.startsWith("#") }
        ?: return null
    val isShareLink = listOf(
        "vless://", "vmess://", "ss://", "socks://", "socks5://",
        "trojan://", "hysteria2://", "hy2://", "happ://", "wireguard://"
    ).any { firstDataLine.startsWith(it, ignoreCase = true) }
    val isJson = rawText.startsWith("{") || rawText.startsWith("[")
    val isHttpsSubscription = firstDataLine.startsWith("https://", ignoreCase = true)
    val isBase64Subscription = !rawText.contains(Regex("\\s")) &&
        rawText.length >= 40 &&
        rawText.matches(Regex("[A-Za-z0-9+/_=-]+"))
    return rawText.takeIf { isShareLink || isJson || isHttpsSubscription || isBase64Subscription }
}

private fun extractYouTubeUrl(intent: Intent?): String? {
    if (intent == null) return null
    val rawText = extractSharedText(intent) ?: return null
    val match = Regex(
        """(?i)(?:https?://)?(?:www\.|m\.|music\.)?(?:youtube\.com|youtu\.be)/[^\s<>"']+"""
    ).find(rawText) ?: return null
    return match.value.trimEnd('.', ',', ';', ':', ')', ']', '}')
        .takeIf { it.isNotBlank() }
}

@androidx.compose.runtime.Composable
private fun YunoTopBar(onSearchClick: () -> Unit, onSettingsClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (LocalYunoLiquidGlassEnabled.current) Modifier.yunoGlass(RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)) else Modifier.background(YunoBackground))
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.yuno_brand_mark),
                contentDescription = "YUNO",
                modifier = Modifier.size(38.dp),
                contentScale = ContentScale.Fit
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "YUNO",
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.4).sp
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onSearchClick) {
                Icon(Icons.Filled.Search, contentDescription = "Поиск", modifier = Modifier.size(25.dp))
            }
            IconButton(onClick = onSettingsClick) {
                Icon(Icons.Filled.Settings, contentDescription = "Настройки", modifier = Modifier.size(25.dp))
            }
        }
    }
}
