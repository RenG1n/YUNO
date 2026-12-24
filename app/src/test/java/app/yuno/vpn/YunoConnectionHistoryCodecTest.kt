// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoConnectionHistoryCodecTest {
    @Test fun roundTripsUnicodeAndQuotedFailureMessages() {
        val entries = listOf(
            YunoConnectionAttempt(
                id = "attempt-1",
                profileName = "Frankfurt · основной",
                timestampMs = 1_766_000_000_000L,
                successful = false,
                latencyMs = null,
                message = "HTTP 403: сервер ответил \"Forbidden\""
            ),
            YunoConnectionAttempt(
                id = "attempt-2",
                profileName = "Amsterdam",
                timestampMs = 1_766_000_001_000L,
                successful = true,
                latencyMs = 184L,
                message = "YouTube вернул HTTP 204"
            )
        )

        val decoded = YunoConnectionHistoryCodec.decode(YunoConnectionHistoryCodec.encode(entries))
        assertEquals(entries, decoded)
        assertNull(decoded.first().latencyMs)
        assertTrue(decoded.last().successful)
    }

    @Test fun codecRetainsOnlyTheNewestThirtyEntries() {
        val entries = (0 until 40).map { index ->
            YunoConnectionAttempt(
                id = "id-$index",
                profileName = "Profile $index",
                timestampMs = index.toLong(),
                successful = index % 2 == 0,
                latencyMs = index.toLong(),
                message = "attempt $index"
            )
        }

        val encoded = YunoConnectionHistoryCodec.encode(entries)
        val decoded = YunoConnectionHistoryCodec.decode(encoded)
        assertEquals(YunoConnectionHistoryCodec.MAX_ENTRIES, decoded.size)
        assertEquals("id-0", decoded.first().id)
        assertEquals("id-29", decoded.last().id)
    }

    @Test fun malformedHistoryReturnsAnEmptyList() {
        assertTrue(YunoConnectionHistoryCodec.decode("{broken").isEmpty())
    }

    @Test fun decoderSkipsMalformedRowsAndContinues() {
        val encoded = """[{"id":"ok","profileName":"Server","timestampMs":7,"successful":true,"latencyMs":12,"message":"ok"},{"id":"","profileName":"bad","timestampMs":8}]"""
        val decoded = YunoConnectionHistoryCodec.decode(encoded)
        assertEquals(1, decoded.size)
        assertEquals("ok", decoded.single().id)
    }
}
