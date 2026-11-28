package app.querr.lumix

import android.app.UiModeManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import app.querr.lumix.core.update.AppUpdateManager
import app.querr.lumix.data.local.datastore.SettingsDataStore
import app.querr.lumix.ui.components.AppUpdateDialogHost
import app.querr.lumix.ui.components.WallpaperBackground
import app.querr.lumix.ui.navigation.LumixNavGraph
import app.querr.lumix.ui.theme.ActiveThemeSnapshot
import app.querr.lumix.ui.theme.AppIconManager
import app.querr.lumix.ui.theme.LumixTheme
import app.querr.lumix.ui.theme.ThemeManager
import app.querr.lumix.ui.tv.TvAppShell
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var themeManager: ThemeManager
    @Inject lateinit var appIconManager: AppIconManager
    @Inject lateinit var appUpdateManager: AppUpdateManager
    @Inject lateinit var settingsDataStore: SettingsDataStore

    private var pendingDeepLink by mutableStateOf<String?>(null)
    private var pendingAutoConnect by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        pendingDeepLink = extractProxyDeepLink(intent)
        pendingAutoConnect = intent?.getBooleanExtra(EXTRA_AUTO_CONNECT, false) == true

        val isTvMode = BuildConfig.IS_TV || isTelevisionDevice()
        lifecycleScope.launch {
            if (!isTvMode) {
                appIconManager.ensureValidLauncherIcon()
            }
            val currentSettings = settingsDataStore.settingsFlow.first()
            appUpdateManager.checkOnStartupIfEnabled(currentSettings.autoCheckAppUpdates)
        }

        setContent {
            val themeSnapshot by themeManager.themeSnapshotFlow.collectAsStateWithLifecycle(
                initialValue = ActiveThemeSnapshot(),
            )
            val updateState by appUpdateManager.state.collectAsStateWithLifecycle()

            LumixTheme(
                activeTheme = themeSnapshot.activeTheme,
                hasWallpaper = themeSnapshot.effectiveWallpaperPath != null,
            ) {
                WallpaperBackground(
                    wallpaperPath = themeSnapshot.effectiveWallpaperPath,
                    wallpaperAlpha = themeSnapshot.effectiveWallpaperAlpha,
                ) {
                    if (isTvMode) {
                        TvAppShell()
                    } else {
                        LumixNavGraph(
                            initialDeepLinkUri = pendingDeepLink,
                            onDeepLinkConsumed = { pendingDeepLink = null },
                            autoConnectRequested = pendingAutoConnect,
                            onAutoConnectConsumed = { pendingAutoConnect = false },
                        )
                    }

                    AppUpdateDialogHost(
                        updateState = updateState,
                        onStartDownload = appUpdateManager::startDownloadAndInstall,
                        onInstallReadyApk = appUpdateManager::triggerApkInstall,
                        onCancelDownload = appUpdateManager::cancelDownload,
                        onDismiss = appUpdateManager::dismissDialog,
                    )
                }
            }
        }
    }

    private fun isTelevisionDevice(): Boolean {
        val uiModeManager = getSystemService(UiModeManager::class.java)
        return uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractProxyDeepLink(intent)?.let { uri ->
            pendingDeepLink = uri
        }
        if (intent.getBooleanExtra(EXTRA_AUTO_CONNECT, false)) {
            pendingAutoConnect = true
        }
    }

    private fun extractProxyDeepLink(intent: Intent?): String? {
        val data = intent?.dataString?.trim() ?: return null
        val lower = data.lowercase()
        return if (
            lower.startsWith("vless://") ||
            lower.startsWith("vmess://") ||
            lower.startsWith("trojan://") ||
            lower.startsWith("ss://") ||
            lower.startsWith("hysteria2://") ||
            lower.startsWith("hy2://") ||
            lower.startsWith("tuic://") ||
            lower.startsWith("wireguard://") ||
            lower.startsWith("socks5://")
        ) {
            data
        } else {
            null
        }
    }

    companion object {
        const val EXTRA_AUTO_CONNECT = "app.querr.lumix.EXTRA_AUTO_CONNECT"
    }
}
