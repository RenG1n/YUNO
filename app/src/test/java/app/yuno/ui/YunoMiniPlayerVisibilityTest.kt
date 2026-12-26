// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoMiniPlayerVisibilityTest {
    @Test
    fun bottomNavigationRemainsVisibleOnShortsButNotSearch() {
        assertTrue(shouldShowBottomNavigation("HOME"))
        assertTrue(shouldShowBottomNavigation("SHORTS"))
        assertTrue(shouldShowBottomNavigation("SUBSCRIPTIONS"))
        assertTrue(shouldShowBottomNavigation("PROFILE"))
        assertTrue(shouldShowBottomNavigation("SETTINGS"))
        assertFalse(shouldShowBottomNavigation("SEARCH"))
    }

    @Test
    fun showsMiniPlayerOnFeedWhenCurrentMediaMatches() {
        assertTrue(shouldShowMiniPlayer("HOME", "video-1", "video-1"))
        assertTrue(shouldShowMiniPlayer("SUBSCRIPTIONS", "video-1", "video-1"))
        assertTrue(shouldShowMiniPlayer("PROFILE", "video-1", "video-1"))
        assertTrue(shouldShowMiniPlayer("VPN", "video-1", "video-1"))
    }

    @Test
    fun hidesMiniPlayerOnImmersiveDestinations() {
        assertFalse(shouldShowMiniPlayer("SEARCH", "video-1", "video-1"))
        assertFalse(shouldShowMiniPlayer("SHORTS", "video-1", "video-1"))
    }

    @Test
    fun hidesMiniPlayerWhenPlayerOrVideoIsMissingOrStale() {
        assertFalse(shouldShowMiniPlayer("HOME", null, "video-1"))
        assertFalse(shouldShowMiniPlayer("HOME", "video-1", null))
        assertFalse(shouldShowMiniPlayer("HOME", "video-1", "video-2"))
        assertFalse(shouldShowMiniPlayer("HOME", "", "video-1"))
    }
}
