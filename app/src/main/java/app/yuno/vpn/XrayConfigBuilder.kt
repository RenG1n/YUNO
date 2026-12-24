// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import org.json.JSONArray
import org.json.JSONObject

/**
 * Converts a single imported share link into a complete Xray-core TUN configuration.
 * Unknown transport/security options fail closed instead of silently changing semantics.
 */
object XrayConfigBuilder {
    /**
     * Race Cloudflare's IPv4 and IPv6 resolvers so the device can use whichever
     * address family its current physical network supports. UseIP requests
     * both A and AAAA records; parallel queries avoid serial timeouts on
     * IPv4-only or IPv6-only access networks.
     */
    private fun buildDnsConfig(): JSONObject = JSONObject()
        .put(
            "servers",
            JSONArray()
                .put("1.1.1.1")
                .put("1.0.0.1")
                .put("2606:4700:4700::1111")
                .put("2606:4700:4700::1001")
        )
        .put("queryStrategy", "UseIP")
        .put("enableParallelQuery", true)

    fun build(config: ProxyConfig): String = buildInternal(config)

    /** Kept for source compatibility; physical interface names are not used by Xray on Android. */
    fun build(config: ProxyConfig, physicalInterface: String): String = buildInternal(config)

    private fun buildInternal(config: ProxyConfig): String {
        require(config.server.isNotBlank()) { "Не указан адрес сервера." }
        require(config.port in 1..65535) { "Некорректный порт сервера." }

        val outbound = buildProxyOutbound(config)

        val inbound = JSONObject()
            .put("tag", TUN_TAG)
            .put("port", 0)
            .put("protocol", "tun")
            .put("settings", JSONObject()
                // Android's VpnService owns the TUN fd. Give the Xray tun
                // inbound a deterministic name and never ask Xray to discover
                // interfaces through net.Interfaces() on Android 11+.
                .put("name", TUN_INTERFACE_NAME)
                .put("mtu", MTU)
                .put("stack", "system")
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
            .put("dns", buildDnsConfig())
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", outbounds)
            .put("routing", routing)
            .toString()
    }

    /**
     * Builds a local-only SOCKS inbound for routing YUNO's own HTTP clients
     * through the selected outbound without creating an Android TUN interface.
     */
    fun buildLocalProxy(config: ProxyConfig, localPort: Int = LOCAL_PROXY_PORT): String {
        require(localPort in 1..65535) { "Некорректный локальный SOCKS-порт." }
        val outbound = buildProxyOutbound(config)
        val inbound = JSONObject()
            .put("tag", LOCAL_SOCKS_TAG)
            .put("listen", LOCAL_SOCKS_HOST)
            .put("port", localPort)
            .put("protocol", "socks")
            .put("settings", JSONObject()
                .put("auth", "noauth")
                .put("udp", false)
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
                    .put("inboundTag", JSONArray().put(LOCAL_SOCKS_TAG))
                    .put("outboundTag", PROXY_TAG)
            ))

        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", buildDnsConfig())
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", outbounds)
            .put("routing", routing)
            .toString()
    }

    /**
     * Preserve advanced Xray outbound fields when the profile was imported as
     * JSON. Rebuilding those profiles from the simplified share-link model
     * would silently discard options such as mux, sockopt and packetEncoding.
     */
    private fun buildProxyOutbound(config: ProxyConfig): JSONObject {
        val raw = config.rawConfig.trim()
        if (raw.startsWith("{")) {
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            if (parsed != null && parsed.has("protocol")) {
                val rawProtocol = parsed.optString("protocol").lowercase()
                val protocolMatches = when (config.protocol) {
                    ProxyProtocol.HYSTERIA2 -> rawProtocol in setOf("hysteria", "hysteria2", "hy2")
                    ProxyProtocol.WIREGUARD -> rawProtocol == "wireguard"
                    else -> rawProtocol == protocolName(config.protocol)
                }
                require(protocolMatches) { "JSON outbound не соответствует выбранному протоколу." }
                val settings = requireNotNull(parsed.optJSONObject("settings")) {
                    "В JSON outbound отсутствует settings."
                }
                validateImportedStreamSettings(parsed.optJSONObject("streamSettings"))
                if (config.protocol == ProxyProtocol.WIREGUARD) {
                    validateWireGuardSettings(settings)
                }
                return parsed.put("tag", PROXY_TAG)
            }
        }

        val outbound = JSONObject()
            .put("tag", PROXY_TAG)
            .put("protocol", protocolName(config.protocol))
            .put("settings", protocolSettings(config))
        streamSettings(config)?.let { outbound.put("streamSettings", it) }
        return outbound
    }

    private fun validateImportedStreamSettings(stream: JSONObject?) {
        if (stream == null) return
        val network = stream.optString("method").ifBlank {
            stream.optString("network")
        }.lowercase()
        if (network in setOf("http", "h2", "h3", "quic")) {
            error(
                "Импортированный профиль использует удалённый транспорт «$network». " +
                    "Нужен профиль с XHTTP от провайдера."
            )
        }
        val tls = stream.optJSONObject("tlsSettings")
        if (tls?.optBoolean("allowInsecure", false) == true) {
            error(
                "Профиль требует отключить проверку TLS-сертификата. " +
                    "Эта настройка удалена в используемой версии Xray; нужен корректный сертификат сервера."
            )
        }
    }

    private fun validateWireGuardSettings(settings: JSONObject) {
        require(settings.optString("secretKey").isNotBlank()) {
            "В WireGuard outbound отсутствует secretKey."
        }
        val peers = settings.optJSONArray("peers")
            ?: error("В WireGuard outbound отсутствует peers.")
        require(peers.length() > 0) { "В WireGuard outbound нет ни одного peer." }
        for (index in 0 until peers.length()) {
            val peer = peers.optJSONObject(index)
                ?: error("Некорректный WireGuard peer.")
            require(peer.optString("endpoint").isNotBlank()) {
                "В WireGuard peer отсутствует endpoint."
            }
            require(peer.optString("publicKey").isNotBlank()) {
                "В WireGuard peer отсутствует publicKey."
            }
        }
        // Android's VpnService already owns the app's TUN descriptor. Keep
        // WireGuard on Xray's userspace stack instead of creating a nested OS TUN.
        settings.put("noKernelTun", true)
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
        ProxyProtocol.WIREGUARD -> error(
            "WireGuard импортируется как Xray JSON outbound; универсальные wireguard:// ссылки не поддерживаются."
        )
    }

    private fun streamSettings(config: ProxyConfig): JSONObject? {
        if (config.protocol == ProxyProtocol.SHADOWSOCKS ||
            config.protocol == ProxyProtocol.SOCKS5 ||
            config.protocol == ProxyProtocol.WIREGUARD) return null

        if (config.parameters["insecure"] == "1" ||
            config.parameters["insecure"].equals("true", ignoreCase = true)
        ) {
            error(
                "Профиль требует отключить проверку TLS-сертификата. " +
                    "Эта настройка удалена в используемой версии Xray; нужен корректный сертификат сервера."
            )
        }

        if (config.protocol == ProxyProtocol.HYSTERIA2) {
            val tls = JSONObject()
                .put("serverName", config.parameters["sni"]?.ifBlank { config.server } ?: config.server)
                .put("alpn", stringArray(config.parameters["alpn"] ?: "h3"))
            // Current Xray rejects allowInsecure=true. Keep certificate
            // verification enabled even when an imported profile requests bypass.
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

        val requestedNetwork = config.parameters["type"] ?: config.parameters["net"] ?: "tcp"
        val network = when (requestedNetwork.lowercase()) {
            "tcp", "raw" -> "raw"
            "ws", "grpc", "httpupgrade", "xhttp" -> requestedNetwork.lowercase()
            "http", "h2", "h3" -> error(
                "Транспорт HTTP/2 удалён из этой версии Xray. Используй XHTTP только если сервер его поддерживает."
            )
            else -> error("Транспорт «$requestedNetwork» пока не поддерживается.")
        }
        // Xray's current config schema prefers the method field; network is legacy.
        val stream = JSONObject().put("method", network)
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
            "xhttp" -> stream.put("xhttpSettings", JSONObject()
                .put("path", config.parameters["path"] ?: "/")
                .put("host", config.parameters["host"].orEmpty())
                .put("mode", config.parameters["mode"]?.ifBlank { "auto" } ?: "auto"))
            "raw" -> {
                if (config.parameters["headerType"].equals("http", true)) {
                    val headers = JSONObject()
                    config.parameters["host"]?.let { headers.put("Host", stringArray(it)) }
                    stream.put("rawSettings", JSONObject().put("header",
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
            // Xray-core removed allowInsecure=true. Never emit the removed
            // field; certificate verification remains enabled by default.
        }
        return settings
    }

    private fun stringArray(value: String): JSONArray = JSONArray().apply {
        value.split(',').map(String::trim).filter(String::isNotEmpty).forEach(::put)
    }

    private const val TUN_TAG = "yuno-tun"
    private const val TUN_INTERFACE_NAME = "yuno0"
    private const val LOCAL_SOCKS_TAG = "yuno-local-socks"
    private const val LOCAL_SOCKS_HOST = "127.0.0.1"
    const val LOCAL_PROXY_PORT = 10808
    private const val PROXY_TAG = "yuno-proxy"
    private const val DIRECT_TAG = "direct"
    private const val BLOCK_TAG = "block"
    private const val MTU = 1500
}
