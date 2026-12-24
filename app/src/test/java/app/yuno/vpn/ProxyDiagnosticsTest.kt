// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertThrows

class ProxyDiagnosticsTest {
    @Test
    fun exposesDistinctDiagnosticStages() {
        assertTrue(ProxyDiagnosticStage.DNS.title == "DNS")
        assertTrue(ProxyDiagnosticStage.TCP.title == "TCP")
        assertTrue(ProxyDiagnosticStage.SOCKS5.title == "SOCKS5")
        assertTrue(ProxyDiagnosticStage.TLS.title == "TLS")
        assertTrue(ProxyDiagnosticStage.HTTP.title == "HTTP")
    }

    @Test
    fun acceptsSafeAsciiDiagnosticHostnames() {
        assertTrue(isSafeDiagnosticHost("www.youtube.com"))
        assertTrue(isSafeDiagnosticHost("edge-01.example.net"))
    }

    @Test
    fun rejectsHttpHeaderInjectionInDiagnosticHost() {
        assertFalse(isSafeDiagnosticHost("youtube.com\\r\\nX-Injected: yes"))
        assertFalse(isSafeDiagnosticHost(""))
        assertFalse(isSafeDiagnosticHost("youtube.com/path"))
    }

    @Test
    fun parsesSuccessfulYoutubeNoContentResponse() {
        assertTrue(parseHttpStatusCode("HTTP/1.1 204 No Content") == 204)
    }

    @Test
    fun parsesOrdinaryHttpSuccessResponse() {
        assertTrue(parseHttpStatusCode("HTTP/1.1 200 OK") == 200)
    }

    @Test
    fun parsesHttpFailureStatusForDiagnostic() {
        assertTrue(parseHttpStatusCode("HTTP/1.1 403 Forbidden") == 403)
    }

    @Test
    fun rejectsMalformedHttpStatusLines() {
        assertTrue(parseHttpStatusCode("not an HTTP response") == null)
        assertTrue(parseHttpStatusCode("HTTP/2 200 OK") == null)
        assertTrue(parseHttpStatusCode("HTTP/1.1 20 OK") == null)
    }

    @Test
    fun tcpServerProbeIsSkippedForUdpBasedProfiles() {
        assertTrue(isUdpTransportProtocol(ProxyProtocol.WIREGUARD))
        assertTrue(isUdpTransportProtocol(ProxyProtocol.HYSTERIA2))
        assertFalse(isUdpTransportProtocol(ProxyProtocol.VLESS))
        assertFalse(isUdpTransportProtocol(ProxyProtocol.TROJAN))
    }

    @Test
    fun countsIpv4AndIpv6DnsAnswersSeparately() {
        val addresses = listOf(
            InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 1)),
            InetAddress.getByAddress(ByteArray(16)),
            InetAddress.getByAddress(byteArrayOf(198.toByte(), 51, 100, 2))
        )
        assertEquals(
            ProxyIpFamilyCounts(ipv4 = 2, ipv6 = 1),
            countProxyIpAddressFamilies(addresses)
        )
    }

    @Test
    fun reportsZeroIpv6RecordsWhenOnlyIpv4DnsAnswersExist() {
        val addresses = listOf(
            InetAddress.getByAddress(byteArrayOf(203.toByte(), 0, 113, 8))
        )
        val counts = countProxyIpAddressFamilies(addresses)
        assertEquals(1, counts.ipv4)
        assertEquals(0, counts.ipv6)
    }

    @Test
    fun acceptsSuccessfulIpv4ConnectReply() {
        val reply = byteArrayOf(0x05, 0x00, 0x00, 0x01, 127.toByte(), 0.toByte(), 0.toByte(), 1.toByte(), 0x1F, 0x90.toByte())
        assertEquals(0x00, readSocks5ConnectReply(ByteArrayInputStream(reply)))
    }

    @Test
    fun acceptsSuccessfulDomainConnectReply() {
        val host = "proxy.local".toByteArray()
        val reply = byteArrayOf(0x05, 0x00, 0x00, 0x03, host.size.toByte()) +
            host + byteArrayOf(0x1F, 0x90.toByte())
        assertEquals(0x00, readSocks5ConnectReply(ByteArrayInputStream(reply)))
    }

    @Test
    fun acceptsSuccessfulIpv6ConnectReply() {
        val reply = byteArrayOf(0x05, 0x00, 0x00, 0x04) + ByteArray(16) +
            byteArrayOf(0x01, 0xBB.toByte())
        assertEquals(0x00, readSocks5ConnectReply(ByteArrayInputStream(reply)))
    }

    @Test
    fun reportsRemoteConnectFailure() {
        val reply = byteArrayOf(0x05, 0x05, 0x00, 0x01, 127.toByte(), 0.toByte(), 0.toByte(), 1.toByte(), 0x1F, 0x90.toByte())
        assertEquals(0x05, readSocks5ConnectReply(ByteArrayInputStream(reply)))
    }

    @Test
    fun mapsAllStandardSocks5FailureCodes() {
        val expected = mapOf(
            0x01 to "общая ошибка прокси-сервера",
            0x02 to "соединение запрещено правилами сервера",
            0x03 to "сеть назначения недоступна",
            0x04 to "узел назначения недоступен",
            0x05 to "соединение отклонено узлом назначения",
            0x06 to "время жизни запроса истекло",
            0x07 to "команда CONNECT не поддерживается сервером",
            0x08 to "тип адреса назначения не поддерживается сервером"
        )
        expected.forEach { (code, message) ->
            assertEquals(message, socks5ConnectFailureMessage(code))
        }
    }

    @Test
    fun preservesUnknownSocks5FailureCodes() {
        assertEquals("неизвестная ошибка SOCKS5", socks5ConnectFailureMessage(0x09))
        assertEquals("неизвестная ошибка SOCKS5", socks5ConnectFailureMessage(0xFF))
    }

    @Test
    fun rejectsInvalidSocksVersion() {
        val reply = byteArrayOf(0x04, 0x00, 0x00, 0x01, 127.toByte(), 0.toByte(), 0.toByte(), 1.toByte(), 0.toByte(), 80.toByte())
        assertThrows(IOException::class.java) {
            readSocks5ConnectReply(ByteArrayInputStream(reply))
        }
    }

    @Test
    fun rejectsTruncatedConnectReply() {
        val reply = byteArrayOf(0x05, 0x00, 0x00, 0x01, 127.toByte(), 0.toByte())
        assertThrows(IOException::class.java) {
            readSocks5ConnectReply(ByteArrayInputStream(reply))
        }
    }

    @Test
    fun rejectsNonZeroReservedField() {
        val reply = byteArrayOf(0x05, 0x00, 0x01, 0x01, 127.toByte(), 0, 0, 1, 0, 80)
        assertThrows(IOException::class.java) {
            readSocks5ConnectReply(ByteArrayInputStream(reply))
        }
    }

    @Test
    fun rejectsEmptyDomainAddress() {
        val reply = byteArrayOf(0x05, 0x00, 0x00, 0x03, 0x00)
        assertThrows(IOException::class.java) {
            readSocks5ConnectReply(ByteArrayInputStream(reply))
        }
    }

    @Test
    fun rejectsUnknownAddressType() {
        val reply = byteArrayOf(0x05, 0x00, 0x00, 0x05)
        assertThrows(IOException::class.java) {
            readSocks5ConnectReply(ByteArrayInputStream(reply))
        }
    }
}
