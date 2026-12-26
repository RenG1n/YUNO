// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoPlayerStateTest {
    @Test
    fun completedSameItemIsNotPreparedAgainOnRecomposition() {
        assertFalse(shouldReplaceYunoMediaItem(sameItem = true, restartKey = 0))
    }

    @Test
    fun differentItemIsPrepared() {
        assertTrue(shouldReplaceYunoMediaItem(sameItem = false, restartKey = 0))
    }

    @Test
    fun explicitRetryReplacesTheSameItem() {
        assertTrue(shouldReplaceYunoMediaItem(sameItem = true, restartKey = 1))
    }
}
