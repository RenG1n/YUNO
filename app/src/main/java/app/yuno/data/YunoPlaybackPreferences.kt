// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data

import android.content.Context

/** Stores lightweight playback preferences on this device. */
class YunoPlaybackPreferences(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("yuno_playback_preferences_v1", Context.MODE_PRIVATE)

    fun autoPlayNext(): Boolean = preferences.getBoolean(KEY_AUTO_PLAY_NEXT, false)

    fun stopWhenAppLeaves(): Boolean = preferences.getBoolean(KEY_STOP_WHEN_APP_LEAVES, true)
    fun setStopWhenAppLeaves(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_STOP_WHEN_APP_LEAVES, enabled).apply()
    }

    fun keepPlayingWithScreenOff(): Boolean =
        preferences.getBoolean(KEY_KEEP_PLAYING_SCREEN_OFF, false)
    fun setKeepPlayingWithScreenOff(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_KEEP_PLAYING_SCREEN_OFF, enabled).apply()
    }

    fun setAutoPlayNext(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_AUTO_PLAY_NEXT, enabled).apply()
    }

    private companion object {
        const val KEY_AUTO_PLAY_NEXT = "auto_play_next"
        const val KEY_STOP_WHEN_APP_LEAVES = "stop_when_app_leaves"
        const val KEY_KEEP_PLAYING_SCREEN_OFF = "keep_playing_screen_off"
    }
}
