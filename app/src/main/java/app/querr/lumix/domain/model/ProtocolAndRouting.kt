package app.querr.lumix.domain.model

enum class ProtocolType(val displayName: String, val scheme: String) {
    VLESS("VLESS", "vless"),
    VMESS("VMess", "vmess"),
    TROJAN("Trojan", "trojan"),
    SHADOWSOCKS("Shadowsocks", "ss"),
    HYSTERIA2("Hysteria2", "hysteria2"),
    TUIC("TUIC", "tuic"),
    WIREGUARD("WireGuard", "wireguard"),
    SOCKS5("SOCKS5", "socks5"),
    HTTP("HTTP", "http");

    companion object {
        fun fromScheme(scheme: String): ProtocolType? = when (scheme.lowercase()) {
            "vless" -> VLESS
            "vmess" -> VMESS
            "trojan" -> TROJAN
            "ss" -> SHADOWSOCKS
            "hysteria2", "hy2" -> HYSTERIA2
            "tuic" -> TUIC
            "wireguard", "wg" -> WIREGUARD
            "socks", "socks5", "socks5h" -> SOCKS5
            "http", "https" -> HTTP
            else -> null
        }
    }
}

enum class RoutingMode(val title: String) {
    ALL_TRAFFIC("Весь трафик"),
    BYPASS_RU_AND_LAN("Обход РФ и LAN"),
    PER_APP("По приложениям"),
}
