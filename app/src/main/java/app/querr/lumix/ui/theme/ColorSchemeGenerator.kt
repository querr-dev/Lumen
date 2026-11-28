package app.querr.lumix.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import app.querr.lumix.domain.model.LumixTheme
import kotlin.math.abs

/**
 * Generates Material 3 [ColorScheme] palettes for:
 * 1. Dynamic Monet themes (`dynamicLightColorScheme` / `dynamicDarkColorScheme`)
 * 2. Custom seed-based themes (`fixedColorScheme`)
 * 3. Strict classic neutral themes (`classicNeutralColorScheme`)
 */
object ColorSchemeGenerator {

    fun resolveColorScheme(
        context: Context,
        theme: LumixTheme,
        effectiveDark: Boolean,
    ): ColorScheme = when {
        !theme.isExpressiveMaterialYou && theme.isSystemPreset -> {
            classicNeutralColorScheme(effectiveDark)
        }
        theme.isDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (effectiveDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        theme.isDynamic -> {
            fixedColorScheme(LumixTheme.DEFAULT_SEED_COLOR, effectiveDark)
        }
        else -> {
            fixedColorScheme(theme.seedColor, effectiveDark)
        }
    }

    /**
     * Strict, neutral, minimalist palette without wallpaper Monet tinting.
     */
    fun classicNeutralColorScheme(isDark: Boolean): ColorScheme = if (isDark) {
        darkColorScheme(
            primary = Color(0xFFE4E4E7),
            onPrimary = Color(0xFF18181B),
            primaryContainer = Color(0xFF27272A),
            onPrimaryContainer = Color(0xFFF4F4F5),
            secondary = Color(0xFFA1A1AA),
            onSecondary = Color(0xFF18181B),
            secondaryContainer = Color(0xFF27272A),
            onSecondaryContainer = Color(0xFFE4E4E7),
            tertiary = Color(0xFFD4D4D8),
            onTertiary = Color(0xFF18181B),
            tertiaryContainer = Color(0xFF3F3F46),
            onTertiaryContainer = Color(0xFFFAFAFA),
            error = Color(0xFFFCA5A5),
            onError = Color(0xFF450A0A),
            errorContainer = Color(0xFF7F1D1D),
            onErrorContainer = Color(0xFFFEE2E2),
            background = Color(0xFF09090B),
            onBackground = Color(0xFFF4F4F5),
            surface = Color(0xFF09090B),
            onSurface = Color(0xFFF4F4F5),
            surfaceVariant = Color(0xFF27272A),
            onSurfaceVariant = Color(0xFFA1A1AA),
            outline = Color(0xFF52525B),
            outlineVariant = Color(0xFF27272A),
            surfaceContainerLowest = Color(0xFF050507),
            surfaceContainerLow = Color(0xFF141417),
            surfaceContainer = Color(0xFF1A1A1E),
            surfaceContainerHigh = Color(0xFF222227),
            surfaceContainerHighest = Color(0xFF2C2C32),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF18181B),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE4E4E7),
            onPrimaryContainer = Color(0xFF09090B),
            secondary = Color(0xFF52525B),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFF4F4F5),
            onSecondaryContainer = Color(0xFF18181B),
            tertiary = Color(0xFF3F3F46),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFE4E4E7),
            onTertiaryContainer = Color(0xFF18181B),
            error = Color(0xFFDC2626),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFEE2E2),
            onErrorContainer = Color(0xFF7F1D1D),
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF09090B),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF09090B),
            surfaceVariant = Color(0xFFF4F4F5),
            onSurfaceVariant = Color(0xFF52525B),
            outline = Color(0xFFA1A1AA),
            outlineVariant = Color(0xFFE4E4E7),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFAFAFA),
            surfaceContainer = Color(0xFFF4F4F5),
            surfaceContainerHigh = Color(0xFFECECEF),
            surfaceContainerHighest = Color(0xFFE4E4E7),
        )
    }

    /**
     * Generates a complete Material 3 tonal [ColorScheme] from an arbitrary ARGB [seedColor].
     */
    fun fixedColorScheme(seedColor: Long, isDark: Boolean): ColorScheme {
        val (h, s, _) = rgbToHsl(Color(seedColor.toInt()))
        val primaryHue = h
        val primarySat = s.coerceIn(0.32f, 0.85f)
        val secondarySat = (primarySat * 0.35f).coerceIn(0.10f, 0.30f)
        val tertiaryHue = (primaryHue + 52f) % 360f
        val tertiarySat = (primarySat * 0.72f).coerceIn(0.28f, 0.75f)
        val neutralSat = (primarySat * 0.14f).coerceIn(0.04f, 0.12f)

        return if (isDark) {
            darkColorScheme(
                primary = hslToColor(primaryHue, primarySat, 0.78f),
                onPrimary = hslToColor(primaryHue, primarySat, 0.18f),
                primaryContainer = hslToColor(primaryHue, primarySat * 0.85f, 0.30f),
                onPrimaryContainer = hslToColor(primaryHue, primarySat, 0.92f),
                secondary = hslToColor(primaryHue, secondarySat, 0.76f),
                onSecondary = hslToColor(primaryHue, secondarySat, 0.18f),
                secondaryContainer = hslToColor(primaryHue, secondarySat, 0.28f),
                onSecondaryContainer = hslToColor(primaryHue, secondarySat, 0.90f),
                tertiary = hslToColor(tertiaryHue, tertiarySat, 0.76f),
                onTertiary = hslToColor(tertiaryHue, tertiarySat, 0.18f),
                tertiaryContainer = hslToColor(tertiaryHue, tertiarySat * 0.85f, 0.28f),
                onTertiaryContainer = hslToColor(tertiaryHue, tertiarySat, 0.92f),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005),
                errorContainer = Color(0xFF93000A),
                onErrorContainer = Color(0xFFFFDAD6),
                background = hslToColor(primaryHue, neutralSat, 0.07f),
                onBackground = hslToColor(primaryHue, neutralSat, 0.90f),
                surface = hslToColor(primaryHue, neutralSat, 0.07f),
                onSurface = hslToColor(primaryHue, neutralSat, 0.90f),
                surfaceVariant = hslToColor(primaryHue, neutralSat * 1.4f, 0.26f),
                onSurfaceVariant = hslToColor(primaryHue, neutralSat * 1.2f, 0.78f),
                outline = hslToColor(primaryHue, neutralSat * 1.2f, 0.56f),
                outlineVariant = hslToColor(primaryHue, neutralSat * 1.3f, 0.27f),
                surfaceContainerLowest = hslToColor(primaryHue, neutralSat, 0.05f),
                surfaceContainerLow = hslToColor(primaryHue, neutralSat, 0.11f),
                surfaceContainer = hslToColor(primaryHue, neutralSat, 0.13f),
                surfaceContainerHigh = hslToColor(primaryHue, neutralSat, 0.17f),
                surfaceContainerHighest = hslToColor(primaryHue, neutralSat, 0.22f),
            )
        } else {
            lightColorScheme(
                primary = hslToColor(primaryHue, primarySat, 0.42f),
                onPrimary = Color.White,
                primaryContainer = hslToColor(primaryHue, primarySat * 0.9f, 0.90f),
                onPrimaryContainer = hslToColor(primaryHue, primarySat, 0.14f),
                secondary = hslToColor(primaryHue, secondarySat, 0.40f),
                onSecondary = Color.White,
                secondaryContainer = hslToColor(primaryHue, secondarySat, 0.90f),
                onSecondaryContainer = hslToColor(primaryHue, secondarySat, 0.16f),
                tertiary = hslToColor(tertiaryHue, tertiarySat, 0.38f),
                onTertiary = Color.White,
                tertiaryContainer = hslToColor(tertiaryHue, tertiarySat * 0.9f, 0.90f),
                onTertiaryContainer = hslToColor(tertiaryHue, tertiarySat, 0.14f),
                error = Color(0xFFBA1A1A),
                onError = Color.White,
                errorContainer = Color(0xFFFFDAD6),
                onErrorContainer = Color(0xFF410002),
                background = hslToColor(primaryHue, neutralSat, 0.985f),
                onBackground = hslToColor(primaryHue, neutralSat, 0.11f),
                surface = hslToColor(primaryHue, neutralSat, 0.985f),
                onSurface = hslToColor(primaryHue, neutralSat, 0.11f),
                surfaceVariant = hslToColor(primaryHue, neutralSat * 1.4f, 0.90f),
                onSurfaceVariant = hslToColor(primaryHue, neutralSat * 1.2f, 0.30f),
                outline = hslToColor(primaryHue, neutralSat * 1.2f, 0.48f),
                outlineVariant = hslToColor(primaryHue, neutralSat * 1.3f, 0.80f),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = hslToColor(primaryHue, neutralSat, 0.96f),
                surfaceContainer = hslToColor(primaryHue, neutralSat, 0.94f),
                surfaceContainerHigh = hslToColor(primaryHue, neutralSat, 0.91f),
                surfaceContainerHighest = hslToColor(primaryHue, neutralSat, 0.88f),
            )
        }
    }

    private fun rgbToHsl(color: Color): Triple<Float, Float, Float> {
        val r = color.red
        val g = color.green
        val b = color.blue
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2f
        val d = max - min
        if (d < 1e-5f) return Triple(230f, 0f, l)
        val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
        val h = when (max) {
            r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
            g -> ((b - r) / d + 2f) * 60f
            else -> ((r - g) / d + 4f) * 60f
        }
        return Triple(h % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    private fun hslToColor(h: Float, s: Float, l: Float): Color {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = 1f,
        )
    }
}
