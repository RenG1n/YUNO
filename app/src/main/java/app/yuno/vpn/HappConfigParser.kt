// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

enum class ProxyProtocol { VLESS, VMESS, SHADOWSOCKS, SOCKS5, TROJAN, HYSTERIA2, WIREGUARD }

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
    val rawConfig: String,
    val secretKey: String? = null
)

sealed interface ConfigImportResult {
    data class Success(val configs: List<ProxyConfig>) : ConfigImportResult
    data class Failure(val message: String) : ConfigImportResult
}

/**
 * Parses public Happ-compatible share links and ordinary Xray JSON outbound profiles. This does not establish a VPN.
 * rawConfig may contain credentials and must never be written to logs.
 */
object HappConfigParser {
    fun parse(input: String): ConfigImportResult {
        val text = input.trim()
        if (text.isEmpty()) return ConfigImportResult.Failure("Пустая конфигурация")
        if (text.startsWith("{") || text.startsWith("[")) {
            return parseJsonProfiles(text)
        }
        if (text.startsWith("happ://crypto", true) || text.startsWith("happ://crypt", true)) {
            return ConfigImportResult.Failure(
                "Зашифрованные подписки Happ пока не поддерживаются: нужен отдельный совместимый механизм расшифровки."
            )
        }

        val candidates = text.lineSequence().map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
        if (candidates.size == 1 && !hasSupportedScheme(candidates.first())) {
            val decoded = decodeBase64(candidates.first())?.trim()
            if (decoded != null && (decoded.startsWith("{") || decoded.startsWith("["))) {
                return parseJsonProfiles(decoded)
            }
        }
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

    /**
     * Imports ordinary Xray JSON outbounds and arrays of outbounds. Encrypted
     * Happ subscription containers are deliberately handled separately.
     */
    private fun parseJsonProfiles(text: String): ConfigImportResult = try {
        val outbounds = if (text.trimStart().startsWith("[")) {
            JSONArray(text)
        } else {
            val root = JSONObject(text)
            root.optJSONArray("outbounds") ?: JSONArray().put(root)
        }
        val parsed = mutableListOf<ProxyConfig>()
        val errors = mutableListOf<String>()
        for (index in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(index) ?: continue
            runCatching { parseXrayOutbound(outbound, text) }
                .onSuccess { parsed += it }
                .onFailure { errors += it.message.orEmpty() }
        }
        if (parsed.isNotEmpty()) {
            ConfigImportResult.Success(parsed.distinctBy { it.id })
        } else {
            ConfigImportResult.Failure(
                errors.firstOrNull()?.takeIf { it.isNotBlank() }
                    ?: "В JSON не найдено поддерживаемых Xray outbound-конфигураций."
            )
        }
    } catch (_: Exception) {
        ConfigImportResult.Failure("Не удалось прочитать JSON-конфигурацию.")
    }

    private fun parseXrayOutbound(outbound: JSONObject, raw: String): ProxyConfig {
        val protocol = when (outbound.optString("protocol").lowercase()) {
            "vless" -> ProxyProtocol.VLESS
            "vmess" -> ProxyProtocol.VMESS
            "shadowsocks" -> ProxyProtocol.SHADOWSOCKS
            "socks" -> ProxyProtocol.SOCKS5
            "trojan" -> ProxyProtocol.TROJAN
            "hysteria", "hysteria2", "hy2" -> ProxyProtocol.HYSTERIA2
            "wireguard" -> ProxyProtocol.WIREGUARD
            else -> error("Неподдерживаемый JSON outbound.")
        }
        val settings = outbound.optJSONObject("settings") ?: error("В outbound отсутствует settings.")
        val endpoint: JSONObject
        val user: JSONObject?
        when (protocol) {
            ProxyProtocol.VLESS, ProxyProtocol.VMESS -> {
                endpoint = settings.optJSONArray("vnext")?.optJSONObject(0)
                    ?: error("В outbound отсутствует vnext.")
                user = endpoint.optJSONArray("users")?.optJSONObject(0)
                    ?: error("В outbound отсутствует пользователь.")
            }
            ProxyProtocol.WIREGUARD -> {
                endpoint = settings.optJSONArray("peers")?.optJSONObject(0)
                    ?: error("В WireGuard отсутствует peer.")
                user = null
            }
            else -> {
                endpoint = settings.optJSONArray("servers")?.optJSONObject(0)
                    ?: settings
                user = endpoint.optJSONArray("users")?.optJSONObject(0)
            }
        }
        val (server, port) = if (protocol == ProxyProtocol.WIREGUARD) {
            parseWireGuardEndpoint(endpoint.optString("endpoint"))
        } else {
            val host = endpoint.optString("address").ifBlank {
                endpoint.optString("server")
            }.takeIf { it.isNotBlank() } ?: error("В JSON не указан адрес сервера.")
            val remotePort = endpoint.optInt("port", -1).takeIf { it in 1..65535 }
                ?: error("В JSON указан некорректный порт.")
            host to remotePort
        }
        val parameters = linkedMapOf<String, String>()
        fun add(key: String, value: String?) {
            if (!value.isNullOrBlank()) parameters[key] = value
        }
        when (protocol) {
            ProxyProtocol.VLESS -> add("flow", user?.optString("flow"))
            ProxyProtocol.VMESS -> {
                add("aid", user?.optInt("alterId", 0)?.toString())
                add("scy", user?.optString("security"))
            }
            ProxyProtocol.WIREGUARD -> {
                add("publicKey", endpoint.optString("publicKey"))
                add("preSharedKey", endpoint.optString("preSharedKey"))
                add("allowedIPs", jsonStringList(endpoint.optJSONArray("allowedIPs")))
                add("address", jsonStringList(settings.optJSONArray("address")))
                add("mtu", settings.optInt("mtu", 1420).toString())
                add("keepAlive", endpoint.optInt("keepAlive", 0).takeIf { it > 0 }?.toString())
            }
            else -> Unit
        }

        val stream = outbound.optJSONObject("streamSettings")
        if (stream != null) {
            add("net", stream.optString("network"))
            add("security", stream.optString("security"))
            val tls = stream.optJSONObject("tlsSettings")
            val reality = stream.optJSONObject("realitySettings")
            add("sni", tls?.optString("serverName") ?: reality?.optString("serverName"))
            add("fp", tls?.optString("fingerprint") ?: reality?.optString("fingerprint"))
            add("alpn", jsonStringList(tls?.optJSONArray("alpn") ?: reality?.optJSONArray("alpn")))
            if (tls?.optBoolean("allowInsecure", false) == true) add("insecure", "1")
            add("pbk", reality?.optString("publicKey"))
            add("sid", reality?.optString("shortId"))
            add("spx", reality?.optString("spiderX"))

            stream.optJSONObject("wsSettings")?.let { ws ->
                add("path", ws.optString("path"))
                add("host", ws.optJSONObject("headers")?.optString("Host"))
            }
            stream.optJSONObject("grpcSettings")?.let { grpc ->
                add("serviceName", grpc.optString("serviceName"))
                if (grpc.optBoolean("multiMode", false)) add("mode", "multi")
            }
            stream.optJSONObject("httpupgradeSettings")?.let { upgrade ->
                add("path", upgrade.optString("path"))
                add("host", upgrade.optString("host"))
            }
            stream.optJSONObject("httpSettings")?.let { http ->
                add("path", http.optString("path"))
                add("host", jsonStringList(http.optJSONArray("host")))
            }
            stream.optJSONObject("tcpSettings")?.optJSONObject("header")?.let { header ->
                add("headerType", header.optString("type"))
                header.optJSONObject("request")?.let { request ->
                    add("path", jsonStringList(request.optJSONArray("path")))
                    add("host", jsonStringList(request.optJSONObject("headers")?.optJSONArray("Host")))
                }
            }
        }

        val username = when (protocol) {
            ProxyProtocol.VLESS, ProxyProtocol.VMESS -> user?.optString("id")
            ProxyProtocol.SOCKS5 -> user?.optString("user")
            else -> null
        }?.takeIf { it.isNotBlank() }
        val password = when (protocol) {
            ProxyProtocol.TROJAN, ProxyProtocol.HYSTERIA2 -> endpoint.optString("password")
                .ifBlank { settings.optString("password") }
            ProxyProtocol.SHADOWSOCKS -> endpoint.optString("password")
            ProxyProtocol.SOCKS5 -> user?.optString("pass")
            else -> null
        }?.takeIf { it.isNotBlank() }
        val method = if (protocol == ProxyProtocol.SHADOWSOCKS) {
            endpoint.optString("method").takeIf { it.isNotBlank() }
        } else null

        if (protocol in setOf(ProxyProtocol.VLESS, ProxyProtocol.VMESS) && username == null) {
            error("В JSON отсутствует UUID пользователя.")
        }
        if (protocol in setOf(ProxyProtocol.TROJAN, ProxyProtocol.HYSTERIA2, ProxyProtocol.SHADOWSOCKS) &&
            password == null
        ) error("В JSON отсутствует пароль.")
        if (protocol == ProxyProtocol.SHADOWSOCKS && method == null) {
            error("В JSON отсутствует метод Shadowsocks.")
        }
        val secretKey = if (protocol == ProxyProtocol.WIREGUARD) {
            settings.optString("secretKey").takeIf { it.isNotBlank() }
                ?: error("В Xray WireGuard JSON отсутствует secretKey.")
        } else null
        if (protocol == ProxyProtocol.WIREGUARD) {
            requireValidWireGuardKey(secretKey.orEmpty(), "secretKey")
            requireValidWireGuardKey(endpoint.optString("publicKey"), "publicKey")
            endpoint.optString("preSharedKey").takeIf { it.isNotBlank() }?.let {
                requireValidWireGuardKey(it, "preSharedKey")
            }
            validateWireGuardJsonSettings(settings)
        }

        return ProxyConfig(
            id = stableId(raw + outbound.toString()),
            name = outbound.optString("tag").ifBlank { "${protocol.name} • $server:$port" },
            protocol = protocol,
            server = server,
            port = port,
            username = username,
            password = password,
            method = method,
            parameters = parameters,
            rawConfig = outbound.toString(),
            secretKey = secretKey
        )
    }

    private fun jsonStringList(array: JSONArray?): String? {
        if (array == null) return null
        return (0 until array.length()).mapNotNull { index ->
            array.optString(index).takeIf { it.isNotBlank() }
        }.joinToString(",").takeIf { it.isNotBlank() }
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
                value.startsWith("wireguard://", true) -> parseWireGuard(value)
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

    private fun parseWireGuard(raw: String): OneResult {
        val uri = URI(raw)
        val host = uri.host ?: return OneResult.Invalid("В WireGuard не указан сервер")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: return OneResult.Invalid("В WireGuard не указан корректный порт")

        val secretKey = decode(uri.rawUserInfo.orEmpty()).substringBefore(':').trim()
        requireValidWireGuardKey(secretKey, "private key")
        val query = parseQuery(uri.rawQuery).entries.associate { it.key.lowercase() to it.value }
        val publicKey = query["publickey"].orEmpty().trim()
        if (publicKey.isBlank()) return OneResult.Invalid("В WireGuard не указан publickey")
        requireValidWireGuardKey(publicKey, "public key")
        val preSharedKey = query["presharedkey"].orEmpty().trim()
            .takeIf { it.isNotBlank() }
        preSharedKey?.let { requireValidWireGuardKey(it, "preshared key") }

        val addresses = query["address"]?.split(',')?.map(String::trim)
            ?.filter(String::isNotBlank)?.takeIf { it.isNotEmpty() }
            ?: listOf("172.16.0.2/32")
        addresses.forEach { requireValidWireGuardCidr(it, "address") }

        val allowedIps = query["allowedips"]?.split(',')?.map(String::trim)
            ?.filter(String::isNotBlank)?.takeIf { it.isNotEmpty() }
            ?: listOf("0.0.0.0/0", "::0/0")
        allowedIps.forEach { requireValidWireGuardCidr(it, "allowedIPs") }

        val mtu = query["mtu"]?.toIntOrNull() ?: 1420
        if (mtu !in 576..9000) return OneResult.Invalid("В WireGuard указан некорректный MTU")
        val keepAliveText = query["keepalive"] ?: query["keepaliveinterval"]
        val keepAlive = keepAliveText?.toIntOrNull()?.takeIf { it in 1..65535 }
        if (keepAliveText != null && keepAlive == null) {
            return OneResult.Invalid("В WireGuard указан некорректный keepalive")
        }
        val reserved = query["reserved"]
        if (reserved != null) {
            val values = reserved.split(',').map { it.trim().toIntOrNull() }
            if (values.size != 3 || values.any { it == null || it !in 0..255 }) {
                return OneResult.Invalid("WireGuard reserved должен содержать ровно три числа от 0 до 255")
            }
        }

        val (name, fragmentParameters) = parseFragment(uri.rawFragment)
        val parameters = linkedMapOf(
            "publicKey" to publicKey,
            "address" to addresses.joinToString(","),
            "allowedIPs" to allowedIps.joinToString(","),
            "mtu" to mtu.toString()
        )
        preSharedKey?.let { parameters["preSharedKey"] = it }
        keepAlive?.let { parameters["keepAlive"] = it.toString() }
        reserved?.let { parameters["reserved"] = it }

        return OneResult.Valid(
            ProxyConfig(
                id = stableId(raw),
                name = name.ifBlank { "WireGuard • $host:$port" },
                protocol = ProxyProtocol.WIREGUARD,
                server = host,
                port = port,
                parameters = parameters + fragmentParameters,
                rawConfig = raw,
                secretKey = secretKey
            )
        )
    }

    private fun parseWireGuardEndpoint(value: String): Pair<String, Int> {
        require(value.isNotBlank()) { "В Xray WireGuard JSON отсутствует endpoint." }
        val uri = URI("udp://$value")
        val host = uri.host?.removePrefix("[")?.removeSuffix("]")
            ?: error("В Xray WireGuard JSON указан некорректный endpoint.")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: error("В Xray WireGuard JSON указан некорректный endpoint port.")
        return host to port
    }

    private fun requireValidWireGuardKey(value: String, label: String) {
        val decoded = if (value.matches(Regex("[0-9a-fA-F]{64}"))) {
            runCatching {
                value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            }.getOrNull()
        } else {
            val normalized = value.replace('-', '+').replace('_', '/')
            val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
            runCatching {
                java.util.Base64.getDecoder().decode(padded)
            }.recoverCatching {
                java.util.Base64.getUrlDecoder().decode(padded)
            }.getOrNull()
        }
        require(decoded?.size == 32) { "Некорректная длина WireGuard $label." }
    }

    private fun isWireGuardIpLiteral(value: String): Boolean {
        if (value.isBlank() || !value.matches(Regex("[0-9a-fA-F:.]+"))) return false
        return runCatching { java.net.InetAddress.getByName(value) }.getOrNull()?.let {
            if (value.contains(':')) it.address.size == 16 else it.address.size == 4
        } == true
    }

    private fun requireValidWireGuardCidr(value: String, label: String) {
        val parts = value.split('/', limit = 2)
        require(parts.size <= 2 && isWireGuardIpLiteral(parts[0])) {
            "WireGuard $label должен содержать IP/CIDR, а не доменное имя."
        }
        if (parts.size == 2) {
            val bits = if (parts[0].contains(':')) 128 else 32
            val prefix = parts[1].toIntOrNull()
            require(prefix != null && prefix in 0..bits) {
                "Некорректный CIDR в WireGuard $label."
            }
        }
    }

    private fun validateWireGuardJsonSettings(settings: JSONObject) {
        settings.optJSONArray("address")?.let { addresses ->
            for (index in 0 until addresses.length()) {
                requireValidWireGuardCidr(addresses.getString(index), "address")
            }
        }
        settings.optJSONArray("remoteDNS")?.let { dns ->
            for (index in 0 until dns.length()) {
                require(isWireGuardIpLiteral(dns.getString(index))) {
                    "WireGuard remoteDNS должен содержать только IP-адреса."
                }
            }
        }
        settings.optJSONArray("peers")?.let { peers ->
            for (index in 0 until peers.length()) {
                val peer = peers.getJSONObject(index)
                peer.optJSONArray("allowedIPs")?.let { allowed ->
                    for (allowedIndex in 0 until allowed.length()) {
                        requireValidWireGuardCidr(allowed.getString(allowedIndex), "allowedIPs")
                    }
                }
            }
        }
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
        listOf("vless://", "vmess://", "wireguard://", "ss://", "socks://", "socks5://",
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