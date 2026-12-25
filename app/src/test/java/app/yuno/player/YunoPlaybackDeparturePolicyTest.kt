// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoPlaybackDeparturePolicyTest {
    @Test
    fun interactiveDisplayUsesStopWhenAppLeavesPreference() {
        assertTrue(
            YunoPlaybackDeparturePolicy.shouldPause(
                isInteractive = true,
                stopWhenAppLeaves = true,
                keepPlayingWithScreenOff = true
            )
        )
        assertFalse(
            YunoPlaybackDeparturePolicy.shouldPause(
                isInteractive = true,
                stopWhenAppLeaves = false,
                keepPlayingWithScreenOff = false
            )
        )
    }

    @Test
    fun screenOffPreferenceWorksIndependentlyOfAppBackgroundPreference() {
        assertFalse(
            YunoPlaybackDeparturePolicy.shouldPause(
                isInteractive = false,
                stopWhenAppLeaves = true,
                keepPlayingWithScreenOff = true
            )
        )
        assertTrue(
            YunoPlaybackDeparturePolicy.shouldPause(
                isInteractive = false,
                stopWhenAppLeaves = false,
                keepPlayingWithScreenOff = false
            )
        )
    }

    @Test
    fun stoppingOnScreenOffDoesNotDependOnStopWhenAppLeaves() {
        listOf(true, false).forEach { stopOnExit ->
            assertTrue(
                YunoPlaybackDeparturePolicy.shouldPause(
                    isInteractive = false,
                    stopWhenAppLeaves = stopOnExit,
                    keepPlayingWithScreenOff = false
                )
            )
        }
    }

    @Test
    fun keepingPlaybackOnScreenOffDoesNotDependOnStopWhenAppLeaves() {
        listOf(true, false).forEach { stopOnExit ->
            assertFalse(
                YunoPlaybackDeparturePolicy.shouldPause(
                    isInteractive = false,
                    stopWhenAppLeaves = stopOnExit,
                    keepPlayingWithScreenOff = true
                )
            )
        }
    }
}
