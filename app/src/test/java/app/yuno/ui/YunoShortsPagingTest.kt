// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoShortsPagingTest {
    @Test
    fun shouldKeepShortsPlaybackInMiniPlayer_onlyKeepsMatchingClip() {
        assertTrue(shouldKeepShortsPlaybackInMiniPlayer("clip-a", "clip-a"))
        assertFalse(shouldKeepShortsPlaybackInMiniPlayer("clip-a", "clip-b"))
        assertFalse(shouldKeepShortsPlaybackInMiniPlayer("clip-a", null))
    }

    @Test
    fun shouldApplyShortsPlaybackResult_rejectsResponseForPreviousClip() {
        assertFalse(shouldApplyShortsPlaybackResult("clip-a", "clip-b"))
        assertFalse(shouldApplyShortsPlaybackResult("clip-a", null))
        assertTrue(shouldApplyShortsPlaybackResult("clip-a", "clip-a"))
    }

    @Test
    fun mergeShortsPage_filtersRegularVideosAndDuplicateIds() {
        val existing = listOf(video("first", isShort = true))
        val incoming = listOf(
            video("first", title = "duplicate", isShort = true),
            video("regular", duration = 240L, isShort = false),
            video("second", isShort = true),
            video("third", isShort = true),
            video("short-by-duration", duration = 180L, isShort = false)
        )

        val merged = mergeShortsPage(existing, incoming)

        assertEquals(listOf("first", "second", "third", "short-by-duration"), merged.map { it.id })
        assertEquals("first", merged.first().title)
    }

    @Test
    fun mergeShortsPage_keepsExistingListWhenNoShortsAreAdded() {
        val existing = listOf(video("first", isShort = true))

        val merged = mergeShortsPage(
            existing,
            listOf(video("first", isShort = true), video("regular", duration = 240L, isShort = false))
        )

        assertEquals(existing, merged)
    }

    @Test
    fun nextShortsPageCursor_rejectsRepeatedContinuation() {
        val current = cursor("page-2")

        assertNull(nextShortsPageCursor(current, cursor("page-2")))
    }

    @Test
    fun nextShortsPageCursor_rejectsEarlierCursorInContinuationCycle() {
        val current = cursor("page-3")
        val earlier = cursor("page-1")

        assertNull(nextShortsPageCursor(current, earlier, visited = setOf(earlier, cursor("page-2"))))
    }

    @Test
    fun initialScanCursors_arePreservedForRestoredPagination() {
        val scanned = setOf(cursor("page-1"), cursor("page-2"))
        val restoredSeen = mergeShortsSeenPageCursors(emptySet(), scanned)

        assertEquals(scanned, restoredSeen)
        assertNull(
            nextShortsPageCursor(
                current = cursor("page-3"),
                candidate = cursor("page-1"),
                visited = restoredSeen
            )
        )
    }

    @Test
    fun nextShortsPageCursor_acceptsNewContinuationAndNull() {
        val current = cursor("page-2")
        val next = cursor("page-3")

        assertEquals(next, nextShortsPageCursor(current, next))
        assertNull(nextShortsPageCursor(current, null))
    }

    @Test
    fun shouldClearShortsPlaybackOnDispose_clearsOnlyWhenNoHandoffExists() {
        assertTrue(
            shouldClearShortsPlaybackOnDispose(
                requestedVideoId = "clip-a",
                miniPlayerVideoId = null,
                handingOffToWatchScreen = false
            )
        )
        assertFalse(
            shouldClearShortsPlaybackOnDispose(
                requestedVideoId = "clip-a",
                miniPlayerVideoId = "clip-a",
                handingOffToWatchScreen = false
            )
        )
        assertFalse(
            shouldClearShortsPlaybackOnDispose(
                requestedVideoId = "clip-a",
                miniPlayerVideoId = null,
                handingOffToWatchScreen = true
            )
        )
    }

    @Test
    fun shouldClearShortsPlaybackOnDispose_rejectsMissingVideoId() {
        assertFalse(
            shouldClearShortsPlaybackOnDispose(
                requestedVideoId = null,
                miniPlayerVideoId = null,
                handingOffToWatchScreen = false
            )
        )
        assertFalse(
            shouldClearShortsPlaybackOnDispose(
                requestedVideoId = " ",
                miniPlayerVideoId = null,
                handingOffToWatchScreen = false
            )
        )
    }

    private fun video(
        id: String,
        title: String = id,
        duration: Long = 20L,
        isShort: Boolean
    ) = Video(
        id = id,
        title = title,
        channelName = "Channel",
        thumbnailUrl = null,
        durationSeconds = duration,
        viewCount = null,
        isShortForm = isShort
    )

    private fun cursor(id: String) = ExtractorPageCursor(
        url = "https://www.youtube.com/results?continuation=" + id,
        id = id,
        ids = null,
        cookies = null,
        bodyBase64 = null
    )
}
