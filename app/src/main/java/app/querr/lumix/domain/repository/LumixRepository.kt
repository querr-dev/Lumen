package app.querr.lumix.domain.repository

import app.querr.lumix.data.local.datastore.LumixSettings
import app.querr.lumix.data.local.datastore.PingType
import app.querr.lumix.data.local.datastore.ThemeMode
import app.querr.lumix.domain.model.RoutingMode
import app.querr.lumix.domain.model.ServerProfile
import app.querr.lumix.domain.model.Subscription
import kotlinx.coroutines.flow.Flow

sealed interface ImportResult {
    data class SubscriptionImported(
        val subscription: Subscription,
        val profilesCount: Int,
    ) : ImportResult

    data class ProfilesImported(
        val profiles: List<ServerProfile>,
    ) : ImportResult
}

interface LumixRepository {
    fun observeSubscriptions(): Flow<List<Subscription>>
    fun observeAllProfiles(): Flow<List<ServerProfile>>
    fun observeSelectedProfile(): Flow<ServerProfile?>
    fun observeSettings(): Flow<LumixSettings>

    suspend fun getProfileById(id: String): ServerProfile?
    suspend fun selectProfile(profileId: String)
    suspend fun setRoutingMode(mode: RoutingMode)
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setSendDeviceInfo(enabled: Boolean)
    suspend fun setPingType(type: PingType)
    suspend fun setPingTimeoutSeconds(seconds: Int)
    suspend fun setPingTestUrl(url: String)
    suspend fun setAutoSelectFastest(enabled: Boolean)
    suspend fun toggleAutoSelectExclusion(profileId: String, profileName: String): Boolean
    suspend fun setSubAutoUpdate(enabled: Boolean)
    suspend fun setSubUpdateIntervalHours(hours: Int)
    suspend fun setSubUpdateOnAppOpen(enabled: Boolean)
    suspend fun setPingOnAppOpen(enabled: Boolean)
    suspend fun setConnectOnAppOpen(enabled: Boolean)
    suspend fun setSubRequestTimeoutSeconds(seconds: Int)
    suspend fun toggleSplitTunnelPackage(packageName: String)
    suspend fun setSplitTunnelAllowListMode(allowList: Boolean)
    suspend fun setAutoCheckAppUpdates(enabled: Boolean)

    /**
     * Auto-detects whether [input] is an HTTP(S) subscription URL or one/multiple proxy URIs
     * (`vless://`, `vmess://`, `trojan://`, `ss://`), imports them, and auto-selects a profile if none is active.
     */
    suspend fun importFromText(input: String, customSubscriptionName: String? = null): Result<ImportResult>

    suspend fun refreshSubscription(subscriptionId: String): Result<Int>
    suspend fun refreshAllSubscriptions(): Result<Int>
    suspend fun deleteSubscription(subscriptionId: String)
    suspend fun deleteProfile(profileId: String)

    /**
     * Pings all profiles (or a specific subscription's profiles) and optionally selects the fastest node.
     */
    suspend fun pingProfiles(
        subscriptionId: String? = null,
        autoSelectBest: Boolean = false,
    ): ServerProfile?
}
