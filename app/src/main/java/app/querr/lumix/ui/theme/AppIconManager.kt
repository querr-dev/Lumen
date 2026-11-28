package app.querr.lumix.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import dagger.hilt.android.qualifiers.ApplicationContext
import app.querr.lumix.R
import app.querr.lumix.data.local.datastore.SettingsDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Available launcher icon variants in strict display order:
 * 1. Glowing Squircle (default)
 * 2. Dynamic Light Flow
 * 3. Lens Aperture
 * 4. Tactical Shield
 *
 * Each variant provides a fixed signature dark palette (default when Icon Monet is OFF)
 * and an opt-in dark Monet palette (when Icon Monet is ON).
 */
enum class AppIconVariant(
    val id: String,
    val title: String,
    val aliasSuffix: String,
    val monetAliasSuffix: String,
    @DrawableRes val backgroundRes: Int,
    @DrawableRes val foregroundRes: Int,
    @DrawableRes val monetBackgroundRes: Int,
    @DrawableRes val monetForegroundRes: Int,
    val manifestDefaultEnabled: Boolean = false,
) {
    GLOWING_SQUIRCLE(
        id = "squircle",
        title = "Светящийся сквиркл",
        aliasSuffix = "app.querr.lumix.MainActivitySquircle",
        monetAliasSuffix = "app.querr.lumix.MainActivitySquircleMonet",
        backgroundRes = R.drawable.ic_icon_squircle_bg,
        foregroundRes = R.drawable.ic_icon_squircle_fg,
        monetBackgroundRes = R.drawable.ic_icon_squircle_monet_bg,
        monetForegroundRes = R.drawable.ic_icon_squircle_monet_fg,
        manifestDefaultEnabled = true,
    ),
    LIGHT_FLOW(
        id = "flow",
        title = "Световой поток",
        aliasSuffix = "app.querr.lumix.MainActivityFlow",
        monetAliasSuffix = "app.querr.lumix.MainActivityFlowMonet",
        backgroundRes = R.drawable.ic_launcher_background,
        foregroundRes = R.drawable.ic_launcher_foreground,
        monetBackgroundRes = R.drawable.ic_launcher_monet_background,
        monetForegroundRes = R.drawable.ic_launcher_monet_foreground,
    ),
    LENS_APERTURE(
        id = "aperture",
        title = "Апертура линзы",
        aliasSuffix = "app.querr.lumix.MainActivityAperture",
        monetAliasSuffix = "app.querr.lumix.MainActivityApertureMonet",
        backgroundRes = R.drawable.ic_launcher_background,
        foregroundRes = R.drawable.ic_icon_aperture_fg,
        monetBackgroundRes = R.drawable.ic_launcher_monet_background,
        monetForegroundRes = R.drawable.ic_icon_aperture_monet_fg,
    ),
    TACTICAL_SHIELD(
        id = "shield",
        title = "Тактический щит",
        aliasSuffix = "app.querr.lumix.MainActivityShield",
        monetAliasSuffix = "app.querr.lumix.MainActivityShieldMonet",
        backgroundRes = R.drawable.ic_launcher_background,
        foregroundRes = R.drawable.ic_icon_shield_fg,
        monetBackgroundRes = R.drawable.ic_launcher_monet_background,
        monetForegroundRes = R.drawable.ic_icon_shield_monet_fg,
    );

    fun resolveAlias(useMonet: Boolean): String = if (useMonet) monetAliasSuffix else aliasSuffix

    companion object {
        val DEFAULT: AppIconVariant = GLOWING_SQUIRCLE

        val allAliases: List<Pair<String, Boolean>> by lazy {
            entries.flatMap { variant ->
                listOf(
                    variant.aliasSuffix to variant.manifestDefaultEnabled,
                    variant.monetAliasSuffix to false,
                )
            }
        }

        fun fromId(id: String?): AppIconVariant =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

@Singleton
class AppIconManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsDataStore: SettingsDataStore,
) {
    val activeIconFlow: Flow<AppIconVariant> = settingsDataStore.settingsFlow.map { settings ->
        AppIconVariant.fromId(settings.appIconId)
    }

    val iconUseMonetFlow: Flow<Boolean> = settingsDataStore.settingsFlow.map { settings ->
        settings.appIconDynamicColor
    }

    /**
     * Ensures the launcher `<activity-alias>` matches the saved `(variant, useMonet)` preference.
     */
    suspend fun ensureValidLauncherIcon() {
        runCatching {
            val pm = context.packageManager
            val pkg = context.packageName
            val currentSettings = settingsDataStore.settingsFlow.first()
            val desiredVariant = AppIconVariant.fromId(currentSettings.appIconId)
            val desiredMonet = currentSettings.appIconDynamicColor
            val targetAlias = desiredVariant.resolveAlias(desiredMonet)

            val enabledAliases = AppIconVariant.allAliases.filter { (alias, defaultEnabled) ->
                val state = pm.getComponentEnabledSetting(ComponentName(pkg, alias))
                state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                    (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && defaultEnabled)
            }.map { it.first }

            if (enabledAliases != listOf(targetAlias)) {
                applyLauncherAlias(desiredVariant, desiredMonet)
            }
        }
    }

    suspend fun selectIcon(variant: AppIconVariant): Result<Unit> = runCatching {
        val useMonet = settingsDataStore.settingsFlow.first().appIconDynamicColor
        applyLauncherAlias(variant, useMonet)
        settingsDataStore.setAppIconId(variant.id)
    }

    suspend fun setUseMonet(enabled: Boolean): Result<Unit> = runCatching {
        val currentVariant = AppIconVariant.fromId(settingsDataStore.settingsFlow.first().appIconId)
        applyLauncherAlias(currentVariant, enabled)
        settingsDataStore.setAppIconDynamicColor(enabled)
    }

    private fun applyLauncherAlias(variant: AppIconVariant, useMonet: Boolean) {
        val pm = context.packageManager
        val pkg = context.packageName
        val targetAlias = variant.resolveAlias(useMonet)

        // 1. Enable target alias first so launcher always has an active LAUNCHER component
        pm.setComponentEnabledSetting(
            ComponentName(pkg, targetAlias),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )

        // 2. Disable all other aliases
        AppIconVariant.allAliases
            .map { it.first }
            .filter { it != targetAlias }
            .forEach { otherAlias ->
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, otherAlias),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
    }
}
