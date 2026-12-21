// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.util.Base64
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Parsed representation of a single proxy entry.
 *
 * rawConfig is retained for a future VPN-core adapter. It must never be logged:
 * it can contain UUIDs, passwords, private keys, or other credentials.
 */
enum class ProxyProtocol {
    VLESS, VMESS, SHADOWSOCKS, SOCKS5, TROJAN, HYSTERIA2
}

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
 * Imports the public URI formats documented by Happ:
 * vless, vmess, ss, socks, trojan, hysteria2 and hy2.
 *
 * This parser does not establish a VPN connection. Encrypted Happ-specific
 * subscriptions and arbitrary Xray JSON are deliberately rejected until a
 * compatible core adapter can validate and execute them safely.
 */
object HappConfigParser {
    fun parse(input: String): ConfigImportResult {
        val text = input.trim()
        if (text.isEmpty()) return ConfigImportResult.Failure("Пустая конфигурация")

        if (text.startsWith("happ://crypto", ignoreCase = true) || text.startsWith("happ://crypt", ignoreCase = true)) {
            return ConfigImportResult.Failure(
                "Зашифрованные подписки Happ пока нельзя импортировать: формат требует отдельной совместимой реализации."
            )
        }

        val candidates = text.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .flatMap { line ->
                if (line.startsWith("[") && line.endsWith("]")) {
                    runCatching {
                        val array = org.json.JSONArray(line)
                        (0 until array.length()).asSequence().map { array.optString(it) }
                    }.getOrElse { sequenceOf(line) }
                } else sequenceOf(line)
            }
            .toList()

        val decodedLines = if (candidates.size == 1 && !hasSupportedScheme(candidates.first())) {
            decodeSubscription(candidates.first()) ?: candidates
        } else candidates

        val configs = mutableListOf<ProxyConfig>()
        val errors = mutableListOf<String>()
        decodedLines.forEachIndexed { index, line ->
            when (val parsed = parseOne(line)) {
                is OneResult.Valid -> configs += parsed.config
                is OneResult.Invalid -> errors += "Строка ${index + 1}: ${parsed.reason}"
            }
        }

        return when {
            configs.isNotEmpty() -> ConfigImportResult.Success(configs.distinctBy { it.id })
            else -> ConfigImportResult.Failure(
                errors.firstOrNull() ?: "Не найдено поддерживаемых конфигураций."
            )
        }
    }

    private sealed interface OneResult {
        data class Valid(val config: ProxyConfig) : OneResult
        data class Invalid(val reason: String) : OneResult
    }

    private fun parseOne(raw: String): OneResult {
        val value = raw.trim()
        if (value.startsWith("{")) return OneResult.Invalid(
            "JSON-конфигурации Xray пока не поддерживаются; импорт будет добавлен вместе с VPN-ядром."
        )
        return try {
            when {
                value.startsWith("vmess://", true) -> parseVmess(value)
                value.startsWith("ss://", true) -> parseShadowsocks(value)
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
            "socks", "socks5" -> ProxyProtocol.SOCKS5
            "hysteria2", "hy2" -> ProxyProtocol.HYSTERIA2
            else -> return OneResult.Invalid("Протокол $scheme не поддерживается")
        }
        val host = uri.host ?: return OneResult.Invalid("Не указан сервер")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: return OneResult.Invalid("Не указан корректный порт")
        val userInfo = uri.rawUserInfo.orEmpty()
        val decodedUserInfo = decode(userInfo)
        val parts = decodedUserInfo.split(":", limit = 2)
        val query = parseQuery(uri.rawQuery)
        val credential = parts.firstOrNull().orEmpty()
        val secret = parts.getOrNull(1)

        if (protocol == ProxyProtocol.VLESS && credential.isBlank()) {
            return OneResult.Invalid("В VLESS не указан UUID")
        }
        if (protocol == ProxyProtocol.TROJAN && credential.isBlank()) {
            return OneResult.Invalid("В Trojan не указан пароль")
        }
        if (protocol == ProxyProtocol.HYSTERIA2 && credential.isBlank()) {
            return OneResult.Invalid("В Hysteria2 не указан пароль")
        }

        val name = decode(uri.rawFragment.orEmpty()).ifBlank { "$scheme • $host:$port" }
        return OneResult.Valid(
            ProxyConfig(
                id = stableId(raw), name = name, protocol = protocol,
                server = host, port = port,
                username = when (protocol) {
                    ProxyProtocol.VLESS, ProxyProtocol.SOCKS5 -> credential
                    else -> null
                },
                password = when (protocol) {
                    ProxyProtocol.TROJAN, ProxyProtocol.HYSTERIA2 -> credential
                    ProxyProtocol.SOCKS5 -> secret
                    else -> null
                },
                parameters = query,
                rawConfig = raw
            )
        )
    }

    private fun parseVmess(raw: String): OneResult {
        val payload = raw.substringAfter("vmess://", "")
        val jsonText = decodeBase64(payload)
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
            put("aid", json.optString("aid", "0"))
            put("net", json.optString("net"))
            put("type", json.optString("type"))
            put("host", json.optString("host"))
            put("path", json.optString("path"))
            put("tls", json.optString("tls"))
            put("sni", json.optString("sni"))
            put("scy", json.optString("scy"))
        }.filterValues { it.isNotBlank() }
        return OneResult.Valid(
            ProxyConfig(stableId(raw), name, ProxyProtocol.VMESS, host, port,
                username = uuid, parameters = params, rawConfig = raw)
        )
    }

    private fun parseShadowsocks(raw: String): OneResult {
        val body = raw.substringAfter("ss://", "")
        val withoutFragment = body.substringBefore("#")
        val decodedWhole = decodeBase64(withoutFragment)
        val uriStyle = if (withoutFragment.contains("@")) withoutFragment else decodedWhole
            ?: return OneResult.Invalid("Не удалось декодировать Shadowsocks")
        val at = uriStyle.lastIndexOf('@')
        if (at <= 0) return OneResult.Invalid("Неверный формат Shadowsocks")
        val credentials = decodeBase64(uriStyle.substring(0, at))
            ?: uriStyle.substring(0, at)
        val separator = credentials.indexOf(':')
        if (separator <= 0) return OneResult.Invalid("Не указаны метод и пароль")
        val method = credentials.substring(0, separator)
        val password = credentials.substring(separator + 1)
        val endpoint = URI("ss://" + uriStyle.substring(at + 1))
        val host = endpoint.host ?: return OneResult.Invalid("Не указан сервер Shadowsocks")
        val port = endpoint.port.takeIf { it in 1..65535 }
            ?: return OneResult.Invalid("Не указан порт Shadowsocks")
        val name = decode(raw.substringAfter("#", "")).ifBlank { "Shadowsocks • $host:$port" }
        return OneResult.Valid(
            ProxyConfig(stableId(raw), name, ProxyProtocol.SHADOWSOCKS, host, port,
                password = password, method = method, rawConfig = raw)
        )
    }

    private fun decodeSubscription(value: String): List<String>? {
        val decoded = decodeBase64(value) ?: return null
        val lines = decoded.lineSequence().map(String::trim)
            .filter { hasSupportedScheme(it) }.toList()
        return lines.takeIf { it.isNotEmpty() }
    }

    private fun hasSupportedScheme(value: String): Boolean =
        listOf("vless://", "vmess://", "ss://", "socks://", "socks5://",
            "trojan://", "hysteria2://", "hy2://").any { value.startsWith(it, true) }

    private fun parseQuery(query: String?): Map<String, String> =
        query.orEmpty().split("&").filter { it.isNotBlank() }.mapNotNull { item ->
            val split = item.split("=", limit = 2)
            if (split.size == 2) decode(split[0]) to decode(split[1]) else null
        }.toMap()

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name()) }
            .getOrDefault(value)

    private fun decodeBase64(value: String): String? {
        val clean = value.substringBefore("?").replace('-', '+').replace('_', '/')
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        return runCatching {
            String(Base64.decode(padded, Base64.DEFAULT), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun stableId(value: String): String =
        value.hashCode().toUInt().toString(16)
}
