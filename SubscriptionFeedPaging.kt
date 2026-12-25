// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import app.yuno.data.model.ChannelSubscription
import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.model.Video

/** Merge channel pages without duplicates and keep the combined feed newest-first. */
internal fun mergeSubscriptionFeed(existing: List<Video>, incoming: List<Video>): List<Video> {
    val seen = HashSet<String>(existing.size + incoming.size)
    val merged = ArrayList<Video>(existing.size + incoming.size)
    (existing.asSequence() + incoming.asSequence()).forEach { video ->
        if (seen.add(video.id)) merged += video
    }
    return merged.sortedWith(
        compareByDescending<Video> { it.uploadTimestampMs ?: Long.MIN_VALUE }
            .thenByDescending { it.viewCount ?: 0L }
    )
}

/** Pick the next channel with a continuation cursor, rotating fairly between subscriptions. */
internal fun nextSubscriptionIndex(
    subscriptions: List<ChannelSubscription>,
    cursorUrls: Set<String>,
    startIndex: Int
): Int? {
    if (subscriptions.isEmpty() || cursorUrls.isEmpty()) return null
    val start = startIndex.coerceAtLeast(0) % subscriptions.size
    for (offset in subscriptions.indices) {
        val index = (start + offset) % subscriptions.size
        if (subscriptions[index].url in cursorUrls) return index
    }
    return null
}
