package app.querr.lumix.desktop.ui

import app.querr.lumix.desktop.core.DesktopAppUpdateState
import app.querr.lumix.desktop.core.DesktopAvailableUpdate
import app.querr.lumix.desktop.core.DesktopRepository
import app.querr.lumix.desktop.core.DesktopSingBoxEngine
import app.querr.lumix.desktop.core.DesktopUpdateManager
import app.querr.lumix.desktop.model.DesktopAutoSelectExclusionRules
import app.querr.lumix.desktop.model.DesktopCoreEngine
import app.querr.lumix.desktop.model.DesktopLumixTheme
import app.querr.lumix.desktop.model.DesktopPingType
import app.querr.lumix.desktop.model.DesktopRoutingMode
import app.querr.lumix.desktop.model.DesktopServerProfile
import app.querr.lumix.desktop.model.DesktopSettings
import app.querr.lumix.desktop.model.DesktopSubscription
import app.querr.lumix.desktop.model.DesktopSystemThemes
import app.querr.lumix.desktop.model.DesktopTrafficStats
import app.querr.lumix.desktop.model.DesktopTunnelMode
import app.querr.lumix.desktop.model.DesktopVpnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

data class DesktopUiState(
    val vpnState: DesktopVpnState = DesktopVpnState.Disconnected,
    val trafficStats: DesktopTrafficStats = DesktopTrafficStats(),
    val subscriptions: List<DesktopSubscription> = emptyList(),
    val profiles: List<DesktopServerProfile> = emptyList(),
    val settings: DesktopSettings = DesktopSettings(),
    val isPinging: Boolean = false,
    val isRefreshing: Boolean = false,
    val isImporting: Boolean = false,
    val unsupportedXrayProfilePrompt: DesktopServerProfile? = null,
) {
    val selectedProfile: DesktopServerProfile?
        get() = profiles.firstOrNull { it.id == settings.selectedProfileId } ?: profiles.firstOrNull()

    val activeSubscription: DesktopSubscription?
        get() = selectedProfile?.subscriptionId?.let { subId ->
            subscriptions.firstOrNull { it.id == subId }
        } ?: subscriptions.firstOrNull()

    val activeTheme: DesktopLumixTheme
        get() {
            val raw = DesktopSystemThemes.findById(settings.activeThemeId)
                ?: settings.customThemes.firstOrNull { it.id == settings.activeThemeId }
                ?: DesktopSystemThemes.materialYouSystem
            return if (!settings.useMonet && raw.isDynamic) raw.copy(isDynamic = false) else raw
        }

    val effectiveWallpaperPath: String?
        get() = activeTheme.wallpaperPath?.takeIf { File(it).exists() }
            ?: settings.globalWallpaperPath?.takeIf { File(it).exists() }

    val effectiveWallpaperAlpha: Float
        get() = if (activeTheme.wallpaperPath != null) activeTheme.wallpaperAlpha else settings.globalWallpaperAlpha

    fun isExcludedFromAutoSelect(profile: DesktopServerProfile): Boolean =
        DesktopAutoSelectExclusionRules.isExcluded(
            profileId = profile.id,
            profileName = profile.name,
            excludedIds = settings.excludedFromAutoSelect,
            forceIncludedIds = settings.forceIncludedInAutoSelect,
        )
}

class DesktopViewModel(
    private val repository: DesktopRepository,
    private val engine: DesktopSingBoxEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connectionMutex = Mutex()
    private var connectJob: Job? = null

    private val _vpnState = MutableStateFlow<DesktopVpnState>(DesktopVpnState.Disconnected)
    private val _trafficStats = MutableStateFlow(DesktopTrafficStats())
    private val _isPinging = MutableStateFlow(false)
    private val _isRefreshing = MutableStateFlow(false)
    private val _isImporting = MutableStateFlow(false)
    private val _unsupportedXrayPrompt = MutableStateFlow<DesktopServerProfile?>(null)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val logs: StateFlow<List<String>> = engine.logs

    private val updateManager = DesktopUpdateManager(
        appDataDir = repository.appDataDir,
        onStopEngineBeforeInstall = { engine.stopSync() },
        onMessage = { _messages.tryEmit(it) },
    )
    val appUpdateState: StateFlow<DesktopAppUpdateState> = updateManager.state

    val uiState: StateFlow<DesktopUiState> = combine(
        _vpnState,
        _trafficStats,
        repository.state,
        combine(_isPinging, _isRefreshing, _isImporting) { p, r, i -> Triple(p, r, i) },
        _unsupportedXrayPrompt,
    ) { vpn, traffic, storage, flags, xrayPrompt ->
        DesktopUiState(
            vpnState = vpn,
            trafficStats = traffic,
            subscriptions = storage.subscriptions,
            profiles = storage.profiles,
            settings = storage.settings,
            isPinging = flags.first,
            isRefreshing = flags.second,
            isImporting = flags.third,
            unsupportedXrayProfilePrompt = xrayPrompt,
        )
    }.stateIn(scope, SharingStarted.Eagerly, DesktopUiState())

    init {
        scope.launch {
            val initState = repository.state.value
            val initSettings = initState.settings
            // Backfill subscription description / supportUrl / webPageUrl if missing from older state.json
            val needsMetadataBackfill = initState.subscriptions.any {
                it.description == null && it.supportUrl == null && it.webPageUrl == null
            }
            if (initSettings.updateSubOnLaunch || needsMetadataBackfill) {
                refreshAllSubscriptions(silent = !initSettings.updateSubOnLaunch)
            }
            if (initSettings.pingOnAppOpen || initSettings.autoSelectFastest) {
                pingAll(autoSelectBest = initSettings.autoSelectFastest)
            }
            if (initSettings.connectOnAppOpen && uiState.value.selectedProfile != null) {
                connect()
            }
            if (initSettings.autoCheckAppUpdates) {
                updateManager.checkForUpdates(manual = false)
            }
        }
        // Periodic background subscription auto-update
        scope.launch(Dispatchers.IO) {
            while (true) {
                val intervalHours = repository.state.value.settings.subUpdateIntervalHours.coerceIn(1, 72)
                delay(intervalHours * 3_600_000L)
                if (repository.state.value.settings.subAutoUpdate) {
                    refreshAllSubscriptions(silent = true)
                }
            }
        }
        // Lightweight live Windows network speed sampler while VPN is connected
        scope.launch(Dispatchers.IO) {
            var lastRx = -1L
            var lastTx = -1L
            while (true) {
                delay(1500)
                if (_vpnState.value is DesktopVpnState.Connected) {
                    val sample = readWindowsNetBytes()
                    if (sample != null) {
                        val (rx, tx) = sample
                        if (lastRx >= 0 && lastTx >= 0) {
                            val dRx = ((rx - lastRx).coerceAtLeast(0L) * 1000L) / 1500L
                            val dTx = ((tx - lastTx).coerceAtLeast(0L) * 1500L).let { ((tx - lastTx).coerceAtLeast(0L) * 1000L) / 1500L }
                            val cur = _trafficStats.value
                            _trafficStats.value = DesktopTrafficStats(
                                downloadSpeedBps = dRx,
                                uploadSpeedBps = dTx,
                                sessionDownloadBytes = cur.sessionDownloadBytes + (rx - lastRx).coerceAtLeast(0L),
                                sessionUploadBytes = cur.sessionUploadBytes + (tx - lastTx).coerceAtLeast(0L),
                            )
                        }
                        lastRx = rx
                        lastTx = tx
                    }
                } else {
                    lastRx = -1L
                    lastTx = -1L
                    if (_trafficStats.value.downloadSpeedBps != 0L || _trafficStats.value.uploadSpeedBps != 0L) {
                        _trafficStats.value = DesktopTrafficStats()
                    }
                }
            }
        }
    }

    private fun readWindowsNetBytes(): Pair<Long, Long>? = runCatching {
        val proc = ProcessBuilder("netstat", "-e").redirectErrorStream(true).start()
        val text = proc.inputStream.bufferedReader().readText()
        proc.waitFor()
        val nums = text.lineSequence()
            .firstOrNull { it.contains("Bytes", ignoreCase = true) || it.contains("Байт", ignoreCase = true) }
            ?.let { line -> Regex("\\d+").findAll(line).map { it.value.toLong() }.toList() }
        if (nums != null && nums.size >= 2) nums[0] to nums[1] else null
    }.getOrNull()

    fun toggleConnection() {
        val current = _vpnState.value
        if (current is DesktopVpnState.Connected || current is DesktopVpnState.Connecting) {
            disconnect()
            return
        }
        connect()
    }

    fun connect(
        overrideProfile: DesktopServerProfile? = null,
        forceEngine: DesktopCoreEngine? = null,
    ) {
        connectJob?.cancel()
        connectJob = scope.launch(Dispatchers.IO) {
            connectionMutex.withLock {
                val state = uiState.value
                val target = overrideProfile ?: if (state.settings.autoSelectFastest) {
                    val cur = state.selectedProfile
                    val needsPing = cur == null || cur.latencyMs == null || cur.latencyMs < 0 || state.isExcludedFromAutoSelect(cur)
                    if (needsPing && state.profiles.isNotEmpty()) {
                        _messages.tryEmit("Поиск самого быстрого сервера…")
                        _isPinging.value = true
                        val best = repository.pingAll(autoSelectBest = true, engine = engine)
                        _isPinging.value = false
                        best ?: cur?.takeUnless { it.isInfoBanner }
                    } else {
                        cur?.takeUnless { it.isInfoBanner }
                    }
                } else {
                    state.selectedProfile
                }

                if (target == null) {
                    _messages.tryEmit("Добавьте и выберите сервер для подключения")
                    return@withLock
                }

                if (target.isInfoBanner) {
                    _vpnState.value = DesktopVpnState.Disconnected
                    _messages.tryEmit("«${target.name}» — информационная строка, выберите реальный сервер")
                    return@withLock
                }

                val configuredEngine = forceEngine ?: state.settings.coreEngine
                val effectiveEngine = if (!configuredEngine.supportsNatively(target.protocol)) {
                    if (state.settings.autoSelectFastest) {
                        _messages.tryEmit("Автовыбор: для ${target.protocolBadge} автоматически задействовано ядро sing-box")
                        DesktopCoreEngine.SING_BOX
                    } else {
                        _unsupportedXrayPrompt.value = target
                        return@withLock
                    }
                } else {
                    configuredEngine
                }

                _vpnState.value = DesktopVpnState.Connecting(target.id)
                val result = engine.start(
                    profile = target,
                    coreEngine = effectiveEngine,
                    routingMode = state.settings.routingMode,
                    tunnelMode = state.settings.tunnelMode,
                    mixedPort = state.settings.mixedPort,
                    splitTunnelApps = state.settings.splitTunnelApps,
                    splitTunnelAllowListMode = state.settings.splitTunnelAllowListMode,
                    onUnexpectedExit = { reason ->
                        _vpnState.value = DesktopVpnState.Error(reason)
                        _messages.tryEmit(reason)
                    },
                )
                result
                    .onSuccess {
                        _trafficStats.value = DesktopTrafficStats()
                        _vpnState.value = DesktopVpnState.Connected(target.id, System.currentTimeMillis())
                        val usedLabel = if (target.requiresXrayTransport) "Xray · XHTTP" else effectiveEngine.title
                        _messages.tryEmit("Подключено к ${target.name} ($usedLabel)")
                    }
                    .onFailure { err ->
                        _vpnState.value = DesktopVpnState.Error(err.message ?: "Ошибка запуска ${effectiveEngine.title}")
                        _messages.tryEmit(err.message ?: "Ошибка подключения")
                    }
            }
        }
    }

    fun switchToSingBoxAndConnect() {
        val pending = _unsupportedXrayPrompt.value
        _unsupportedXrayPrompt.value = null
        repository.updateSettings { it.copy(coreEngine = DesktopCoreEngine.SING_BOX) }
        if (pending != null) {
            connect(overrideProfile = pending, forceEngine = DesktopCoreEngine.SING_BOX)
        }
    }

    fun dismissUnsupportedXrayPrompt() {
        _unsupportedXrayPrompt.value = null
    }

    fun setCoreEngine(newEngine: DesktopCoreEngine) {
        val current = uiState.value.settings.coreEngine
        if (current == newEngine) return
        repository.updateSettings { it.copy(coreEngine = newEngine) }
        val badge = if (newEngine.isBeta) "${newEngine.title} (Бета)" else newEngine.title
        _messages.tryEmit("Выбрано ядро: $badge")
        if (_vpnState.value is DesktopVpnState.Connected) {
            connect(forceEngine = newEngine)
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        scope.launch(Dispatchers.IO) {
            connectionMutex.withLock {
                engine.stopSync()
                _vpnState.value = DesktopVpnState.Disconnected
                _trafficStats.value = DesktopTrafficStats()
                _messages.tryEmit("Отключено")
            }
        }
    }

    fun importFromText(rawText: String, customName: String? = null, onSuccessNavigate: (() -> Unit)? = null) {
        if (_isImporting.value) return
        scope.launch {
            _isImporting.value = true
            repository.importFromText(rawText, customName)
                .onSuccess {
                    _messages.tryEmit(it)
                    onSuccessNavigate?.invoke()
                }
                .onFailure { _messages.tryEmit(it.message ?: "Ошибка импорта") }
            _isImporting.value = false
        }
    }

    fun refreshSubscription(subId: String) {
        if (_isRefreshing.value) return
        scope.launch {
            _isRefreshing.value = true
            repository.refreshSubscription(subId)
                .onSuccess { count -> _messages.tryEmit("Подписка обновлена: $count серверов") }
                .onFailure { _messages.tryEmit(it.message ?: "Не удалось обновить подписку") }
            _isRefreshing.value = false
        }
    }

    fun refreshAllSubscriptions(silent: Boolean = false) {
        val subs = uiState.value.subscriptions
        if (subs.isEmpty() || _isRefreshing.value) return
        scope.launch {
            _isRefreshing.value = true
            var total = 0
            subs.forEach { sub ->
                repository.refreshSubscription(sub.id).onSuccess { total += it }
            }
            if (!silent) {
                _messages.tryEmit("Подписки обновлены ($total серв.)")
            }
            _isRefreshing.value = false
        }
    }

    fun deleteSubscription(subId: String) {
        repository.deleteSubscription(subId)
        _messages.tryEmit("Подписка удалена")
    }

    fun deleteProfile(profileId: String) {
        repository.deleteProfile(profileId)
        _messages.tryEmit("Профиль удалён")
    }

    fun selectProfile(profileId: String) {
        repository.selectProfile(profileId, disableAutoSelect = true)
        if (_vpnState.value is DesktopVpnState.Connected) {
            val target = repository.state.value.profiles.firstOrNull { it.id == profileId }
            if (target != null) connect(target)
        }
    }

    fun enableAutoSelect() {
        if (_isPinging.value) return
        repository.updateSettings { it.copy(autoSelectFastest = true) }
        scope.launch {
            _isPinging.value = true
            val best = repository.pingAll(autoSelectBest = true, engine = engine)
            _isPinging.value = false
            if (best != null) {
                _messages.tryEmit("Автовыбор: ${best.name} (${best.latencyMs} мс)")
                if (_vpnState.value is DesktopVpnState.Connected) connect(best)
            } else {
                _messages.tryEmit("Автовыбор включён, но ни один сервер не ответил на пинг")
            }
        }
    }

    fun pingAll(subscriptionId: String? = null, autoSelectBest: Boolean = false) {
        if (_isPinging.value) return
        scope.launch {
            _isPinging.value = true
            val best = repository.pingAll(
                subscriptionId = subscriptionId,
                autoSelectBest = autoSelectBest,
                engine = engine,
            )
            _isPinging.value = false
            val msg = when {
                best == null -> "Нет доступных серверов"
                autoSelectBest -> "Выбран лучший узел: ${best.name} (${best.latencyMs} мс)"
                else -> "Пинг завершён. Лучший: ${best.name} (${best.latencyMs} мс)"
            }
            _messages.tryEmit(msg)
            if (autoSelectBest && best != null && _vpnState.value is DesktopVpnState.Connected) {
                connect(best)
            }
        }
    }

    fun toggleExcludeAutoSelect(profileId: String, name: String) {
        val excluded = repository.toggleExcludeFromAutoSelect(profileId, name)
        _messages.tryEmit(if (excluded) "Исключён из автовыбора: $name" else "Возвращён в автовыбор: $name")
    }

    fun setRoutingMode(mode: DesktopRoutingMode) {
        repository.updateSettings { it.copy(routingMode = mode) }
        if (_vpnState.value is DesktopVpnState.Connected) connect()
    }

    fun setTunnelMode(mode: DesktopTunnelMode) {
        repository.updateSettings { it.copy(tunnelMode = mode) }
        if (_vpnState.value is DesktopVpnState.Connected) connect()
    }

    fun setSendDeviceInfo(send: Boolean) = repository.updateSettings { it.copy(sendDeviceInfo = send) }
    fun setUpdateSubOnLaunch(update: Boolean) = repository.updateSettings { it.copy(updateSubOnLaunch = update) }
    fun setPingType(type: DesktopPingType) = repository.updateSettings { it.copy(pingType = type) }
    fun setPingTimeoutSeconds(sec: Int) = repository.updateSettings { it.copy(pingTimeoutSeconds = sec.coerceIn(5, 15)) }
    fun setPingTestUrl(url: String) = repository.updateSettings { it.copy(pingTestUrl = url.trim()) }
    fun setPingOnAppOpen(enabled: Boolean) = repository.updateSettings { it.copy(pingOnAppOpen = enabled) }
    fun setSubAutoUpdate(enabled: Boolean) = repository.updateSettings { it.copy(subAutoUpdate = enabled) }
    fun setSubUpdateIntervalHours(hours: Int) = repository.updateSettings { it.copy(subUpdateIntervalHours = hours.coerceIn(1, 72)) }
    fun setConnectOnAppOpen(enabled: Boolean) = repository.updateSettings { it.copy(connectOnAppOpen = enabled) }
    fun setSubRequestTimeoutSeconds(sec: Int) = repository.updateSettings { it.copy(subRequestTimeoutSeconds = sec.coerceIn(5, 15)) }
    fun setAutoCheckAppUpdates(enabled: Boolean) = repository.updateSettings { it.copy(autoCheckAppUpdates = enabled) }
    fun checkForAppUpdates() = updateManager.checkForUpdates(manual = true)
    fun startAppUpdate(update: DesktopAvailableUpdate) = updateManager.startDownloadAndSilentInstall(update)
    fun cancelAppUpdate() = updateManager.cancelDownload()
    fun dismissAppUpdate() = updateManager.dismissDialog()

    // Split Tunneling
    fun setSplitTunnelAllowListMode(allowList: Boolean) {
        repository.updateSettings { it.copy(splitTunnelAllowListMode = allowList) }
        if (_vpnState.value is DesktopVpnState.Connected && uiState.value.settings.routingMode == DesktopRoutingMode.PER_APP) {
            connect()
        }
    }
    fun toggleSplitTunnelApp(processName: String) {
        val clean = processName.trim().lowercase()
        if (clean.isEmpty()) return
        repository.updateSettings { s ->
            val next = if (clean in s.splitTunnelApps) s.splitTunnelApps - clean else s.splitTunnelApps + clean
            s.copy(splitTunnelApps = next)
        }
        if (_vpnState.value is DesktopVpnState.Connected && uiState.value.settings.routingMode == DesktopRoutingMode.PER_APP) {
            connect()
        }
    }
    fun getRunningProcesses(): List<String> = repository.listRunningWindowsProcesses()
    fun notifyCopied(label: String) { _messages.tryEmit("$label скопирован") }

    // Theme & Wallpaper actions
    fun selectTheme(themeId: String) = repository.selectTheme(themeId)
    fun setUseMonet(enabled: Boolean) = repository.updateSettings { it.copy(useMonet = enabled) }
    fun saveCustomTheme(theme: DesktopLumixTheme) {
        repository.saveCustomTheme(theme, makeActive = true)
        _messages.tryEmit("Тема «${theme.name}» сохранена")
    }
    fun deleteCustomTheme(themeId: String) {
        repository.deleteCustomTheme(themeId)
        _messages.tryEmit("Тема удалена")
    }
    fun setGlobalWallpaper(sourceFile: File) {
        repository.copyWallpaperToAppStorage(sourceFile)
            .onSuccess { savedPath ->
                repository.updateSettings { it.copy(globalWallpaperPath = savedPath) }
                _messages.tryEmit("Обои установлены")
            }
            .onFailure { _messages.tryEmit(it.message ?: "Не удалось загрузить обои") }
    }
    fun copyThemeWallpaper(sourceFile: File): String? =
        repository.copyWallpaperToAppStorage(sourceFile)
            .onSuccess { _messages.tryEmit("Обои добавлены в тему") }
            .onFailure { _messages.tryEmit(it.message ?: "Не удалось открыть изображение") }
            .getOrNull()

    fun clearGlobalWallpaper() {
        repository.updateSettings { it.copy(globalWallpaperPath = null) }
        _messages.tryEmit("Обои удалены")
    }
    fun setGlobalWallpaperAlpha(alpha: Float) {
        repository.updateSettings { it.copy(globalWallpaperAlpha = alpha.coerceIn(0.05f, 0.75f)) }
    }
    fun exportTheme(theme: DesktopLumixTheme, destFile: File) {
        repository.exportThemeToFile(theme, destFile)
            .onSuccess { _messages.tryEmit("Тема экспортирована в ${destFile.name}") }
            .onFailure { _messages.tryEmit(it.message ?: "Ошибка экспорта") }
    }
    fun importTheme(sourceFile: File) {
        repository.importThemeFromFile(sourceFile)
            .onSuccess { _messages.tryEmit("Тема «${it.name}» импортирована") }
            .onFailure { _messages.tryEmit(it.message ?: "Ошибка импорта темы") }
    }
    fun decodeThemeForEditor(sourceFile: File): DesktopLumixTheme? =
        repository.decodeThemeFromFile(sourceFile)
            .onSuccess { _messages.tryEmit("Палитра загружена из ${sourceFile.name}") }
            .onFailure { _messages.tryEmit(it.message ?: "Ошибка чтения файла темы") }
            .getOrNull()

    fun clearLogs() = engine.clearLogs()
    fun shutdown() = engine.stopSync()
}
