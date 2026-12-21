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
    fun importedVlessOutboundPreservesTransportAndAdvancedFields() {
        val raw = """
            {
              "tag": "original-vless",
              "protocol": "vless",
              "settings": {
                "vnext": [{
                  "address": "edge.example",
                  "port": 443,
                  "users": [{"id": "11111111-2222-3333-4444-555555555555", "encryption": "none"}]
                }]
              },
              "streamSettings": {
                "network": "ws",
                "security": "tls",
                "tlsSettings": {
                  "serverName": "cdn.example",
                  "fingerprint": "firefox",
                  "alpn": ["h2", "http/1.1"],
                  "allowInsecure": false
                },
                "wsSettings": {
                  "path": "/edge",
                  "headers": {"Host": "cdn.example"}
                }
              },
              "mux": {"enabled": true, "concurrency": 8},
              "sockopt": {"tcpFastOpen": true}
            }
        """.trimIndent()
        val config = ProxyConfig(
            id = "vless-test",
            name = "VLESS test",
            protocol = ProxyProtocol.VLESS,
            server = "edge.example",
            port = 443,
            username = "11111111-2222-3333-4444-555555555555",
            rawConfig = raw
        )

        val root = JSONObject(XrayConfigBuilder.build(config, "wlan0"))
        val proxy = root.getJSONArray("outbounds").getJSONObject(0)
        val stream = proxy.getJSONObject("streamSettings")

        assertEquals("yuno-proxy", proxy.getString("tag"))
        assertEquals("vless", proxy.getString("protocol"))
        assertEquals("ws", stream.getString("network"))
        assertEquals("firefox", stream.getJSONObject("tlsSettings").getString("fingerprint"))
        assertEquals("/edge", stream.getJSONObject("wsSettings").getString("path"))
        assertTrue(proxy.getJSONObject("mux").getBoolean("enabled"))
        assertTrue(proxy.getJSONObject("sockopt").getBoolean("tcpFastOpen"))
        assertEquals("wlan0", root.getJSONArray("inbounds").getJSONObject(0)
            .getJSONObject("settings").getString("autoOutboundsInterface"))
    }

    @Test
    fun importedHysteria2AliasIsNormalizedWithoutLosingUdpOptions() {
        val raw = """
            {
              "tag": "hysteria-profile",
              "protocol": "hysteria2",
              "settings": {
                "version": 2,
                "address": "udp.example",
                "port": 443,
                "password": "secret"
              },
              "streamSettings": {
                "network": "hysteria",
                "security": "tls",
                "tlsSettings": {"serverName": "udp.example", "alpn": ["h3"]},
                "hysteriaSettings": {"version": 2, "auth": "secret"},
                "finalmask": {
                  "udp": [{"type": "salamander", "settings": {"password": "obfs-secret"}}]
                }
              }
            }
        """.trimIndent()
        val config = ProxyConfig(
            id = "hy2-test",
            name = "Hysteria2 test",
            protocol = ProxyProtocol.HYSTERIA2,
            server = "udp.example",
            port = 443,
            password = "secret",
            rawConfig = raw
        )

        val root = JSONObject(XrayConfigBuilder.build(config, "wlan0"))
        val proxy = root.getJSONArray("outbounds").getJSONObject(0)

        assertEquals("hysteria", proxy.getString("protocol"))
        assertEquals(
            "salamander",
            proxy.getJSONObject("streamSettings")
                .getJSONObject("finalmask")
                .getJSONArray("udp")
                .getJSONObject(0)
                .getString("type")
        )
    }

    @Test
    fun mismatchedRawJsonEndpointIsRejected() {
        val raw = """
            {
              "protocol": "vless",
              "settings": {
                "vnext": [{
                  "address": "other.example",
                  "port": 443,
                  "users": [{"id": "11111111-2222-3333-4444-555555555555"}]
                }]
              }
            }
        """.trimIndent()
        val config = ProxyConfig(
            id = "mismatch",
            name = "Mismatched config",
            protocol = ProxyProtocol.VLESS,
            server = "edge.example",
            port = 443,
            username = "11111111-2222-3333-4444-555555555555",
            rawConfig = raw
        )

        val failure = runCatching { XrayConfigBuilder.build(config, "wlan0") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun importedCredentialsMustMatchTheSelectedProxyProfile() {
        val raw = """
            {
              "tag": "original-vless",
              "protocol": "vless",
              "settings": {
                "vnext": [{
                  "address": "edge.example",
                  "port": 443,
                  "users": [{"id": "11111111-2222-3333-4444-555555555555", "encryption": "none"}]
                }]
              }
            }
        """.trimIndent()
        val config = ProxyConfig(
            id = "mismatched-user",
            name = "Mismatched VLESS",
            protocol = ProxyProtocol.VLESS,
            server = "edge.example",
            port = 443,
            username = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
            rawConfig = raw
        )

        val failure = runCatching { XrayConfigBuilder.build(config, "wlan0") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertFalse(failure?.message.orEmpty().contains("11111111"))
    }

    @Test
    fun multipleImportedVlessServersRemainInTheOutbound() {
        val raw = """
            {
              "tag": "multi-server",
              "protocol": "vless",
              "settings": {
                "vnext": [
                  {
                    "address": "edge.example",
                    "port": 443,
                    "users": [{"id": "11111111-2222-3333-4444-555555555555"}]
                  },
                  {
                    "address": "backup.example",
                    "port": 8443,
                    "users": [{"id": "11111111-2222-3333-4444-555555555555"}]
                  }
                ]
              }
            }
        """.trimIndent()
        val config = ProxyConfig(
            id = "multi-server",
            name = "Multi server",
            protocol = ProxyProtocol.VLESS,
            server = "edge.example",
            port = 443,
            username = "11111111-2222-3333-4444-555555555555",
            rawConfig = raw
        )

        val root = JSONObject(XrayConfigBuilder.build(config, "wlan0"))
        val servers = root.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("vnext")
        assertEquals(2, servers.length())
        assertEquals("backup.example", servers.getJSONObject(1).getString("address"))
    }

    @Test
    fun shareLinksStillUseSupportedGeneratedOutboundBuilder() {
        val config = ProxyConfig(
            id = "share-link",
            name = "TLS WS profile",
            protocol = ProxyProtocol.VLESS,
            server = "edge.example",
            port = 443,
            username = "11111111-2222-3333-4444-555555555555",
            parameters = mapOf(
                "net" to "ws",
                "security" to "tls",
                "sni" to "cdn.example",
                "path" to "/yuno",
                "host" to "cdn.example"
            ),
            rawConfig = "vless://11111111-2222-3333-4444-555555555555@edge.example:443?type=ws"
        )

        val root = JSONObject(XrayConfigBuilder.build(config, "wlan0"))
        val proxy = root.getJSONArray("outbounds").getJSONObject(0)

        assertEquals("vless", proxy.getString("protocol"))
        assertEquals("ws", proxy.getJSONObject("streamSettings").getString("network"))
        assertEquals("/yuno", proxy.getJSONObject("streamSettings")
            .getJSONObject("wsSettings").getString("path"))
        assertFalse(proxy.has("mux"))
    }
}
