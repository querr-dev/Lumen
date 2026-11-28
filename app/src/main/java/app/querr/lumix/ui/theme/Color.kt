package app.querr.lumix.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Calm Indigo / Blue-Violet M3 fallback palette (used when Dynamic Color is unavailable or disabled)

// Light Scheme Tokens
val md_theme_light_primary = Color(0xFF4355B9)
val md_theme_light_onPrimary = Color(0xFFFFFFFF)
val md_theme_light_primaryContainer = Color(0xFFDEE0FF)
val md_theme_light_onPrimaryContainer = Color(0xFF00105C)

val md_theme_light_secondary = Color(0xFF5B5D72)
val md_theme_light_onSecondary = Color(0xFFFFFFFF)
val md_theme_light_secondaryContainer = Color(0xFFE0E1F9)
val md_theme_light_onSecondaryContainer = Color(0xFF181A2C)

val md_theme_light_tertiary = Color(0xFF196B77)
val md_theme_light_onTertiary = Color(0xFFFFFFFF)
val md_theme_light_tertiaryContainer = Color(0xFFA7EEFB)
val md_theme_light_onTertiaryContainer = Color(0xFF001F24)

val md_theme_light_error = Color(0xFFBA1A1A)
val md_theme_light_onError = Color(0xFFFFFFFF)
val md_theme_light_errorContainer = Color(0xFFFFDAD6)
val md_theme_light_onErrorContainer = Color(0xFF410002)

val md_theme_light_background = Color(0xFFFAF8FF)
val md_theme_light_onBackground = Color(0xFF1A1B21)
val md_theme_light_surface = Color(0xFFFAF8FF)
val md_theme_light_onSurface = Color(0xFF1A1B21)
val md_theme_light_surfaceVariant = Color(0xFFE3E1EC)
val md_theme_light_onSurfaceVariant = Color(0xFF46464F)

val md_theme_light_outline = Color(0xFF767680)
val md_theme_light_outlineVariant = Color(0xFFC6C5D0)
val md_theme_light_scrim = Color(0xFF000000)

val md_theme_light_inverseSurface = Color(0xFF2F3036)
val md_theme_light_inverseOnSurface = Color(0xFFF1F0F7)
val md_theme_light_inversePrimary = Color(0xFFBAC3FF)

val md_theme_light_surfaceDim = Color(0xFFDAD9E0)
val md_theme_light_surfaceBright = Color(0xFFFAF8FF)
val md_theme_light_surfaceContainerLowest = Color(0xFFFFFFFF)
val md_theme_light_surfaceContainerLow = Color(0xFFF4F2FA)
val md_theme_light_surfaceContainer = Color(0xFFEEEDF4)
val md_theme_light_surfaceContainerHigh = Color(0xFFE8E7EF)
val md_theme_light_surfaceContainerHighest = Color(0xFFE2E1E9)

// Dark Scheme Tokens
val md_theme_dark_primary = Color(0xFFBAC3FF)
val md_theme_dark_onPrimary = Color(0xFF0A218A)
val md_theme_dark_primaryContainer = Color(0xFF293CA0)
val md_theme_dark_onPrimaryContainer = Color(0xFFDEE0FF)

val md_theme_dark_secondary = Color(0xFFC4C5DD)
val md_theme_dark_onSecondary = Color(0xFF2D2F42)
val md_theme_dark_secondaryContainer = Color(0xFF434559)
val md_theme_dark_onSecondaryContainer = Color(0xFFE0E1F9)

val md_theme_dark_tertiary = Color(0xFF8BD2DF)
val md_theme_dark_onTertiary = Color(0xFF00363E)
val md_theme_dark_tertiaryContainer = Color(0xFF004E59)
val md_theme_dark_onTertiaryContainer = Color(0xFFA7EEFB)

val md_theme_dark_error = Color(0xFFFFB4AB)
val md_theme_dark_onError = Color(0xFF690005)
val md_theme_dark_errorContainer = Color(0xFF93000A)
val md_theme_dark_onErrorContainer = Color(0xFFFFDAD6)

val md_theme_dark_background = Color(0xFF121318)
val md_theme_dark_onBackground = Color(0xFFE2E1E9)
val md_theme_dark_surface = Color(0xFF121318)
val md_theme_dark_onSurface = Color(0xFFE2E1E9)
val md_theme_dark_surfaceVariant = Color(0xFF46464F)
val md_theme_dark_onSurfaceVariant = Color(0xFFC6C5D0)

val md_theme_dark_outline = Color(0xFF90909A)
val md_theme_dark_outlineVariant = Color(0xFF46464F)
val md_theme_dark_scrim = Color(0xFF000000)

val md_theme_dark_inverseSurface = Color(0xFFE2E1E9)
val md_theme_dark_inverseOnSurface = Color(0xFF2F3036)
val md_theme_dark_inversePrimary = Color(0xFF4355B9)

val md_theme_dark_surfaceDim = Color(0xFF121318)
val md_theme_dark_surfaceBright = Color(0xFF38393F)
val md_theme_dark_surfaceContainerLowest = Color(0xFF0D0E13)
val md_theme_dark_surfaceContainerLow = Color(0xFF1A1B21)
val md_theme_dark_surfaceContainer = Color(0xFF1E1F25)
val md_theme_dark_surfaceContainerHigh = Color(0xFF28292F)
val md_theme_dark_surfaceContainerHighest = Color(0xFF33343A)

/**
 * Semantic colors harmonized for VPN status and network latency badges.
 */
@Immutable
data class LumixExtendedColors(
    val connected: Color,
    val onConnected: Color,
    val connectedContainer: Color,
    val onConnectedContainer: Color,
    val latencyGood: Color,
    val latencyMedium: Color,
    val latencyPoor: Color,
)

val LightExtendedColors = LumixExtendedColors(
    connected = Color(0xFF1B6E41),
    onConnected = Color(0xFFFFFFFF),
    connectedContainer = Color(0xFFA6F5C1),
    onConnectedContainer = Color(0xFF00210E),
    latencyGood = Color(0xFF1B6E41),
    latencyMedium = Color(0xFF8C5D00),
    latencyPoor = Color(0xFFBA1A1A),
)

val DarkExtendedColors = LumixExtendedColors(
    connected = Color(0xFF8BD8A6),
    onConnected = Color(0xFF00391C),
    connectedContainer = Color(0xFF00522A),
    onConnectedContainer = Color(0xFFA6F5C1),
    latencyGood = Color(0xFF8BD8A6),
    latencyMedium = Color(0xFFFFC966),
    latencyPoor = Color(0xFFFFB4AB),
)
