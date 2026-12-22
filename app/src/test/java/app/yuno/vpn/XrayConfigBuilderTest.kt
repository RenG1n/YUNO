// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigBuilderTest {
    @Test
    fun preservesAdvancedFieldsFromImportedJsonOutbound() {
        val rawOutbound = JSONObject()
            .put("tag", "old-proxy")
            .put("protocol", "vless")
            .put("settings", JSONObject()
                .put("vnext", org.json.JSONArray().put(
                    JSONObject()
                        .put("address", "edge.example.net")
                        .put("port", 443)
                        .put("users", org.json.JSONArray().put(
                            JSONObject().put("id", "00000000-0000-4000-8000-000000000001")
                                .put("encryption", "none")
                        ))
                )))
            .put("streamSettings", JSONObject()
                .put("network", "ws")
                .put("security", "tls")
                .put("wsSettings", JSONObject().put("path", "/gateway")))
            .put("mux", JSONObject().put("enabled", true).put("concurrency", 8))
            .put("sockopt", JSONObject().put("tcpFastOpen", true))
            .put("packetEncoding", "xudp")

        val result = XrayConfigBuilder.build(
            config(rawOutbound.toString()),
            "wlan0"
        )
        val root = JSONObject(result)
        val proxy = root.getJSONArray("outbounds").getJSONObject(0)

        assertEquals("yuno-proxy", proxy.getString("tag"))
        assertEquals("vless", proxy.getString("protocol"))
        assertTrue(proxy.getJSONObject("mux").getBoolean("enabled"))
        assertEquals(8, proxy.getJSONObject("mux").getInt("concurrency"))
        assertTrue(proxy.getJSONObject("sockopt").getBoolean("tcpFastOpen"))
        assertEquals("xudp", proxy.getString("packetEncoding"))
        assertEquals(
            "/gateway",
            proxy.getJSONObject("streamSettings")
                .getJSONObject("wsSettings").getString("path")
        )
        assertEquals("wlan0", root.getJSONArray("inbounds")
            .getJSONObject(0).getJSONObject("settings")
            .getString("autoOutboundsInterface"))
    }

    @Test
    fun rejectsJsonOutboundWithDifferentProtocol() {
        val raw = """{"protocol":"trojan","settings":{"servers":[{"address":"edge.example.net","port":443,"password":"secret"}]}}"""
        val failure = runCatching { XrayConfigBuilder.build(config(raw), "wlan0") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("не соответствует"))
    }

    @Test
    fun rejectsJsonOutboundWithoutSettings() {
        val raw = """{"protocol":"vless"}"""
        val failure = runCatching { XrayConfigBuilder.build(config(raw), "wlan0") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("settings"))
    }

    @Test
    fun rejectsTunAsPhysicalEgressInterface() {
        val failure = runCatching { XrayConfigBuilder.build(config(""), "tun0") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertFalse(failure?.message.isNullOrBlank())
    }

    private fun config(raw: String) = ProxyConfig(
        id = "test-profile",
        name = "Test profile",
        protocol = ProxyProtocol.VLESS,
        server = "edge.example.net",
        port = 443,
        username = "00000000-0000-4000-8000-000000000001",
        rawConfig = raw
    )
}
