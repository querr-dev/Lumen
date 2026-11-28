package app.querr.lumix.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import app.querr.lumix.core.network.AutoSelectExclusionRules
import app.querr.lumix.core.network.PingConfig
import app.querr.lumix.core.network.PingEngine
import app.querr.lumix.core.parser.ProxyUriParser
import app.querr.lumix.data.local.datastore.LumixSettings
import app.querr.lumix.data.local.datastore.PingType
import app.querr.lumix.data.local.datastore.SettingsDataStore
import app.querr.lumix.data.local.datastore.ThemeMode
import app.querr.lumix.data.local.db.dao.ProfileDao
import app.querr.lumix.data.local.db.dao.SubscriptionDao
import app.querr.lumix.data.local.db.entity.toDomain
import app.querr.lumix.data.local.db.entity.toEntity
import app.querr.lumix.data.remote.SubscriptionFetcher
import app.querr.lumix.data.worker.SubscriptionSyncWorker
import app.querr.lumix.domain.model.RoutingMode
import app.querr.lumix.domain.model.ServerProfile
import app.querr.lumix.domain.model.Subscription
import app.querr.lumix.domain.repository.ImportResult
import app.querr.lumix.domain.repository.LumixRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LumixRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val subscriptionDao: SubscriptionDao,
    private val profileDao: ProfileDao,
    private val subscriptionFetcher: SubscriptionFetcher,
    private val proxyUriParser: ProxyUriParser,
    private val pingEngine: PingEngine,
    private val settingsDataStore: SettingsDataStore,
) : LumixRepository {

    override fun observeSubscriptions(): Flow<List<Subscription>> =
        subscriptionDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeAllProfiles(): Flow<List<ServerProfile>> =
        profileDao.observeAll().map { list -> list.map { it.toDomain() } }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeSelectedProfile(): Flow<ServerProfile?> =
        settingsDataStore.settingsFlow
            .map { it.selectedProfileId }
            .flatMapLatest { selectedId ->
                if (selectedId == null) {
                    flowOf(null)
                } else {
                    profileDao.observeById(selectedId).map { it?.toDomain() }
                }
            }

    override fun observeSettings(): Flow<LumixSettings> = settingsDataStore.settingsFlow

    override suspend fun getProfileById(id: String): ServerProfile? =
        profileDao.getById(id)?.toDomain()

    override suspend fun selectProfile(profileId: String) {
        settingsDataStore.setAutoSelectFastest(false)
        settingsDataStore.setSelectedProfileId(profileId)
    }

    override suspend fun setRoutingMode(mode: RoutingMode) {
        settingsDataStore.setRoutingMode(mode)
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        settingsDataStore.setThemeMode(mode)
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        settingsDataStore.setDynamicColor(enabled)
    }

    override suspend fun setSendDeviceInfo(enabled: Boolean) {
        settingsDataStore.setSendDeviceInfo(enabled)
    }

    override suspend fun setPingType(type: PingType) {
        settingsDataStore.setPingType(type)
    }

    override suspend fun setPingTimeoutSeconds(seconds: Int) {
        settingsDataStore.setPingTimeoutSeconds(seconds)
    }

    override suspend fun setPingTestUrl(url: String) {
        settingsDataStore.setPingTestUrl(url)
    }

    override suspend fun setAutoSelectFastest(enabled: Boolean) {
        settingsDataStore.setAutoSelectFastest(enabled)
    }

    override suspend fun toggleAutoSelectExclusion(
        profileId: String,
        profileName: String,
    ): Boolean = settingsDataStore.toggleAutoSelectExclusion(
        profileId = profileId,
        matchesAutoKeyword = AutoSelectExclusionRules.matchesAutoExcludeKeyword(profileName),
    )

    override suspend fun setSubAutoUpdate(enabled: Boolean) {
        settingsDataStore.setSubAutoUpdate(enabled)
        val hours = settingsDataStore.settingsFlow.first().subUpdateIntervalHours
        SubscriptionSyncWorker.schedule(context, enabled, hours)
    }

    override suspend fun setSubUpdateIntervalHours(hours: Int) {
        settingsDataStore.setSubUpdateIntervalHours(hours)
        val enabled = settingsDataStore.settingsFlow.first().subAutoUpdate
        if (enabled) {
            SubscriptionSyncWorker.schedule(context, true, hours)
        }
    }

    override suspend fun setSubUpdateOnAppOpen(enabled: Boolean) {
        settingsDataStore.setSubUpdateOnAppOpen(enabled)
    }

    override suspend fun setPingOnAppOpen(enabled: Boolean) {
        settingsDataStore.setPingOnAppOpen(enabled)
    }

    override suspend fun setConnectOnAppOpen(enabled: Boolean) {
        settingsDataStore.setConnectOnAppOpen(enabled)
    }

    override suspend fun setAutoCheckAppUpdates(enabled: Boolean) {
        settingsDataStore.setAutoCheckAppUpdates(enabled)
    }

    override suspend fun setSubRequestTimeoutSeconds(seconds: Int) {
        settingsDataStore.setSubRequestTimeoutSeconds(seconds)
    }

    override suspend fun toggleSplitTunnelPackage(packageName: String) {
        settingsDataStore.toggleSplitTunnelPackage(packageName)
    }

    override suspend fun setSplitTunnelAllowListMode(allowList: Boolean) {
        settingsDataStore.setSplitTunnelAllowListMode(allowList)
    }

    override suspend fun importFromText(
        input: String,
        customSubscriptionName: String?,
    ): Result<ImportResult> {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Пустой ввод"))
        }

        // Treat as HTTP(S) subscription URL unless it contains proxy credentials (`user:pass@`)
        val isHttpUrl = (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)) && !trimmed.contains('\n')
        val looksLikeHttpProxy = isHttpUrl &&
            trimmed.substringAfter("://").substringBefore("/").contains("@")

        if (isHttpUrl && !looksLikeHttpProxy) {
            val existing = subscriptionDao.getByUrl(trimmed)
            val subId = existing?.id ?: UUID.randomUUID().toString()
            return subscriptionFetcher.fetch(trimmed, subId).map { fetched ->
                val subscription = Subscription(
                    id = subId,
                    name = customSubscriptionName?.takeIf { it.isNotBlank() }
                        ?: existing?.name
                        ?: fetched.title,
                    url = trimmed,
                    description = fetched.description ?: existing?.description,
                    webPageUrl = fetched.webPageUrl ?: existing?.webPageUrl,
                    supportUrl = fetched.supportUrl ?: existing?.supportUrl,
                    userInfo = fetched.userInfo,
                    updateIntervalHours = fetched.updateIntervalHours,
                    lastUpdatedAt = System.currentTimeMillis(),
                    autoUpdate = existing?.autoUpdate ?: true,
                )
                subscriptionDao.upsert(subscription.toEntity())
                profileDao.replaceForSubscription(
                    subscriptionId = subId,
                    newProfiles = fetched.profiles.map { it.toEntity() },
                )
                ensureSelectedProfileExists(fetched.profiles.firstOrNull()?.id)
                ImportResult.SubscriptionImported(
                    subscription = subscription,
                    profilesCount = fetched.profiles.size,
                )
            }
        }

        // Otherwise parse as one or multiple proxy URIs
        val parsedProfiles = proxyUriParser.parseBatch(trimmed, subscriptionId = null)
        if (parsedProfiles.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Не удалось распознать ссылку подписки или конфиг (vless/vmess/trojan/ss)"),
            )
        }

        profileDao.upsertAll(parsedProfiles.map { it.toEntity() })
        ensureSelectedProfileExists(parsedProfiles.firstOrNull()?.id)
        return Result.success(ImportResult.ProfilesImported(parsedProfiles))
    }

    override suspend fun refreshSubscription(subscriptionId: String): Result<Int> {
        val existing = subscriptionDao.getById(subscriptionId)
            ?: return Result.failure(IllegalStateException("Подписка не найдена"))

        return subscriptionFetcher.fetch(existing.url, subscriptionId).map { fetched ->
            val updated = Subscription(
                id = existing.id,
                name = existing.name.ifBlank { fetched.title },
                url = existing.url,
                description = fetched.description ?: existing.description,
                webPageUrl = fetched.webPageUrl ?: existing.webPageUrl,
                supportUrl = fetched.supportUrl ?: existing.supportUrl,
                userInfo = fetched.userInfo,
                updateIntervalHours = fetched.updateIntervalHours ?: existing.updateIntervalHours,
                lastUpdatedAt = System.currentTimeMillis(),
                autoUpdate = existing.autoUpdate,
            )
            subscriptionDao.upsert(updated.toEntity())
            profileDao.replaceForSubscription(
                subscriptionId = subscriptionId,
                newProfiles = fetched.profiles.map { it.toEntity() },
            )
            ensureSelectedProfileExists(fetched.profiles.firstOrNull()?.id)
            fetched.profiles.size
        }
    }

    override suspend fun refreshAllSubscriptions(): Result<Int> {
        val subs = subscriptionDao.observeAll().first()
        var totalUpdated = 0
        var lastError: Throwable? = null
        for (sub in subs) {
            refreshSubscription(sub.id)
                .onSuccess { count -> totalUpdated += count }
                .onFailure { error -> lastError = error }
        }
        return if (totalUpdated > 0 || lastError == null) {
            Result.success(totalUpdated)
        } else {
            Result.failure(lastError!!)
        }
    }

    override suspend fun deleteSubscription(subscriptionId: String) {
        subscriptionDao.deleteById(subscriptionId)
        val remainingFirst = profileDao.getAll().firstOrNull()?.id
        val currentSelected = settingsDataStore.settingsFlow.first().selectedProfileId
        if (currentSelected != null && profileDao.getById(currentSelected) == null) {
            settingsDataStore.setSelectedProfileId(remainingFirst)
        }
    }

    override suspend fun deleteProfile(profileId: String) {
        profileDao.deleteById(profileId)
        val currentSelected = settingsDataStore.settingsFlow.first().selectedProfileId
        if (currentSelected == profileId) {
            val fallback = profileDao.getAll().firstOrNull()?.id
            settingsDataStore.setSelectedProfileId(fallback)
        }
    }

    override suspend fun pingProfiles(
        subscriptionId: String?,
        autoSelectBest: Boolean,
    ): ServerProfile? {
        val allEntities = profileDao.getAll()
        val targets = if (subscriptionId != null) {
            allEntities.filter { it.subscriptionId == subscriptionId }
        } else {
            allEntities
        }.map { it.toDomain() }

        if (targets.isEmpty()) return null

        val settings = settingsDataStore.settingsFlow.first()
        val pingConfig = PingConfig(
            type = settings.pingType,
            timeoutSeconds = settings.pingTimeoutSeconds,
            testUrl = settings.pingTestUrl,
        )

        val results = pingEngine.pingAll(targets, config = pingConfig) { profileId, latencyMs ->
            profileDao.updateLatency(profileId, latencyMs)
        }

        val targetMap = targets.associateBy { it.id }
        val eligibleResults = results.filter { (id, latency) ->
            if (latency < 0) return@filter false
            val profile = targetMap[id] ?: return@filter false
            !AutoSelectExclusionRules.isExcluded(
                profileId = profile.id,
                profileName = profile.name,
                excludedIds = settings.autoSelectExcludedIds,
                forceIncludedIds = settings.autoSelectForceIncludedIds,
            )
        }

        val bestPair = eligibleResults.minByOrNull { it.value }
            ?: if (!autoSelectBest) results.filterValues { it >= 0 }.minByOrNull { it.value } else null

        val bestProfile = bestPair?.let { (bestId, latency) ->
            targetMap[bestId]?.copy(latencyMs = latency)
        }

        if (autoSelectBest && bestProfile != null) {
            settingsDataStore.setSelectedProfileId(bestProfile.id)
        }

        return bestProfile
    }

    private suspend fun ensureSelectedProfileExists(candidateId: String?) {
        if (candidateId == null) return
        val currentSelected = settingsDataStore.settingsFlow.first().selectedProfileId
        if (currentSelected == null || profileDao.getById(currentSelected) == null) {
            settingsDataStore.setSelectedProfileId(candidateId)
        }
    }
}
