// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data

import org.junit.Assert.assertEquals
import org.junit.Test

class YunoShortsPersistenceTest {
    @Test
    fun nullableCursorString_returnsNullForMissingOrJsonNullValues() {
        assertEquals(null, nullableCursorString(hasKey = false, isNull = false, value = "token"))
        assertEquals(null, nullableCursorString(hasKey = true, isNull = true, value = "null"))
    }

    @Test
    fun nullableCursorString_rejectsBlankValues() {
        assertEquals(null, nullableCursorString(hasKey = true, isNull = false, value = ""))
        assertEquals(null, nullableCursorString(hasKey = true, isNull = false, value = "   "))
    }

    @Test
    fun nullableCursorString_preservesActualCursorValue() {
        assertEquals("cursor-123", nullableCursorString(hasKey = true, isNull = false, value = "cursor-123"))
    }

    @Test
    fun windowStart_keepsCurrentClipInsideBoundedSnapshot() {
        val videos = (0 until 120).toList()
        val currentPage = 83
        val start = shortsFeedWindowStart(videos.size, currentPage, 60)
        val saved = videos.drop(start).take(60)
        val restoredPage = currentPage - start

        assertEquals(60, saved.size)
        assertEquals(83, saved[restoredPage])
    }

    @Test
    fun windowStart_keepsBeginningWhenCurrentClipIsNearStart() {
        assertEquals(0, shortsFeedWindowStart(120, 8, 60))
    }

    @Test
    fun windowStart_keepsLastWindowWhenCurrentClipIsAtEnd() {
        assertEquals(60, shortsFeedWindowStart(120, 119, 60))
    }

    @Test
    fun windowStart_doesNotShiftShorterFeeds() {
        assertEquals(0, shortsFeedWindowStart(24, 18, 60))
    }

    @Test
    fun windowStart_handlesEmptyFeedAndInvalidLimit() {
        assertEquals(0, shortsFeedWindowStart(0, 0, 60))
        assertEquals(0, shortsFeedWindowStart(120, 80, 0))
    }
}
