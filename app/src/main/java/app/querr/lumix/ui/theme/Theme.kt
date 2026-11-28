package app.querr.lumix.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.querr.lumix.domain.model.SystemThemes
import app.querr.lumix.domain.model.LumixTheme as LumixThemeModel

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val ClassicShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

val LocalLumixExtendedColors = staticCompositionLocalOf { LightExtendedColors }
val LocalIsExpressiveStyle = staticCompositionLocalOf { true }
val LocalIsMonetActive = staticCompositionLocalOf { true }
val LocalHasWallpaper = staticCompositionLocalOf { false }

object LumixTheme {
    val extendedColors: LumixExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalLumixExtendedColors.current

    val isExpressive: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalIsExpressiveStyle.current

    val isMonetActive: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalIsMonetActive.current

    val hasWallpaper: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalHasWallpaper.current
}

/**
 * Root theme wrapper supporting:
 * - Material You Dynamic Color (Monet)
 * - Custom seed-generated palettes
 * - Strict classic neutral themes
 * - Switching between Material You Expressive UI and Classic Strict UI
 * - Edge-to-Edge system bar contrast synchronization
 */
@Composable
fun LumixTheme(
    activeTheme: LumixThemeModel = SystemThemes.materialYouSystem,
    hasWallpaper: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = if (activeTheme.followSystemDark) systemDark else activeTheme.isDark

    val colorScheme = remember(
        activeTheme.id,
        activeTheme.isDynamic,
        activeTheme.seedColor,
        activeTheme.isExpressiveMaterialYou,
        effectiveDark,
    ) {
        activeTheme.palette ?: ColorSchemeGenerator.resolveColorScheme(
            context = context,
            theme = activeTheme,
            effectiveDark = effectiveDark,
        )
    }

    val extendedColors = if (effectiveDark) DarkExtendedColors else LightExtendedColors
    val shapes = if (activeTheme.isExpressiveMaterialYou) ExpressiveShapes else ClassicShapes

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = context.findActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !effectiveDark
                isAppearanceLightNavigationBars = !effectiveDark
            }
        }
    }

    CompositionLocalProvider(
        LocalLumixExtendedColors provides extendedColors,
        LocalIsExpressiveStyle provides activeTheme.isExpressiveMaterialYou,
        LocalIsMonetActive provides activeTheme.isDynamic,
        LocalHasWallpaper provides hasWallpaper,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LumixTypography,
            shapes = shapes,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
