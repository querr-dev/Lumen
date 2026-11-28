package app.querr.lumix.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

/**
 * Windows fonts do not render regional-indicator emoji flags (they show letters like "DE"),
 * so the flag is drawn from a bundled PNG (resources/flags/<iso>.png) resolved by country code.
 */
private object FlagBitmaps {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()
    private val missing = ConcurrentHashMap.newKeySet<String>()

    fun isoFromEmoji(flag: String): String? {
        val cps = flag.codePoints().toArray()
        val letters = cps.filter { it in 0x1F1E6..0x1F1FF }
            .map { ('a'.code + (it - 0x1F1E6)).toChar() }
        return if (letters.size >= 2) "${letters[0]}${letters[1]}" else null
    }

    fun load(iso: String): ImageBitmap? {
        cache[iso]?.let { return it }
        if (iso in missing) return null
        val bmp = runCatching {
            FlagBitmaps::class.java.getResourceAsStream("/flags/$iso.png")?.use(::loadImageBitmap)
        }.getOrNull()
        if (bmp == null) missing.add(iso) else cache[iso] = bmp
        return bmp
    }
}

@Composable
fun DesktopFlagIcon(
    flag: String,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier,
    shape: Shape = androidx.compose.foundation.shape.CircleShape,
) {
    val bitmap = remember(flag) { FlagBitmaps.isoFromEmoji(flag)?.let(FlagBitmaps::load) }
    if (bitmap != null) {
        val painter: Painter = remember(bitmap) { BitmapPainter(bitmap, filterQuality = FilterQuality.High) }
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )
    } else {
        Text(flag, style = MaterialTheme.typography.titleMedium, modifier = modifier)
    }
}
