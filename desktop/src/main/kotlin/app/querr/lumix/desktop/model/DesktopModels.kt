package app.querr.lumix.desktop.model

import kotlinx.serialization.Serializable

@Serializable
enum class DesktopCoreEngine(
    val title: String,
    val binaryName: String,
    val isBeta: Boolean,
    val subtitle: String,
) {
    SING_BOX(
        title = "sing-box",
        binaryName = "sing-box.exe",
        isBeta = false,
        subtitle = "Основной рекомендуемый движок (VLESS, Hysteria / Hysteria 2, TUIC, WireGuard, Trojan, VMess, SS)",
    ),
    XRAY(
        title = "Xray",
        binaryName = "xray.exe",
        isBeta = true,
        subtitle = "Альтернативный движок Xray-core (VLESS, VMess, Trojan, Shadowsocks)",
    );

    fun supportsNatively(protocol: String): Boolean = when (this) {
        SING_BOX -> true
        XRAY -> protocol.lowercase() !in setOf("hysteria", "hysteria2", "hy2", "tuic", "wireguard", "wg")
    }
}

/**
 * 1:1 with Android's `AutoSelectExclusionRules`:
 * Automatic name-keyword rules (`обход`, `lte`, `белые списки`, `белый список`) combined with manual button overrides.
 */
object DesktopAutoSelectExclusionRules {
    private val autoExcludeKeywords = listOf(
        "обход",
        "lte",
        "белые списки",
        "белый список",
    )

    fun matchesAutoExcludeKeyword(profileName: String): Boolean {
        val lower = profileName.lowercase()
        return autoExcludeKeywords.any { keyword -> lower.contains(keyword) }
    }

    fun isExcluded(
        profileId: String,
        profileName: String,
        excludedIds: Set<String>,
        forceIncludedIds: Set<String>,
    ): Boolean = when {
        profileId in excludedIds -> true
        profileId in forceIncludedIds -> false
        else -> matchesAutoExcludeKeyword(profileName)
    }
}

@Serializable
enum class DesktopRoutingMode(val title: String, val shortTitle: String, val subtitle: String) {
    ALL_TRAFFIC("Весь трафик", "Весь трафик", "Весь трафик направляется через VPN-туннель"),
    BYPASS_RU_AND_LAN("Обход РФ и LAN", "РФ", "Российские и локальные адреса идут напрямую"),
    PER_APP("Приложения", "Приложения", "Раздельное туннелирование по выбранным .exe"),
}

@Serializable
enum class DesktopPingType(val title: String) {
    TCP("TCP"),
    URL_TEST("HTTP / URL-test"),
}

@Serializable
enum class DesktopTunnelMode(val title: String, val subtitle: String) {
    SYSTEM_PROXY("Системный прокси", "Настройка системного прокси Windows (127.0.0.1:2080), без виртуального адаптера"),
    TUN("TUN-интерфейс", "Системный виртуальный сетевой адаптер Wintun (весь TCP/UDP/QUIC трафик)"),
}

sealed interface DesktopVpnState {
    data object Disconnected : DesktopVpnState
    data class Connecting(val profileId: String) : DesktopVpnState
    data class Connected(val profileId: String, val connectedSinceMs: Long) : DesktopVpnState
    data class Error(val message: String) : DesktopVpnState
}

data class DesktopTrafficStats(
    val downloadSpeedBps: Long = 0L,
    val uploadSpeedBps: Long = 0L,
    val sessionDownloadBytes: Long = 0L,
    val sessionUploadBytes: Long = 0L,
)

@Serializable
data class DesktopLumixTheme(
    val id: String,
    val name: String,
    val isDynamic: Boolean = false,
    val seedColor: Long = DEFAULT_SEED_COLOR,
    val isDark: Boolean = true,
    val followSystemDark: Boolean = false,
    val isExpressiveMaterialYou: Boolean = true,
    val wallpaperPath: String? = null,
    val wallpaperAlpha: Float = 0.22f,
    val isSystemPreset: Boolean = false,
) {
    companion object {
        const val DEFAULT_SEED_COLOR: Long = 0xFF4355B9L
        const val DEFAULT_THEME_ID: String = "material_you_system"
    }
}

object DesktopSystemThemes {
    val materialYouSystem = DesktopLumixTheme(
        id = "material_you_system",
        name = "Material You (Системная)",
        isDynamic = true,
        isDark = true,
        followSystemDark = true,
        isExpressiveMaterialYou = true,
        isSystemPreset = true,
    )
    val materialYouDark = DesktopLumixTheme(
        id = "material_you_dark",
        name = "Material You (Тёмная)",
        isDynamic = true,
        isDark = true,
        followSystemDark = false,
        isExpressiveMaterialYou = true,
        isSystemPreset = true,
    )
    val materialYouLight = DesktopLumixTheme(
        id = "material_you_light",
        name = "Material You (Светлая)",
        isDynamic = true,
        isDark = false,
        followSystemDark = false,
        isExpressiveMaterialYou = true,
        isSystemPreset = true,
    )
    val classicSystem = DesktopLumixTheme(
        id = "classic_system",
        name = "Системная",
        isDynamic = false,
        isDark = true,
        followSystemDark = true,
        isExpressiveMaterialYou = false,
        isSystemPreset = true,
    )
    val classicDark = DesktopLumixTheme(
        id = "classic_dark",
        name = "Тёмная",
        isDynamic = false,
        isDark = true,
        followSystemDark = false,
        isExpressiveMaterialYou = false,
        isSystemPreset = true,
    )
    val classicLight = DesktopLumixTheme(
        id = "classic_light",
        name = "Светлая",
        isDynamic = false,
        isDark = false,
        followSystemDark = false,
        isExpressiveMaterialYou = false,
        isSystemPreset = true,
    )

    val all: List<DesktopLumixTheme> = listOf(
        materialYouSystem,
        materialYouDark,
        materialYouLight,
        classicSystem,
        classicDark,
        classicLight,
    )

    fun findById(id: String): DesktopLumixTheme? = all.firstOrNull { it.id == id }
}

@Serializable
data class DesktopUserInfo(
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireTimestampSec: Long = 0L,
) {
    val usedBytes: Long get() = (uploadBytes + downloadBytes).coerceAtLeast(0L)
    val isUnlimited: Boolean get() = totalBytes <= 0L
    val usageFraction: Float
        get() = if (isUnlimited) 0f else (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        expireTimestampSec > 0L && nowMillis >= expireTimestampSec * 1000L
}

@Serializable
data class DesktopSubscription(
    val id: String,
    val name: String,
    val url: String,
    val description: String? = null,
    val webPageUrl: String? = null,
    val supportUrl: String? = null,
    val userInfo: DesktopUserInfo? = null,
    val updateIntervalHours: Int? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
data class DesktopServerProfile(
    val id: String,
    val subscriptionId: String? = null,
    val name: String,
    val protocol: String,
    val serverAddress: String,
    val serverPort: Int,
    val rawUri: String,
    val countryFlag: String? = null,
    val latencyMs: Int? = null,
    val credential: String = "",
    val encryption: String = "none",
    val flow: String? = null,
    val alterId: Int = 0,
    val network: String = "tcp",
    val headerType: String? = null,
    val host: String? = null,
    val path: String? = null,
    val grpcServiceName: String? = null,
    val grpcMode: String? = null,
    val security: String = "none",
    val sni: String? = null,
    val fingerprint: String? = null,
    val alpn: List<String> = emptyList(),
    val allowInsecure: Boolean = false,
    val realityPublicKey: String? = null,
    val realityShortId: String? = null,
    val realitySpiderX: String? = null,
    val extraParams: Map<String, String> = emptyMap(),
    val rawOutboundJson: String? = null,
) {
    val protocolBadge: String
        get() = if (requiresXrayTransport) "${protocol.uppercase()} · XHTTP" else protocol.uppercase()

    val isInfoBanner: Boolean
        get() = serverAddress == "127.0.0.1" || serverAddress == "0.0.0.0" || serverPort <= 1

    val isUdpQuicProtocol: Boolean
        get() = protocol.lowercase() in setOf("hysteria2", "hy2", "hysteria", "tuic", "wireguard", "wg")

    val requiresXrayTransport: Boolean
        get() = network.lowercase() in setOf("xhttp", "splithttp")
}

@Serializable
data class DesktopSettings(
    val selectedProfileId: String? = null,
    val coreEngine: DesktopCoreEngine = DesktopCoreEngine.SING_BOX,
    val routingMode: DesktopRoutingMode = DesktopRoutingMode.BYPASS_RU_AND_LAN,
    val tunnelMode: DesktopTunnelMode = DesktopTunnelMode.SYSTEM_PROXY,
    val autoSelectFastest: Boolean = false,
    val excludedFromAutoSelect: Set<String> = emptySet(),
    val forceIncludedInAutoSelect: Set<String> = emptySet(),
    val activeThemeId: String = DesktopLumixTheme.DEFAULT_THEME_ID,
    val useMonet: Boolean = true,
    val customThemes: List<DesktopLumixTheme> = emptyList(),
    val globalWallpaperPath: String? = null,
    val globalWallpaperAlpha: Float = 0.22f,
    val mixedPort: Int = 2080,
    // HWID & Device Info
    val deviceHwid: String? = null,
    val sendDeviceInfo: Boolean = true,
    // Ping settings
    val pingType: DesktopPingType = DesktopPingType.TCP,
    val pingTimeoutSeconds: Int = 7,
    val pingTestUrl: String = "https://www.gstatic.com/generate_204",
    val pingOnAppOpen: Boolean = false,
    // Subscription settings
    val subAutoUpdate: Boolean = false,
    val subUpdateIntervalHours: Int = 12,
    val updateSubOnLaunch: Boolean = false,
    val connectOnAppOpen: Boolean = false,
    val subRequestTimeoutSeconds: Int = 7,
    // Split Tunneling (Per-App .exe)
    val splitTunnelApps: Set<String> = emptySet(),
    val splitTunnelAllowListMode: Boolean = true,
    // App Auto-Updates
    val autoCheckAppUpdates: Boolean = true,
)

@Serializable
data class DesktopStorageState(
    val subscriptions: List<DesktopSubscription> = emptyList(),
    val profiles: List<DesktopServerProfile> = emptyList(),
    val settings: DesktopSettings = DesktopSettings(),
)
