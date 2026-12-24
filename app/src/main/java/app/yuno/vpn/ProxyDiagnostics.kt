// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ProxyIpFamilyCounts(val ipv4: Int, val ipv6: Int)

internal fun countProxyIpAddressFamilies(addresses: List<InetAddress>): ProxyIpFamilyCounts =
    ProxyIpFamilyCounts(
        ipv4 = addresses.count { it is Inet4Address },
        ipv6 = addresses.count { it is Inet6Address }
    )

enum class ProxyDiagnosticStage(val title: String) {
    NETWORK("Сеть"), DNS("DNS"), TCP("TCP"), SOCKS5("SOCKS5"), TLS("TLS"), HTTP("HTTP")
}

data class ProxyDiagnosticResult(
    val reachable: Boolean?,
    val latencyMs: Long?,
    val message: String,
    val stage: ProxyDiagnosticStage = ProxyDiagnosticStage.NETWORK
)

/** Only allow an ASCII DNS hostname or IPv4 literal in the HTTP Host header. */
internal fun isSafeDiagnosticHost(host: String): Boolean =
    host.isNotBlank() && host.length <= 253 && host.all {
        it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '-'
    }

/** Return a valid HTTP status code from an HTTP/1.x status line. */
internal fun parseHttpStatusCode(statusLine: String): Int? {
    val parts = statusLine.trim().split(Regex("\\s+"), limit = 3)
    if (parts.size < 2 || (parts[0] != "HTTP/1.0" && parts[0] != "HTTP/1.1")) return null
    val code = parts[1].toIntOrNull() ?: return null
    return code.takeIf { it in 100..599 && parts[1].length == 3 }
}

/** WireGuard and Hysteria2 use UDP, so a TCP port probe would be misleading. */
internal fun isUdpTransportProtocol(protocol: ProxyProtocol): Boolean =
    protocol == ProxyProtocol.WIREGUARD || protocol == ProxyProtocol.HYSTERIA2

/**
 * Diagnostics distinguish a reachable server port from a working Xray route.
 * The first check is only physical-network TCP reachability; the second sends
 * a SOCKS5 CONNECT request through YUNO's already-running local Xray instance.
 */
object ProxyDiagnostics {
    suspend fun check(
        config: ProxyConfig,
        connectivity: ConnectivityManager,
        timeoutMs: Int = 4_000
    ): ProxyDiagnosticResult = withContext(Dispatchers.IO) {
        if (isUdpTransportProtocol(config.protocol)) {
            val protocolName = when (config.protocol) {
                ProxyProtocol.WIREGUARD -> "WireGuard"
                ProxyProtocol.HYSTERIA2 -> "Hysteria2"
                else -> config.protocol.name
            }
            return@withContext ProxyDiagnosticResult(
                null, null,
                "$protocolName использует UDP. Проверка TCP-порта неприменима; подключите профиль и проверьте HTTPS/TLS через маршрут Xray.",
                stage = ProxyDiagnosticStage.NETWORK
            )
        }
        val network = findPhysicalNetwork(connectivity)
            ?: return@withContext ProxyDiagnosticResult(false, null, "Нет доступной физической сети.", ProxyDiagnosticStage.NETWORK)

        val addresses = try {
            network.getAllByName(config.server).toList()
        } catch (_: Exception) {
            return@withContext ProxyDiagnosticResult(false, null, "Не удалось разрешить адрес сервера через DNS.", ProxyDiagnosticStage.DNS)
        }
        if (addresses.isEmpty()) {
            return@withContext ProxyDiagnosticResult(false, null, "DNS не вернул адресов сервера.", ProxyDiagnosticStage.DNS)
        }

        val ipv4Addresses = addresses.filterIsInstance<Inet4Address>()
        val ipv6Addresses = addresses.filterIsInstance<Inet6Address>()
        val familyCounts = countProxyIpAddressFamilies(addresses.toList())
        val addressGroups: List<Pair<String, List<InetAddress>>> = listOf(
            "IPv4" to ipv4Addresses,
            "IPv6" to ipv6Addresses
        )
        val familyMessages = mutableListOf<String>()
        var anyFamilyReachable = false
        val startedAt = SystemClock.elapsedRealtime()

        for ((familyName, familyAddresses) in addressGroups) {
            if (familyAddresses.isEmpty()) {
                familyMessages += "$familyName: DNS-адреса не найдены"
                continue
            }

            var familyReachable = false
            var familyFailure: Exception? = null
            // Give each address family its own timeout budget. One missing or
            // blocked family must not hide a working path over the other one.
            val deadline = SystemClock.elapsedRealtime() + timeoutMs
            for (address in familyAddresses) {
                val remainingMs = (deadline - SystemClock.elapsedRealtime())
                    .coerceAtLeast(0L)
                    .coerceAtMost(Int.MAX_VALUE.toLong())
                    .toInt()
                if (remainingMs == 0) {
                    familyFailure = java.net.SocketTimeoutException()
                    break
                }
                try {
                    network.socketFactory.createSocket().use { socket ->
                        socket.connect(InetSocketAddress(address, config.port), remainingMs)
                    }
                    familyReachable = true
                    break
                } catch (failure: Exception) {
                    familyFailure = failure
                }
            }

            if (familyReachable) {
                anyFamilyReachable = true
                familyMessages += "$familyName: TCP доступен (${familyAddresses.size} DNS-адреса)"
            } else {
                val reason = when (familyFailure) {
                    is java.net.SocketTimeoutException -> "тайм-аут"
                    is java.net.ConnectException -> "соединение отклонено или порт недоступен"
                    else -> "ошибка TCP"
                }
                familyMessages += "$familyName: TCP недоступен (${familyAddresses.size} DNS-адреса; $reason)"
            }
        }

        val details = "DNS: IPv4 ${familyCounts.ipv4}, IPv6 ${familyCounts.ipv6}. " +
            familyMessages.joinToString("; ")
        if (anyFamilyReachable) {
            val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0)
            ProxyDiagnosticResult(
                true, elapsed,
                "TCP-порт сервера доступен хотя бы по одному семейству адресов. $details",
                ProxyDiagnosticStage.TCP
            )
        } else {
            ProxyDiagnosticResult(
                false, null,
                "TCP-порт сервера недоступен по IPv4 и IPv6. $details",
                ProxyDiagnosticStage.TCP
            )
        }
    }

    /**
     * Verifies SOCKS5 CONNECT, a certificate-validated TLS handshake and an
     * HTTP response through the running local Xray listener. This does not
     * start Xray and must only be called while the local proxy service is active.
     * The destination is sent as a domain name, so DNS resolution is performed by Xray.
     */
    suspend fun checkHttpsThroughLocalSocks(
        localPort: Int = XrayConfigBuilder.LOCAL_PROXY_PORT,
        destinationHost: String = "www.youtube.com",
        destinationPort: Int = 443,
        timeoutMs: Int = 5_000
    ): ProxyDiagnosticResult = withContext(Dispatchers.IO) {
        require(localPort in 1..65535) { "Некорректный локальный SOCKS-порт." }
        require(isSafeDiagnosticHost(destinationHost)) {
            "Некорректное имя узла для проверки."
        }
        require(destinationPort in 1..65535) { "Некорректный порт назначения." }
        require(timeoutMs > 0) { "Тайм-аут должен быть положительным." }

        val startedAt = SystemClock.elapsedRealtime()
        var httpStatusCode: Int? = null
        var stage = ProxyDiagnosticStage.SOCKS5
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", localPort), timeoutMs)
                socket.soTimeout = timeoutMs
                val output = socket.getOutputStream()
                val input = socket.getInputStream()

                // SOCKS5 greeting: version 5, one method, no authentication.
                output.write(byteArrayOf(0x05, 0x01, 0x00))
                output.flush()
                val greeting = readSocksBytes(input, 2)
                if (greeting[0] != 0x05.toByte() || greeting[1] != 0x00.toByte()) {
                    return@withContext ProxyDiagnosticResult(
                        false, null, "Локальный SOCKS5 не принял метод без авторизации.",
                        stage = ProxyDiagnosticStage.SOCKS5
                    )
                }

                val host = destinationHost.toByteArray(Charsets.UTF_8)
                output.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, host.size.toByte()))
                output.write(host)
                output.write(byteArrayOf((destinationPort ushr 8).toByte(), destinationPort.toByte()))
                output.flush()

                val replyStatus = readSocks5ConnectReply(input)
                if (replyStatus != SOCKS5_REPLY_SUCCEEDED) {
                    return@withContext ProxyDiagnosticResult(
                        false, null,
                        "SOCKS5: ${socks5ConnectFailureMessage(replyStatus)} (код 0x${replyStatus.toString(16).uppercase().padStart(2, '0')}).",
                        stage = ProxyDiagnosticStage.SOCKS5
                    )
                }

                // Validate the certificate chain and requested hostname.
                stage = ProxyDiagnosticStage.TLS
                val tlsFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val tlsSocket = tlsFactory.createSocket(
                    socket, destinationHost, destinationPort, true
                ) as SSLSocket
                tlsSocket.use { secureSocket ->
                    secureSocket.soTimeout = timeoutMs
                    secureSocket.startHandshake()
                    if (!HttpsURLConnection.getDefaultHostnameVerifier()
                            .verify(destinationHost, secureSocket.session)
                    ) {
                        throw SSLHandshakeException("TLS hostname verification failed.")
                    }

                    // A TLS handshake alone does not prove that the destination
                    // HTTP service responds. Ask YouTube's lightweight endpoint.
                    stage = ProxyDiagnosticStage.HTTP
                    val requestPath = if (
                        destinationHost.equals("www.youtube.com", ignoreCase = true) &&
                        destinationPort == 443
                    ) "/generate_204" else "/"
                    val writer = OutputStreamWriter(secureSocket.outputStream, Charsets.US_ASCII)
                    writer.write("GET $requestPath HTTP/1.1\r\n")
                    writer.write("Host: $destinationHost\r\n")
                    writer.write("User-Agent: YUNO-Diagnostics/1.0\r\n")
                    writer.write("Accept: */*\r\n")
                    writer.write("Connection: close\r\n\r\n")
                    writer.flush()

                    val statusLine = BufferedReader(
                        InputStreamReader(secureSocket.inputStream, Charsets.US_ASCII)
                    ).readLine() ?: throw IOException("Empty HTTP response.")
                    val statusCode = parseHttpStatusCode(statusLine)
                        ?: throw IOException("Invalid HTTP status line.")
                    httpStatusCode = statusCode
                    if (statusCode !in 200..299) {
                        return@withContext ProxyDiagnosticResult(
                            false, null, "HTTPS-маршрут работает, но $destinationHost вернул HTTP $statusCode.",
                            stage = ProxyDiagnosticStage.HTTP
                        )
                    }
                }
            }
            val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0)
            ProxyDiagnosticResult(
                true, elapsed,
                "Xray получил HTTP $httpStatusCode от $destinationHost через SOCKS5 с проверкой TLS-сертификата.",
                stage = ProxyDiagnosticStage.HTTP
            )
        } catch (_: java.net.SocketTimeoutException) {
            ProxyDiagnosticResult(false, null, "Тайм-аут проверки маршрута через Xray.", stage)
        } catch (_: SSLHandshakeException) {
            ProxyDiagnosticResult(false, null, "TLS-проверка не прошла: сертификат или имя узла не подтверждены.", ProxyDiagnosticStage.TLS)
        } catch (_: java.net.ConnectException) {
            ProxyDiagnosticResult(false, null, "Локальный SOCKS5 не запущен или недоступен.", ProxyDiagnosticStage.SOCKS5)
        } catch (_: Exception) {
            ProxyDiagnosticResult(false, null, "Не удалось проверить соединение через локальный SOCKS5.", stage)
        }
    }

    private fun findPhysicalNetwork(connectivity: ConnectivityManager): Network? =
        connectivity.allNetworks.mapNotNull { network ->
            val capabilities = connectivity.getNetworkCapabilities(network)
                ?: return@mapNotNull null
            if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            ) return@mapNotNull null
            network to capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.sortedByDescending { it.second }.firstOrNull()?.first
}

private const val SOCKS5_REPLY_SUCCEEDED = 0x00

/** Return the SOCKS5 REP code after consuming the complete CONNECT reply. */
internal fun readSocks5ConnectReply(input: InputStream): Int {
    val header = readSocksBytes(input, 4)
    if (header[0] != 0x05.toByte()) throw IOException("Invalid SOCKS version.")
    if (header[2] != 0.toByte()) throw IOException("Invalid SOCKS reserved field.")
    val status = header[1].toInt() and 0xff
    val addressLength = when (header[3].toInt() and 0xff) {
        0x01 -> 4
        0x03 -> {
            val domainLength = readSocksBytes(input, 1)[0].toInt() and 0xff
            if (domainLength == 0) throw IOException("Empty SOCKS bind domain.")
            domainLength
        }
        0x04 -> 16
        else -> throw IOException("Invalid SOCKS address type.")
    }
    readSocksBytes(input, addressLength + 2)
    return status
}

/** Translate RFC 1928 SOCKS5 REP codes into actionable diagnostic messages. */
internal fun socks5ConnectFailureMessage(status: Int): String = when (status) {
    0x00 -> "соединение установлено"
    0x01 -> "общая ошибка прокси-сервера"
    0x02 -> "соединение запрещено правилами сервера"
    0x03 -> "сеть назначения недоступна"
    0x04 -> "узел назначения недоступен"
    0x05 -> "соединение отклонено узлом назначения"
    0x06 -> "время жизни запроса истекло"
    0x07 -> "команда CONNECT не поддерживается сервером"
    0x08 -> "тип адреса назначения не поддерживается сервером"
    else -> "неизвестная ошибка SOCKS5"
}

private fun readSocksBytes(input: InputStream, count: Int): ByteArray {
    val bytes = ByteArray(count)
    var offset = 0
    while (offset < count) {
        val read = input.read(bytes, offset, count - offset)
        if (read < 0) throw IOException("Unexpected end of SOCKS5 response.")
        offset += read
    }
    return bytes
}
