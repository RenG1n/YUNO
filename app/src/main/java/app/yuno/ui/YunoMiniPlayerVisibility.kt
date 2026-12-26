// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

/**
 * Keeps the in-app mini-player off immersive destinations and prevents stale player UI.
 */
internal fun shouldShowMiniPlayer(
    destination: String,
    miniPlayerVideoId: String?,
    currentMediaId: String?
): Boolean {
    if (destination == "SEARCH" || destination == "SHORTS") return false
    if (miniPlayerVideoId.isNullOrBlank()) return false
    return currentMediaId == miniPlayerVideoId
}


/** Shows primary navigation except on search. */
internal fun shouldShowBottomNavigation(destination: String): Boolean =
    destination != "SEARCH"
