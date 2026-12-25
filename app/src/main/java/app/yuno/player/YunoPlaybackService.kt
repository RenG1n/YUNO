// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.player

import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.yuno.data.YunoLibraryStore
import app.yuno.data.YunoPlaybackPreferences
import app.yuno.vpn.YunoProxyRouting
import app.yuno.vpn.YunoHttpClient

/** Build the same VPN-aware OkHttp-backed data source used by the playback service. */
@OptIn(UnstableApi::class)
internal fun createYunoMediaDataSourceFactory(userAgent: String): OkHttpDataSource.Factory =
    OkHttpDataSource.Factory(YunoHttpClient.client).setUserAgent(userAgent)

/**
 * Owns playback separately from the Compose screen. MediaSessionService
 * publishes the Android media notification and system playback controls.
 */
class YunoPlaybackService : MediaSessionService() {
    private var playbackPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private lateinit var libraryStore: YunoLibraryStore

    private val systemPlaybackReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SHUTDOWN -> {
                    playbackPlayer?.pause()
                    savePlaybackProgress()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    // The Activity may already be stopped before the screen locks.
                    // Handle this in the service so the preference works even when
                    // the user first backgrounds YUNO and locks the phone later.
                    if (YunoPlaybackDeparturePolicy.shouldPause(
                            isInteractive = false,
                            stopWhenAppLeaves = YunoPlaybackPreferences(applicationContext).stopWhenAppLeaves(),
                            keepPlayingWithScreenOff = YunoPlaybackPreferences(applicationContext).keepPlayingWithScreenOff()
                        )
                    ) {
                        playbackPlayer?.pause()
                        savePlaybackProgress()
                    }
                }
            }
        }
    }

    private val progressListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Persist immediately on pause, audio-focus loss, or noisy-output events.
            if (!playWhenReady) savePlaybackProgress()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) savePlaybackProgress()
        }
    }

    private val progressHandler = Handler(Looper.getMainLooper())
    private val routeChangeListener: () -> Unit = {
        progressHandler.post { restartPlaybackAfterRouteChange() }
    }

    private val saveProgressRunnable = object : Runnable {
        override fun run() {
            savePlaybackProgress()
            progressHandler.postDelayed(this, PROGRESS_SAVE_INTERVAL_MS)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        libraryStore = YunoLibraryStore(applicationContext)
        val playbackIntentFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SHUTDOWN)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        registerReceiver(systemPlaybackReceiver, playbackIntentFilter)

        val httpDataSourceFactory = createYunoMediaDataSourceFactory(USER_AGENT)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val player = ExoPlayer.Builder(this, mediaSourceFactory)
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
            repeatMode = Player.REPEAT_MODE_OFF
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            // Keep streaming alive while the screen is off. MediaSessionService
            // supplies the foreground lifecycle; ExoPlayer owns the wake lock.
            setWakeMode(C.WAKE_MODE_NETWORK)
        }
        player.addListener(progressListener)
        playbackPlayer = player
        mediaSession = MediaSession.Builder(this, player)
            .setId(SESSION_ID)
            .build()

        YunoProxyRouting.addRouteListener(routeChangeListener)
        progressHandler.postDelayed(saveProgressRunnable, PROGRESS_SAVE_INTERVAL_MS)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PAUSE_FROM_ACTIVITY) {
            playbackPlayer?.pause()
            savePlaybackProgress()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = playbackPlayer
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            savePlaybackProgress()
            stopSelf()
        }
    }

    /**
     * Restart the active item at its saved position after a proxy route switch.
     * This prevents a cancelled direct OkHttp request from leaving playback in
     * an error state after YUNO-only mode becomes active (or is disconnected).
     */
    private fun restartPlaybackAfterRouteChange() {
        val player = playbackPlayer ?: return
        val item = player.currentMediaItem ?: return
        if (player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) return

        val position = player.currentPosition.coerceAtLeast(0L)
        val shouldResume = player.playWhenReady
        savePlaybackProgress()
        player.setMediaItem(item, position)
        player.prepare()
        if (shouldResume) player.play() else player.pause()
    }

    private fun savePlaybackProgress() {
        val player = playbackPlayer ?: return
        val videoId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
        val position = player.currentPosition.coerceAtLeast(0L)
        val duration = player.duration.takeIf { it > 0L } ?: 0L
        if (position > 0L && duration > 0L) {
            libraryStore.saveWatchProgress(videoId, position, duration)
        }
    }

    override fun onDestroy() {
        YunoProxyRouting.removeRouteListener(routeChangeListener)
        runCatching { unregisterReceiver(systemPlaybackReceiver) }
        progressHandler.removeCallbacks(saveProgressRunnable)
        savePlaybackProgress()
        mediaSession?.release()
        mediaSession = null
        playbackPlayer?.removeListener(progressListener)
        playbackPlayer?.release()
        playbackPlayer = null
        super.onDestroy()
    }

    companion object {
        fun pauseFromActivity(context: Context) {
            val intent = Intent(context, YunoPlaybackService::class.java)
                .setAction(ACTION_PAUSE_FROM_ACTIVITY)
            context.startService(intent)
        }

        private const val ACTION_PAUSE_FROM_ACTIVITY = "app.yuno.action.PAUSE_FROM_ACTIVITY"
        const val SESSION_ID = "yuno-playback"
        const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
