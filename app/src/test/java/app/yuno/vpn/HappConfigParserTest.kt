// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HappConfigParserTest {
    @Test
    fun parsesVlessRealityShareLinkAndKeepsTransportParameters() {
        val input = "vless://00000000-0000-4000-8000-000000000001@edge.example.net:443" +
            "?type=ws&security=reality&sni=cdn.example.net&fp=chrome&pbk=public-key&sid=abcd" +
            "&host=cdn.example.net&path=%2Fgateway#YUNO%20test"

        val result = HappConfigParser.parse(input)
        assertTrue(result is ConfigImportResult.Success)
        val config = (result as ConfigImportResult.Success).configs.single()
        assertEquals(ProxyProtocol.VLESS, config.protocol)
        assertEquals("edge.example.net", config.server)
        assertEquals(443, config.port)
        assertEquals("YUNO test", config.name)
        assertEquals("ws", config.parameters["type"])
        assertEquals("reality", config.parameters["security"])
        assertEquals("cdn.example.net", config.parameters["sni"])
        assertEquals("/gateway", config.parameters["path"])
    }

    @Test
    fun importsXrayJsonOutboundWithoutDroppingRawAdvancedSettings() {
        val input = """
            {
              "outbounds": [{
                "tag": "primary",
                "protocol": "vless",
                "settings": {
                  "vnext": [{
                    "address": "edge.example.net",
                    "port": 443,
                    "users": [{"id": "00000000-0000-4000-8000-000000000001", "encryption": "none"}]
                  }]
                },
                "streamSettings": {
                  "network": "ws",
                  "security": "tls",
                  "wsSettings": {"path": "/gateway"}
                },
                "mux": {"enabled": true, "concurrency": 8}
              }]
            }
        """.trimIndent()

        val result = HappConfigParser.parse(input)
        assertTrue(result is ConfigImportResult.Success)
        val config = (result as ConfigImportResult.Success).configs.single()
        assertEquals(ProxyProtocol.VLESS, config.protocol)
        assertEquals("edge.example.net", config.server)
        assertTrue(config.rawConfig.contains("\"mux\""))
        assertTrue(config.rawConfig.contains("\"concurrency\":8"))
    }

    @Test
    fun rejectsEncryptedHappSubscriptionWithExplicitExplanation() {
        val result = HappConfigParser.parse("happ://crypto?payload=opaque")
        assertTrue(result is ConfigImportResult.Failure)
        assertTrue((result as ConfigImportResult.Failure).message.contains("Зашифрованные подписки Happ"))
    }

    @Test
    fun rejectsEmptyInputWithoutThrowing() {
        val result = HappConfigParser.parse("  ")
        assertTrue(result is ConfigImportResult.Failure)
        assertTrue((result as ConfigImportResult.Failure).message.isNotBlank())
    }
}
