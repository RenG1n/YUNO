// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.model.Video

/** Keep only short-form items and preserve the first occurrence of each video ID. */
/** Ignore a resolved stream if the user has already selected another Shorts item. */
internal fun shouldApplyShortsPlaybackResult(
    requestedVideoId: String,
    activeVideoId: String?
): Boolean = requestedVideoId == activeVideoId

internal fun mergeShortsPage(existing: List<Video>, incoming: List<Video>): List<Video> {
    val knownIds = existing.mapTo(mutableSetOf()) { it.id }
    val additions = incoming.filter { video ->
        video.isShortForm && knownIds.add(video.id)
    }
    return if (additions.isEmpty()) existing else existing + additions
}

/** Stop pagination when an extractor repeats the same continuation cursor. */
internal fun nextShortsPageCursor(
    current: ExtractorPageCursor?,
    candidate: ExtractorPageCursor?,
    visited: Set<ExtractorPageCursor> = emptySet()
): ExtractorPageCursor? = candidate?.takeUnless { it == current || it in visited }
