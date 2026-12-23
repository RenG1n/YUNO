// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import app.yuno.data.model.ChannelSubscription
import app.yuno.data.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YunoSubscriptionFeedTest {
    @Test
    fun mergesPagesWithoutDuplicateVideoIds() {
        val first = video("first", uploadedAt = 300L)
        val duplicate = video("duplicate", uploadedAt = 200L)
        val incomingDuplicate = video("duplicate", uploadedAt = 250L)
        val newest = video("newest", uploadedAt = 400L)

        val merged = mergeSubscriptionFeed(
            existing = listOf(first, duplicate),
            incoming = listOf(incomingDuplicate, newest)
        )

        assertEquals(listOf("newest", "first", "duplicate"), merged.map { it.id })
        // Existing entries win for a duplicate id; later pages cannot replace
        // metadata already shown for the same video.
        assertEquals(200L, merged.last().uploadTimestampMs)
    }

    @Test
    fun sortsUnknownUploadDatesAfterKnownDates() {
        val merged = mergeSubscriptionFeed(
            existing = listOf(video("unknown", uploadedAt = null)),
            incoming = listOf(video("older", uploadedAt = 100L), video("newer", uploadedAt = 200L))
        )

        assertEquals(listOf("newer", "older", "unknown"), merged.map { it.id })
    }

    @Test
    fun roundRobinChoosesNextChannelWithMorePages() {
        val channels = listOf(
            ChannelSubscription("https://youtube.com/@one", "One"),
            ChannelSubscription("https://youtube.com/@two", "Two"),
            ChannelSubscription("https://youtube.com/@three", "Three")
        )

        assertEquals(2, nextSubscriptionIndex(channels, setOf(channels[0].url, channels[2].url), 1))
        assertEquals(0, nextSubscriptionIndex(channels, setOf(channels[0].url, channels[2].url), 0))
        assertNull(nextSubscriptionIndex(channels, emptySet(), 0))
    }

    private fun video(id: String, uploadedAt: Long?): Video = Video(
        id = id,
        title = "Video $id",
        channelName = "Channel",
        thumbnailUrl = null,
        durationSeconds = null,
        viewCount = null,
        channelUrl = "https://youtube.com/@channel",
        uploadTimestampMs = uploadedAt
    )
}
