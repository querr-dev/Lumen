package app.querr.lumix.domain.model

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Immutable
@Serializable
data class LumixTheme(
    val id: String,
    val name: String,
    val isDynamic: Boolean = true,
    val seedColor: Long = DEFAULT_SEED_COLOR,
    val isDark: Boolean = false,
    val followSystemDark: Boolean = false,
    val isExpressiveMaterialYou: Boolean = true,
    val wallpaperPath: String? = null,
    val wallpaperAlpha: Float = 0.22f,
    val wallpaperBlurRadius: Float = 0f,
    @Transient
    val palette: ColorScheme? = null,
) {
    val isSystemPreset: Boolean
        get() = id.startsWith(SYSTEM_PREFIX)

    companion object {
        const val SYSTEM_PREFIX = "sys_"
        const val DEFAULT_SEED_COLOR = 0xFF4355B9L
        const val DEFAULT_THEME_ID = "sys_material_you_system"
    }
}

object SystemThemes {

    val materialYouSystem = LumixTheme(
        id = "sys_material_you_system",
        name = "Material You (Системная)",
        isDynamic = true,
        seedColor = LumixTheme.DEFAULT_SEED_COLOR,
        isDark = false,
        followSystemDark = true,
        isExpressiveMaterialYou = true,
    )

    val materialYouDark = LumixTheme(
        id = "sys_material_you_dark",
        name = "Material You (Тёмная)",
        isDynamic = true,
        seedColor = LumixTheme.DEFAULT_SEED_COLOR,
        isDark = true,
        followSystemDark = false,
        isExpressiveMaterialYou = true,
    )

    val materialYouLight = LumixTheme(
        id = "sys_material_you_light",
        name = "Material You (Светлая)",
        isDynamic = true,
        seedColor = LumixTheme.DEFAULT_SEED_COLOR,
        isDark = false,
        followSystemDark = false,
        isExpressiveMaterialYou = true,
    )

    val classicSystem = LumixTheme(
        id = "sys_classic_system",
        name = "Системная",
        isDynamic = false,
        seedColor = 0xFF4A5568L,
        isDark = false,
        followSystemDark = true,
        isExpressiveMaterialYou = false,
    )

    val classicDark = LumixTheme(
        id = "sys_classic_dark",
        name = "Тёмная",
        isDynamic = false,
        seedColor = 0xFF4A5568L,
        isDark = true,
        followSystemDark = false,
        isExpressiveMaterialYou = false,
    )

    val classicLight = LumixTheme(
        id = "sys_classic_light",
        name = "Светлая",
        isDynamic = false,
        seedColor = 0xFF4A5568L,
        isDark = false,
        followSystemDark = false,
        isExpressiveMaterialYou = false,
    )

    val all: List<LumixTheme> = listOf(
        materialYouSystem,
        materialYouDark,
        materialYouLight,
        classicSystem,
        classicDark,
        classicLight,
    )

    fun findById(id: String): LumixTheme? = all.firstOrNull { it.id == id }
}
