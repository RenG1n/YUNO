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
    fun configuresDualStackDnsWithParallelFallbackForTunAndLocalProxy() {
        val tunDns = JSONObject(XrayConfigBuilder.build(config(""))).getJSONObject("dns")
        val localDns = JSONObject(XrayConfigBuilder.buildLocalProxy(config(""))).getJSONObject("dns")
        val expectedServers = listOf(
            "1.1.1.1",
            "1.0.0.1",
            "2606:4700:4700::1111",
            "2606:4700:4700::1001"
        )

        for (dns in listOf(tunDns, localDns)) {
            val servers = dns.getJSONArray("servers")
            assertEquals(expectedServers.size, servers.length())
            expectedServers.forEachIndexed { index, address ->
                assertEquals(address, servers.getString(index))
            }
            assertEquals("UseIP", dns.getString("queryStrategy"))
            assertTrue(dns.getBoolean("enableParallelQuery"))
        }
    }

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
        val tunSettings = root.getJSONArray("inbounds")
            .getJSONObject(0).getJSONObject("settings")
        assertEquals("yuno0", tunSettings.getString("name"))
        assertFalse(tunSettings.has("autoOutboundsInterface"))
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
    fun usesNamedTunWithoutRequiringPhysicalInterfaceDiscovery() {
        val root = JSONObject(XrayConfigBuilder.build(config(""), ""))
        val settings = root.getJSONArray("inbounds").getJSONObject(0).getJSONObject("settings")
        assertEquals("yuno0", settings.getString("name"))
        assertFalse(settings.has("autoOutboundsInterface"))
    }

    @Test
    fun buildsVlessRealityTransportWithRequiredSecurityFields() {
        val result = XrayConfigBuilder.build(
            config(
                raw = "",
                protocol = ProxyProtocol.VLESS,
                parameters = mapOf(
                    "security" to "reality",
                    "sni" to "cdn.example.net",
                    "fp" to "chrome",
                    "pbk" to "public-key",
                    "sid" to "abcd"
                )
            ),
            "wlan0"
        )
        val stream = JSONObject(result).getJSONArray("outbounds")
            .getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("reality", stream.getString("security"))
        val reality = stream.getJSONObject("realitySettings")
        assertEquals("cdn.example.net", reality.getString("serverName"))
        assertEquals("public-key", reality.getString("publicKey"))
        assertEquals("abcd", reality.getString("shortId"))
    }

    @Test
    fun buildsHysteria2WithUdpTransportAndTls() {
        val result = XrayConfigBuilder.build(
            config(
                raw = "",
                protocol = ProxyProtocol.HYSTERIA2,
                password = "test-secret",
                parameters = mapOf("sni" to "edge.example.net", "alpn" to "h3")
            ),
            "rmnet_data0"
        )
        val outbound = JSONObject(result).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("hysteria", outbound.getString("protocol"))
        assertEquals(2, outbound.getJSONObject("settings").getInt("version"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("hysteria", stream.getString("network"))
        assertEquals("tls", stream.getString("security"))
        assertEquals("test-secret", stream.getJSONObject("hysteriaSettings").getString("auth"))
        assertEquals("edge.example.net", stream.getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun buildsSocks5AuthenticationWithoutDroppingPassword() {
        val result = XrayConfigBuilder.build(
            config(
                raw = "",
                protocol = ProxyProtocol.SOCKS5,
                username = "proxy-user",
                password = "proxy-password"
            ),
            "wlan0"
        )
        val server = JSONObject(result).getJSONArray("outbounds")
            .getJSONObject(0).getJSONObject("settings")
            .getJSONArray("servers").getJSONObject(0)
        val user = server.getJSONArray("users").getJSONObject(0)
        assertEquals("proxy-user", user.getString("user"))
        assertEquals("proxy-password", user.getString("pass"))
    }

    @Test
    fun mapsTcpToRawTransportMethod() {
        val root = JSONObject(XrayConfigBuilder.build(
            config(raw = "", parameters = mapOf("type" to "tcp")),
            "wlan0"
        ))
        val stream = root.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings")
        assertEquals("raw", stream.getString("method"))
        assertFalse(stream.has("network"))
    }

    @Test
    fun buildsXhttpTransportWithPathAndMode() {
        val root = JSONObject(XrayConfigBuilder.build(
            config(raw = "", parameters = mapOf(
                "type" to "xhttp",
                "path" to "/video",
                "host" to "cdn.example.net",
                "mode" to "packet-up"
            )),
            "wlan0"
        ))
        val stream = root.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings")
        assertEquals("xhttp", stream.getString("method"))
        assertEquals("/video", stream.getJSONObject("xhttpSettings").getString("path"))
        assertEquals("packet-up", stream.getJSONObject("xhttpSettings").getString("mode"))
    }

    @Test
    fun rejectsImportedJsonWithRemovedHttpTransport() {
        val raw = JSONObject()
            .put("protocol", "vless")
            .put("settings", JSONObject().put("vnext", org.json.JSONArray()))
            .put("streamSettings", JSONObject().put("network", "http"))
            .toString()
        val failure = runCatching { XrayConfigBuilder.build(config(raw), "wlan0") }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("XHTTP"))
    }

    @Test
    fun rejectsImportedJsonThatDisablesTlsVerification() {
        val raw = JSONObject()
            .put("protocol", "vless")
            .put("settings", JSONObject().put("vnext", org.json.JSONArray()))
            .put("streamSettings", JSONObject()
                .put("security", "tls")
                .put("tlsSettings", JSONObject().put("allowInsecure", true)))
            .toString()
        val failure = runCatching { XrayConfigBuilder.build(config(raw), "wlan0") }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("TLS"))
    }

    @Test
    fun rejectsShareLinkThatRequestsInsecureTls() {
        val failure = runCatching {
            XrayConfigBuilder.build(
                config(raw = "", parameters = mapOf("security" to "tls", "insecure" to "1")),
                "wlan0"
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("TLS"))
    }

    @Test
    fun rejectsRemovedHttpTransportWithMigrationMessage() {
        val failure = runCatching {
            XrayConfigBuilder.build(
                config(raw = "", parameters = mapOf("type" to "http")),
                "wlan0"
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("XHTTP"))
    }

    @Test
    fun neverEmitsRemovedAllowInsecureOption() {
        val root = JSONObject(XrayConfigBuilder.build(
            config(raw = "", parameters = mapOf(
                "security" to "tls",
                "sni" to "cdn.example.net"
            )),
            "wlan0"
        ))
        val tls = root.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure"))
    }

    @Test
    fun rejectsUnsupportedTransportInsteadOfSilentlyDowngrading() {
        val failure = runCatching {
            XrayConfigBuilder.build(
                config(raw = "", parameters = mapOf("net" to "quic")),
                "wlan0"
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("не поддерживается"))
    }

    @Test
    fun buildsVmessWithAlterIdAndSecurity() {
        val result = XrayConfigBuilder.build(
            config(
                raw = "",
                protocol = ProxyProtocol.VMESS,
                parameters = mapOf("aid" to "3", "scy" to "aes-128-gcm")
            ),
            "wlan0"
        )
        val user = JSONObject(result).getJSONArray("outbounds")
            .getJSONObject(0).getJSONObject("settings")
            .getJSONArray("vnext").getJSONObject(0)
            .getJSONArray("users").getJSONObject(0)
        assertEquals(3, user.getInt("alterId"))
        assertEquals("aes-128-gcm", user.getString("security"))
    }

    @Test
    fun buildsTrojanPasswordAndEndpoint() {
        val result = XrayConfigBuilder.build(
            config(raw = "", protocol = ProxyProtocol.TROJAN, password = "trojan-secret"),
            "wlan0"
        )
        val server = JSONObject(result).getJSONArray("outbounds")
            .getJSONObject(0).getJSONObject("settings")
            .getJSONArray("servers").getJSONObject(0)
        assertEquals("edge.example.net", server.getString("address"))
        assertEquals(443, server.getInt("port"))
        assertEquals("trojan-secret", server.getString("password"))
    }

    @Test
    fun buildsShadowsocksMethodAndPassword() {
        val result = XrayConfigBuilder.build(
            config(
                raw = "",
                protocol = ProxyProtocol.SHADOWSOCKS,
                password = "ss-secret",
                parameters = emptyMap()
            ).copy(method = "2022-blake3-aes-128-gcm"),
            "wlan0"
        )
        val server = JSONObject(result).getJSONArray("outbounds")
            .getJSONObject(0).getJSONObject("settings")
            .getJSONArray("servers").getJSONObject(0)
        assertEquals("2022-blake3-aes-128-gcm", server.getString("method"))
        assertEquals("ss-secret", server.getString("password"))
    }

    @Test
    fun localProxyListensOnlyOnLoopbackAndRoutesSocksInboundToSelectedProxy() {
        val root = JSONObject(XrayConfigBuilder.buildLocalProxy(config(raw = ""), 10808))
        val inbounds = root.getJSONArray("inbounds")
        assertEquals(1, inbounds.length())

        val inbound = inbounds.getJSONObject(0)
        assertEquals("yuno-local-socks", inbound.getString("tag"))
        assertEquals("127.0.0.1", inbound.getString("listen"))
        assertEquals(10808, inbound.getInt("port"))
        assertEquals("socks", inbound.getString("protocol"))
        assertEquals("noauth", inbound.getJSONObject("settings").getString("auth"))
        assertFalse(inbound.getJSONObject("settings").getBoolean("udp"))

        val rules = root.getJSONObject("routing").getJSONArray("rules")
        assertEquals(1, rules.length())
        val rule = rules.getJSONObject(0)
        assertEquals("yuno-proxy", rule.getString("outboundTag"))
        assertEquals("yuno-local-socks", rule.getJSONArray("inboundTag").getString(0))
        assertEquals("vless", root.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
    }

    @Test
    fun localProxyRejectsInvalidPorts() {
        val failure = runCatching {
            XrayConfigBuilder.buildLocalProxy(config(raw = ""), 65536)
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun preservesWireGuardJsonOutboundAndForcesUserspaceStack() {
        val raw = JSONObject()
            .put("protocol", "wireguard")
            .put("settings", JSONObject()
                .put("secretKey", "client-private-key")
                .put("address", org.json.JSONArray().put("10.0.0.2/32"))
                .put("peers", org.json.JSONArray().put(
                    JSONObject()
                        .put("endpoint", "wg.example.net:51820")
                        .put("publicKey", "server-public-key")
                        .put("allowedIPs", org.json.JSONArray().put("0.0.0.0/0"))
                )))
            .toString()

        val config = config(raw = raw, protocol = ProxyProtocol.WIREGUARD, username = null)
        val root = JSONObject(XrayConfigBuilder.build(config))
        val outbound = root.getJSONArray("outbounds").getJSONObject(0)
        val settings = outbound.getJSONObject("settings")

        assertEquals("wireguard", outbound.getString("protocol"))
        assertEquals("client-private-key", settings.getString("secretKey"))
        assertEquals("wg.example.net:51820",
            settings.getJSONArray("peers").getJSONObject(0).getString("endpoint"))
        assertTrue(settings.getBoolean("noKernelTun"))
    }

    @Test
    fun rejectsWireGuardJsonWithoutSecretKey() {
        val raw = JSONObject()
            .put("protocol", "wireguard")
            .put("settings", JSONObject().put("peers", org.json.JSONArray().put(
                JSONObject()
                    .put("endpoint", "wg.example.net:51820")
                    .put("publicKey", "server-public-key")
            )))
            .toString()

        val failure = runCatching {
            XrayConfigBuilder.build(
                config(raw = raw, protocol = ProxyProtocol.WIREGUARD, username = null)
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("secretKey"))
    }

    private fun config(
        raw: String,
        protocol: ProxyProtocol = ProxyProtocol.VLESS,
        username: String? = "00000000-0000-4000-8000-000000000001",
        password: String? = null,
        parameters: Map<String, String> = emptyMap()
    ) = ProxyConfig(
        id = "test-profile",
        name = "Test profile",
        protocol = protocol,
        server = "edge.example.net",
        port = 443,
        username = username,
        password = password,
        parameters = parameters,
        rawConfig = raw
    )
}
