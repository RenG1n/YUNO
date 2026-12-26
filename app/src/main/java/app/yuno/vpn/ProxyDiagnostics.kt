// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import java.net.InetSocketAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ProxyDiagnosticResult(
    val reachable: Boolean?,
    val latencyMs: Long?,
    val message: String
)

/**
 * Tests only TCP reachability of the configured proxy endpoint over a physical
 * network. It does not authenticate to the proxy or prove that Xray routing
 * and remote Internet access work.
 */
object ProxyDiagnostics {
    suspend fun check(
        config: ProxyConfig,
        connectivity: ConnectivityManager,
        timeoutMs: Int = 4_000
    ): ProxyDiagnosticResult = withContext(Dispatchers.IO) {
        if (config.protocol == ProxyProtocol.HYSTERIA2) {
            return@withContext ProxyDiagnosticResult(
                null, null,
                "Hysteria2 использует UDP. TCP-проверка неприменима; нужна проверка handshake Xray."
            )
        }
        val network = findPhysicalNetwork(connectivity)
            ?: return@withContext ProxyDiagnosticResult(false, null, "Нет доступной физической сети.")

        val addresses = try {
            network.getAllByName(config.server).toList()
        } catch (_: Exception) {
            return@withContext ProxyDiagnosticResult(false, null, "Не удалось разрешить адрес сервера через DNS.")
        }
        if (addresses.isEmpty()) {
            return@withContext ProxyDiagnosticResult(false, null, "DNS не вернул адресов сервера.")
        }

        var lastFailure: Exception? = null
        for (address in addresses) {
            val startedAt = SystemClock.elapsedRealtime()
            try {
                network.socketFactory.createSocket().use { socket ->
                    socket.connect(InetSocketAddress(address, config.port), timeoutMs)
                }
                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0)
                return@withContext ProxyDiagnosticResult(true, elapsed, "TCP-порт сервера доступен.")
            } catch (failure: Exception) {
                lastFailure = failure
            }
        }

        val reason = when (lastFailure) {
            is java.net.SocketTimeoutException -> "Сервер не ответил за ${timeoutMs / 1000} сек."
            is java.net.ConnectException -> "Сервер отклонил TCP-соединение или порт недоступен."
            else -> "Не удалось установить TCP-соединение с сервером."
        }
        ProxyDiagnosticResult(false, null, reason)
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
