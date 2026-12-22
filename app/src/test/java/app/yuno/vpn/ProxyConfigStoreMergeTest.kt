// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class ProxyConfigStoreMergeTest {
    @Test
    fun reimportReplacesExistingProfileWithSameStableId() {
        val old = profile(id = "same", name = "Old name", server = "old.example.net")
        val refreshed = profile(id = "same", name = "Updated name", server = "new.example.net")

        val merged = mergeImportedConfigs(listOf(old), listOf(refreshed))

        assertEquals(1, merged.size)
        assertEquals("Updated name", merged.single().name)
        assertEquals("new.example.net", merged.single().server)
    }

    @Test
    fun mergeKeepsExistingOrderAndAppendsNewProfiles() {
        val first = profile(id = "first", name = "First", server = "one.example.net")
        val second = profile(id = "second", name = "Second", server = "two.example.net")
        val added = profile(id = "third", name = "Third", server = "three.example.net")

        val merged = mergeImportedConfigs(listOf(first, second), listOf(added))

        assertEquals(listOf("first", "second", "third"), merged.map { it.id })
    }

    private fun profile(id: String, name: String, server: String) = ProxyConfig(
        id = id,
        name = name,
        protocol = ProxyProtocol.VLESS,
        server = server,
        port = 443,
        username = "00000000-0000-4000-8000-000000000001",
        rawConfig = "{}"
    )
}
