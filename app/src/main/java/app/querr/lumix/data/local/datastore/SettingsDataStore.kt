package app.querr.lumix.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import app.querr.lumix.domain.model.LumixTheme
import app.querr.lumix.domain.model.RoutingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.lumixDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lumix_settings",
)

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

enum class PingType(val label: String) {
    PROXY_GET("Proxy GET"),
    PROXY_HEAD("Proxy HEAD"),
    TCP("TCP"),
    ICMP("ICMP"),
}

data class LumixSettings(
    val selectedProfileId: String? = null,
    val routingMode: RoutingMode = RoutingMode.BYPASS_RU_AND_LAN,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val splitTunnelPackages: Set<String> = emptySet(),
    val splitTunnelAllowListMode: Boolean = true,
    val autoConnectOnBoot: Boolean = false,
    val deviceHwid: String? = null,
    val sendDeviceInfo: Boolean = true,
    // Ping settings
    val pingType: PingType = PingType.TCP,
    val pingTimeoutSeconds: Int = DEFAULT_PING_TIMEOUT_SECONDS,
    val pingTestUrl: String = DEFAULT_PING_TEST_URL,
    val autoSelectFastest: Boolean = false,
    val autoSelectExcludedIds: Set<String> = emptySet(),
    val autoSelectForceIncludedIds: Set<String> = emptySet(),
    // Subscription settings
    val subAutoUpdate: Boolean = false,
    val subUpdateIntervalHours: Int = DEFAULT_SUB_INTERVAL_HOURS,
    val subUpdateOnAppOpen: Boolean = false,
    val pingOnAppOpen: Boolean = false,
    val connectOnAppOpen: Boolean = false,
    val subRequestTimeoutSeconds: Int = DEFAULT_SUB_TIMEOUT_SECONDS,
    // Theme & wallpaper settings
    val activeThemeId: String = LumixTheme.DEFAULT_THEME_ID,
    val customThemes: List<LumixTheme> = emptyList(),
    val globalWallpaperPath: String? = null,
    val globalWallpaperAlpha: Float = 0.22f,
    val appIconId: String = "squircle",
    val appIconDynamicColor: Boolean = false,
    val autoCheckAppUpdates: Boolean = true,
) {
    companion object {
        const val DEFAULT_PING_TEST_URL = "https://www.gstatic.com/generate_204"
        const val DEFAULT_PING_TIMEOUT_SECONDS = 7
        const val DEFAULT_SUB_TIMEOUT_SECONDS = 7
        const val DEFAULT_SUB_INTERVAL_HOURS = 12
    }
}

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val themeJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val SELECTED_PROFILE_ID = stringPreferencesKey("selected_profile_id")
        val ROUTING_MODE = stringPreferencesKey("routing_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val SPLIT_TUNNEL_PACKAGES = stringSetPreferencesKey("split_tunnel_packages")
        val SPLIT_TUNNEL_ALLOW_LIST = booleanPreferencesKey("split_tunnel_allow_list")
        val AUTO_CONNECT_ON_BOOT = booleanPreferencesKey("auto_connect_on_boot")
        val DEVICE_HWID = stringPreferencesKey("device_hwid")
        val SEND_DEVICE_INFO = booleanPreferencesKey("send_device_info")

        val PING_TYPE = stringPreferencesKey("ping_type")
        val PING_TIMEOUT_SECONDS = intPreferencesKey("ping_timeout_seconds")
        val PING_TEST_URL = stringPreferencesKey("ping_test_url")
        val AUTO_SELECT_FASTEST = booleanPreferencesKey("auto_select_fastest")
        val AUTO_SELECT_EXCLUDED_IDS = stringSetPreferencesKey("auto_select_excluded_ids")
        val AUTO_SELECT_FORCE_INCLUDED_IDS = stringSetPreferencesKey("auto_select_force_included_ids")

        val SUB_AUTO_UPDATE = booleanPreferencesKey("sub_auto_update")
        val SUB_UPDATE_INTERVAL_HOURS = intPreferencesKey("sub_update_interval_hours")
        val SUB_UPDATE_ON_APP_OPEN = booleanPreferencesKey("sub_update_on_app_open")
        val PING_ON_APP_OPEN = booleanPreferencesKey("ping_on_app_open")
        val CONNECT_ON_APP_OPEN = booleanPreferencesKey("connect_on_app_open")
        val SUB_REQUEST_TIMEOUT_SECONDS = intPreferencesKey("sub_request_timeout_seconds")

        val ACTIVE_THEME_ID = stringPreferencesKey("active_theme_id")
        val CUSTOM_THEMES_JSON = stringPreferencesKey("custom_themes_json")
        val GLOBAL_WALLPAPER_PATH = stringPreferencesKey("global_wallpaper_path")
        val GLOBAL_WALLPAPER_ALPHA = floatPreferencesKey("global_wallpaper_alpha")
        val APP_ICON_ID = stringPreferencesKey("app_icon_id")
        val APP_ICON_DYNAMIC_COLOR = booleanPreferencesKey("app_icon_dynamic_color")
        val AUTO_CHECK_APP_UPDATES = booleanPreferencesKey("auto_check_app_updates")
    }

    val settingsFlow: Flow<LumixSettings> = context.lumixDataStore.data.map { prefs ->
        LumixSettings(
            selectedProfileId = prefs[Keys.SELECTED_PROFILE_ID],
            routingMode = prefs[Keys.ROUTING_MODE]
                ?.let { runCatching { RoutingMode.valueOf(it) }.getOrNull() }
                ?: RoutingMode.BYPASS_RU_AND_LAN,
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            splitTunnelPackages = prefs[Keys.SPLIT_TUNNEL_PACKAGES] ?: emptySet(),
            splitTunnelAllowListMode = prefs[Keys.SPLIT_TUNNEL_ALLOW_LIST] ?: true,
            autoConnectOnBoot = prefs[Keys.AUTO_CONNECT_ON_BOOT] ?: false,
            deviceHwid = prefs[Keys.DEVICE_HWID],
            sendDeviceInfo = prefs[Keys.SEND_DEVICE_INFO] ?: true,
            pingType = prefs[Keys.PING_TYPE]
                ?.let { runCatching { PingType.valueOf(it) }.getOrNull() }
                ?: PingType.TCP,
            pingTimeoutSeconds = (prefs[Keys.PING_TIMEOUT_SECONDS]
                ?: LumixSettings.DEFAULT_PING_TIMEOUT_SECONDS).coerceIn(5, 15),
            pingTestUrl = prefs[Keys.PING_TEST_URL]
                ?.takeIf { it.isNotBlank() }
                ?: LumixSettings.DEFAULT_PING_TEST_URL,
            autoSelectFastest = prefs[Keys.AUTO_SELECT_FASTEST] ?: false,
            autoSelectExcludedIds = prefs[Keys.AUTO_SELECT_EXCLUDED_IDS] ?: emptySet(),
            autoSelectForceIncludedIds = prefs[Keys.AUTO_SELECT_FORCE_INCLUDED_IDS] ?: emptySet(),
            subAutoUpdate = prefs[Keys.SUB_AUTO_UPDATE] ?: false,
            subUpdateIntervalHours = (prefs[Keys.SUB_UPDATE_INTERVAL_HOURS]
                ?: LumixSettings.DEFAULT_SUB_INTERVAL_HOURS).coerceIn(1, 72),
            subUpdateOnAppOpen = prefs[Keys.SUB_UPDATE_ON_APP_OPEN] ?: false,
            pingOnAppOpen = prefs[Keys.PING_ON_APP_OPEN] ?: false,
            connectOnAppOpen = prefs[Keys.CONNECT_ON_APP_OPEN] ?: false,
            subRequestTimeoutSeconds = (prefs[Keys.SUB_REQUEST_TIMEOUT_SECONDS]
                ?: LumixSettings.DEFAULT_SUB_TIMEOUT_SECONDS).coerceIn(5, 15),
            activeThemeId = prefs[Keys.ACTIVE_THEME_ID] ?: LumixTheme.DEFAULT_THEME_ID,
            customThemes = prefs[Keys.CUSTOM_THEMES_JSON]?.let { raw ->
                runCatching {
                    themeJson.decodeFromString(ListSerializer(LumixTheme.serializer()), raw)
                }.getOrDefault(emptyList())
            } ?: emptyList(),
            globalWallpaperPath = prefs[Keys.GLOBAL_WALLPAPER_PATH]?.takeIf { it.isNotBlank() },
            globalWallpaperAlpha = (prefs[Keys.GLOBAL_WALLPAPER_ALPHA] ?: 0.22f).coerceIn(0.05f, 0.75f),
            appIconId = prefs[Keys.APP_ICON_ID]?.takeUnless { it == "minimal" } ?: "squircle",
            appIconDynamicColor = prefs[Keys.APP_ICON_DYNAMIC_COLOR] ?: false,
            autoCheckAppUpdates = prefs[Keys.AUTO_CHECK_APP_UPDATES] ?: true,
        )
    }

    suspend fun setSelectedProfileId(profileId: String?) {
        context.lumixDataStore.edit { prefs ->
            if (profileId == null) prefs.remove(Keys.SELECTED_PROFILE_ID)
            else prefs[Keys.SELECTED_PROFILE_ID] = profileId
        }
    }

    suspend fun setRoutingMode(mode: RoutingMode) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.ROUTING_MODE] = mode.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun toggleSplitTunnelPackage(packageName: String) {
        context.lumixDataStore.edit { prefs ->
            val current = prefs[Keys.SPLIT_TUNNEL_PACKAGES] ?: emptySet()
            prefs[Keys.SPLIT_TUNNEL_PACKAGES] = if (packageName in current) {
                current - packageName
            } else {
                current + packageName
            }
        }
    }

    suspend fun setSplitTunnelAllowListMode(allowList: Boolean) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.SPLIT_TUNNEL_ALLOW_LIST] = allowList }
    }

    suspend fun setDeviceHwid(hwid: String) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.DEVICE_HWID] = hwid }
    }

    suspend fun setSendDeviceInfo(enabled: Boolean) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.SEND_DEVICE_INFO] = enabled }
    }

    suspend fun setPingType(type: PingType) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.PING_TYPE] = type.name }
    }

    suspend fun setPingTimeoutSeconds(seconds: Int) {
        context.lumixDataStore.edit { prefs ->
            prefs[Keys.PING_TIMEOUT_SECONDS] = seconds.coerceIn(5, 15)
        }
    }

    suspend fun setPingTestUrl(url: String) {
        context.lumixDataStore.edit { prefs ->
            prefs[Keys.PING_TEST_URL] = url.trim().ifEmpty { LumixSettings.DEFAULT_PING_TEST_URL }
        }
    }

    suspend fun setAutoSelectFastest(enabled: Boolean) {
        context.lumixDataStore.edit { prefs ->
            prefs[Keys.AUTO_SELECT_FASTEST] = enabled
        }
    }

    suspend fun toggleAutoSelectExclusion(
        profileId: String,
        matchesAutoKeyword: Boolean,
    ): Boolean {
        var nowExcluded = false
        context.lumixDataStore.edit { prefs ->
            val excluded = prefs[Keys.AUTO_SELECT_EXCLUDED_IDS] ?: emptySet()
            val forcedIn = prefs[Keys.AUTO_SELECT_FORCE_INCLUDED_IDS] ?: emptySet()
            val currentlyExcluded = when {
                profileId in excluded -> true
                profileId in forcedIn -> false
                else -> matchesAutoKeyword
            }

            if (currentlyExcluded) {
                prefs[Keys.AUTO_SELECT_EXCLUDED_IDS] = excluded - profileId
                prefs[Keys.AUTO_SELECT_FORCE_INCLUDED_IDS] = if (matchesAutoKeyword) {
                    forcedIn + profileId
                } else {
                    forcedIn - profileId
                }
                nowExcluded = false
            } else {
                prefs[Keys.AUTO_SELECT_FORCE_INCLUDED_IDS] = forcedIn - profileId
                prefs[Keys.AUTO_SELECT_EXCLUDED_IDS] = excluded + profileId
                nowExcluded = true
            }
        }
        return nowExcluded
    }

    suspend fun setSubAutoUpdate(enabled: Boolean) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.SUB_AUTO_UPDATE] = enabled }
    }

    suspend fun setSubUpdateIntervalHours(hours: Int) {
        context.lumixDataStore.edit { prefs ->
            prefs[Keys.SUB_UPDATE_INTERVAL_HOURS] = hours.coerceIn(1, 72)
        }
    }

    suspend fun setSubUpdateOnAppOpen(enabled: Boolean) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.SUB_UPDATE_ON_APP_OPEN] = enabled }
    }

    suspend fun setPingOnAppOpen(enabled: Boolean) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.PING_ON_APP_OPEN] = enabled }
    }

    suspend fun setConnectOnAppOpen(enabled: Boolean) {
        context.lumixDataStore.edit { prefs -> prefs[Keys.CONNECT_ON_APP_OPEN] = enabled }
    }

    suspend fun setSubRequestTimeoutSeconds(seconds: Int) {
        context.lumixDataStore.edit { prefs ->
            prefs[Keys.SUB_REQUEST_TIMEOUT_SECONDS] = seconds.coerceIn(5, 15)
        }
    }

    suspend fun setActiveThemeId(themeId: String) {
        context.lumixDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_THEME_ID] = themeId
        }
    }

    suspend fun saveCustomTheme(theme: LumixTheme, makeActive: Boolean = true) {
        context.lumixDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_THEMES_JSON]?.let { raw ->
                runCatching {
                    themeJson.decodeFromString(ListSerializer(LumixTheme.serializer()), raw)
                }.getOrDefault(emptyList())
            } ?: emptyList()

            val updated = current.filterNot { it.id == theme.id } + theme.copy(palette = null)
            prefs[Keys.CUSTOM_THEMES_JSON] = themeJson.encodeToString(
                ListSerializer(LumixTheme.serializer()),
                updated,
            )
            if (makeActive) {
                prefs[Keys.ACTIVE_THEME_ID] = theme.id
            }
        }
    }

    suspend fun deleteCustomTheme(themeId: String): LumixTheme? {
        var removed: LumixTheme? = null
        context.lumixDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_THEMES_JSON]?.let { raw ->
                runCatching {
                    themeJson.decodeFromString(ListSerializer(LumixTheme.serializer()), raw)
                }.getOrDefault(emptyList())
            } ?: emptyList()

            removed = current.firstOrNull { it.id == themeId }
            val updated = current.filterNot { it.id == themeId }
            prefs[Keys.CUSTOM_THEMES_JSON] = themeJson.encodeToString(
                ListSerializer(LumixTheme.serializer()),
                updated,
            )
            if (prefs[Keys.ACTIVE_THEME_ID] == themeId) {
                prefs[Keys.ACTIVE_THEME_ID] = LumixTheme.DEFAULT_THEME_ID
            }
        }
        return removed
    }

    suspend fun setGlobalWallpaper(path: String?, alpha: Float? = null) {
        context.lumixDataStore.edit { prefs ->
            if (path.isNullOrBlank()) {
                prefs.remove(Keys.GLOBAL_WALLPAPER_PATH)
            } else {
                prefs[Keys.GLOBAL_WALLPAPER_PATH] = path
            }
            if (alpha != null) {
                prefs[Keys.GLOBAL_WALLPAPER_ALPHA] = alpha.coerceIn(0.05f, 0.75f)
            }
        }
    }

    suspend fun setAppIconId(iconId: String) {
        context.lumixDataStore.edit { prefs ->
            prefs[Keys.APP_ICON_ID] = iconId
        }
    }

    suspend fun setAppIconDynamicColor(enabled: Boolean) {
        context.lumixDataStore.edit { prefs ->
            prefs[Keys.APP_ICON_DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setAutoCheckAppUpdates(enabled: Boolean) {
        context.lumixDataStore.edit { prefs ->
            prefs[Keys.AUTO_CHECK_APP_UPDATES] = enabled
        }
    }
}
