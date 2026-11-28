package app.querr.lumix.desktop.core

import app.querr.lumix.desktop.ui.LUMIX_GITHUB_URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

const val LUMIX_DESKTOP_VERSION = "1.0.0"
private const val DESKTOP_UPDATE_MANIFEST_URL = "https://raw.githubusercontent.com/querr-dev/Lumix/main/update.json"
private const val DESKTOP_UPDATE_MANIFEST_FALLBACK_URL = "https://raw.githubusercontent.com/querr-dev/Lumix/master/update.json"

@Serializable
data class DesktopUpdatePlatformAsset(
    val versionName: String? = null,
    val url: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0L,
)

@Serializable
data class DesktopUpdateManifestDto(
    val versionName: String,
    val minSupportedVersion: String = "1.0.0",
    val publishedAt: String = "",
    val releasePageUrl: String = LUMIX_GITHUB_URL,
    val changelog: String = "",
    val windows: DesktopUpdatePlatformAsset? = null,
)

data class DesktopAvailableUpdate(
    val currentVersion: String,
    val latestVersion: String,
    val changelog: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val releasePageUrl: String,
    val isMandatory: Boolean,
)

sealed interface DesktopAppUpdateState {
    data object Idle : DesktopAppUpdateState
    data class Checking(val manual: Boolean) : DesktopAppUpdateState
    data class Available(val update: DesktopAvailableUpdate, val dismissed: Boolean = false) : DesktopAppUpdateState
    data class Downloading(
        val update: DesktopAvailableUpdate,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : DesktopAppUpdateState
    data class Installing(val update: DesktopAvailableUpdate) : DesktopAppUpdateState
    data class Error(val message: String, val update: DesktopAvailableUpdate? = null) : DesktopAppUpdateState
}

object DesktopSemanticVersion {
    private fun parseParts(raw: String): List<Int> {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isEmpty()) return listOf(0)
        return cleaned.split('.').map { it.toIntOrNull() ?: 0 }
    }

    fun compare(a: String, b: String): Int {
        val pa = parseParts(a)
        val pb = parseParts(b)
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}

class DesktopUpdateManager(
    private val appDataDir: File,
    private val onStopEngineBeforeInstall: () -> Unit,
    private val onMessage: (String) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private var downloadJob: Job? = null

    private val checkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val downloadHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow<DesktopAppUpdateState>(DesktopAppUpdateState.Idle)
    val state: StateFlow<DesktopAppUpdateState> = _state.asStateFlow()

    fun checkForUpdates(manual: Boolean = true) {
        val cur = _state.value
        if (cur is DesktopAppUpdateState.Checking || cur is DesktopAppUpdateState.Downloading || cur is DesktopAppUpdateState.Installing) return
        if (manual && cur is DesktopAppUpdateState.Available && cur.dismissed) {
            _state.value = cur.copy(dismissed = false)
            return
        }

        scope.launch {
            _state.value = DesktopAppUpdateState.Checking(manual = manual)
            val result = fetchManifest()

            result.fold(
                onSuccess = { manifest ->
                    if (manifest == null) {
                        _state.value = DesktopAppUpdateState.Idle
                        if (manual) {
                            onMessage("Установлена актуальная версия Lumix $LUMIX_DESKTOP_VERSION")
                        }
                        return@fold
                    }

                    val winAsset = manifest.windows
                    val latestVersionName = winAsset?.versionName?.takeIf { it.isNotBlank() } ?: manifest.versionName

                    val isNewer = DesktopSemanticVersion.compare(latestVersionName, LUMIX_DESKTOP_VERSION) > 0
                    if (!isNewer) {
                        _state.value = DesktopAppUpdateState.Idle
                        if (manual) {
                            onMessage("Установлена последняя версия Lumix $LUMIX_DESKTOP_VERSION")
                        }
                        return@fold
                    }

                    val url = winAsset?.url?.takeIf { it.isNotBlank() }
                    if (url == null) {
                        _state.value = DesktopAppUpdateState.Idle
                        if (manual) {
                            onMessage("Найдена версия $latestVersionName, но установщик Windows ещё не опубликован")
                        }
                        return@fold
                    }

                    val mandatory = DesktopSemanticVersion.compare(manifest.minSupportedVersion, LUMIX_DESKTOP_VERSION) > 0
                    val available = DesktopAvailableUpdate(
                        currentVersion = LUMIX_DESKTOP_VERSION,
                        latestVersion = latestVersionName,
                        changelog = manifest.changelog.ifBlank { "Доступна новая версия Lumix $latestVersionName для Windows." },
                        downloadUrl = url,
                        sha256 = winAsset.sha256.trim(),
                        sizeBytes = winAsset.sizeBytes,
                        releasePageUrl = manifest.releasePageUrl.ifBlank { LUMIX_GITHUB_URL },
                        isMandatory = mandatory,
                    )
                    _state.value = DesktopAppUpdateState.Available(update = available, dismissed = false)
                },
                onFailure = { err ->
                    _state.value = DesktopAppUpdateState.Idle
                    if (manual) {
                        onMessage(err.message ?: "Не удалось проверить обновления")
                    }
                },
            )
        }
    }

    fun dismissDialog() {
        when (val cur = _state.value) {
            is DesktopAppUpdateState.Available -> if (!cur.update.isMandatory) {
                _state.value = cur.copy(dismissed = true)
            }
            is DesktopAppUpdateState.Error -> {
                val u = cur.update
                _state.value = if (u != null && !u.isMandatory) {
                    DesktopAppUpdateState.Available(u, dismissed = true)
                } else {
                    DesktopAppUpdateState.Idle
                }
            }
            else -> Unit
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        val cur = _state.value
        if (cur is DesktopAppUpdateState.Downloading) {
            _state.value = DesktopAppUpdateState.Available(cur.update, dismissed = false)
        }
    }

    fun startDownloadAndSilentInstall(update: DesktopAvailableUpdate) {
        if (_state.value is DesktopAppUpdateState.Downloading || _state.value is DesktopAppUpdateState.Installing) return
        downloadJob?.cancel()
        downloadJob = scope.launch {
            _state.value = DesktopAppUpdateState.Downloading(
                update = update,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = update.sizeBytes,
            )

            val downloadResult = runCatching {
                val updatesDir = File(appDataDir, "updates").apply { mkdirs() }
                val targetExe = File(updatesDir, "Lumix-Windows-Setup-${update.latestVersion}.exe")
                updatesDir.listFiles()?.forEach { old ->
                    if (old != targetExe) runCatching { old.delete() }
                }

                val req = Request.Builder()
                    .url(update.downloadUrl)
                    .header("User-Agent", "Lumix-Desktop-Updater/$LUMIX_DESKTOP_VERSION")
                    .build()

                downloadHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Ошибка скачивания установщика: HTTP ${resp.code}")
                    }
                    val body = resp.body ?: error("Пустой ответ при скачивании установщика")
                    val total = body.contentLength().takeIf { it > 0L } ?: update.sizeBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    var downloaded = 0L
                    var lastEmitMs = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(targetExe).use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (isActive) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                output.write(buf, 0, read)
                                digest.update(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 80L) {
                                    lastEmitMs = now
                                    val pct = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                    _state.value = DesktopAppUpdateState.Downloading(
                                        update = update,
                                        progress = pct,
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    if (!isActive) {
                        targetExe.delete()
                        error("Скачивание отменено")
                    }

                    // Verify Windows PE 'MZ' header
                    if (targetExe.length() < 4096L || !hasWindowsPeMagic(targetExe)) {
                        targetExe.delete()
                        error("Скачанный файл не является корректным установщиком Windows (.exe)")
                    }

                    if (update.sha256.isNotBlank()) {
                        val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                        if (!actualHex.equals(update.sha256, ignoreCase = true)) {
                            targetExe.delete()
                            error("Контрольная сумма SHA-256 установщика не совпала")
                        }
                    }
                    targetExe
                }
            }

            downloadResult.fold(
                onSuccess = { installerExe ->
                    _state.value = DesktopAppUpdateState.Installing(update)
                    runCatching {
                        onStopEngineBeforeInstall()
                        ProcessBuilder(
                            installerExe.absolutePath,
                            "/VERYSILENT",
                            "/SUPPRESSMSGBOXES",
                            "/NORESTART",
                        ).start()
                        exitProcess(0)
                    }.onFailure { err ->
                        _state.value = DesktopAppUpdateState.Error(
                            message = "Не удалось запустить установщик: ${err.message ?: "ошибка"}",
                            update = update,
                        )
                    }
                },
                onFailure = { err ->
                    if (err.message != "Скачивание отменено") {
                        _state.value = DesktopAppUpdateState.Error(
                            message = err.message ?: "Ошибка загрузки обновления",
                            update = update,
                        )
                    }
                },
            )
        }
    }

    private fun hasWindowsPeMagic(file: File): Boolean = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val b0 = raf.read()
            val b1 = raf.read()
            b0 == 'M'.code && b1 == 'Z'.code
        }
    }.getOrDefault(false)

    private suspend fun fetchManifest(): Result<DesktopUpdateManifestDto?> = withContext(Dispatchers.IO) {
        runCatching {
            val urls = listOf(DESKTOP_UPDATE_MANIFEST_URL, DESKTOP_UPDATE_MANIFEST_FALLBACK_URL)
            var lastError: Throwable? = null
            for (url in urls) {
                try {
                    val req = Request.Builder()
                        .url("$url?t=${System.currentTimeMillis() / 60_000L}")
                        .header("User-Agent", "Lumix-Desktop-Updater/$LUMIX_DESKTOP_VERSION")
                        .header("Cache-Control", "no-cache")
                        .build()
                    val parsed = checkHttpClient.newCall(req).execute().use { resp ->
                        if (resp.code == 404) {
                            null
                        } else {
                            if (!resp.isSuccessful) error("Сервер обновлений вернул HTTP ${resp.code}")
                            val raw = resp.body?.string()?.trim().orEmpty()
                            if (raw.isEmpty()) null else json.decodeFromString(DesktopUpdateManifestDto.serializer(), raw)
                        }
                    }
                    if (parsed != null) return@runCatching parsed
                } catch (t: Throwable) {
                    lastError = t
                }
            }
            if (lastError != null) throw lastError
            null
        }
    }
}
