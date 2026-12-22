// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.player

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.yuno.data.YunoLibraryStore

/**
 * Owns playback separately from the Compose screen. MediaSessionService
 * publishes the Android media notification and system playback controls.
 */
class YunoPlaybackService : MediaSessionService() {
    private var playbackPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private lateinit var libraryStore: YunoLibraryStore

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
    private val saveProgressRunnable = object : Runnable {
        override fun run() {
            savePlaybackProgress()
            progressHandler.postDelayed(this, PROGRESS_SAVE_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        libraryStore = YunoLibraryStore(applicationContext)

        val player = ExoPlayer.Builder(this)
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

        progressHandler.postDelayed(saveProgressRunnable, PROGRESS_SAVE_INTERVAL_MS)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = playbackPlayer
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            savePlaybackProgress()
            stopSelf()
        }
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
        progressHandler.removeCallbacks(saveProgressRunnable)
        savePlaybackProgress()
        mediaSession?.release()
        mediaSession = null
        playbackPlayer?.removeListener(progressListener)
        playbackPlayer?.release()
        playbackPlayer = null
        super.onDestroy()
    }

    private companion object {
        const val SESSION_ID = "yuno-playback"
        const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
    }
}
