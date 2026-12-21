// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.util.Base64
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

enum class ProxyProtocol { VLESS, VMESS, SHADOWSOCKS, SOCKS5, TROJAN, HYSTERIA2 }

data class ProxyConfig(
    val id: String,
    val name: String,
    val protocol: ProxyProtocol,
    val server: String,
    val port: Int,
    val username: String? = null,
    val password: String? = null,
    val method: String? = null,
    val parameters: Map<String, String> = emptyMap(),
    val rawConfig: String
)

sealed interface ConfigImportResult {
    data class Success(val configs: List<ProxyConfig>) : ConfigImportResult
    data class Failure(val message: String) : ConfigImportResult
}

/**
 * Parses public Happ-compatible share links. This does not establish a VPN.
 * rawConfig may contain credentials and must never be written to logs.
 */
object HappConfigParser {
    fun parse(input: String): ConfigImportResult {
        val text = input.trim()
        if (text.isEmpty()) return ConfigImportResult.Failure("Пустая конфигурация")
        if (text.startsWith("happ://crypto", true) || text.startsWith("happ://crypt", true)) {
            return ConfigImportResult.Failure(
                "Зашифрованные подписки Happ пока не поддерживаются: нужен отдельный совместимый механизм расшифровки."
            )
        }

        val candidates = text.lineSequence().map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
        val decodedLines = if (candidates.size == 1 && !hasSupportedScheme(candidates.first())) {
            decodeSubscription(candidates.first()) ?: candidates
        } else candidates

        val configs = mutableListOf<ProxyConfig>()
        val errors = mutableListOf<String>()
        decodedLines.forEachIndexed { index, line ->
            when (val result = parseOne(line)) {
                is OneResult.Valid -> configs += result.config
                is OneResult.Invalid -> errors += "Строка ${index + 1}: ${result.reason}"
            }
        }
        return if (configs.isNotEmpty()) {
            ConfigImportResult.Success(configs.distinctBy { it.id })
        } else {
            ConfigImportResult.Failure(errors.firstOrNull() ?: "Не найдено поддерживаемых конфигураций.")
        }
    }

    private sealed interface OneResult {
        data class Valid(val config: ProxyConfig) : OneResult
        data class Invalid(val reason: String) : OneResult
    }

    private fun parseOne(raw: String): OneResult {
        val value = raw.trim()
        if (value.startsWith("{") || value.startsWith("[")) {
            return OneResult.Invalid("JSON-профили Xray пока не поддерживаются.")
        }
        return try {
            when {
                value.startsWith("vmess://", true) -> parseVmess(value)
                value.startsWith("ss://", true) -> parseShadowsocks(value)
                value.startsWith("socks://", true) || value.startsWith("socks5://", true) -> parseSocks(value)
                else -> parseUri(value)
            }
        } catch (_: Exception) {
            OneResult.Invalid("Неверный формат или отсутствуют обязательные параметры.")
        }
    }

    private fun parseUri(raw: String): OneResult {
        val uri = URI(raw)
        val scheme = uri.scheme?.lowercase() ?: return OneResult.Invalid("Нет схемы протокола")
        val protocol = when (scheme) {
            "vless" -> ProxyProtocol.VLESS
            "trojan" -> ProxyProtocol.TROJAN
            "hysteria2", "hy2" -> ProxyProtocol.HYSTERIA2
            else -> return OneResult.Invalid("Протокол $scheme не поддерживается")
        }
        val host = uri.host ?: return OneResult.Invalid("Не указан сервер")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: return OneResult.Invalid("Не указан корректный порт")
        val parts = decode(uri.rawUserInfo.orEmpty()).split(":", limit = 2)
        val credential = parts.firstOrNull().orEmpty()
        val query = parseQuery(uri.rawQuery)
        if (protocol == ProxyProtocol.VLESS && credential.isBlank()) {
            return OneResult.Invalid("В VLESS не указан UUID")
        }
        val password = when (protocol) {
            ProxyProtocol.TROJAN, ProxyProtocol.HYSTERIA2 -> credential.ifBlank { query["auth"].orEmpty() }
            else -> null
        }
        if (protocol in setOf(ProxyProtocol.TROJAN, ProxyProtocol.HYSTERIA2) && password.isNullOrBlank()) {
            return OneResult.Invalid("Не указан пароль")
        }
        val (name, fragmentParameters) = parseFragment(uri.rawFragment)
        return OneResult.Valid(
            ProxyConfig(
                id = stableId(raw),
                name = name.ifBlank { "$scheme • $host:$port" },
                protocol = protocol,
                server = host,
                port = port,
                username = if (protocol == ProxyProtocol.VLESS) credential else null,
                password = password,
                parameters = query + fragmentParameters,
                rawConfig = raw
            )
        )
    }

    private fun parseSocks(raw: String): OneResult {
        val body = raw.substringAfter("://", "")
        val address = body.substringBefore("#")
        val decodedWhole = decodeBase64(address)
        val normalized = when {
            address.contains("@") -> address
            decodedWhole?.contains("@") == true -> decodedWhole.removePrefix("socks://")
            else -> address
        }
        val uri = URI("socks://$normalized")
        val host = uri.host ?: return OneResult.Invalid("Не удалось прочитать сервер SOCKS5")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: return OneResult.Invalid("Не указан корректный порт SOCKS5")
        var credentials = decode(uri.rawUserInfo.orEmpty())
        if (credentials.isNotBlank() && !credentials.contains(":")) {
            credentials = decodeBase64(credentials) ?: credentials
        }
        val parts = credentials.split(":", limit = 2)
        val (name, fragmentParameters) = parseFragment(
            raw.substringAfter("#", "").takeIf { raw.contains("#") }
        )
        return OneResult.Valid(
            ProxyConfig(
                id = stableId(raw),
                name = name.ifBlank { "SOCKS5 • $host:$port" },
                protocol = ProxyProtocol.SOCKS5,
                server = host,
                port = port,
                username = parts.getOrNull(0)?.takeIf { it.isNotBlank() },
                password = parts.getOrNull(1)?.takeIf { it.isNotBlank() },
                parameters = fragmentParameters,
                rawConfig = raw
            )
        )
    }

    private fun parseVmess(raw: String): OneResult {
        val jsonText = decodeBase64(raw.substringAfter("vmess://", ""))
            ?: return OneResult.Invalid("Не удалось декодировать VMess")
        val json = JSONObject(jsonText)
        val host = json.optString("add").takeIf { it.isNotBlank() }
            ?: return OneResult.Invalid("В VMess не указан сервер")
        val port = json.optString("port").toIntOrNull()?.takeIf { it in 1..65535 }
            ?: return OneResult.Invalid("В VMess указан некорректный порт")
        val uuid = json.optString("id").takeIf { it.isNotBlank() }
            ?: return OneResult.Invalid("В VMess не указан UUID")
        val name = json.optString("ps").ifBlank { "VMess • $host:$port" }
        val params = buildMap {
            listOf("aid", "net", "type", "host", "path", "tls", "sni", "scy", "alpn", "fp")
                .forEach { key -> json.optString(key).takeIf { it.isNotBlank() }?.let { put(key, it) } }
            json.optString("serverDescription").takeIf { it.isNotBlank() }
                ?.let { put("serverDescription", it) }
        }
        return OneResult.Valid(
            ProxyConfig(stableId(raw), name, ProxyProtocol.VMESS, host, port,
                username = uuid, parameters = params, rawConfig = raw)
        )
    }

    private fun parseShadowsocks(raw: String): OneResult {
        val body = raw.substringAfter("ss://", "").substringBefore("#")
        val decodedWhole = decodeBase64(body)
        val uriStyle = if (body.contains("@")) body else decodedWhole
            ?: return OneResult.Invalid("Не удалось декодировать Shadowsocks")
        val at = uriStyle.lastIndexOf('@')
        if (at <= 0) return OneResult.Invalid("Неверный формат Shadowsocks")
        val credentials = decodeBase64(uriStyle.substring(0, at)) ?: decode(uriStyle.substring(0, at))
        val separator = credentials.indexOf(':')
        if (separator <= 0) return OneResult.Invalid("Не указаны метод и пароль")
        val endpoint = URI("ss://" + uriStyle.substring(at + 1))
        val host = endpoint.host ?: return OneResult.Invalid("Не указан сервер Shadowsocks")
        val port = endpoint.port.takeIf { it in 1..65535 }
            ?: return OneResult.Invalid("Не указан порт Shadowsocks")
        val (name, fragmentParameters) = parseFragment(
            raw.substringAfter("#", "").takeIf { raw.contains("#") }
        )
        return OneResult.Valid(
            ProxyConfig(
                stableId(raw), name.ifBlank { "Shadowsocks • $host:$port" },
                ProxyProtocol.SHADOWSOCKS, host, port,
                password = credentials.substring(separator + 1),
                method = credentials.substring(0, separator),
                parameters = fragmentParameters, rawConfig = raw
            )
        )
    }

    private fun parseFragment(fragment: String?): Pair<String, Map<String, String>> {
        if (fragment.isNullOrBlank()) return "" to emptyMap()
        val parts = fragment.split("?", limit = 2)
        val title = decode(parts.first()).take(30)
        val query = parseQuery(parts.getOrNull(1))
        val description = query["serverDescription"]?.let { decodeBase64(it) ?: it }
        return title to if (description.isNullOrBlank()) query else query + ("serverDescription" to description)
    }

    private fun decodeSubscription(value: String): List<String>? {
        val decoded = decodeBase64(value) ?: return null
        return decoded.lineSequence().map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") && hasSupportedScheme(it) }
            .toList().takeIf { it.isNotEmpty() }
    }

    private fun hasSupportedScheme(value: String): Boolean =
        listOf("vless://", "vmess://", "ss://", "socks://", "socks5://",
            "trojan://", "hysteria2://", "hy2://").any { value.startsWith(it, true) }

    private fun parseQuery(query: String?): Map<String, String> =
        query.orEmpty().split("&").filter { it.isNotBlank() }.mapNotNull { item ->
            val pair = item.split("=", limit = 2)
            if (pair.size == 2) decode(pair[0]) to decode(pair[1]) else null
        }.toMap()

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name()) }
            .getOrDefault(value)

    private fun decodeBase64(value: String): String? {
        val clean = value.substringBefore("?").replace('-', '+').replace('_', '/')
        if (clean.isBlank()) return null
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        return runCatching { String(Base64.decode(padded, Base64.DEFAULT), StandardCharsets.UTF_8) }.getOrNull()
    }

    private fun stableId(value: String): String = value.hashCode().toUInt().toString(16)
}