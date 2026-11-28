package app.querr.lumix.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import dagger.hilt.android.qualifiers.ApplicationContext
import app.querr.lumix.data.local.datastore.SettingsDataStore
import app.querr.lumix.domain.model.LumixTheme
import app.querr.lumix.domain.model.SystemThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

data class ActiveThemeSnapshot(
    val activeTheme: LumixTheme = SystemThemes.materialYouSystem,
    val customThemes: List<LumixTheme> = emptyList(),
    val effectiveWallpaperPath: String? = null,
    val effectiveWallpaperAlpha: Float = 0.22f,
    val useMonet: Boolean = true,
) {
    val isMaterialYouStyle: Boolean
        get() = activeTheme.isExpressiveMaterialYou
}

@Singleton
class ThemeManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsDataStore: SettingsDataStore,
) {
    private val exportJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val themeSnapshotFlow: Flow<ActiveThemeSnapshot> = settingsDataStore.settingsFlow.map { settings ->
        val rawActive = SystemThemes.findById(settings.activeThemeId)
            ?: settings.customThemes.firstOrNull { it.id == settings.activeThemeId }
            ?: SystemThemes.materialYouSystem

        val effectiveActive = if (!settings.dynamicColor && rawActive.isDynamic) {
            rawActive.copy(isDynamic = false)
        } else {
            rawActive
        }

        val wallpaperPath = rawActive.wallpaperPath?.takeIf { File(it).exists() }
            ?: settings.globalWallpaperPath?.takeIf { File(it).exists() }

        val wallpaperAlpha = if (rawActive.wallpaperPath != null) {
            rawActive.wallpaperAlpha
        } else {
            settings.globalWallpaperAlpha
        }

        ActiveThemeSnapshot(
            activeTheme = effectiveActive,
            customThemes = settings.customThemes,
            effectiveWallpaperPath = wallpaperPath,
            effectiveWallpaperAlpha = wallpaperAlpha,
            useMonet = settings.dynamicColor,
        )
    }

    suspend fun selectTheme(themeId: String) {
        settingsDataStore.setActiveThemeId(themeId)
    }

    suspend fun setUseMonet(enabled: Boolean) {
        settingsDataStore.setDynamicColor(enabled)
    }

    suspend fun saveCustomTheme(theme: LumixTheme, makeActive: Boolean = true) {
        val normalized = theme.copy(
            id = theme.id.ifBlank { UUID.randomUUID().toString() },
            name = theme.name.trim().ifEmpty { "Пользовательская тема" },
            palette = null,
        )
        settingsDataStore.saveCustomTheme(normalized, makeActive = makeActive)
    }

    suspend fun deleteCustomTheme(themeId: String) {
        val removed = settingsDataStore.deleteCustomTheme(themeId) ?: return
        val wpPath = removed.wallpaperPath ?: return
        cleanupWallpaperIfUnused(wpPath)
    }

    suspend fun setGlobalWallpaperFromUri(
        uri: Uri,
        preOpenedPfd: ParcelFileDescriptor? = null,
    ): Result<String> = copyWallpaperToInternal(uri, preOpenedPfd)
        .onSuccess { savedPath ->
            val oldPath = settingsDataStore.settingsFlow.first().globalWallpaperPath
            settingsDataStore.setGlobalWallpaper(savedPath)
            if (oldPath != null && oldPath != savedPath) {
                cleanupWallpaperIfUnused(oldPath)
            }
        }

    suspend fun clearGlobalWallpaper() {
        val oldPath = settingsDataStore.settingsFlow.first().globalWallpaperPath
        settingsDataStore.setGlobalWallpaper(null)
        if (oldPath != null) {
            cleanupWallpaperIfUnused(oldPath)
        }
    }

    suspend fun setGlobalWallpaperAlpha(alpha: Float) {
        val currentPath = settingsDataStore.settingsFlow.first().globalWallpaperPath
        settingsDataStore.setGlobalWallpaper(currentPath, alpha)
    }

    /**
     * Copies a picked image in a single stream pass into a temporary internal file first
     * (so one-shot PhotoPicker / Xiaomi Gallery / Cloud URIs never lose transient permission on a second open),
     * then decodes & downscales cleanly via [ImageDecoder] (JPEG/PNG/WebP/HEIC/HEIF/AVIF) or [BitmapFactory].
     */
    suspend fun copyWallpaperToInternal(
        sourceUri: Uri,
        preOpenedPfd: ParcelFileDescriptor? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
        val tempFile = File(dir, "tmp_${UUID.randomUUID()}.bin")
        val outFile = File(dir, "wp_${UUID.randomUUID()}.jpg")

        runCatching {
            try {
                copyUriToTempFile(sourceUri, preOpenedPfd, tempFile)
                if (!tempFile.exists() || tempFile.length() <= 0L) {
                    error("Не удалось открыть изображение")
                }

                val bitmap = decodeDownscaledBitmap(tempFile, maxDimension = 2048)
                    ?: error("Не удалось декодировать изображение")

                try {
                    FileOutputStream(outFile).use { fos ->
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)) {
                            error("Не удалось сохранить обои")
                        }
                    }
                } finally {
                    bitmap.recycle()
                }

                outFile.absolutePath
            } finally {
                runCatching { preOpenedPfd?.close() }
                runCatching { tempFile.delete() }
            }
        }.onFailure {
            runCatching { outFile.delete() }
        }
    }

    private fun copyUriToTempFile(
        sourceUri: Uri,
        preOpenedPfd: ParcelFileDescriptor?,
        destFile: File,
    ) {
        if (preOpenedPfd != null) {
            val copiedFromPfd = runCatching {
                FileInputStream(preOpenedPfd.fileDescriptor).use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                destFile.length() > 0L
            }.getOrDefault(false)
            if (copiedFromPfd) return
        }

        val stream: InputStream = runCatching {
            context.contentResolver.openInputStream(sourceUri)
        }.getOrNull()
            ?: runCatching {
                context.contentResolver.openAssetFileDescriptor(sourceUri, "r")?.createInputStream()
            }.getOrNull()
            ?: runCatching {
                context.contentResolver.openTypedAssetFileDescriptor(sourceUri, "image/*", null)?.createInputStream()
            }.getOrNull()
            ?: error("Не удалось открыть изображение")

        stream.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }
    }

    private fun decodeDownscaledBitmap(file: File, maxDimension: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val viaImageDecoder = runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val w = info.size.width
                    val h = info.size.height
                    val longest = maxOf(w, h)
                    if (longest > maxDimension && w > 0 && h > 0) {
                        val ratio = maxDimension.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * ratio).roundToInt().coerceAtLeast(1),
                            (h * ratio).roundToInt().coerceAtLeast(1),
                        )
                    }
                }
            }.getOrNull()
            if (viaImageDecoder != null) return viaImageDecoder
        }

        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > maxDimension) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.getOrNull()
    }

    suspend fun exportThemeToUri(theme: LumixTheme, destinationUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val exportable = theme.copy(
                    wallpaperPath = null, // Local file paths are device-specific
                    palette = null,
                )
                val jsonText = exportJson.encodeToString(LumixTheme.serializer(), exportable)
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    out.write(jsonText.toByteArray(Charsets.UTF_8))
                } ?: error("Не удалось записать файл темы")
            }
        }

    suspend fun importThemeFromUri(sourceUri: Uri): Result<LumixTheme> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    input.bufferedReader(Charsets.UTF_8).readText()
                } ?: error("Не удалось прочитать файл темы")

                val parsed = exportJson.decodeFromString(LumixTheme.serializer(), raw)
                val imported = parsed.copy(
                    id = UUID.randomUUID().toString(),
                    name = parsed.name.trim().ifEmpty { "Импортированная тема" },
                    wallpaperPath = null,
                    palette = null,
                )
                settingsDataStore.saveCustomTheme(imported, makeActive = true)
                imported
            }
        }

    private suspend fun cleanupWallpaperIfUnused(path: String) = withContext(Dispatchers.IO) {
        val settings = settingsDataStore.settingsFlow.first()
        val stillUsed = settings.globalWallpaperPath == path ||
            settings.customThemes.any { it.wallpaperPath == path }
        if (!stillUsed) {
            runCatching { File(path).delete() }
        }
    }
}
