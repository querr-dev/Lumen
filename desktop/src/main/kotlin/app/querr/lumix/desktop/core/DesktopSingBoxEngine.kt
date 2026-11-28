package app.querr.lumix.desktop.core

import app.querr.lumix.desktop.model.DesktopCoreEngine
import app.querr.lumix.desktop.model.DesktopPingType
import app.querr.lumix.desktop.model.DesktopRoutingMode
import app.querr.lumix.desktop.model.DesktopServerProfile
import app.querr.lumix.desktop.model.DesktopTunnelMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Dual-engine supervisor for Windows x64 (`C:\Program Files\Querr\Lumix`):
 * - Primary default engine: `sing-box.exe` (v1.14.5) — native support for VLESS, Hysteria / Hysteria 2,
 *   TUIC v5, WireGuard, VMess, Trojan, Shadowsocks, SOCKS5, HTTP(S), TUN (`LumixTUN` MTU 1400), and Per-App routing.
 * - Optional Beta / XHTTP engine: `xray.exe` (v26.11.9) — native VLESS/Trojan/VMess/SS + `XHTTP`/`SplitHTTP` + `finalmask`.
 *   In `TUN` mode, `sing-box.exe` provides a clean `LumixTUN -> local SOCKS5` bridge to `xray.exe` (eliminating Xray raw-TUN
 *   `Element not found` failures and PowerShell `sockopt.interface` escaping issues).
 * - Performs a real HTTP 204 tunnel handshake probe before declaring «Подключено» so dead/UDP-blocked servers never blackhole
 *   system internet, and provides real QUIC/proxy ping bypassing active `LumixTUN`.
 */
class DesktopSingBoxEngine(
    private val appDataDir: File,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; isLenient = true }
    private val ansiRegex = Regex("\u001B\\[[;\\d]*[ -/]*[@-~]")

    @Volatile
    private var directProcess: Process? = null
    @Volatile
    private var bridgeProcess: Process? = null
    @Volatile
    private var launchedPid: Long? = null
    @Volatile
    private var launchedBridgePid: Long? = null
    @Volatile
    private var activeHttpPort: Int = 2080
    @Volatile
    private var activeWasTun: Boolean = false
    @Volatile
    private var isStopping: Boolean = false
    @Volatile
    private var proxyConfiguredByUs = false
    private var monitorJob: Job? = null
    private var outputReaderJob: Job? = null
    private var bridgeReaderJob: Job? = null
    private val recentStderrBuffer = CopyOnWriteArrayList<String>()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    init {
        Runtime.getRuntime().addShutdownHook(Thread {
            stopSync()
        })
    }

    fun resolveCoreExecutable(engine: DesktopCoreEngine): File? {
        val binName = engine.binaryName
        val candidates = buildList {
            System.getProperty("compose.application.resources.dir")?.let { dir ->
                add(File(dir, binName))
            }
            add(File(System.getProperty("user.dir"), "app/resources/$binName"))
            add(File(System.getProperty("user.dir"), "resources/$binName"))
            add(File(System.getProperty("user.dir"), "desktop/resources/windows/$binName"))
            add(File(System.getProperty("user.dir"), binName))
        }
        return candidates.firstOrNull { it.exists() && it.isFile }
    }

    fun resolveSingBoxExecutable(): File? = resolveCoreExecutable(DesktopCoreEngine.SING_BOX)

    fun resolveXrayExecutable(): File? = resolveCoreExecutable(DesktopCoreEngine.XRAY)

    private fun isRunningAsAdmin(): Boolean = runCatching {
        ProcessBuilder("cmd", "/c", "net session >nul 2>&1").start().waitFor() == 0
    }.getOrDefault(false)

    private fun isPidRunning(pid: Long): Boolean = runCatching {
        val proc = ProcessBuilder("tasklist", "/NH", "/FI", "PID eq $pid").redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText()
        proc.waitFor()
        out.contains(pid.toString())
    }.getOrDefault(false)

    private fun isLocalPortListening(port: Int): Boolean = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", port), 300)
        }
        true
    }.getOrDefault(false)

    private fun findFreePortBlock(preferred: Int): Int {
        for (candidate in listOf(preferred, 2082, 2086, 10808, 10812, 17890)) {
            if (!isLocalPortListening(candidate) &&
                !isLocalPortListening(candidate + 1) &&
                !isLocalPortListening(candidate + 2)
            ) {
                return candidate
            }
        }
        return preferred
    }

    /**
     * Pure-Java detection of the primary physical LAN/tethering IPv4 address (e.g. `10.55.169.5` on `Ethernet 4`),
     * skipping loopback, `LumixTUN` (`172.19.*`), APIPA (`169.254.*`), Radmin VPN (`26.*`), and virtual switches.
     * Used so pings bypass any active `LumixTUN` instead of hitting local `1 ms` TUN SYN-ACK.
     */
    fun findPhysicalLanIpv4(): String? = runCatching {
        val virtualNameTokens = listOf("lumix", "wintun", "radmin", "hyper-v", "vethernet", "wsl", "vmware", "vbox", "loopback", "tap", "tun", "tailscale", "zerotier")
        val candidates = mutableListOf<Pair<Int, String>>()
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
        for (nif in interfaces) {
            if (!nif.isUp || nif.isLoopback || nif.isPointToPoint) continue
            val disp = "${nif.name} ${nif.displayName}".lowercase()
            if (virtualNameTokens.any { it in disp }) continue
            for (addr in nif.inetAddresses) {
                if (addr !is Inet4Address || addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                val ip = addr.hostAddress ?: continue
                if (ip.startsWith("172.19.") || ip.startsWith("26.") || ip.startsWith("198.18.")) continue
                val priority = when {
                    "ethernet" in disp || "wi-fi" in disp || "wlan" in disp || "rndis" in disp -> 1
                    else -> 2
                }
                candidates += priority to ip
            }
        }
        candidates.minByOrNull { it.first }?.second
    }.getOrNull()

    private fun killStaleCoreProcesses(assetDir: File?, preservePingProcess: Boolean = false) {
        listOf("core.pid", "bridge.pid", "sing-box.pid", "xray.pid").forEach { name ->
            val pidFile = File(appDataDir, name)
            runCatching {
                val stalePid = pidFile.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull()
                if (stalePid != null && isPidRunning(stalePid)) {
                    ProcessBuilder("taskkill", "/F", "/PID", stalePid.toString())
                        .redirectErrorStream(true).start().waitFor()
                }
                pidFile.delete()
            }
        }
        if (assetDir != null && !preservePingProcess) {
            val targetDir = assetDir.absolutePath.lowercase()
            runCatching {
                ProcessHandle.allProcesses().forEach { ph ->
                    val cmd = ph.info().command().orElse(null)?.lowercase() ?: return@forEach
                    val argsLine = ph.info().arguments().orElse(emptyArray()).joinToString(" ").lowercase()
                    if ("ping-check" in argsLine) return@forEach
                    if ((cmd.endsWith("\\sing-box.exe") || cmd.endsWith("\\xray.exe")) && cmd.startsWith(targetDir)) {
                        runCatching { ph.destroyForcibly() }
                    }
                }
            }
        }
    }

    private fun rotateAndMarkLogStart(logFile: File, header: String) {
        runCatching {
            val tail = if (logFile.exists()) {
                logFile.readLines(StandardCharsets.UTF_8).takeLast(250)
            } else {
                emptyList()
            }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val updated = (tail + "=== [$stamp] $header ===").joinToString("\n") + "\n"
            logFile.writeText(updated, StandardCharsets.UTF_8)
        }
    }

    fun start(
        profile: DesktopServerProfile,
        coreEngine: DesktopCoreEngine,
        routingMode: DesktopRoutingMode,
        tunnelMode: DesktopTunnelMode,
        mixedPort: Int,
        splitTunnelApps: Set<String> = emptySet(),
        splitTunnelAllowListMode: Boolean = true,
        onUnexpectedExit: (String) -> Unit,
    ): Result<Unit> {
        val result = runCatching {
            val hydrated = DesktopProxyParser.ensureHydrated(profile)
            require(!hydrated.isInfoBanner) {
                "«${hydrated.name}» — информационная строка подписки, выберите рабочий сервер"
            }

            val hadPreviousTun = activeWasTun
            stopSync()
            isStopping = false
            recentStderrBuffer.clear()

            if (hadPreviousTun && tunnelMode == DesktopTunnelMode.TUN) {
                Thread.sleep(500)
            }
            activeWasTun = (tunnelMode == DesktopTunnelMode.TUN)

            // XHTTP / SplitHTTP requires Xray-core's native XHTTP transport (sing-box v1.14 lacks XHTTP)
            val useXrayBackend = coreEngine == DesktopCoreEngine.XRAY || hydrated.requiresXrayTransport
            if (hydrated.requiresXrayTransport && coreEngine == DesktopCoreEngine.SING_BOX) {
                appendLog("Транспорт ${hydrated.network.uppercase()}: автоматически задействован Xray-транспорт")
            }

            appDataDir.mkdirs()
            val anyAssetDir = (resolveSingBoxExecutable() ?: resolveXrayExecutable())?.parentFile
            killStaleCoreProcesses(anyAssetDir)

            val logFile = File(appDataDir, "core.log")
            val pidFile = File(appDataDir, "core.pid")
            val bridgePidFile = File(appDataDir, "bridge.pid")
            rotateAndMarkLogStart(
                logFile,
                "Подключение к ${hydrated.name} (${hydrated.protocolBadge}, режим=${tunnelMode.name}, движок=${if (useXrayBackend) "Xray" else "sing-box"})",
            )

            val chosenPort = findFreePortBlock(mixedPort)
            activeHttpPort = chosenPort

            if (!useXrayBackend) {
                val sbBinary = resolveSingBoxExecutable()
                    ?: error("Не найден бинарник ядра sing-box.exe")
                startSingBoxNative(
                    profile = hydrated,
                    binary = sbBinary,
                    assetDir = sbBinary.parentFile ?: appDataDir,
                    logFile = logFile,
                    pidFile = pidFile,
                    routingMode = routingMode,
                    tunnelMode = tunnelMode,
                    chosenPort = chosenPort,
                    splitTunnelApps = splitTunnelApps,
                    splitTunnelAllowListMode = splitTunnelAllowListMode,
                    onUnexpectedExit = onUnexpectedExit,
                )
            } else {
                val xrBinary = resolveXrayExecutable()
                    ?: error("Не найден бинарник ядра xray.exe")
                val sbBinary = if (tunnelMode == DesktopTunnelMode.TUN) {
                    resolveSingBoxExecutable()
                        ?: error("Для TUN-режима требуется sing-box.exe")
                } else {
                    null
                }
                startXrayWithOptionalTunBridge(
                    profile = hydrated,
                    xrayBinary = xrBinary,
                    singBoxBinary = sbBinary,
                    assetDir = xrBinary.parentFile ?: appDataDir,
                    logFile = logFile,
                    pidFile = pidFile,
                    bridgePidFile = bridgePidFile,
                    routingMode = routingMode,
                    tunnelMode = tunnelMode,
                    chosenPort = chosenPort,
                    splitTunnelApps = splitTunnelApps,
                    splitTunnelAllowListMode = splitTunnelAllowListMode,
                    onUnexpectedExit = onUnexpectedExit,
                )
            }
        }

        if (result.isFailure) {
            // Guarantee zero half-open TUN routes or leftover proxy settings on failure!
            stopSync()
        }
        return result
    }

    private fun verifyProxyConnectivity(proxyPort: Int, timeoutMs: Int = 4500): Result<Long> = runCatching {
        val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", proxyPort))
        val client = OkHttpClient.Builder()
            .proxy(proxy)
            .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .callTimeout((timeoutMs + 1000).toLong(), TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()

        val probeUrls = listOf(
            "https://www.gstatic.com/generate_204",
            "http://cp.cloudflare.com/generate_204",
        )
        var lastErr: Throwable? = null
        for (url in probeUrls) {
            val t0 = System.nanoTime()
            try {
                client.newCall(Request.Builder().url(url).header("Connection", "close").build()).execute().use { resp ->
                    if (resp.code in 200..399) {
                        return@runCatching ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                    }
                    lastErr = IllegalStateException("HTTP ${resp.code}")
                }
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        throw (lastErr ?: IllegalStateException("Таймаут рукопожатия"))
    }

    private fun startSingBoxNative(
        profile: DesktopServerProfile,
        binary: File,
        assetDir: File,
        logFile: File,
        pidFile: File,
        routingMode: DesktopRoutingMode,
        tunnelMode: DesktopTunnelMode,
        chosenPort: Int,
        splitTunnelApps: Set<String>,
        splitTunnelAllowListMode: Boolean,
        onUnexpectedExit: (String) -> Unit,
    ) {
        val isAdmin = isRunningAsAdmin()
        val needUacForTun = tunnelMode == DesktopTunnelMode.TUN && !isAdmin
        val configFile = File(appDataDir, "sing-box-config.json")

        // Stage 1: Validate config via `sing-box check`
        val configJson = buildSingBoxConfigJson(
            profile = profile,
            routingMode = routingMode,
            tunnelMode = tunnelMode,
            mixedPort = chosenPort,
            splitTunnelApps = splitTunnelApps,
            splitTunnelAllowListMode = splitTunnelAllowListMode,
            logFilePath = if (needUacForTun) logFile.absolutePath else null,
        )
        configFile.writeText(configJson, StandardCharsets.UTF_8)

        appendLog("Проверка конфигурации sing-box (${profile.name} · ${profile.protocolBadge})…")
        runSingBoxCheckOrThrow(binary, assetDir, configFile)

        // Stage 2: Start sing-box process
        if (!needUacForTun) {
            appendLog("Запуск ядра sing-box (${if (tunnelMode == DesktopTunnelMode.TUN) "TUN" else "Системный прокси"})…")
            val proc = launchMonitoredProcess(
                command = listOf(
                    binary.absolutePath,
                    "--disable-color",
                    "run",
                    "-D",
                    appDataDir.absolutePath,
                    "-c",
                    configFile.absolutePath,
                ),
                workDir = assetDir,
                pidFile = pidFile,
                logFile = logFile,
                waitForPort = chosenPort,
                isTun = tunnelMode == DesktopTunnelMode.TUN,
                label = "sing-box",
            )
            directProcess = proc
            launchedPid = proc.pid()
        } else {
            launchSingBoxViaUac(binary, assetDir, configFile, pidFile, logFile, chosenPort)
        }

        // Stage 3: Verify REAL upstream tunnel handshake BEFORE declaring «Подключено»!
        appendLog("Проверка прохождения трафика через «${profile.name}»…")
        val probe = verifyProxyConnectivity(proxyPort = chosenPort, timeoutMs = 6500)
        val rttMs = probe.getOrElse { probeErr ->
            Thread.sleep(120)
            val coreReason = extractRealErrorMessage(
                recentStderrBuffer.joinToString("\n"),
                fallback = probeErr.message ?: "таймаут соединения",
            )
            appendLog("Узел не отвечает: $coreReason")
            error("Узел «${profile.name}» не отвечает ($coreReason). Выберите другой сервер.")
        }
        appendLog("Туннель активен · отклик ${rttMs} мс (${profile.serverAddress}:${profile.serverPort})")

        if (tunnelMode == DesktopTunnelMode.SYSTEM_PROXY) {
            setWindowsSystemProxy(enabled = true, port = chosenPort)
            proxyConfiguredByUs = true
            appendLog("Системный прокси Windows включён (127.0.0.1:$chosenPort)")
        } else if (proxyConfiguredByUs) {
            setWindowsSystemProxy(enabled = false, port = chosenPort)
            proxyConfiguredByUs = false
        }

        startProcessMonitor(
            engineLabel = "sing-box",
            chosenPort = chosenPort,
            logFile = if (needUacForTun) logFile else null,
            onUnexpectedExit = onUnexpectedExit,
        )
    }

    private fun startXrayWithOptionalTunBridge(
        profile: DesktopServerProfile,
        xrayBinary: File,
        singBoxBinary: File?,
        assetDir: File,
        logFile: File,
        pidFile: File,
        bridgePidFile: File,
        routingMode: DesktopRoutingMode,
        tunnelMode: DesktopTunnelMode,
        chosenPort: Int,
        splitTunnelApps: Set<String>,
        splitTunnelAllowListMode: Boolean,
        onUnexpectedExit: (String) -> Unit,
    ) {
        val xrayHttpPort = chosenPort
        val xraySocksPort = chosenPort + 1
        val xrayConfigFile = File(appDataDir, "xray-config.json")
        val xrayJson = buildXrayConfigJson(
            profile = profile,
            routingMode = routingMode,
            httpPort = xrayHttpPort,
            socksPort = xraySocksPort,
        )
        xrayConfigFile.writeText(xrayJson, StandardCharsets.UTF_8)

        appendLog("Проверка конфигурации Xray (${profile.name} · ${profile.protocolBadge})…")
        val testPb = ProcessBuilder(xrayBinary.absolutePath, "run", "-test", "-c", xrayConfigFile.absolutePath)
            .directory(assetDir)
            .redirectErrorStream(true)
        testPb.environment()["XRAY_LOCATION_ASSET"] = assetDir.absolutePath
        val testProc = testPb.start()
        val testOutput = testProc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
        if (testProc.waitFor() != 0) {
            val reason = extractRealErrorMessage(testOutput, fallback = "Некорректная конфигурация Xray")
            appendLog("Ошибка конфига Xray: $reason")
            error("Ошибка конфига Xray: $reason")
        }

        // 1. Start xray.exe on local HTTP + SOCKS5 (does NOT require raw Wintun in Xray!)
        appendLog("Запуск Xray (${profile.protocolBadge}) на 127.0.0.1:$xrayHttpPort…")
        val xrProc = launchMonitoredProcess(
            command = listOf(xrayBinary.absolutePath, "run", "-c", xrayConfigFile.absolutePath),
            workDir = assetDir,
            env = mapOf("XRAY_LOCATION_ASSET" to assetDir.absolutePath),
            pidFile = pidFile,
            logFile = logFile,
            waitForPort = xrayHttpPort,
            isTun = false,
            label = "Xray",
        )
        directProcess = xrProc
        launchedPid = xrProc.pid()

        // 2. Verify REAL upstream connectivity through Xray BEFORE raising TUN or System Proxy!
        appendLog("Проверка прохождения трафика через «${profile.name}»…")
        val probe = verifyProxyConnectivity(proxyPort = xrayHttpPort, timeoutMs = 6500)
        val rttMs = probe.getOrElse { probeErr ->
            Thread.sleep(120)
            val coreReason = extractRealErrorMessage(
                recentStderrBuffer.joinToString("\n"),
                fallback = probeErr.message ?: "таймаут соединения",
            )
            appendLog("Узел не отвечает: $coreReason")
            error("Узел «${profile.name}» не отвечает ($coreReason). Выберите другой сервер.")
        }
        appendLog("Туннель Xray активен · отклик ${rttMs} мс")

        // 3. In TUN mode, start sing-box LumixTUN -> Xray SOCKS5 bridge; in SYSTEM_PROXY mode, set Windows proxy
        if (tunnelMode == DesktopTunnelMode.TUN && singBoxBinary != null) {
            if (!isRunningAsAdmin()) {
                error("Для режима TUN запустите Lumix от имени администратора или выберите «Системный прокси»")
            }
            val bridgeCfgFile = File(appDataDir, "sing-box-tun-bridge.json")
            val bridgeJson = buildSingBoxTunBridgeConfigJson(
                upstreamServerAddress = profile.serverAddress,
                xraySocksPort = xraySocksPort,
                routingMode = routingMode,
                splitTunnelApps = splitTunnelApps,
                splitTunnelAllowListMode = splitTunnelAllowListMode,
            )
            bridgeCfgFile.writeText(bridgeJson, StandardCharsets.UTF_8)
            runSingBoxCheckOrThrow(singBoxBinary, assetDir, bridgeCfgFile)

            appendLog("Поднятие TUN-интерфейса LumixTUN (мост sing-box -> Xray)…")
            val pb = ProcessBuilder(
                singBoxBinary.absolutePath,
                "--disable-color",
                "run",
                "-D",
                appDataDir.absolutePath,
                "-c",
                bridgeCfgFile.absolutePath,
            )
                .directory(assetDir)
                .redirectErrorStream(true)
            val bProc = pb.start()
            bridgeProcess = bProc
            launchedBridgePid = bProc.pid()
            runCatching { bridgePidFile.writeText(bProc.pid().toString(), StandardCharsets.US_ASCII) }

            bridgeReaderJob?.cancel()
            bridgeReaderJob = scope.launch {
                runCatching {
                    bProc.inputStream.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                        lines.forEach { raw ->
                            val clean = stripAnsi(raw)
                            if (clean.isNotEmpty()) {
                                appendLog(clean)
                                runCatching { logFile.appendText("$clean\n", StandardCharsets.UTF_8) }
                            }
                        }
                    }
                }
            }
            Thread.sleep(500)
            if (!bProc.isAlive) {
                error("Не удалось поднять TUN-интерфейс LumixTUN (код ${bProc.exitValue()})")
            }
            if (proxyConfiguredByUs) {
                setWindowsSystemProxy(enabled = false, port = xrayHttpPort)
                proxyConfiguredByUs = false
            }
        } else {
            setWindowsSystemProxy(enabled = true, port = xrayHttpPort)
            proxyConfiguredByUs = true
            appendLog("Системный прокси Windows включён (127.0.0.1:$xrayHttpPort)")
        }

        startProcessMonitor(
            engineLabel = "Xray",
            chosenPort = xrayHttpPort,
            logFile = null,
            onUnexpectedExit = onUnexpectedExit,
        )
    }

    private fun runSingBoxCheckOrThrow(binary: File, assetDir: File, configFile: File) {
        val checkPb = ProcessBuilder(
            binary.absolutePath,
            "--disable-color",
            "check",
            "-D",
            appDataDir.absolutePath,
            "-c",
            configFile.absolutePath,
        )
            .directory(assetDir)
            .redirectErrorStream(true)
        val checkProc = checkPb.start()
        val checkOutput = checkProc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
        if (checkProc.waitFor() != 0) {
            val reason = extractRealErrorMessage(checkOutput, fallback = "Некорректная конфигурация sing-box")
            appendLog("Ошибка конфига sing-box: $reason")
            error("Ошибка конфига sing-box: $reason")
        }
    }

    private fun launchMonitoredProcess(
        command: List<String>,
        workDir: File,
        env: Map<String, String> = emptyMap(),
        pidFile: File,
        logFile: File,
        waitForPort: Int,
        isTun: Boolean,
        label: String,
    ): Process {
        var lastFailureDetail = ""
        val maxAttempts = if (isTun) 2 else 1
        for (attempt in 1..maxAttempts) {
            recentStderrBuffer.clear()
            val pb = ProcessBuilder(command)
                .directory(workDir)
                .redirectErrorStream(true)
            env.forEach { (k, v) -> pb.environment()[k] = v }

            val proc = pb.start()
            runCatching { pidFile.writeText(proc.pid().toString(), StandardCharsets.US_ASCII) }

            outputReaderJob?.cancel()
            outputReaderJob = scope.launch {
                runCatching {
                    proc.inputStream.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                        lines.forEach { rawLine ->
                            val clean = stripAnsi(rawLine)
                            if (clean.isNotEmpty()) {
                                recentStderrBuffer.add(clean)
                                while (recentStderrBuffer.size > 50) recentStderrBuffer.removeAt(0)
                                appendLog(clean)
                                runCatching { logFile.appendText("$clean\n", StandardCharsets.UTF_8) }
                            }
                        }
                    }
                }
            }

            repeat(20) {
                if (!proc.isAlive) return@repeat
                if (isLocalPortListening(waitForPort)) return@repeat
                Thread.sleep(150)
            }

            if (proc.isAlive) {
                appendLog("$label запущен (PID ${proc.pid()}, порт $waitForPort)")
                return proc
            } else {
                Thread.sleep(150)
                val exitCode = proc.exitValue()
                lastFailureDetail = extractRealErrorMessage(
                    recentStderrBuffer.joinToString("\n"),
                    fallback = "$label завершился с кодом $exitCode",
                )
                if (attempt < maxAttempts) {
                    appendLog("Повторный запуск $label через 700 мс ($lastFailureDetail)…")
                    Thread.sleep(700)
                }
            }
        }
        error(lastFailureDetail.ifBlank { "Не удалось запустить $label" })
    }

    private fun launchSingBoxViaUac(
        binary: File,
        assetDir: File,
        configFile: File,
        pidFile: File,
        logFile: File,
        chosenPort: Int,
    ) {
        appendLog("Запрос прав администратора (UAC) для TUN-режима sing-box…")
        val escapedBin = binary.absolutePath.replace("'", "''")
        val escapedAppData = appDataDir.absolutePath.replace("'", "''")
        val escapedCfg = configFile.absolutePath.replace("'", "''")
        val escapedDir = assetDir.absolutePath.replace("'", "''")
        val escapedPid = pidFile.absolutePath.replace("'", "''")
        val psCmd = "\$p = Start-Process -FilePath '$escapedBin' " +
            "-ArgumentList @('--disable-color','run','-D','$escapedAppData','-c','$escapedCfg') " +
            "-WorkingDirectory '$escapedDir' -Verb RunAs -WindowStyle Hidden -PassThru; " +
            "if (\$p) { Set-Content -Path '$escapedPid' -Value \$p.Id -Encoding Ascii }"
        val elevateProc = ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", psCmd)
            .redirectErrorStream(true)
            .start()
        val elevateOut = elevateProc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
        if (elevateProc.waitFor() != 0) {
            appendLog("UAC отменён или ошибка запуска: ${elevateOut.trim()}")
            error("Для режима TUN требуются права администратора (подтвердите запрос UAC или выберите Системный прокси)")
        }
        launchedPid = runCatching { pidFile.readText().trim().toLongOrNull() }.getOrNull()

        var started = false
        repeat(22) {
            if (isLocalPortListening(chosenPort) || (launchedPid != null && isPidRunning(launchedPid!!))) {
                started = true
                return@repeat
            }
            Thread.sleep(200)
        }
        if (!started) {
            val logContent = runCatching { logFile.readText(StandardCharsets.UTF_8) }.getOrDefault("")
            error(extractRealErrorMessage(logContent, fallback = "sing-box не запустился"))
        }
    }

    private fun startProcessMonitor(
        engineLabel: String,
        chosenPort: Int,
        logFile: File?,
        onUnexpectedExit: (String) -> Unit,
    ) {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            var lastLogLines = if (logFile != null && logFile.exists()) {
                runCatching { logFile.readLines(StandardCharsets.UTF_8).size }.getOrDefault(0)
            } else {
                0
            }
            while (isActive && !isStopping) {
                delay(1500)
                if (logFile != null) {
                    runCatching {
                        if (logFile.exists()) {
                            val lines = logFile.readLines(StandardCharsets.UTF_8)
                            if (lines.size > lastLogLines) {
                                lines.subList(lastLogLines, lines.size).forEach { appendLog(stripAnsi(it)) }
                                lastLogLines = lines.size
                            }
                        }
                    }
                }
                val pid = launchedPid
                val primaryAlive = directProcess?.isAlive
                    ?: (if (pid != null) isPidRunning(pid) else isLocalPortListening(chosenPort))
                val bridgeAlive = bridgeProcess?.isAlive ?: true
                if ((!primaryAlive || !bridgeAlive) && !isStopping) {
                    if (proxyConfiguredByUs) {
                        setWindowsSystemProxy(enabled = false, port = chosenPort)
                        proxyConfiguredByUs = false
                    }
                    val detail = extractRealErrorMessage(
                        recentStderrBuffer.joinToString("\n"),
                        fallback = "Процесс $engineLabel завершился неожиданно",
                    )
                    appendLog("Ядро $engineLabel остановлено: $detail")
                    onUnexpectedExit(detail)
                    break
                }
            }
        }
    }

    fun stopSync() {
        isStopping = true
        monitorJob?.cancel()
        monitorJob = null
        outputReaderJob?.cancel()
        outputReaderJob = null
        bridgeReaderJob?.cancel()
        bridgeReaderJob = null

        listOfNotNull(bridgeProcess, directProcess).forEach { proc ->
            runCatching { proc.destroy() }
            runCatching {
                if (!proc.waitFor(700, TimeUnit.MILLISECONDS)) {
                    proc.destroyForcibly()
                    proc.waitFor(400, TimeUnit.MILLISECONDS)
                }
            }
        }
        bridgeProcess = null
        directProcess = null

        listOfNotNull(launchedBridgePid, launchedPid).forEach { pid ->
            if (isPidRunning(pid)) {
                runCatching {
                    ProcessBuilder("taskkill", "/F", "/PID", pid.toString()).redirectErrorStream(true).start().waitFor()
                }
            }
        }
        launchedBridgePid = null
        launchedPid = null

        val assetDir = (resolveSingBoxExecutable() ?: resolveXrayExecutable())?.parentFile
        killStaleCoreProcesses(assetDir, preservePingProcess = true)

        if (proxyConfiguredByUs) {
            setWindowsSystemProxy(enabled = false, port = activeHttpPort)
            proxyConfiguredByUs = false
            appendLog("Системный прокси Windows отключён")
        }
    }

    // =========================================================================
    // Real Multi-Protocol Latency Measurement (Bypassing active LumixTUN!)
    // =========================================================================

    suspend fun measureProfileLatencies(
        profiles: List<DesktopServerProfile>,
        pingType: DesktopPingType,
        testUrl: String,
        timeoutMs: Int,
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        if (profiles.isEmpty()) return@withContext emptyMap()
        val hydratedList = profiles.map(DesktopProxyParser::ensureHydrated)
        val results = java.util.concurrent.ConcurrentHashMap<String, Int>()
        hydratedList.filter { it.isInfoBanner }.forEach { results[it.id] = -1 }

        val candidates = hydratedList.filterNot { it.isInfoBanner }
        val bindIp = findPhysicalLanIpv4()
        val effectiveUrl = testUrl.ifBlank { "https://www.gstatic.com/generate_204" }

        // UDP/QUIC protocols (Hysteria2, Hysteria, TUIC, WireGuard) MUST be tested via real sing-box QUIC URL-test,
        // because TCP Socket.connect to port 444 either fails on UDP-only servers or hits Cloudflare Anycast TCP edge!
        val sbUrlTestGroup = candidates.filter { p ->
            !p.requiresXrayTransport && (p.isUdpQuicProtocol || pingType == DesktopPingType.URL_TEST)
        }
        val tcpGroup = candidates.filter { p ->
            p !in sbUrlTestGroup
        }

        coroutineScope {
            val tcpJob = async {
                val sem = Semaphore(12)
                tcpGroup.map { p ->
                    async {
                        sem.withPermit {
                            results[p.id] = measureDirectTcpLatency(p.serverAddress, p.serverPort, bindIp, timeoutMs)
                        }
                    }
                }.awaitAll()
            }

            val sbJob = async {
                if (sbUrlTestGroup.isNotEmpty()) {
                    val sbBin = resolveSingBoxExecutable()
                    if (sbBin != null) {
                        sbUrlTestGroup.chunked(24).forEach { chunk ->
                            val batchRes = runSingBoxBatchUrlTest(sbBin, chunk, bindIp, effectiveUrl, timeoutMs)
                            results.putAll(batchRes)
                        }
                    } else {
                        sbUrlTestGroup.forEach { p ->
                            results[p.id] = measureDirectTcpLatency(p.serverAddress, p.serverPort, bindIp, timeoutMs)
                        }
                    }
                }
            }

            tcpJob.await()
            sbJob.await()
        }

        hydratedList.associate { it.id to (results[it.id] ?: -1) }
    }

    private fun measureDirectTcpLatency(host: String, port: Int, bindIp: String?, timeoutMs: Int): Int {
        val start = System.nanoTime()
        return runCatching {
            Socket().use { socket ->
                if (!bindIp.isNullOrBlank()) {
                    runCatching { socket.bind(InetSocketAddress(bindIp, 0)) }
                }
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
        }.getOrDefault(-1)
    }

    private suspend fun runSingBoxBatchUrlTest(
        sbBinary: File,
        batch: List<DesktopServerProfile>,
        bindIp: String?,
        testUrl: String,
        timeoutMs: Int,
    ): Map<String, Int> = coroutineScope {
        val basePort = 28400
        val portMap = mutableMapOf<String, Int>()
        val inbounds = mutableListOf<JsonObject>()
        val outbounds = mutableListOf<JsonObject>()
        val endpoints = mutableListOf<JsonObject>()
        val rules = mutableListOf<JsonObject>()

        batch.forEachIndexed { idx, profile ->
            val port = basePort + idx
            val inTag = "ping-in-$idx"
            val outTag = "ping-out-$idx"
            val isWg = profile.protocol.equals("wireguard", true) || profile.protocol.equals("wg", true)
            val built = runCatching {
                if (isWg && profile.rawOutboundJson == null) {
                    val ep = buildSingBoxWireGuardEndpoint(profile, tag = outTag, bindIp = bindIp)
                    endpoints += ep
                } else {
                    val ob = buildSingBoxProxyOutbound(profile, tag = outTag, bindIp = bindIp)
                    outbounds += ob
                }
                true
            }.getOrDefault(false)

            if (built) {
                portMap[profile.id] = port
                inbounds += buildJsonObject {
                    put("type", "mixed")
                    put("tag", inTag)
                    put("listen", "127.0.0.1")
                    put("listen_port", port)
                }
                rules += buildJsonObject {
                    putJsonArray("inbound") { add(inTag) }
                    put("outbound", outTag)
                }
            }
        }

        if (portMap.isEmpty()) return@coroutineScope batch.associate { it.id to -1 }

        val pingConfig = buildJsonObject {
            putJsonObject("log") { put("level", "error") }
            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("type", "udp")
                            put("tag", "dns-direct")
                            put("server", "77.88.8.8")
                            put("server_port", 53)
                            if (!bindIp.isNullOrBlank()) put("inet4_bind_address", bindIp)
                        },
                    )
                }
                put("final", "dns-direct")
                put("strategy", "prefer_ipv4")
            }
            put("inbounds", JsonArray(inbounds))
            if (endpoints.isNotEmpty()) put("endpoints", JsonArray(endpoints))
            put("outbounds", JsonArray(outbounds + buildJsonObject {
                put("type", "direct")
                put("tag", "direct")
                if (!bindIp.isNullOrBlank()) put("inet4_bind_address", bindIp)
            }))
            putJsonObject("route") {
                put("rules", JsonArray(rules))
                put("final", "direct")
                put("default_domain_resolver", "dns-direct")
            }
        }

        appDataDir.mkdirs()
        val cfgFile = File(appDataDir, "ping-check-${System.nanoTime()}.json")
        cfgFile.writeText(json.encodeToString(JsonObject.serializer(), pingConfig), StandardCharsets.UTF_8)

        var proc: Process? = null
        try {
            val assetDir = sbBinary.parentFile ?: appDataDir
            proc = ProcessBuilder(
                sbBinary.absolutePath,
                "--disable-color",
                "run",
                "-D",
                appDataDir.absolutePath,
                "-c",
                cfgFile.absolutePath,
            )
                .directory(assetDir)
                .redirectErrorStream(true)
                .start()

            // Wait up to 800ms for first local mixed port
            val firstPort = portMap.values.first()
            repeat(8) {
                if (!proc.isAlive || isLocalPortListening(firstPort)) return@repeat
                delay(100)
            }
            if (!proc.isAlive) return@coroutineScope batch.associate { it.id to -1 }

            val sem = Semaphore(10)
            val measured = portMap.map { (profileId, port) ->
                async {
                    sem.withPermit {
                        val ms = runCatching {
                            val client = OkHttpClient.Builder()
                                .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", port)))
                                .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                                .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                                .callTimeout((timeoutMs + 800).toLong(), TimeUnit.MILLISECONDS)
                                .followRedirects(false)
                                .build()
                            val t0 = System.nanoTime()
                            client.newCall(Request.Builder().url(testUrl).header("Connection", "close").build()).execute().use { resp ->
                                if (resp.code in 200..399) {
                                    ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                                } else {
                                    -1
                                }
                            }
                        }.getOrDefault(-1)
                        profileId to ms
                    }
                }
            }.awaitAll().toMap()

            batch.associate { it.id to (measured[it.id] ?: -1) }
        } finally {
            proc?.let { p ->
                runCatching { p.destroyForcibly() }
                runCatching { p.waitFor(300, TimeUnit.MILLISECONDS) }
            }
            runCatching { cfgFile.delete() }
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    private fun stripAnsi(raw: String): String = ansiRegex.replace(raw, "").trim()

    private fun extractRealErrorMessage(output: String, fallback: String): String {
        val lines = output.lineSequence()
            .map { stripAnsi(it) }
            .filter { it.isNotBlank() }
            .toList()
        if (lines.isEmpty()) return fallback
        val prioritized = lines.lastOrNull { line ->
            line.contains("FATAL", ignoreCase = true) ||
                line.contains("ERROR", ignoreCase = true) ||
                line.contains("Failed to start", ignoreCase = true) ||
                line.contains("unexpected status", ignoreCase = true) ||
                line.contains("deadline exceeded", ignoreCase = true) ||
                line.contains("failed", ignoreCase = true)
        } ?: lines.last()
        return prioritized
            .replace(Regex("""^(\+\d+\s+\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\s+)?(FATAL|ERROR)(\[\d+])?\s*(\[\d+\s+[^\]]+]\s*)?""", RegexOption.IGNORE_CASE), "")
            .take(200)
    }

    private fun appendLog(line: String) {
        val clean = line.trim()
        if (clean.isEmpty()) return
        _logs.value = (_logs.value + clean).takeLast(220)
    }

    // =========================================================================
    // Primary Engine: sing-box v1.14.5 Config Builder
    // =========================================================================

    fun buildSingBoxConfigJson(
        profile: DesktopServerProfile,
        routingMode: DesktopRoutingMode,
        tunnelMode: DesktopTunnelMode = DesktopTunnelMode.SYSTEM_PROXY,
        mixedPort: Int = 2080,
        splitTunnelApps: Set<String> = emptySet(),
        splitTunnelAllowListMode: Boolean = true,
        logFilePath: String? = null,
    ): String {
        val hydrated = DesktopProxyParser.ensureHydrated(profile)
        val proto = hydrated.protocol.lowercase()
        val isWireGuard = proto == "wireguard" || proto == "wg"
        val normalizedSplitApps = splitTunnelApps
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        val perAppAllowListActive = routingMode == DesktopRoutingMode.PER_APP &&
            splitTunnelAllowListMode &&
            normalizedSplitApps.isNotEmpty()

        val root = buildJsonObject {
            putJsonObject("log") {
                put("level", "info")
                put("timestamp", true)
                if (!logFilePath.isNullOrBlank()) {
                    put("output", logFilePath)
                }
            }

            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("type", "https")
                            put("tag", "dns-remote")
                            put("server", "1.1.1.1")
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
                putJsonArray("rules") {
                    // Suppress IPv6 AAAA records when TUN is IPv4-only so Windows apps never stall on IPv6 timeouts
                    if (tunnelMode == DesktopTunnelMode.TUN) {
                        add(
                            buildJsonObject {
                                putJsonArray("query_type") { add("AAAA") }
                                put("action", "predefined")
                                put("rcode", "NOERROR")
                            },
                        )
                    }
                    if (routingMode == DesktopRoutingMode.BYPASS_RU_AND_LAN || perAppAllowListActive) {
                        add(
                            buildJsonObject {
                                putJsonArray("domain_suffix") {
                                    ruBypassDomainSuffixes.forEach { add(it) }
                                }
                                put("server", "dns-direct")
                            },
                        )
                    }
                }
                put("final", if (perAppAllowListActive) "dns-direct" else "dns-remote")
                put("strategy", "prefer_ipv4")
            }

            putJsonArray("inbounds") {
                if (tunnelMode == DesktopTunnelMode.TUN) {
                    add(
                        buildJsonObject {
                            put("type", "tun")
                            put("tag", "tun-in")
                            put("interface_name", "LumixTUN")
                            putJsonArray("address") {
                                add("172.19.0.1/30")
                            }
                            // 1400 MTU prevents inner UDP/QUIC fragmentation over Hysteria2 / LTE RNDIS / PPPoE
                            put("mtu", 1400)
                            put("auto_route", true)
                            put("strict_route", false)
                            put("stack", "mixed")
                        },
                    )
                }
                add(
                    buildJsonObject {
                        put("type", "mixed")
                        put("tag", "mixed-in")
                        put("listen", "127.0.0.1")
                        put("listen_port", mixedPort)
                    },
                )
            }

            if (isWireGuard && hydrated.rawOutboundJson == null) {
                putJsonArray("endpoints") {
                    add(buildSingBoxWireGuardEndpoint(hydrated))
                }
            }

            putJsonArray("outbounds") {
                if (!isWireGuard || hydrated.rawOutboundJson != null) {
                    add(buildSingBoxProxyOutbound(hydrated))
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
                    add(buildJsonObject { put("action", "sniff") })
                    add(
                        buildJsonObject {
                            put("protocol", "dns")
                            put("action", "hijack-dns")
                        },
                    )
                    add(
                        buildJsonObject {
                            putJsonArray("ip_cidr") {
                                add("224.0.0.0/4")
                                add("169.254.0.0/16")
                                add("255.255.255.255/32")
                                add("ff00::/8")
                            }
                            put("action", "reject")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("ip_is_private", true)
                            put("outbound", "direct")
                        },
                    )
                    if (routingMode == DesktopRoutingMode.PER_APP && normalizedSplitApps.isNotEmpty()) {
                        add(
                            buildJsonObject {
                                putJsonArray("process_name") {
                                    normalizedSplitApps.forEach { add(it) }
                                }
                                put("outbound", if (splitTunnelAllowListMode) "proxy" else "direct")
                            },
                        )
                    }
                    if (routingMode == DesktopRoutingMode.BYPASS_RU_AND_LAN) {
                        add(
                            buildJsonObject {
                                putJsonArray("domain_suffix") {
                                    ruBypassDomainSuffixes.forEach { add(it) }
                                    add(".local")
                                    add(".lan")
                                }
                                put("outbound", "direct")
                            },
                        )
                    }
                }
                put("final", if (perAppAllowListActive) "direct" else "proxy")
                put("auto_detect_interface", true)
                put("default_domain_resolver", "dns-direct")
            }
        }

        return json.encodeToString(JsonObject.serializer(), root)
    }

    /**
     * Builds a clean `sing-box` TUN-to-SOCKS5 bridge config (`LumixTUN -> 127.0.0.1:xraySocksPort`),
     * bypassing `xray.exe` and `upstreamServerAddress` directly via `auto_detect_interface: true`.
     */
    private fun buildSingBoxTunBridgeConfigJson(
        upstreamServerAddress: String,
        xraySocksPort: Int,
        routingMode: DesktopRoutingMode,
        splitTunnelApps: Set<String>,
        splitTunnelAllowListMode: Boolean,
    ): String {
        val normalizedSplitApps = splitTunnelApps.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        val perAppAllowListActive = routingMode == DesktopRoutingMode.PER_APP &&
            splitTunnelAllowListMode &&
            normalizedSplitApps.isNotEmpty()
        val isIpLiteral = upstreamServerAddress.matches(Regex("""^\d+\.\d+\.\d+\.\d+$"""))

        val root = buildJsonObject {
            putJsonObject("log") {
                put("level", "info")
                put("timestamp", true)
            }
            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("type", "https")
                            put("tag", "dns-remote")
                            put("server", "1.1.1.1")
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
                putJsonArray("rules") {
                    add(
                        buildJsonObject {
                            putJsonArray("query_type") { add("AAAA") }
                            put("action", "predefined")
                            put("rcode", "NOERROR")
                        },
                    )
                    if (!isIpLiteral) {
                        add(
                            buildJsonObject {
                                putJsonArray("domain") { add(upstreamServerAddress) }
                                put("server", "dns-direct")
                            },
                        )
                    }
                    if (routingMode == DesktopRoutingMode.BYPASS_RU_AND_LAN || perAppAllowListActive) {
                        add(
                            buildJsonObject {
                                putJsonArray("domain_suffix") { ruBypassDomainSuffixes.forEach { add(it) } }
                                put("server", "dns-direct")
                            },
                        )
                    }
                }
                put("final", if (perAppAllowListActive) "dns-direct" else "dns-remote")
                put("strategy", "prefer_ipv4")
            }
            putJsonArray("inbounds") {
                add(
                    buildJsonObject {
                        put("type", "tun")
                        put("tag", "tun-in")
                        put("interface_name", "LumixTUN")
                        putJsonArray("address") { add("172.19.0.1/30") }
                        put("mtu", 1400)
                        put("auto_route", true)
                        put("strict_route", false)
                        put("stack", "mixed")
                    },
                )
            }
            putJsonArray("outbounds") {
                add(
                    buildJsonObject {
                        put("type", "socks")
                        put("tag", "proxy")
                        put("server", "127.0.0.1")
                        put("server_port", xraySocksPort)
                        put("version", "5")
                    },
                )
                add(
                    buildJsonObject {
                        put("type", "direct")
                        put("tag", "direct")
                    },
                )
            }
            putJsonObject("route") {
                putJsonArray("rules") {
                    add(buildJsonObject { put("action", "sniff") })
                    // Prevent TUN routing loop: xray.exe and its upstream server always exit directly!
                    add(
                        buildJsonObject {
                            putJsonArray("process_name") { add("xray.exe") }
                            put("outbound", "direct")
                        },
                    )
                    if (isIpLiteral) {
                        add(
                            buildJsonObject {
                                putJsonArray("ip_cidr") { add("$upstreamServerAddress/32") }
                                put("outbound", "direct")
                            },
                        )
                    } else {
                        add(
                            buildJsonObject {
                                putJsonArray("domain") { add(upstreamServerAddress) }
                                put("outbound", "direct")
                            },
                        )
                    }
                    add(
                        buildJsonObject {
                            put("protocol", "dns")
                            put("action", "hijack-dns")
                        },
                    )
                    add(
                        buildJsonObject {
                            putJsonArray("ip_cidr") {
                                add("224.0.0.0/4")
                                add("169.254.0.0/16")
                                add("255.255.255.255/32")
                                add("ff00::/8")
                            }
                            put("action", "reject")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("ip_is_private", true)
                            put("outbound", "direct")
                        },
                    )
                    if (routingMode == DesktopRoutingMode.PER_APP && normalizedSplitApps.isNotEmpty()) {
                        add(
                            buildJsonObject {
                                putJsonArray("process_name") { normalizedSplitApps.forEach { add(it) } }
                                put("outbound", if (splitTunnelAllowListMode) "proxy" else "direct")
                            },
                        )
                    }
                    if (routingMode == DesktopRoutingMode.BYPASS_RU_AND_LAN) {
                        add(
                            buildJsonObject {
                                putJsonArray("domain_suffix") {
                                    ruBypassDomainSuffixes.forEach { add(it) }
                                    add(".local")
                                    add(".lan")
                                }
                                put("outbound", "direct")
                            },
                        )
                    }
                }
                put("final", if (perAppAllowListActive) "direct" else "proxy")
                put("auto_detect_interface", true)
                put("default_domain_resolver", "dns-direct")
            }
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    private fun buildSingBoxWireGuardEndpoint(
        profile: DesktopServerProfile,
        tag: String = "proxy",
        bindIp: String? = null,
    ): JsonObject = buildJsonObject {
        put("type", "wireguard")
        put("tag", tag)
        if (!bindIp.isNullOrBlank()) put("inet4_bind_address", bindIp)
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
                    profile.extraParams["peer_public_key"]?.takeIf { it.isNotBlank() }?.let { put("public_key", it) }
                    profile.extraParams["pre_shared_key"]?.takeIf { it.isNotBlank() }?.let { put("pre_shared_key", it) }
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

    private fun buildSingBoxProxyOutbound(
        profile: DesktopServerProfile,
        tag: String = "proxy",
        bindIp: String? = null,
    ): JsonObject {
        profile.rawOutboundJson?.takeIf { it.isNotBlank() }?.let { rawJson ->
            val parsed = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            if (parsed != null) {
                val base = parsed + ("tag" to JsonPrimitive(tag))
                val withBind = if (!bindIp.isNullOrBlank()) base + ("inet4_bind_address" to JsonPrimitive(bindIp)) else base
                return JsonObject(withBind)
            }
        }

        val proto = profile.protocol.lowercase()
        return buildJsonObject {
            put("tag", tag)
            put("server", profile.serverAddress)
            put("server_port", profile.serverPort)
            if (!bindIp.isNullOrBlank()) put("inet4_bind_address", bindIp)

            when (proto) {
                "vless" -> {
                    put("type", "vless")
                    put("uuid", profile.credential)
                    profile.flow?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
                    put("packet_encoding", "xudp")
                    appendSingBoxTls(profile)
                    appendSingBoxTransport(profile)
                }

                "vmess" -> {
                    put("type", "vmess")
                    put("uuid", profile.credential)
                    put("security", profile.encryption.ifBlank { "auto" })
                    put("alter_id", profile.alterId)
                    put("packet_encoding", "xudp")
                    appendSingBoxTls(profile)
                    appendSingBoxTransport(profile)
                }

                "trojan" -> {
                    put("type", "trojan")
                    put("password", profile.credential)
                    appendSingBoxTls(profile)
                    appendSingBoxTransport(profile)
                }

                "shadowsocks", "ss" -> {
                    put("type", "shadowsocks")
                    put("method", profile.encryption.ifBlank { "aes-256-gcm" })
                    put("password", profile.credential)
                    profile.extraParams["plugin"]?.takeIf { it.isNotBlank() }?.let { put("plugin", it) }
                    profile.extraParams["plugin_opts"]?.takeIf { it.isNotBlank() }?.let { put("plugin_opts", it) }
                }

                "hysteria2", "hy2" -> {
                    put("type", "hysteria2")
                    put("password", profile.credential)
                    appendSingBoxServerPorts(profile.extraParams["mport"])
                    profile.extraParams["up_mbps"]?.toIntOrNull()?.takeIf { it > 0 }?.let { put("up_mbps", it) }
                    profile.extraParams["down_mbps"]?.toIntOrNull()?.takeIf { it > 0 }?.let { put("down_mbps", it) }
                    val obfsType = profile.extraParams["obfs"]
                    if (!obfsType.isNullOrBlank()) {
                        putJsonObject("obfs") {
                            put("type", obfsType)
                            profile.extraParams["obfs_password"]?.let { put("password", it) }
                        }
                    }
                    appendSingBoxTls(profile, forceTls = true, allowUtls = false)
                }

                "hysteria" -> {
                    put("type", "hysteria")
                    profile.credential.takeIf { it.isNotBlank() }?.let { put("auth_str", it) }
                    appendSingBoxServerPorts(profile.extraParams["mport"])
                    profile.extraParams["obfs"]?.takeIf { it.isNotBlank() }?.let { put("obfs", it) }
                    put("up_mbps", profile.extraParams["up_mbps"]?.toIntOrNull()?.takeIf { it > 0 } ?: 100)
                    put("down_mbps", profile.extraParams["down_mbps"]?.toIntOrNull()?.takeIf { it > 0 } ?: 100)
                    appendSingBoxTls(profile, forceTls = true, allowUtls = false)
                }

                "tuic" -> {
                    put("type", "tuic")
                    put("uuid", profile.credential)
                    profile.extraParams["password"]?.takeIf { it.isNotBlank() }?.let { put("password", it) }
                    put("congestion_control", profile.extraParams["congestion_control"] ?: "bbr")
                    put("udp_relay_mode", profile.extraParams["udp_relay_mode"] ?: "native")
                    appendSingBoxTls(profile, forceTls = true, allowUtls = false)
                }

                "socks", "socks5" -> {
                    put("type", "socks")
                    put("version", "5")
                    profile.extraParams["username"]?.takeIf { it.isNotBlank() }?.let { put("username", it) }
                    profile.credential.takeIf { it.isNotBlank() }?.let { put("password", it) }
                }

                "http", "https" -> {
                    put("type", "http")
                    profile.extraParams["username"]?.takeIf { it.isNotBlank() }?.let { put("username", it) }
                    profile.credential.takeIf { it.isNotBlank() }?.let { put("password", it) }
                    if (proto == "https" || profile.security.equals("tls", ignoreCase = true)) {
                        appendSingBoxTls(profile, forceTls = true)
                    }
                }

                else -> error("Протокол ${profile.protocolBadge} не поддерживается")
            }
        }
    }

    private fun JsonObjectBuilder.appendSingBoxServerPorts(mportSpec: String?) {
        if (mportSpec.isNullOrBlank()) return
        val formattedRanges = mportSpec.split(",")
            .map { it.trim().replace("-", ":") }
            .filter { it.isNotEmpty() }
            .map { token -> if (":" in token) token else "$token:$token" }
        if (formattedRanges.isNotEmpty()) {
            putJsonArray("server_ports") {
                formattedRanges.forEach { add(it) }
            }
        }
    }

    private fun JsonObjectBuilder.appendSingBoxTls(
        profile: DesktopServerProfile,
        forceTls: Boolean = false,
        allowUtls: Boolean = true,
    ) {
        val sec = profile.security.lowercase()
        if (!forceTls && sec != "tls" && sec != "reality") return

        putJsonObject("tls") {
            put("enabled", true)
            val sni = profile.sni?.takeIf { it.isNotBlank() } ?: profile.serverAddress
            put("server_name", sni)
            if (profile.allowInsecure || !profile.extraParams["pin_sha256"].isNullOrBlank()) {
                put("insecure", true)
            }
            val effectiveAlpn = if (profile.alpn.isNotEmpty()) {
                profile.alpn
            } else if (!allowUtls) {
                listOf("h3")
            } else {
                emptyList()
            }
            if (effectiveAlpn.isNotEmpty()) {
                put("alpn", JsonArray(effectiveAlpn.map(::JsonPrimitive)))
            }
            // Enable TLS record fragmentation when subscription URI carries fragment hints (`fm`)
            val fmRaw = profile.extraParams["fm"].orEmpty()
            if (allowUtls && "fragment" in fmRaw) {
                put("record_fragment", true)
            }
            val fingerprint = profile.fingerprint?.takeIf { it.isNotBlank() }
                ?: if (sec == "reality") "chrome" else null
            if (allowUtls && fingerprint != null) {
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

    private fun JsonObjectBuilder.appendSingBoxTransport(profile: DesktopServerProfile) {
        when (profile.network.lowercase()) {
            "ws" -> putJsonObject("transport") {
                put("type", "ws")
                profile.path?.takeIf { it.isNotBlank() }?.let { put("path", it) }
                profile.host?.takeIf { it.isNotBlank() }?.let { host ->
                    putJsonObject("headers") {
                        put("Host", host)
                    }
                }
            }

            "grpc" -> putJsonObject("transport") {
                put("type", "grpc")
                profile.grpcServiceName?.takeIf { it.isNotBlank() }?.let { put("service_name", it) }
            }

            "httpupgrade" -> putJsonObject("transport") {
                put("type", "httpupgrade")
                profile.host?.takeIf { it.isNotBlank() }?.let { put("host", it) }
                profile.path?.takeIf { it.isNotBlank() }?.let { put("path", it) }
            }

            "h2", "http" -> putJsonObject("transport") {
                put("type", "http")
                profile.host?.takeIf { it.isNotBlank() }?.let { host ->
                    putJsonArray("host") { add(host) }
                }
                profile.path?.takeIf { it.isNotBlank() }?.let { put("path", it) }
            }

            "quic" -> putJsonObject("transport") {
                put("type", "quic")
            }
        }
    }

    // =========================================================================
    // Xray-core (Beta & Native XHTTP Transport) Config Builder
    // =========================================================================

    private fun setWindowsSystemProxy(enabled: Boolean, port: Int) {
        val regPath = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings"
        runCatching {
            if (enabled) {
                ProcessBuilder("reg", "add", regPath, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", "1", "/f").start().waitFor()
                ProcessBuilder("reg", "add", regPath, "/v", "ProxyServer", "/t", "REG_SZ", "/d", "127.0.0.1:$port", "/f").start().waitFor()
                ProcessBuilder(
                    "reg", "add", regPath, "/v", "ProxyOverride", "/t", "REG_SZ",
                    "/d", "localhost;127.*;10.*;172.16.*;192.168.*;*.local;<local>", "/f",
                ).start().waitFor()
            } else {
                ProcessBuilder("reg", "add", regPath, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", "0", "/f").start().waitFor()
            }
            val ps = """
                Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; public class WinInet { [DllImport("wininet.dll", SetLastError=true)] public static extern bool InternetSetOption(IntPtr hInternet, int dwOption, IntPtr lpBuffer, int dwBufferLength); }'
                [WinInet]::InternetSetOption([IntPtr]::Zero, 39, [IntPtr]::Zero, 0) | Out-Null
                [WinInet]::InternetSetOption([IntPtr]::Zero, 37, [IntPtr]::Zero, 0) | Out-Null
            """.trimIndent()
            ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", ps).start().waitFor()
        }
    }

    fun buildXrayConfigJson(
        profile: DesktopServerProfile,
        routingMode: DesktopRoutingMode,
        httpPort: Int,
        socksPort: Int = httpPort + 1,
    ): String {
        val hydrated = DesktopProxyParser.ensureHydrated(profile)
        val proxyOutbound = buildXrayOutbound(hydrated)

        val rules = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "field")
                    put("ip", buildJsonArray { add(JsonPrimitive("geoip:private")) })
                    put("outboundTag", "direct")
                },
            )
            if (routingMode == DesktopRoutingMode.BYPASS_RU_AND_LAN) {
                add(
                    buildJsonObject {
                        put("type", "field")
                        put(
                            "domain",
                            buildJsonArray {
                                listOf("geosite:category-ru", "domain:ru", "domain:su", "domain:rf", "domain:xn--p1ai")
                                    .forEach { add(JsonPrimitive(it)) }
                            },
                        )
                        put("outboundTag", "direct")
                    },
                )
                add(
                    buildJsonObject {
                        put("type", "field")
                        put("ip", buildJsonArray { add(JsonPrimitive("geoip:ru")) })
                        put("outboundTag", "direct")
                    },
                )
            }
        }

        val root = buildJsonObject {
            put(
                "log",
                buildJsonObject {
                    put("loglevel", "warning")
                },
            )
            put(
                "dns",
                buildJsonObject {
                    putJsonArray("servers") {
                        add(JsonPrimitive("77.88.8.8"))
                        add(JsonPrimitive("1.1.1.1"))
                    }
                },
            )
            put(
                "inbounds",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("tag", "http-in")
                            put("listen", "127.0.0.1")
                            put("port", httpPort)
                            put("protocol", "http")
                            put(
                                "sniffing",
                                buildJsonObject {
                                    put("enabled", true)
                                    putJsonArray("destOverride") {
                                        add("http")
                                        add("tls")
                                        add("quic")
                                    }
                                },
                            )
                        },
                    )
                    add(
                        buildJsonObject {
                            put("tag", "socks-in")
                            put("listen", "127.0.0.1")
                            put("port", socksPort)
                            put("protocol", "socks")
                            put("settings", buildJsonObject { put("udp", true) })
                            put(
                                "sniffing",
                                buildJsonObject {
                                    put("enabled", true)
                                    putJsonArray("destOverride") {
                                        add("http")
                                        add("tls")
                                        add("quic")
                                    }
                                },
                            )
                        },
                    )
                },
            )
            put(
                "outbounds",
                buildJsonArray {
                    add(proxyOutbound)
                    add(
                        buildJsonObject {
                            put("tag", "direct")
                            put("protocol", "freedom")
                            put("settings", buildJsonObject { put("domainStrategy", "UseIPv4") })
                        },
                    )
                    add(
                        buildJsonObject {
                            put("tag", "block")
                            put("protocol", "blackhole")
                        },
                    )
                },
            )
            put(
                "routing",
                buildJsonObject {
                    put("domainStrategy", "IPIfNonMatch")
                    put("rules", rules)
                },
            )
        }

        return json.encodeToString(JsonObject.serializer(), root)
    }

    private fun buildXrayOutbound(profile: DesktopServerProfile): JsonObject {
        val params = DesktopProxyParser.parseQueryParams(profile.rawUri)
        val uri = runCatching { URI(profile.rawUri.replace(" ", "%20")) }.getOrNull()
        val userInfo = profile.credential.ifBlank { uri?.userInfo.orEmpty() }

        return when (profile.protocol.lowercase()) {
            "vless" -> buildXrayVlessOutbound(profile, userInfo, params)
            "trojan" -> buildXrayTrojanOutbound(profile, userInfo, params)
            "vmess" -> buildXrayVmessOutbound(profile)
            "shadowsocks", "ss" -> buildXrayShadowsocksOutbound(profile)
            "socks", "socks5" -> buildJsonObject {
                put("tag", "proxy")
                put("protocol", "socks")
                put(
                    "settings",
                    buildJsonObject {
                        putJsonArray("servers") {
                            add(
                                buildJsonObject {
                                    put("address", profile.serverAddress)
                                    put("port", profile.serverPort)
                                },
                            )
                        }
                    },
                )
            }
            "http", "https" -> buildJsonObject {
                put("tag", "proxy")
                put("protocol", "http")
                put(
                    "settings",
                    buildJsonObject {
                        putJsonArray("servers") {
                            add(
                                buildJsonObject {
                                    put("address", profile.serverAddress)
                                    put("port", profile.serverPort)
                                },
                            )
                        }
                    },
                )
            }
            else -> error("Протокол ${profile.protocolBadge} не поддерживается в Xray (Бета). Переключитесь на ядро sing-box в настройках.")
        }
    }

    private fun buildXrayVlessOutbound(
        profile: DesktopServerProfile,
        uuid: String,
        params: Map<String, String>,
    ): JsonObject = buildJsonObject {
        put("tag", "proxy")
        put("protocol", "vless")
        put(
            "settings",
            buildJsonObject {
                putJsonArray("vnext") {
                    add(
                        buildJsonObject {
                            put("address", profile.serverAddress)
                            put("port", profile.serverPort)
                            putJsonArray("users") {
                                add(
                                    buildJsonObject {
                                        put("id", uuid)
                                        put("encryption", profile.encryption.ifBlank { params["encryption"] ?: "none" })
                                        (profile.flow ?: params["flow"])?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
                                    },
                                )
                            }
                        },
                    )
                }
            },
        )
        put("streamSettings", buildXrayStreamSettings(profile, params))
    }

    private fun buildXrayTrojanOutbound(
        profile: DesktopServerProfile,
        password: String,
        params: Map<String, String>,
    ): JsonObject = buildJsonObject {
        put("tag", "proxy")
        put("protocol", "trojan")
        put(
            "settings",
            buildJsonObject {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("address", profile.serverAddress)
                            put("port", profile.serverPort)
                            put("password", password)
                        },
                    )
                }
            },
        )
        val merged = if ("security" !in params) params + ("security" to "tls") else params
        put("streamSettings", buildXrayStreamSettings(profile, merged))
    }

    private fun buildXrayVmessOutbound(profile: DesktopServerProfile): JsonObject {
        val syntheticParams = buildMap {
            put("type", profile.network)
            if (profile.security.equals("tls", ignoreCase = true)) put("security", "tls")
            profile.sni?.let { put("sni", it) }
            profile.path?.let { put("path", it) }
            profile.host?.let { put("host", it) }
        }
        return buildJsonObject {
            put("tag", "proxy")
            put("protocol", "vmess")
            put(
                "settings",
                buildJsonObject {
                    putJsonArray("vnext") {
                        add(
                            buildJsonObject {
                                put("address", profile.serverAddress)
                                put("port", profile.serverPort)
                                putJsonArray("users") {
                                    add(
                                        buildJsonObject {
                                            put("id", profile.credential)
                                            put("security", profile.encryption.ifBlank { "auto" })
                                        },
                                    )
                                }
                            },
                        )
                    }
                },
            )
            put("streamSettings", buildXrayStreamSettings(profile, syntheticParams))
        }
    }

    private fun buildXrayShadowsocksOutbound(profile: DesktopServerProfile): JsonObject = buildJsonObject {
        put("tag", "proxy")
        put("protocol", "shadowsocks")
        put(
            "settings",
            buildJsonObject {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("address", profile.serverAddress)
                            put("port", profile.serverPort)
                            put("method", profile.encryption.ifBlank { "aes-256-gcm" })
                            put("password", profile.credential)
                        },
                    )
                }
            },
        )
    }

    private fun buildXrayStreamSettings(
        profile: DesktopServerProfile,
        params: Map<String, String>,
    ): JsonObject {
        val rawNet = profile.network.lowercase().ifBlank { params["type"]?.lowercase().orEmpty() }
        val network = when (rawNet) {
            "ws", "grpc", "httpupgrade" -> rawNet
            "xhttp", "splithttp" -> "xhttp"
            else -> "tcp"
        }
        val security = profile.security.lowercase().ifBlank { params["security"]?.lowercase().orEmpty() }.ifBlank { "none" }
        val sni = profile.sni?.takeIf { it.isNotBlank() } ?: params["sni"]?.takeIf { it.isNotBlank() } ?: profile.serverAddress
        val fp = profile.fingerprint?.takeIf { it.isNotBlank() } ?: params["fp"]?.takeIf { it.isNotBlank() } ?: "chrome"

        return buildJsonObject {
            put("network", network)
            put("security", security)

            if (security == "tls") {
                put(
                    "tlsSettings",
                    buildJsonObject {
                        put("serverName", sni)
                        put("fingerprint", fp)
                        if (profile.alpn.isNotEmpty()) {
                            put("alpn", JsonArray(profile.alpn.map(::JsonPrimitive)))
                        }
                    },
                )
            } else if (security == "reality") {
                put(
                    "realitySettings",
                    buildJsonObject {
                        put("serverName", sni)
                        put("fingerprint", fp)
                        put("publicKey", profile.realityPublicKey ?: params["pbk"].orEmpty())
                        put("shortId", profile.realityShortId ?: params["sid"].orEmpty())
                        (profile.realitySpiderX ?: params["spx"])?.takeIf { it.isNotBlank() }?.let { put("spiderX", it) }
                    },
                )
            }

            when (network) {
                "ws" -> put(
                    "wsSettings",
                    buildJsonObject {
                        (profile.path ?: params["path"])?.takeIf { it.isNotBlank() }?.let { put("path", it) }
                        (profile.host ?: params["host"])?.takeIf { it.isNotBlank() }?.let { host ->
                            put("host", host)
                            put("headers", buildJsonObject { put("Host", host) })
                        }
                    },
                )
                "grpc" -> put(
                    "grpcSettings",
                    buildJsonObject {
                        (profile.grpcServiceName ?: params["servicename"])?.takeIf { it.isNotBlank() }?.let {
                            put("serviceName", it)
                        }
                    },
                )
                "httpupgrade" -> put(
                    "httpupgradeSettings",
                    buildJsonObject {
                        (profile.path ?: params["path"])?.takeIf { it.isNotBlank() }?.let { put("path", it) }
                        (profile.host ?: params["host"])?.takeIf { it.isNotBlank() }?.let { put("host", it) }
                    },
                )
                "xhttp" -> put(
                    "xhttpSettings",
                    buildJsonObject {
                        (profile.path ?: params["path"])?.takeIf { it.isNotBlank() }?.let { put("path", it) }
                        (profile.host ?: params["host"])?.takeIf { it.isNotBlank() }?.let { put("host", it) }
                        (profile.extraParams["xhttp_mode"] ?: profile.grpcMode ?: params["mode"])
                            ?.takeIf { it.isNotBlank() }
                            ?.let { put("mode", it) }
                        (profile.extraParams["xhttp_extra"] ?: params["extra"])
                            ?.takeIf { it.isNotBlank() }
                            ?.let { rawExtra ->
                                runCatching { json.parseToJsonElement(rawExtra).jsonObject }.getOrNull()?.let { extraObj ->
                                    put("extra", extraObj)
                                }
                            }
                    },
                )
            }

            (profile.extraParams["fm"] ?: params["fm"])?.takeIf { it.isNotBlank() }?.let { rawFm ->
                runCatching { json.parseToJsonElement(rawFm).jsonObject }.getOrNull()?.let { fmObj ->
                    put("finalmask", fmObj)
                }
            }
        }
    }

    companion object {
        private val ruBypassDomainSuffixes = listOf(
            ".ru",
            ".su",
            ".xn--p1ai",
            ".yandex.net",
            ".yandex.ru",
            ".vk.com",
            ".userapi.com",
            ".sberbank.ru",
            ".gosuslugi.ru",
            ".ozon.ru",
            ".wb.ru",
            ".wildberries.ru",
            ".avito.ru",
            ".2gis.com",
            ".mail.ru",
            ".dzen.ru",
            ".kinopoisk.ru",
        )
    }
}
