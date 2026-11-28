package app.querr.lumix.core.update

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import app.querr.lumix.BuildConfig
import app.querr.lumix.core.common.AppLinks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class UpdatePlatformAsset(
    val versionName: String? = null,
    val url: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0L,
)

@Serializable
data class UpdateManifestDto(
    val versionName: String,
    val minSupportedVersion: String = "1.0.0",
    val publishedAt: String = "",
    val releasePageUrl: String = AppLinks.GITHUB_REPO_URL,
    val changelog: String = "",
    val android: UpdatePlatformAsset? = null,
    val androidTv: UpdatePlatformAsset? = null,
    val windows: UpdatePlatformAsset? = null,
)

data class AvailableAppUpdate(
    val currentVersion: String,
    val latestVersion: String,
    val changelog: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val releasePageUrl: String,
    val isMandatory: Boolean,
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data class Checking(val manual: Boolean) : AppUpdateState
    data class Available(val update: AvailableAppUpdate, val dismissed: Boolean = false) : AppUpdateState
    data class Downloading(
        val update: AvailableAppUpdate,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : AppUpdateState
    data class ReadyToInstall(val update: AvailableAppUpdate, val apkFile: File) : AppUpdateState
    data class Error(val message: String, val update: AvailableAppUpdate? = null) : AppUpdateState
}

object SemanticVersion {
    fun parseParts(raw: String): List<Int> {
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

@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val json = Json { ignoreUnknownKeys = true }
    private val autoCheckedThisSession = AtomicBoolean(false)
    private var downloadJob: Job? = null

    private val checkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val downloadHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val currentCleanVersion: String
        get() = BuildConfig.VERSION_NAME.substringBefore('-')

    fun checkOnStartupIfEnabled(enabled: Boolean) {
        if (!enabled) return
        if (!autoCheckedThisSession.compareAndSet(false, true)) return
        checkForUpdates(manual = false)
    }

    fun checkForUpdates(manual: Boolean = true) {
        val cur = _state.value
        if (cur is AppUpdateState.Checking || cur is AppUpdateState.Downloading) return
        if (manual && cur is AppUpdateState.Available && cur.dismissed) {
            _state.value = cur.copy(dismissed = false)
            return
        }

        scope.launch {
            _state.value = AppUpdateState.Checking(manual = manual)
            val result = withContext(Dispatchers.IO) { fetchManifest() }

            result.fold(
                onSuccess = { manifest ->
                    if (manifest == null) {
                        // 404 before first public release manifest is published
                        _state.value = AppUpdateState.Idle
                        if (manual) {
                            _messages.tryEmit("Установлена актуальная версия Lumix $currentCleanVersion")
                        }
                        return@fold
                    }

                    val isTv = BuildConfig.IS_TV || isTelevisionDevice()
                    val asset = if (isTv) manifest.androidTv else manifest.android
                    val latestVersionName = asset?.versionName?.takeIf { it.isNotBlank() } ?: manifest.versionName

                    val isNewer = SemanticVersion.compare(latestVersionName, currentCleanVersion) > 0
                    if (!isNewer) {
                        _state.value = AppUpdateState.Idle
                        if (manual) {
                            _messages.tryEmit("Установлена последняя версия Lumix $currentCleanVersion")
                        }
                        return@fold
                    }

                    val downloadUrl = asset?.url?.takeIf { it.isNotBlank() }
                    if (downloadUrl == null) {
                        _state.value = AppUpdateState.Idle
                        if (manual) {
                            _messages.tryEmit("Найдена версия $latestVersionName, но пакет для этого устройства ещё не загружен")
                        }
                        return@fold
                    }

                    val mandatory = SemanticVersion.compare(manifest.minSupportedVersion, currentCleanVersion) > 0
                    val available = AvailableAppUpdate(
                        currentVersion = currentCleanVersion,
                        latestVersion = latestVersionName,
                        changelog = manifest.changelog.ifBlank { "Доступна новая версия Lumix $latestVersionName." },
                        downloadUrl = downloadUrl,
                        sha256 = asset.sha256.trim(),
                        sizeBytes = asset.sizeBytes,
                        releasePageUrl = manifest.releasePageUrl.ifBlank { AppLinks.GITHUB_REPO_URL },
                        isMandatory = mandatory,
                    )
                    _state.value = AppUpdateState.Available(update = available, dismissed = false)
                },
                onFailure = { err ->
                    _state.value = AppUpdateState.Idle
                    if (manual) {
                        _messages.tryEmit(err.message ?: "Не удалось проверить обновления")
                    }
                },
            )
        }
    }

    fun dismissDialog() {
        when (val cur = _state.value) {
            is AppUpdateState.Available -> if (!cur.update.isMandatory) {
                _state.value = cur.copy(dismissed = true)
            }
            is AppUpdateState.ReadyToInstall -> if (!cur.update.isMandatory) {
                _state.value = AppUpdateState.Available(cur.update, dismissed = true)
            }
            is AppUpdateState.Error -> {
                val u = cur.update
                _state.value = if (u != null && !u.isMandatory) {
                    AppUpdateState.Available(u, dismissed = true)
                } else {
                    AppUpdateState.Idle
                }
            }
            else -> Unit
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        val cur = _state.value
        if (cur is AppUpdateState.Downloading) {
            _state.value = AppUpdateState.Available(cur.update, dismissed = false)
        }
    }

    fun startDownloadAndInstall(update: AvailableAppUpdate) {
        if (_state.value is AppUpdateState.Downloading) return
        downloadJob?.cancel()
        downloadJob = scope.launch {
            _state.value = AppUpdateState.Downloading(
                update = update,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = update.sizeBytes,
            )

            val downloadResult = withContext(Dispatchers.IO) {
                runCatching {
                    val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                    val targetFile = File(updatesDir, "Lumix-${update.latestVersion}.apk")
                    updatesDir.listFiles()?.forEach { old ->
                        if (old != targetFile) runCatching { old.delete() }
                    }

                    val req = Request.Builder()
                        .url(update.downloadUrl)
                        .header("User-Agent", "Lumix-Updater/$currentCleanVersion")
                        .build()

                    downloadHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            error("Ошибка скачивания обновления: HTTP ${resp.code}")
                        }
                        val body = resp.body ?: error("Пустой ответ сервера при скачивании APK")
                        val total = body.contentLength().takeIf { it > 0L } ?: update.sizeBytes
                        val digest = MessageDigest.getInstance("SHA-256")
                        var downloaded = 0L
                        var lastEmitMs = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(targetFile).use { output ->
                                val buf = ByteArray(32 * 1024)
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
                                        _state.value = AppUpdateState.Downloading(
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
                            targetFile.delete()
                            error("Скачивание отменено")
                        }

                        if (update.sha256.isNotBlank()) {
                            val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                            if (!actualHex.equals(update.sha256, ignoreCase = true)) {
                                targetFile.delete()
                                error("Ошибка проверки целостности SHA-256 скачанного APK")
                            }
                        }
                        targetFile
                    }
                }
            }

            downloadResult.fold(
                onSuccess = { apkFile ->
                    _state.value = AppUpdateState.ReadyToInstall(update = update, apkFile = apkFile)
                    triggerApkInstall(apkFile)
                },
                onFailure = { err ->
                    if (err.message != "Скачивание отменено") {
                        _state.value = AppUpdateState.Error(
                            message = err.message ?: "Не удалось скачать обновление",
                            update = update,
                        )
                    }
                },
            )
        }
    }

    fun triggerApkInstall(apkFile: File) {
        if (!apkFile.exists()) {
            _messages.tryEmit("Файл обновления не найден, скачайте заново")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permOpened = runCatching {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                true
            }.getOrDefault(false)

            if (permOpened) {
                _messages.tryEmit("Разрешите установку обновлений для Lumix и нажмите «Установить»")
                return
            }
        }

        runCatching {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        }.onFailure { err ->
            _messages.tryEmit("Не удалось открыть установщик: ${err.localizedMessage ?: "ошибка"}")
        }
    }

    private fun fetchManifest(): Result<UpdateManifestDto?> = runCatching {
        val urls = listOf(
            AppLinks.UPDATE_MANIFEST_URL,
            AppLinks.UPDATE_MANIFEST_FALLBACK_URL,
        )
        var lastError: Throwable? = null
        for (url in urls) {
            try {
                val req = Request.Builder()
                    .url("$url?t=${System.currentTimeMillis() / 60_000L}")
                    .header("User-Agent", "Lumix-Updater/$currentCleanVersion")
                    .header("Cache-Control", "no-cache")
                    .build()
                val parsed = checkHttpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 404) {
                        null
                    } else {
                        if (!resp.isSuccessful) {
                            error("Сервер обновлений вернул HTTP ${resp.code}")
                        }
                        val raw = resp.body?.string()?.trim().orEmpty()
                        if (raw.isEmpty()) null else json.decodeFromString(UpdateManifestDto.serializer(), raw)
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

    private fun isTelevisionDevice(): Boolean {
        val uiModeManager = context.getSystemService(UiModeManager::class.java)
        return uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }
}
