package app.querr.lumix.vpn.core

import app.querr.lumix.domain.model.ProtocolType
import app.querr.lumix.domain.model.RoutingMode
import app.querr.lumix.domain.model.ServerProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generates a sing-box 1.12+ / 1.14 JSON configuration from a [ServerProfile] and [RoutingMode].
 * Supports VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC v5, WireGuard, SOCKS5, and HTTP(S).
 */
@Singleton
class CoreConfigBuilder @Inject constructor() {

    private val prettyJson = Json { prettyPrint = true }

    fun buildConfig(
        profile: ServerProfile,
        routingMode: RoutingMode,
        tunInterfaceName: String = "tun0",
    ): String {
        val isWireGuard = profile.protocol == ProtocolType.WIREGUARD

        val root = buildJsonObject {
            putJsonObject("log") {
                put("level", "info")
                put("timestamp", true)
            }

            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("type", "udp")
                            put("tag", "dns-remote")
                            put("server", "1.1.1.1")
                            put("server_port", 53)
                            put("detour", "proxy")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("type", "udp")
                            put("tag", "dns-direct")
                            put("server", "77.88.8.8")
                            put("server_port", 53)
                        },
                    )
                }
                if (routingMode == RoutingMode.BYPASS_RU_AND_LAN) {
                    putJsonArray("rules") {
                        add(
                            buildJsonObject {
                                putJsonArray("domain_suffix") {
                                    add(".ru")
                                    add(".su")
                                    add(".xn--p1ai")
                                    add(".yandex.net")
                                    add(".vk.com")
                                    add(".sberbank.ru")
                                    add(".gosuslugi.ru")
                                }
                                put("server", "dns-direct")
                            },
                        )
                    }
                }
                put("final", "dns-remote")
                put("strategy", "prefer_ipv4")
            }

            putJsonArray("inbounds") {
                add(
                    buildJsonObject {
                        put("type", "tun")
                        put("tag", "tun-in")
                        put("interface_name", tunInterfaceName)
                        putJsonArray("address") {
                            add("172.19.0.1/30")
                        }
                        put("mtu", 9000)
                        put("auto_route", true)
                        put("strict_route", false)
                        put("stack", "gvisor")
                    },
                )
            }

            if (isWireGuard) {
                putJsonArray("endpoints") {
                    add(buildWireGuardEndpoint(profile))
                }
            }

            putJsonArray("outbounds") {
                if (!isWireGuard) {
                    add(buildProxyOutbound(profile))
                }
                add(
                    buildJsonObject {
                        put("type", "direct")
                        put("tag", "direct")
                    },
                )
            }

            putJsonObject("route") {
                putJsonArray("rules") {
                    add(
                        buildJsonObject {
                            put("action", "sniff")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("protocol", "dns")
                            put("action", "hijack-dns")
                        },
                    )
                    if (routingMode == RoutingMode.BYPASS_RU_AND_LAN) {
                        add(
                            buildJsonObject {
                                put("ip_is_private", true)
                                put("outbound", "direct")
                            },
                        )
                        add(
                            buildJsonObject {
                                putJsonArray("domain_suffix") {
                                    add(".ru")
                                    add(".su")
                                    add(".xn--p1ai")
                                    add(".local")
                                    add(".lan")
                                }
                                put("outbound", "direct")
                            },
                        )
                    }
                }
                put("final", "proxy")
                put("auto_detect_interface", true)
                put("default_domain_resolver", "dns-direct")
            }
        }

        return prettyJson.encodeToString(JsonObject.serializer(), root)
    }

    private fun buildWireGuardEndpoint(profile: ServerProfile): JsonObject = buildJsonObject {
        put("type", "wireguard")
        put("tag", "proxy")
        put("private_key", profile.credential)
        val addresses = profile.extraParams["local_address"]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.ifEmpty { listOf("10.0.0.2/32") }
            ?: listOf("10.0.0.2/32")
        putJsonArray("address") {
            addresses.forEach { add(it) }
        }
        profile.extraParams["mtu"]?.toIntOrNull()?.let { put("mtu", it) }

        putJsonArray("peers") {
            add(
                buildJsonObject {
                    put("address", profile.serverAddress)
                    put("port", profile.serverPort)
                    profile.extraParams["peer_public_key"]?.let { put("public_key", it) }
                    profile.extraParams["pre_shared_key"]?.takeIf { it.isNotBlank() }?.let {
                        put("pre_shared_key", it)
                    }
                    putJsonArray("allowed_ips") {
                        add("0.0.0.0/0")
                        add("::/0")
                    }
                    profile.extraParams["reserved"]
                        ?.split(",")
                        ?.mapNotNull { it.trim().toIntOrNull() }
                        ?.takeIf { it.size == 3 }
                        ?.let { reserved ->
                            putJsonArray("reserved") {
                                reserved.forEach { add(it) }
                            }
                        }
                },
            )
        }
    }

    private fun buildProxyOutbound(profile: ServerProfile): JsonObject = buildJsonObject {
        put("tag", "proxy")
        put("server", profile.serverAddress)
        put("server_port", profile.serverPort)

        when (profile.protocol) {
            ProtocolType.VLESS -> {
                put("type", "vless")
                put("uuid", profile.credential)
                profile.flow?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
                appendTls(profile)
                appendTransport(profile)
            }

            ProtocolType.VMESS -> {
                put("type", "vmess")
                put("uuid", profile.credential)
                put("security", profile.encryption.ifBlank { "auto" })
                put("alter_id", profile.alterId)
                appendTls(profile)
                appendTransport(profile)
            }

            ProtocolType.TROJAN -> {
                put("type", "trojan")
                put("password", profile.credential)
                appendTls(profile)
                appendTransport(profile)
            }

            ProtocolType.SHADOWSOCKS -> {
                put("type", "shadowsocks")
                put("method", profile.encryption)
                put("password", profile.credential)
                profile.extraParams["plugin"]?.takeIf { it.isNotBlank() }?.let { put("plugin", it) }
                profile.extraParams["plugin_opts"]?.takeIf { it.isNotBlank() }?.let { put("plugin_opts", it) }
            }

            ProtocolType.HYSTERIA2 -> {
                put("type", "hysteria2")
                put("password", profile.credential)
                profile.extraParams["mport"]?.takeIf { it.isNotBlank() }?.let { mport ->
                    val ranges = mport.split(",")
                        .map { it.trim().replace("-", ":") }
                        .filter { it.isNotEmpty() }
                    if (ranges.isNotEmpty()) {
                        putJsonArray("server_ports") {
                            ranges.forEach { add(it) }
                        }
                    }
                }
                profile.extraParams["up_mbps"]?.toIntOrNull()?.let { put("up_mbps", it) }
                profile.extraParams["down_mbps"]?.toIntOrNull()?.let { put("down_mbps", it) }
                val obfsType = profile.extraParams["obfs"]
                if (!obfsType.isNullOrBlank()) {
                    putJsonObject("obfs") {
                        put("type", obfsType)
                        profile.extraParams["obfs_password"]?.let { put("password", it) }
                    }
                }
                appendTls(profile, forceTls = true)
            }

            ProtocolType.TUIC -> {
                put("type", "tuic")
                put("uuid", profile.credential)
                profile.extraParams["password"]?.takeIf { it.isNotBlank() }?.let { put("password", it) }
                put("congestion_control", profile.extraParams["congestion_control"] ?: "bbr")
                put("udp_relay_mode", profile.extraParams["udp_relay_mode"] ?: "native")
                appendTls(profile, forceTls = true)
            }

            ProtocolType.SOCKS5 -> {
                put("type", "socks")
                put("version", "5")
                profile.extraParams["username"]?.takeIf { it.isNotBlank() }?.let { put("username", it) }
                profile.credential.takeIf { it.isNotBlank() }?.let { put("password", it) }
            }

            ProtocolType.HTTP -> {
                put("type", "http")
                profile.extraParams["username"]?.takeIf { it.isNotBlank() }?.let { put("username", it) }
                profile.credential.takeIf { it.isNotBlank() }?.let { put("password", it) }
                if (profile.security.equals("tls", ignoreCase = true)) {
                    appendTls(profile)
                }
            }

            ProtocolType.WIREGUARD -> Unit // handled via `endpoints`
        }
    }

    private fun JsonObjectBuilder.appendTls(
        profile: ServerProfile,
        forceTls: Boolean = false,
    ) {
        val sec = profile.security.lowercase()
        if (!forceTls && sec != "tls" && sec != "reality") return

        putJsonObject("tls") {
            put("enabled", true)
            profile.sni?.takeIf { it.isNotBlank() }?.let { put("server_name", it) }
            if (profile.allowInsecure || !profile.extraParams["pin_sha256"].isNullOrBlank()) {
                put("insecure", true)
            }
            if (profile.alpn.isNotEmpty()) {
                put("alpn", JsonArray(profile.alpn.map { JsonPrimitive(it) }))
            }
            val fingerprint = profile.fingerprint?.takeIf { it.isNotBlank() }
                ?: if (sec == "reality") "chrome" else null
            if (fingerprint != null && profile.protocol != ProtocolType.HYSTERIA2 && profile.protocol != ProtocolType.TUIC) {
                putJsonObject("utls") {
                    put("enabled", true)
                    put("fingerprint", fingerprint)
                }
            }
            if (sec == "reality") {
                putJsonObject("reality") {
                    put("enabled", true)
                    profile.realityPublicKey?.let { put("public_key", it) }
                    profile.realityShortId?.let { put("short_id", it) }
                }
            }
        }
    }

    private fun JsonObjectBuilder.appendTransport(profile: ServerProfile) {
        when (profile.network.lowercase()) {
            "ws" -> putJsonObject("transport") {
                put("type", "ws")
                profile.path?.let { put("path", it) }
                profile.host?.let { host ->
                    putJsonObject("headers") {
                        put("Host", host)
                    }
                }
            }

            "grpc" -> putJsonObject("transport") {
                put("type", "grpc")
                profile.grpcServiceName?.let { put("service_name", it) }
            }

            "httpupgrade" -> putJsonObject("transport") {
                put("type", "httpupgrade")
                profile.host?.let { put("host", it) }
                profile.path?.let { put("path", it) }
            }

            "h2", "http", "xhttp", "splithttp" -> putJsonObject("transport") {
                put("type", "http")
                profile.host?.let { host ->
                    putJsonArray("host") { add(host) }
                }
                profile.path?.let { put("path", it) }
            }

            "quic" -> putJsonObject("transport") {
                put("type", "quic")
            }
        }
    }
}
