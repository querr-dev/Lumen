package app.querr.lumix.domain.model

/**
 * Full domain representation of a proxy/VPN server profile.
 * Covers VLESS (including Reality + XTLS Vision), VMess, Trojan, and Shadowsocks.
 */
data class ServerProfile(
    val id: String,
    val subscriptionId: String?,
    val name: String,
    val protocol: ProtocolType,
    val serverAddress: String,
    val serverPort: Int,
    val countryCode: String? = null,
    val countryFlag: String? = null,
    // Auth & protocol credentials
    val credential: String, // UUID (VLESS/VMess) or password (Trojan/SS)
    val encryption: String = "none", // VLESS encryption / VMess security / SS cipher method
    val flow: String? = null, // e.g. xtls-rprx-vision
    val alterId: Int = 0, // VMess legacy alterId
    // Transport settings
    val network: String = "tcp", // tcp, ws, grpc, httpupgrade, xhttp, h2
    val headerType: String? = null,
    val host: String? = null, // WS / HTTP host
    val path: String? = null, // WS / HTTP path
    val grpcServiceName: String? = null,
    val grpcMode: String? = null,
    // TLS / Reality settings
    val security: String = "none", // none, tls, reality
    val sni: String? = null,
    val fingerprint: String? = null, // uTLS fingerprint (chrome, firefox, safari, random)
    val alpn: List<String> = emptyList(),
    val allowInsecure: Boolean = false,
    val realityPublicKey: String? = null,
    val realityShortId: String? = null,
    val realitySpiderX: String? = null,
    // Protocol-specific extra parameters (Hysteria2 obfs/up/down/pin, TUIC cc/udp, WireGuard keys/addr/mtu/reserved, SS plugin, SOCKS/HTTP username)
    val extraParams: Map<String, String> = emptyMap(),
    // Raw URI & runtime metadata
    val rawUri: String,
    val latencyMs: Int? = null, // null = untested, -1 = timeout/unreachable, >=0 = ms
    val createdAt: Long = System.currentTimeMillis(),
) {
    val isReality: Boolean
        get() = security.equals("reality", ignoreCase = true)

    val protocolBadge: String
        get() = buildString {
            append(protocol.displayName)
            if (isReality) append(" · Reality")
        }
}
