// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.player

/**
 * Decides whether the playback service should pause when the Activity stops.
 *
 * The screen-off preference intentionally takes precedence when the display is
 * not interactive, so locking the phone can be allowed independently of the
 * regular app-background preference.
 */
internal object YunoPlaybackDeparturePolicy {
    fun shouldPause(
        isInteractive: Boolean,
        stopWhenAppLeaves: Boolean,
        keepPlayingWithScreenOff: Boolean
    ): Boolean = if (isInteractive) {
        stopWhenAppLeaves
    } else {
        !keepPlayingWithScreenOff
    }
}
