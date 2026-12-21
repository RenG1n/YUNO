// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.URI

/**
 * Converts an imported profile into a complete Xray-core TUN configuration.
 * Full Xray JSON outbounds are preserved; public share links are built from the
 * supported protocol/transport fields and fail closed for unknown options.
 */
object XrayConfigBuilder {
    fun build(config: ProxyConfig, physicalInterface: String): String {
        require(config.server.isNotBlank()) { "Не указан адрес сервера." }
        require(config.port in 1..65535) { "Некорректный порт сервера." }
        require(physicalInterface.isNotBlank() && !physicalInterface.startsWith("tun")) { "Не удалось определить физический сетевой интерфейс Android." }

        val importedOutbound = importedOutbound(config)
        val outbound = importedOutbound ?: JSONObject()
            .put("tag", PROXY_TAG)
            .put("protocol", protocolName(config.protocol))
            .put("settings", protocolSettings(config))
        if (importedOutbound == null) {
            streamSettings(config)?.let { outbound.put("streamSettings", it) }
        }

        val inbound = JSONObject()
            .put("tag", TUN_TAG)
            .put("port", 0)
            .put("protocol", "tun")
            .put("settings", JSONObject()
                .put("mtu", MTU)
                .put("stack", "system")
                .put("autoOutboundsInterface", physicalInterface)
            )

        val outbounds = JSONArray()
            .put(outbound)
            .put(JSONObject().put("tag", DIRECT_TAG).put("protocol", "freedom"))
            .put(JSONObject().put("tag", BLOCK_TAG).put("protocol", "blackhole"))

        val routing = JSONObject()
            .put("domainStrategy", "IPIfNonMatch")
            .put("rules", JSONArray().put(
                JSONObject()
                    .put("type", "field")
                    .put("inboundTag", JSONArray().put(TUN_TAG))
                    .put("outboundTag", PROXY_TAG)
            ))

        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", JSONObject().put("servers", JSONArray().put("1.1.1.1").put("1.0.0.1")))
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", outbounds)
            .put("routing", routing)
            .toString()
    }

    /**
     * Xray JSON imports retain the complete outbound object. Reconstructing it
     * from the small share-link model would discard valid Xray-only fields such
     * as mux, sockopt, multiple servers, custom TLS and transport options.
     */
    private fun importedOutbound(config: ProxyConfig): JSONObject? {
        val raw = config.rawConfig.trim()
        if (!raw.startsWith("{")) return null

        val outbound = JSONObject(raw)
        val rawProtocol = outbound.optString("protocol").lowercase()
        val acceptedProtocols = when (config.protocol) {
            ProxyProtocol.VLESS -> setOf("vless")
            ProxyProtocol.VMESS -> setOf("vmess")
            ProxyProtocol.SHADOWSOCKS -> setOf("shadowsocks")
            ProxyProtocol.SOCKS5 -> setOf("socks")
            ProxyProtocol.TROJAN -> setOf("trojan")
            ProxyProtocol.HYSTERIA2 -> setOf("hysteria", "hysteria2", "hy2")
            ProxyProtocol.WIREGUARD -> setOf("wireguard")
        }
        require(rawProtocol in acceptedProtocols) {
            "Протокол Xray JSON не совпадает с импортированным профилем."
        }

        val settings = outbound.optJSONObject("settings")
            ?: error("В Xray JSON отсутствует settings.")
        val endpoint = when (config.protocol) {
            ProxyProtocol.VLESS, ProxyProtocol.VMESS ->
                settings.optJSONArray("vnext")?.optJSONObject(0)
                    ?: error("В Xray JSON отсутствует vnext.")
            ProxyProtocol.WIREGUARD ->
                settings.optJSONArray("peers")?.optJSONObject(0)
                    ?: error("В Xray WireGuard JSON отсутствует peer.")
            else -> settings.optJSONArray("servers")?.optJSONObject(0) ?: settings
        }
        val (server, port) = if (config.protocol == ProxyProtocol.WIREGUARD) {
            parseWireGuardEndpoint(endpoint.optString("endpoint"))
        } else {
            endpoint.optString("address").ifBlank { endpoint.optString("server") } to
                endpoint.optInt("port", -1)
        }
        require(server.equals(config.server, ignoreCase = true) && port == config.port) {
            "Адрес Xray JSON не совпадает с импортированным профилем."
        }

        val rawUser = endpoint.optJSONArray("users")?.optJSONObject(0)
        val rawUsername = when (config.protocol) {
            ProxyProtocol.VLESS, ProxyProtocol.VMESS -> rawUser?.optString("id")
            ProxyProtocol.SOCKS5 -> rawUser?.optString("user")
            else -> null
        }?.takeIf { it.isNotBlank() }
        val rawPassword = when (config.protocol) {
            ProxyProtocol.TROJAN, ProxyProtocol.HYSTERIA2 ->
                endpoint.optString("password").ifBlank { settings.optString("password") }
            ProxyProtocol.SHADOWSOCKS -> endpoint.optString("password")
            ProxyProtocol.SOCKS5 -> rawUser?.optString("pass")
            else -> null
        }?.takeIf { it.isNotBlank() }
        val rawMethod = if (config.protocol == ProxyProtocol.SHADOWSOCKS) {
            endpoint.optString("method").takeIf { it.isNotBlank() }
        } else null

        if (config.protocol in setOf(ProxyProtocol.VLESS, ProxyProtocol.VMESS, ProxyProtocol.SOCKS5)) {
            require(rawUsername == config.username?.takeIf { it.isNotBlank() }) {
                "Учётная запись Xray JSON не совпадает с импортированным профилем."
            }
        }
        if (config.protocol in setOf(
                ProxyProtocol.TROJAN,
                ProxyProtocol.HYSTERIA2,
                ProxyProtocol.SHADOWSOCKS,
                ProxyProtocol.SOCKS5
            )
        ) {
            require(rawPassword == config.password?.takeIf { it.isNotBlank() }) {
                "Пароль Xray JSON не совпадает с импортированным профилем."
            }
        }
        if (config.protocol == ProxyProtocol.SHADOWSOCKS) {
            require(rawMethod == config.method?.takeIf { it.isNotBlank() }) {
                "Метод шифрования Xray JSON не совпадает с импортированным профилем."
            }
        }
        if (config.protocol == ProxyProtocol.WIREGUARD) {
            val rawSecret = settings.optString("secretKey")
            require(rawSecret.isNotBlank() && rawSecret == config.secretKey) {
                "Приватный ключ Xray WireGuard не совпадает с импортированным профилем."
            }
            val publicKey = endpoint.optString("publicKey")
            require(publicKey.isNotBlank() && publicKey == config.parameters["publicKey"]) {
                "Публичный ключ WireGuard не совпадает с импортированным профилем."
            }
            validateWireGuardJsonSettings(settings)
        }

        val remappedOutbound = outbound
            .put("tag", PROXY_TAG)
            .put("protocol", protocolName(config.protocol))
        if (config.protocol == ProxyProtocol.WIREGUARD) {
            // Android apps do not have CAP_NET_ADMIN; use Xray's userspace stack.
            settings.put("noKernelTun", true)
        }
        return remappedOutbound
    }

    private fun protocolName(protocol: ProxyProtocol): String = when (protocol) {
        ProxyProtocol.VLESS -> "vless"
        ProxyProtocol.VMESS -> "vmess"
        ProxyProtocol.SHADOWSOCKS -> "shadowsocks"
        ProxyProtocol.SOCKS5 -> "socks"
        ProxyProtocol.TROJAN -> "trojan"
        ProxyProtocol.HYSTERIA2 -> "hysteria"
        ProxyProtocol.WIREGUARD -> "wireguard"
    }

    private fun protocolSettings(config: ProxyConfig): JSONObject = when (config.protocol) {
        ProxyProtocol.VLESS -> {
            val user = config.username?.takeIf { it.isNotBlank() }
                ?: error("В VLESS отсутствует UUID.")
            val userJson = JSONObject().put("id", user).put("encryption", "none")
            config.parameters["flow"]?.takeIf { it.isNotBlank() }?.let { userJson.put("flow", it) }
            JSONObject().put("vnext", JSONArray().put(
                JSONObject()
                    .put("address", config.server)
                    .put("port", config.port)
                    .put("users", JSONArray().put(userJson))
            ))
        }
        ProxyProtocol.VMESS -> {
            val uuid = config.username?.takeIf { it.isNotBlank() }
                ?: error("В VMess отсутствует UUID.")
            val user = JSONObject()
                .put("id", uuid)
                .put("alterId", config.parameters["aid"]?.toIntOrNull() ?: 0)
                .put("security", config.parameters["scy"]?.ifBlank { "auto" } ?: "auto")
            JSONObject().put("vnext", JSONArray().put(
                JSONObject()
                    .put("address", config.server)
                    .put("port", config.port)
                    .put("users", JSONArray().put(user))
            ))
        }
        ProxyProtocol.SHADOWSOCKS -> {
            val method = config.method?.takeIf { it.isNotBlank() }
                ?: error("В Shadowsocks не указан метод шифрования.")
            val password = config.password?.takeIf { it.isNotBlank() }
                ?: error("В Shadowsocks отсутствует пароль.")
            JSONObject().put("servers", JSONArray().put(
                JSONObject()
                    .put("address", config.server)
                    .put("port", config.port)
                    .put("method", method)
                    .put("password", password)
            ))
        }
        ProxyProtocol.SOCKS5 -> {
            val server = JSONObject().put("address", config.server).put("port", config.port)
            if (!config.username.isNullOrBlank()) {
                server.put("users", JSONArray().put(
                    JSONObject().put("user", config.username).put("pass", config.password.orEmpty())
                ))
            }
            JSONObject().put("servers", JSONArray().put(server))
        }
        ProxyProtocol.TROJAN -> {
            val password = config.password?.takeIf { it.isNotBlank() }
                ?: error("В Trojan отсутствует пароль.")
            JSONObject().put("servers", JSONArray().put(
                JSONObject().put("address", config.server)
                    .put("port", config.port)
                    .put("password", password)
            ))
        }
        ProxyProtocol.HYSTERIA2 -> {
            val password = config.password?.takeIf { it.isNotBlank() }
                ?: error("В Hysteria2 отсутствует пароль.")
            JSONObject()
                .put("version", 2)
                .put("address", config.server)
                .put("port", config.port)
                .put("password", password)
        }
        ProxyProtocol.WIREGUARD -> wireGuardSettings(config)
    }

    private fun wireGuardSettings(config: ProxyConfig): JSONObject {
        val secretKey = config.secretKey?.takeIf { it.isNotBlank() }
            ?: error("В WireGuard отсутствует приватный ключ.")
        requireValidWireGuardKey(secretKey, "private key")
        val publicKey = config.parameters["publicKey"]?.takeIf { it.isNotBlank() }
            ?: error("В WireGuard отсутствует publickey.")
        requireValidWireGuardKey(publicKey, "public key")
        val preSharedKey = config.parameters["preSharedKey"]?.takeIf { it.isNotBlank() }

        val addresses = splitValues(config.parameters["address"] ?: "172.16.0.2/32")
        require(addresses.isNotEmpty()) { "В WireGuard не указан локальный address." }
        addresses.forEach { requireIpCidr(it, "address") }

        val allowedIps = splitValues(config.parameters["allowedIPs"] ?: "0.0.0.0/0,::0/0")
        require(allowedIps.isNotEmpty()) { "В WireGuard не указаны allowedIPs." }
        allowedIps.forEach { requireIpCidr(it, "allowedIPs") }

        val mtu = config.parameters["mtu"]?.toIntOrNull() ?: 1420
        require(mtu in 576..9000) { "В WireGuard указан некорректный MTU." }

        val peer = JSONObject()
            .put("publicKey", publicKey)
            .put("endpoint", formatWireGuardEndpoint(config.server, config.port))
            .put("allowedIPs", JSONArray(allowedIps))
        preSharedKey?.let {
            requireValidWireGuardKey(it, "preSharedKey")
            peer.put("preSharedKey", it)
        }
        config.parameters["keepAlive"]?.toIntOrNull()?.let { keepAlive ->
            require(keepAlive in 1..65535) { "В WireGuard указан некорректный keepAlive." }
            peer.put("keepAlive", keepAlive)
        }

        val result = JSONObject()
            .put("secretKey", secretKey)
            .put("address", JSONArray(addresses))
            .put("mtu", mtu)
            .put("noKernelTun", true)
            .put("peers", JSONArray().put(peer))

        config.parameters["reserved"]?.let { reserved ->
            val bytes = splitValues(reserved).map { it.toIntOrNull() ?: -1 }
            require(bytes.size == 3 && bytes.all { it in 0..255 }) {
                "WireGuard reserved должен содержать ровно три числа от 0 до 255."
            }
            result.put(
                "reserved",
                java.util.Base64.getEncoder()
                    .encodeToString(bytes.map(Int::toByte).toByteArray())
            )
        }
        // Do not set remoteDNS: Xray defaults to literal IP addresses.
        return result
    }

    private fun splitValues(value: String): List<String> =
        value.split(',').map(String::trim).filter(String::isNotBlank)

    private fun formatWireGuardEndpoint(host: String, port: Int): String {
        require(port in 1..65535) { "Некорректный порт WireGuard." }
        val safeHost = host.removePrefix("[").removeSuffix("]")
        require(safeHost.isNotBlank() && !safeHost.any { it.isWhitespace() }) {
            "Некорректный endpoint WireGuard."
        }
        return if (safeHost.contains(':')) "[$safeHost]:$port" else "$safeHost:$port"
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
            runCatching { java.util.Base64.getDecoder().decode(padded) }
                .recoverCatching { java.util.Base64.getUrlDecoder().decode(padded) }
                .getOrNull()
        }
        require(decoded?.size == 32) { "Некорректная длина WireGuard $label." }
    }

    private fun isIpLiteral(value: String): Boolean {
        if (value.isBlank() || !value.matches(Regex("[0-9a-fA-F:.]+"))) return false
        return runCatching { InetAddress.getByName(value) }.getOrNull()?.let {
            if (value.contains(':')) it.address.size == 16 else it.address.size == 4
        } == true
    }

    private fun requireIpCidr(value: String, field: String) {
        val parts = value.split('/', limit = 2)
        require(parts.size <= 2 && isIpLiteral(parts[0])) {
            "WireGuard $field должен содержать IP/CIDR, а не доменное имя."
        }
        if (parts.size == 2) {
            val bits = if (parts[0].contains(':')) 128 else 32
            val prefix = parts[1].toIntOrNull()
            require(prefix != null && prefix in 0..bits) {
                "Некорректный CIDR в WireGuard $field."
            }
        }
    }

    private fun validateWireGuardJsonSettings(settings: JSONObject) {
        settings.optJSONArray("address")?.let { addresses ->
            for (index in 0 until addresses.length()) {
                requireIpCidr(addresses.getString(index), "address")
            }
        }
        settings.optJSONArray("remoteDNS")?.let { dns ->
            for (index in 0 until dns.length()) {
                require(isIpLiteral(dns.getString(index))) {
                    "WireGuard remoteDNS должен содержать только IP-адреса."
                }
            }
        }
    }

    private fun streamSettings(config: ProxyConfig): JSONObject? {
        if (config.protocol == ProxyProtocol.SHADOWSOCKS ||
            config.protocol == ProxyProtocol.SOCKS5 ||
            config.protocol == ProxyProtocol.WIREGUARD) return null

        if (config.protocol == ProxyProtocol.HYSTERIA2) {
            val tls = JSONObject()
                .put("serverName", config.parameters["sni"]?.ifBlank { config.server } ?: config.server)
                .put("alpn", stringArray(config.parameters["alpn"] ?: "h3"))
            config.parameters["insecure"]?.let {
                tls.put("allowInsecure", it == "1" || it.equals("true", true))
            }
            val hysteria = JSONObject().put("version", 2)
                .put("auth", config.password.orEmpty())
            val stream = JSONObject()
                .put("network", "hysteria")
                .put("security", "tls")
                .put("tlsSettings", tls)
                .put("hysteriaSettings", hysteria)
            val obfsPassword = config.parameters["obfs-password"]
                ?: config.parameters["obfsPassword"]
            if (config.parameters["obfs"].equals("salamander", true) && !obfsPassword.isNullOrBlank()) {
                stream.put("finalmask", JSONObject().put("udp", JSONArray().put(
                    JSONObject().put("type", "salamander")
                        .put("settings", JSONObject().put("password", obfsPassword))
                )))
            }
            return stream
        }

        val network = when (
            config.parameters["type"] ?: config.parameters["net"] ?: "tcp"
        ) {
            "tcp", "ws", "grpc", "httpupgrade", "http" ->
                config.parameters["type"] ?: config.parameters["net"] ?: "tcp"
            else -> error("Транспорт «${config.parameters["type"] ?: config.parameters["net"]}» пока не поддерживается.")
        }
        val stream = JSONObject().put("network", if (network == "http") "http" else network)
        val security = config.parameters["security"]
            ?: config.parameters["tls"]?.let { if (it == "tls" || it == "true") "tls" else "none" }
            ?: "none"

        when (security.lowercase()) {
            "none", "" -> stream.put("security", "none")
            "tls" -> {
                stream.put("security", "tls")
                stream.put("tlsSettings", tlsSettings(config, reality = false))
            }
            "reality" -> {
                stream.put("security", "reality")
                stream.put("realitySettings", tlsSettings(config, reality = true))
            }
            else -> error("Тип защиты «$security» не поддерживается.")
        }

        when (network) {
            "ws" -> {
                val headers = JSONObject()
                config.parameters["host"]?.takeIf { it.isNotBlank() }?.let { headers.put("Host", it) }
                stream.put("wsSettings", JSONObject()
                    .put("path", config.parameters["path"] ?: "/")
                    .put("headers", headers))
            }
            "grpc" -> stream.put("grpcSettings", JSONObject()
                .put("serviceName", config.parameters["serviceName"] ?: config.parameters["path"].orEmpty())
                .put("multiMode", config.parameters["mode"].equals("multi", true)))
            "httpupgrade" -> stream.put("httpupgradeSettings", JSONObject()
                .put("path", config.parameters["path"] ?: "/")
                .put("host", config.parameters["host"].orEmpty()))
            "http" -> stream.put("httpSettings", JSONObject()
                .put("path", config.parameters["path"] ?: "/")
                .put("host", stringArray(config.parameters["host"].orEmpty())))
            "tcp" -> {
                if (config.parameters["headerType"].equals("http", true)) {
                    val headers = JSONObject()
                    config.parameters["host"]?.let { headers.put("Host", stringArray(it)) }
                    stream.put("tcpSettings", JSONObject().put("header",
                        JSONObject().put("type", "http").put("request",
                            JSONObject().put("path", stringArray(config.parameters["path"] ?: "/"))
                                .put("headers", headers))))
                }
            }
        }
        return stream
    }

    private fun tlsSettings(config: ProxyConfig, reality: Boolean): JSONObject {
        val settings = JSONObject()
            .put("serverName", config.parameters["sni"]?.ifBlank { config.server } ?: config.server)
            .put("fingerprint", config.parameters["fp"]?.ifBlank { "chrome" } ?: "chrome")
            .put("alpn", stringArray(config.parameters["alpn"].orEmpty()))
        if (reality) {
            val publicKey = config.parameters["pbk"]?.takeIf { it.isNotBlank() }
                ?: error("Для Reality не указан публичный ключ pbk.")
            settings.put("publicKey", publicKey)
            config.parameters["sid"]?.takeIf { it.isNotBlank() }?.let { settings.put("shortId", it) }
            config.parameters["spx"]?.takeIf { it.isNotBlank() }?.let { settings.put("spiderX", it) }
        } else {
            settings.put("allowInsecure", config.parameters["allowInsecure"] == "1" ||
                config.parameters["insecure"] == "1")
        }
        return settings
    }

    private fun stringArray(value: String): JSONArray = JSONArray().apply {
        value.split(',').map(String::trim).filter(String::isNotEmpty).forEach(::put)
    }

    private const val TUN_TAG = "yuno-tun"
    private const val PROXY_TAG = "yuno-proxy"
    private const val DIRECT_TAG = "direct"
    private const val BLOCK_TAG = "block"
    private const val MTU = 1500
}
