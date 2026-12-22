// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HappSubscriptionImporterTest {
    @Test
    fun resolvesRelativeHttpsRedirect() {
        assertEquals(
            "https://subs.example.net/v2/configs",
            resolveHttpsRedirectTarget("https://subs.example.net/v1/list", "../v2/configs")
        )
    }

    @Test
    fun acceptsAbsoluteHttpsRedirect() {
        assertEquals(
            "https://cdn.example.net/subscription",
            resolveHttpsRedirectTarget(
                "https://subs.example.net/list",
                "https://cdn.example.net/subscription"
            )
        )
    }

    @Test
    fun rejectsHttpsToHttpDowngradeBeforeRequest() {
        assertNull(
            resolveHttpsRedirectTarget(
                "https://subs.example.net/list",
                "http://subs.example.net/plain"
            )
        )
    }

    @Test
    fun rejectsNonHttpSchemes() {
        assertNull(resolveHttpsRedirectTarget("https://subs.example.net/list", "file:///etc/passwd"))
    }

    @Test
    fun rejectsRedirectWithEmbeddedCredentials() {
        assertNull(
            resolveHttpsRedirectTarget(
                "https://subs.example.net/list",
                "https://user:password@cdn.example.net/subscription"
            )
        )
    }

    @Test
    fun rejectsMissingOrMalformedLocation() {
        assertNull(resolveHttpsRedirectTarget("https://subs.example.net/list", null))
        assertNull(resolveHttpsRedirectTarget("https://subs.example.net/list", "https://[broken"))
    }
}
