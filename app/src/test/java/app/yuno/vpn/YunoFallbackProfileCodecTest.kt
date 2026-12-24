// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoFallbackProfileCodecTest {
    @Test fun roundTripsProfilesWithoutChangingTheirConfig() {
        val profiles = listOf(
            YunoFallbackProfile("de-1", "Frankfurt · запасной", """{"outbounds":[{"tag":"proxy"}]}"""),
            YunoFallbackProfile("nl-1", "Amsterdam", """{"outbounds":[{"tag":"proxy-nl"}]}""")
        )
        assertEquals(profiles, YunoFallbackProfileCodec.decode(YunoFallbackProfileCodec.encode(profiles)))
    }

    @Test fun capsFallbackListAndDeduplicatesProfileIds() {
        val profiles = (0..12).map { YunoFallbackProfile("id-$it", "Profile $it", """{"id":$it}""") }
        val decoded = YunoFallbackProfileCodec.decode(YunoFallbackProfileCodec.encode(profiles))
        assertEquals(YunoFallbackProfileCodec.MAX_PROFILES, decoded.size)
        assertEquals("id-0", decoded.first().profileId)
        assertEquals("id-7", decoded.last().profileId)
    }

    @Test fun oversizedAndInvalidProfilesAreSkippedDuringEncoding() {
        val profiles = listOf(
            YunoFallbackProfile("", "invalid id", "{}"),
            YunoFallbackProfile("too-large", "Too large", "x".repeat(70_000)),
            YunoFallbackProfile("valid", "Valid", "{}")
        )
        assertEquals(
            listOf(YunoFallbackProfile("valid", "Valid", "{}")),
            YunoFallbackProfileCodec.decode(YunoFallbackProfileCodec.encode(profiles))
        )
    }

    @Test fun malformedOrOversizedPayloadReturnsNoFallbacks() {
        assertTrue(YunoFallbackProfileCodec.decode("{broken").isEmpty())
        assertTrue(YunoFallbackProfileCodec.decode("x".repeat(600_000)).isEmpty())
    }

    @Test fun invalidRowsAreSkipped() {
        val encoded = """[{"id":"","name":"bad","config":"{}"},{"id":"ok","name":"Server","config":"{}"}]"""
        assertEquals(listOf(YunoFallbackProfile("ok", "Server", "{}")), YunoFallbackProfileCodec.decode(encoded))
    }
}
