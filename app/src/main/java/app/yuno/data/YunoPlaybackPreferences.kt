// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data

import android.content.Context

/** Stores lightweight playback preferences on this device. */
class YunoPlaybackPreferences(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("yuno_playback_preferences_v1", Context.MODE_PRIVATE)

    fun autoPlayNext(): Boolean = preferences.getBoolean(KEY_AUTO_PLAY_NEXT, false)

    fun setAutoPlayNext(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_AUTO_PLAY_NEXT, enabled).apply()
    }

    private companion object {
        const val KEY_AUTO_PLAY_NEXT = "auto_play_next"
    }
}
