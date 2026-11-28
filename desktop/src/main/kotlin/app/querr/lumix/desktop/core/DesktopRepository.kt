package app.querr.lumix.desktop.core

import app.querr.lumix.desktop.model.DesktopAutoSelectExclusionRules
import app.querr.lumix.desktop.model.DesktopLumixTheme
import app.querr.lumix.desktop.model.DesktopPingType
import app.querr.lumix.desktop.model.DesktopServerProfile
import app.querr.lumix.desktop.model.DesktopSettings
import app.querr.lumix.desktop.model.DesktopStorageState
import app.querr.lumix.desktop.model.DesktopSubscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import org.jetbrains.skia.Image as SkiaImage

class DesktopRepository(
    val appDataDir: File,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val storageFile = File(appDataDir, "state.json")

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<DesktopStorageState> = _state.asStateFlow()

    init {
        ensureDeviceHwid()
    }

    fun getOrCreateDeviceHwid(): String {
        val existing = _state.value.settings.deviceHwid?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        return ensureDeviceHwid()
    }

    private fun ensureDeviceHwid(): String {
        val existing = _state.value.settings.deviceHwid?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        val rawSeed = readWindowsMachineGuid() ?: "${System.getProperty("user.name")}-${UUID.randomUUID()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(rawSeed.toByteArray(StandardCharsets.UTF_8))
        val hwid = digest.take(8).joinToString("") { "%02X".format(it) }
        updateSettings { it.copy(deviceHwid = hwid) }
        return hwid
    }

    private fun readWindowsMachineGuid(): String? = runCatching {
        val proc = ProcessBuilder(
            "reg", "query",
            "HKLM\\SOFTWARE\\Microsoft\\Cryptography",
            "/v", "MachineGuid",
        ).redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText()
        proc.waitFor()
        Regex("MachineGuid\\s+REG_SZ\\s+([\\w-]+)").find(out)?.groupValues?.get(1)
    }.getOrNull()

    fun listRunningWindowsProcesses(): List<String> = runCatching {
        ProcessHandle.allProcesses()
            .toList()
            .mapNotNull { ph -> ph.info().command().orElse(null)?.let { File(it).name } }
            .filter { it.endsWith(".exe", ignoreCase = true) }
            .map { it.lowercase() }
            .distinct()
            .sorted()
    }.getOrDefault(emptyList())

    private fun loadState(): DesktopStorageState {
        if (!storageFile.exists()) return DesktopStorageState()
        val loaded = runCatching {
            json.decodeFromString(DesktopStorageState.serializer(), storageFile.readText(StandardCharsets.UTF_8))
        }.getOrDefault(DesktopStorageState())
        return loaded.copy(
            profiles = loaded.profiles.map(DesktopProxyParser::ensureHydrated),
        )
    }

    private fun saveState(newState: DesktopStorageState) {
        _state.value = newState
        runCatching {
            appDataDir.mkdirs()
            storageFile.writeText(
                json.encodeToString(DesktopStorageState.serializer(), newState),
                StandardCharsets.UTF_8,
            )
        }
    }

    suspend fun importFromText(rawText: String, customName: String? = null): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawText.trim()
            require(trimmed.isNotEmpty()) { "Введите ссылку на подписку или конфиг сервера" }

            val isHttpUrl = (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)) && !trimmed.contains('\n')
            val looksLikeHttpProxy = isHttpUrl &&
                trimmed.substringAfter("://").substringBefore("/").contains("@")

            if (isHttpUrl && !looksLikeHttpProxy) {
                val cur = _state.value
                val existing = cur.subscriptions.firstOrNull { it.url.equals(trimmed, ignoreCase = true) }
                val subId = existing?.id ?: UUID.randomUUID().toString()
                val fetched = fetchSubscription(trimmed, subId, customName ?: existing?.name, existing)

                val updatedSubs = if (existing != null) {
                    cur.subscriptions.map { if (it.id == subId) fetched.first else it }
                } else {
                    cur.subscriptions + fetched.first
                }
                val otherProfiles = cur.profiles.filterNot { it.subscriptionId == subId }
                val allProfiles = otherProfiles + fetched.second
                val selectedId = cur.settings.selectedProfileId?.takeIf { id -> allProfiles.any { it.id == id } }
                    ?: fetched.second.firstOrNull { !it.isInfoBanner }?.id
                    ?: fetched.second.firstOrNull()?.id

                saveState(
                    cur.copy(
                        subscriptions = updatedSubs,
                        profiles = allProfiles,
                        settings = cur.settings.copy(selectedProfileId = selectedId),
                    ),
                )
                "Подписка «${fetched.first.name}» добавлена (${fetched.second.size} серв.)"
            } else {
                val parsed = DesktopProxyParser.parsePayload(trimmed, subscriptionId = null)
                require(parsed.isNotEmpty()) { "Не удалось распознать ссылку подписки или конфиг" }
                val cur = _state.value
                val existingIds = cur.profiles.map { it.id }.toSet()
                val merged = cur.profiles + parsed.filterNot { it.id in existingIds }
                val selectedId = cur.settings.selectedProfileId ?: parsed.first().id
                saveState(
                    cur.copy(
                        profiles = merged,
                        settings = cur.settings.copy(selectedProfileId = selectedId),
                    ),
                )
                "Импортировано серверов: ${parsed.size}"
            }
        }
    }

    suspend fun refreshSubscription(subscriptionId: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val cur = _state.value
            val existing = cur.subscriptions.firstOrNull { it.id == subscriptionId }
                ?: error("Подписка не найдена")
            val fetched = fetchSubscription(existing.url, existing.id, existing.name, existing)
            val updatedSubs = cur.subscriptions.map { if (it.id == subscriptionId) fetched.first else it }
            // Preserve measured latency across refreshes for matching profile IDs
            val oldLatencies = cur.profiles.associate { it.id to it.latencyMs }
            val refreshedProfiles = fetched.second.map { p ->
                val prevLat = oldLatencies[p.id]
                if (prevLat != null && p.latencyMs == null) p.copy(latencyMs = prevLat) else p
            }
            val otherProfiles = cur.profiles.filterNot { it.subscriptionId == subscriptionId }
            val allProfiles = otherProfiles + refreshedProfiles
            val selectedId = cur.settings.selectedProfileId?.takeIf { id -> allProfiles.any { it.id == id } }
                ?: allProfiles.firstOrNull { !it.isInfoBanner }?.id
                ?: allProfiles.firstOrNull()?.id
            saveState(
                cur.copy(
                    subscriptions = updatedSubs,
                    profiles = allProfiles,
                    settings = cur.settings.copy(selectedProfileId = selectedId),
                ),
            )
            fetched.second.size
        }
    }

    fun deleteSubscription(subscriptionId: String) {
        val cur = _state.value
        val remainingSubs = cur.subscriptions.filterNot { it.id == subscriptionId }
        val remainingProfiles = cur.profiles.filterNot { it.subscriptionId == subscriptionId }
        val selectedId = cur.settings.selectedProfileId?.takeIf { id -> remainingProfiles.any { it.id == id } }
            ?: remainingProfiles.firstOrNull()?.id
        saveState(
            cur.copy(
                subscriptions = remainingSubs,
                profiles = remainingProfiles,
                settings = cur.settings.copy(selectedProfileId = selectedId),
            ),
        )
    }

    fun deleteProfile(profileId: String) {
        val cur = _state.value
        val remaining = cur.profiles.filterNot { it.id == profileId }
        val selectedId = cur.settings.selectedProfileId?.takeIf { id -> remaining.any { it.id == id } }
            ?: remaining.firstOrNull()?.id
        saveState(cur.copy(profiles = remaining, settings = cur.settings.copy(selectedProfileId = selectedId)))
    }

    fun selectProfile(profileId: String, disableAutoSelect: Boolean = true) {
        val cur = _state.value
        saveState(
            cur.copy(
                settings = cur.settings.copy(
                    selectedProfileId = profileId,
                    autoSelectFastest = if (disableAutoSelect) false else cur.settings.autoSelectFastest,
                ),
            ),
        )
    }

    fun updateSettings(transform: (DesktopSettings) -> DesktopSettings) {
        val cur = _state.value
        saveState(cur.copy(settings = transform(cur.settings)))
    }

    fun selectTheme(themeId: String) {
        updateSettings { it.copy(activeThemeId = themeId) }
    }

    fun saveCustomTheme(theme: DesktopLumixTheme, makeActive: Boolean = true) {
        val normalized = theme.copy(
            id = theme.id.ifBlank { UUID.randomUUID().toString() },
            name = theme.name.trim().ifEmpty { "Пользовательская тема" },
            isSystemPreset = false,
        )
        updateSettings { settings ->
            val existingIdx = settings.customThemes.indexOfFirst { it.id == normalized.id }
            val updated = if (existingIdx >= 0) {
                settings.customThemes.toMutableList().apply { set(existingIdx, normalized) }
            } else {
                settings.customThemes + normalized
            }
            settings.copy(
                customThemes = updated,
                activeThemeId = if (makeActive) normalized.id else settings.activeThemeId,
            )
        }
    }

    fun deleteCustomTheme(themeId: String) {
        updateSettings { settings ->
            val remaining = settings.customThemes.filterNot { it.id == themeId }
            val nextActive = if (settings.activeThemeId == themeId) {
                DesktopLumixTheme.DEFAULT_THEME_ID
            } else {
                settings.activeThemeId
            }
            settings.copy(customThemes = remaining, activeThemeId = nextActive)
        }
    }

    fun copyWallpaperToAppStorage(sourceFile: File): Result<String> = runCatching {
        require(sourceFile.exists() && sourceFile.length() > 0L) { "Файл изображения не найден или пуст" }
        val wpDir = File(appDataDir, "wallpapers").apply { mkdirs() }
        val bytes = sourceFile.readBytes()
        val skiaDecoded = runCatching { SkiaImage.makeFromEncoded(bytes) }.getOrNull()
        if (skiaDecoded != null) {
            val ext = sourceFile.extension.lowercase().ifBlank { "png" }
            val dest = File(wpDir, "wp_${UUID.randomUUID()}.$ext")
            dest.writeBytes(bytes)
            dest.absolutePath
        } else {
            val awtImg = runCatching { ImageIO.read(sourceFile) }.getOrNull()
                ?: error("Не удалось открыть изображение (поддерживаются PNG, JPG, WebP, BMP, GIF)")
            val dest = File(wpDir, "wp_${UUID.randomUUID()}.png")
            if (!ImageIO.write(awtImg, "png", dest)) {
                error("Не удалось сохранить обои")
            }
            dest.absolutePath
        }
    }

    fun exportThemeToFile(theme: DesktopLumixTheme, destFile: File): Result<Unit> = runCatching {
        val exportable = theme.copy(wallpaperPath = null)
        destFile.writeText(
            json.encodeToString(DesktopLumixTheme.serializer(), exportable),
            StandardCharsets.UTF_8,
        )
    }

    fun decodeThemeFromFile(sourceFile: File): Result<DesktopLumixTheme> = runCatching {
        val raw = sourceFile.readText(StandardCharsets.UTF_8)
        val parsed = json.decodeFromString(DesktopLumixTheme.serializer(), raw)
        parsed.copy(
            id = UUID.randomUUID().toString(),
            name = parsed.name.trim().ifEmpty { "Импортированная тема" },
            wallpaperPath = null,
            isSystemPreset = false,
        )
    }

    fun importThemeFromFile(sourceFile: File): Result<DesktopLumixTheme> =
        decodeThemeFromFile(sourceFile).onSuccess { saveCustomTheme(it, makeActive = true) }

    /**
     * 1:1 with Android's `SettingsDataStore.toggleAutoSelectExclusion`:
     * Combines automatic keyword rules (`обход`, `lte`, `белые списки`, `белый список`) with manual overrides.
     */
    fun toggleExcludeFromAutoSelect(profileId: String, profileName: String): Boolean {
        val cur = _state.value
        val excluded = cur.settings.excludedFromAutoSelect
        val forcedIn = cur.settings.forceIncludedInAutoSelect
        val matchesAutoKeyword = DesktopAutoSelectExclusionRules.matchesAutoExcludeKeyword(profileName)
        val currentlyExcluded = DesktopAutoSelectExclusionRules.isExcluded(
            profileId = profileId,
            profileName = profileName,
            excludedIds = excluded,
            forceIncludedIds = forcedIn,
        )

        val nextExcluded: Set<String>
        val nextForcedIn: Set<String>
        val nowExcluded: Boolean

        if (currentlyExcluded) {
            nextExcluded = excluded - profileId
            nextForcedIn = if (matchesAutoKeyword) forcedIn + profileId else forcedIn - profileId
            nowExcluded = false
        } else {
            nextExcluded = excluded + profileId
            nextForcedIn = forcedIn - profileId
            nowExcluded = true
        }

        saveState(
            cur.copy(
                settings = cur.settings.copy(
                    excludedFromAutoSelect = nextExcluded,
                    forceIncludedInAutoSelect = nextForcedIn,
                ),
            ),
        )
        return nowExcluded
    }

    suspend fun pingAll(
        subscriptionId: String? = null,
        autoSelectBest: Boolean = false,
        engine: DesktopSingBoxEngine? = null,
    ): DesktopServerProfile? = withContext(Dispatchers.IO) {
        val cur = _state.value
        val targets = if (subscriptionId != null) {
            cur.profiles.filter { it.subscriptionId == subscriptionId }
        } else {
            cur.profiles
        }
        if (targets.isEmpty()) return@withContext null

        val timeoutMs = (cur.settings.pingTimeoutSeconds.coerceIn(5, 15)) * 1000
        val testUrl = cur.settings.pingTestUrl.ifBlank { "https://www.gstatic.com/generate_204" }

        val results: Map<String, Int> = if (engine != null) {
            engine.measureProfileLatencies(
                profiles = targets,
                pingType = cur.settings.pingType,
                testUrl = testUrl,
                timeoutMs = timeoutMs,
            )
        } else {
            val useUrlTest = cur.settings.pingType == DesktopPingType.URL_TEST
            val sem = Semaphore(10)
            coroutineScope {
                targets.map { profile ->
                    async {
                        sem.withPermit {
                            val ms = if (profile.isInfoBanner) {
                                -1
                            } else if (useUrlTest) {
                                measureTcpWithUrlCheck(profile.serverAddress, profile.serverPort, testUrl, timeoutMs)
                            } else {
                                measureTcpLatency(profile.serverAddress, profile.serverPort, timeoutMs)
                            }
                            profile.id to ms
                        }
                    }
                }.awaitAll().toMap()
            }
        }

        val updatedAll = cur.profiles.map { p ->
            if (p.id in results) p.copy(latencyMs = results[p.id] ?: -1) else p
        }
        val targetIds = targets.map { it.id }.toSet()
        val updatedTargets = updatedAll.filter { it.id in targetIds }

        val eligibleBest = updatedTargets
            .filter { p ->
                !p.isInfoBanner &&
                    (p.latencyMs ?: -1) > 0 &&
                    !DesktopAutoSelectExclusionRules.isExcluded(
                        profileId = p.id,
                        profileName = p.name,
                        excludedIds = cur.settings.excludedFromAutoSelect,
                        forceIncludedIds = cur.settings.forceIncludedInAutoSelect,
                    )
            }
            .minByOrNull { it.latencyMs ?: Int.MAX_VALUE }

        val best = eligibleBest ?: if (!autoSelectBest) {
            updatedTargets.filter { !it.isInfoBanner && (it.latencyMs ?: -1) > 0 }
                .minByOrNull { it.latencyMs ?: Int.MAX_VALUE }
        } else {
            null
        }

        val nextSelected = if (autoSelectBest && eligibleBest != null) eligibleBest.id else cur.settings.selectedProfileId
        saveState(
            cur.copy(
                profiles = updatedAll,
                settings = cur.settings.copy(
                    selectedProfileId = nextSelected,
                    autoSelectFastest = if (autoSelectBest) true else cur.settings.autoSelectFastest,
                ),
            ),
        )
        best
    }

    private fun measureTcpWithUrlCheck(host: String, port: Int, testUrl: String, timeoutMs: Int): Int =
        measureTcpLatency(host, port, timeoutMs)

    private fun measureTcpLatency(host: String, port: Int, timeoutMs: Int = 3500): Int {
        val start = System.nanoTime()
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
        }.getOrDefault(-1)
    }

    private fun fetchSubscription(
        url: String,
        subId: String,
        customName: String?,
        existing: DesktopSubscription? = null,
    ): Pair<DesktopSubscription, List<DesktopServerProfile>> {
        val settings = _state.value.settings
        val hwid = getOrCreateDeviceHwid()
        val osVersion = System.getProperty("os.version") ?: "10.0"
        val hostModel = System.getenv("COMPUTERNAME") ?: "Windows-PC"
        val primaryUa = if (settings.sendDeviceInfo) {
            "Lumix/1.0.0 (Windows $osVersion; $hostModel) v2rayNG/1.9.16"
        } else {
            "v2rayNG/1.9.16"
        }
        val userAgents = listOf(
            primaryUa,
            "Happ/2.0.0 (Android)",
            "HiddifyNext/2.5.7 (android)",
        )
        val timeoutSec = settings.subRequestTimeoutSeconds.coerceIn(5, 15).toLong()
        val client = httpClient.newBuilder()
            .connectTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .build()
        var lastError: Throwable? = null

        for (ua in userAgents) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", ua)
                    .header("Accept", "*/*")
                if (settings.sendDeviceInfo) {
                    reqBuilder.header("x-hwid", hwid)
                    reqBuilder.header("x-device-os", "Windows")
                    reqBuilder.header("x-ver-os", osVersion)
                    reqBuilder.header("x-device-model", hostModel)
                    reqBuilder.header("x-device-name", hostModel)
                    reqBuilder.header("x-app-version", "1.0.0")
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("Ошибка загрузки подписки: HTTP ${resp.code}")
                    val body = resp.body?.string().orEmpty()
                    val profiles = DesktopProxyParser.parsePayload(body, subscriptionId = subId)
                    if (profiles.isEmpty()) error("В подписке не найдено поддерживаемых серверов")

                    val parsedTitle = DesktopSubscriptionHeaderParser.parseTitle(
                        profileTitleHeader = resp.header("Profile-Title") ?: resp.header("profile-title"),
                        contentDispositionHeader = resp.header("Content-Disposition"),
                        fallbackUrl = url,
                    )
                    val description = DesktopSubscriptionHeaderParser.parseDescription(
                        resp.header("announce")
                            ?: resp.header("Announce")
                            ?: resp.header("profile-description")
                            ?: resp.header("x-profile-description"),
                    )
                    val webPageUrl = DesktopSubscriptionHeaderParser.parseOptionalUrl(
                        resp.header("profile-web-page-url") ?: resp.header("Profile-Web-Page-Url"),
                    )
                    val supportUrl = DesktopSubscriptionHeaderParser.parseOptionalUrl(
                        resp.header("support-url") ?: resp.header("Support-Url"),
                    )
                    val intervalHours = DesktopSubscriptionHeaderParser.parseUpdateIntervalHours(
                        resp.header("Profile-Update-Interval") ?: resp.header("profile-update-interval"),
                    )
                    val userInfo = DesktopProxyParser.parseUserInfo(
                        resp.header("Subscription-Userinfo") ?: resp.header("subscription-userinfo"),
                    )

                    val subName = customName?.takeIf { it.isNotBlank() } ?: parsedTitle
                    val sub = DesktopSubscription(
                        id = subId,
                        name = subName,
                        url = url,
                        description = description ?: existing?.description,
                        webPageUrl = webPageUrl ?: existing?.webPageUrl,
                        supportUrl = supportUrl ?: existing?.supportUrl,
                        userInfo = userInfo ?: existing?.userInfo,
                        updateIntervalHours = intervalHours ?: existing?.updateIntervalHours,
                        updatedAtMs = System.currentTimeMillis(),
                    )
                    return sub to profiles
                }
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("Не удалось загрузить подписку")
    }
}
