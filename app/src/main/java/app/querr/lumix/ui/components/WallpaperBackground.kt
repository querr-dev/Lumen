package app.querr.lumix.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private object WallpaperBitmapCache {
    @Volatile
    private var cachedPath: String? = null
    @Volatile
    private var cachedBitmap: ImageBitmap? = null

    fun get(path: String): ImageBitmap? = if (cachedPath == path) cachedBitmap else null

    fun put(path: String, bitmap: ImageBitmap) {
        cachedPath = path
        cachedBitmap = bitmap
    }
}

/**
 * Root wallpaper background container.
 * Decodes the image strictly on [Dispatchers.IO], caches it in memory, and renders it
 * behind the app with a theme-aware surface scrim so cards and text remain high-contrast.
 */
@Composable
fun WallpaperBackground(
    wallpaperPath: String?,
    wallpaperAlpha: Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var bitmap by remember(wallpaperPath) {
        mutableStateOf(wallpaperPath?.let { WallpaperBitmapCache.get(it) })
    }

    LaunchedEffect(wallpaperPath) {
        if (wallpaperPath.isNullOrBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        WallpaperBitmapCache.get(wallpaperPath)?.let { cached ->
            bitmap = cached
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(wallpaperPath)
                if (!file.exists()) return@runCatching null
                BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
            }.getOrNull()
        }
        if (decoded != null) {
            WallpaperBitmapCache.put(wallpaperPath, decoded)
            bitmap = decoded
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val activeBitmap = bitmap
        if (activeBitmap != null) {
            Image(
                bitmap = activeBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Theme-aware scrim preserves legibility of cards, timers, and navigation
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        MaterialTheme.colorScheme.surface.copy(
                            alpha = (1f - wallpaperAlpha.coerceIn(0.05f, 0.75f)),
                        ),
                    ),
            )
        }

        content()
    }
}
