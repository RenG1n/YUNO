// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class YunoFormattingTest {
    @Test
    fun formatsIsoTimestampAsReadableDate() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            assertEquals(
                "22 Dec 2026",
                formatUploadAge(null, "2026-12-22T03:41:54-08:00")
            )
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun returnsNullForBlankDateMetadata() {
        assertEquals(null, formatUploadAge(null, "   "))
    }

    @Test
    fun preservesAlreadyReadableRelativeDate() {
        assertEquals("1 hour ago", formatUploadAge(null, "1 hour ago"))
    }
}
