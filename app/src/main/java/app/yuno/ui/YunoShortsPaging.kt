// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.model.Video

/** Ignore a resolved stream if the user has already selected another Shorts item. */
internal fun shouldApplyShortsPlaybackResult(
    requestedVideoId: String,
    activeVideoId: String?
): Boolean = requestedVideoId == activeVideoId

/** Keep Shorts flagged by the extractor, plus 1–180 second results from a Shorts-only query. */
internal fun mergeShortsPage(existing: List<Video>, incoming: List<Video>): List<Video> {
    val knownIds = existing.mapTo(mutableSetOf()) { it.id }
    val additions = incoming.filter { video ->
        val duration = video.durationSeconds ?: 0L
        val looksLikeShort = video.isShortForm || duration in 1L..180L
        looksLikeShort && knownIds.add(video.id)
    }
    return if (additions.isEmpty()) existing else existing + additions
}

/**
 * Preserve continuation cursors already consumed while scanning the initial Shorts feed.
 * This state is persisted with the feed and prevents loops after process recreation.
 */
internal fun mergeShortsSeenPageCursors(
    existing: Set<ExtractorPageCursor>,
    newlyVisited: Set<ExtractorPageCursor>
): Set<ExtractorPageCursor> = existing + newlyVisited

/** Stop pagination when an extractor repeats the same continuation cursor. */
internal fun nextShortsPageCursor(
    current: ExtractorPageCursor?,
    candidate: ExtractorPageCursor?,
    visited: Set<ExtractorPageCursor> = emptySet()
): ExtractorPageCursor? = candidate?.takeUnless { it == current || it in visited }

/** True only when the clip being disposed is the one handed to the in-app mini-player. */
internal fun shouldKeepShortsPlaybackInMiniPlayer(
    requestedVideoId: String,
    miniPlayerVideoId: String?
): Boolean = requestedVideoId == miniPlayerVideoId

/** Clear the shared player only when Shorts is not handing it to another surface. */
internal fun shouldClearShortsPlaybackOnDispose(
    requestedVideoId: String?,
    miniPlayerVideoId: String?,
    handingOffToWatchScreen: Boolean
): Boolean = !requestedVideoId.isNullOrBlank() &&
    !shouldKeepShortsPlaybackInMiniPlayer(requestedVideoId, miniPlayerVideoId) &&
    !handingOffToWatchScreen
