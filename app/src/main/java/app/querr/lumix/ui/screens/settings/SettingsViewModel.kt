package app.querr.lumix.ui.screens.settings

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import app.querr.lumix.core.device.DeviceIdentity
import app.querr.lumix.core.device.DeviceIdentityProvider
import app.querr.lumix.core.update.AppUpdateManager
import app.querr.lumix.core.update.AppUpdateState
import app.querr.lumix.data.local.datastore.LumixSettings
import app.querr.lumix.data.local.datastore.PingType
import app.querr.lumix.data.local.datastore.ThemeMode
import app.querr.lumix.domain.repository.LumixRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isSystemApp: Boolean,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: LumixRepository,
    private val deviceIdentityProvider: DeviceIdentityProvider,
    private val appUpdateManager: AppUpdateManager,
    private val themeManager: app.querr.lumix.ui.theme.ThemeManager,
) : ViewModel() {

    fun setTvThemeMode(mode: app.querr.lumix.ui.tv.TvThemeMode) {
        viewModelScope.launch { themeManager.selectTheme(mode.themeId) }
    }

    val updateState: StateFlow<AppUpdateState> = appUpdateManager.state
    val updateMessages = appUpdateManager.messages

    val settings: StateFlow<LumixSettings> = repository.observeSettings()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LumixSettings(),
        )

    private val _deviceIdentity = MutableStateFlow<DeviceIdentity?>(null)
    val deviceIdentity: StateFlow<DeviceIdentity?> = _deviceIdentity.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    init {
        viewModelScope.launch {
            _deviceIdentity.value = deviceIdentityProvider.getIdentity()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.setDynamicColor(enabled) }
    }

    fun setSendDeviceInfo(enabled: Boolean) {
        viewModelScope.launch { repository.setSendDeviceInfo(enabled) }
    }

    fun setPingType(type: PingType) {
        viewModelScope.launch { repository.setPingType(type) }
    }

    fun setPingTimeoutSeconds(seconds: Int) {
        viewModelScope.launch { repository.setPingTimeoutSeconds(seconds) }
    }

    fun setPingTestUrl(url: String) {
        viewModelScope.launch { repository.setPingTestUrl(url) }
    }

    fun setAutoSelectFastest(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoSelectFastest(enabled) }
    }

    fun setSubAutoUpdate(enabled: Boolean) {
        viewModelScope.launch { repository.setSubAutoUpdate(enabled) }
    }

    fun setSubUpdateIntervalHours(hours: Int) {
        viewModelScope.launch { repository.setSubUpdateIntervalHours(hours) }
    }

    fun setSubUpdateOnAppOpen(enabled: Boolean) {
        viewModelScope.launch { repository.setSubUpdateOnAppOpen(enabled) }
    }

    fun setPingOnAppOpen(enabled: Boolean) {
        viewModelScope.launch { repository.setPingOnAppOpen(enabled) }
    }

    fun setConnectOnAppOpen(enabled: Boolean) {
        viewModelScope.launch { repository.setConnectOnAppOpen(enabled) }
    }

    fun setSubRequestTimeoutSeconds(seconds: Int) {
        viewModelScope.launch { repository.setSubRequestTimeoutSeconds(seconds) }
    }

    fun regenerateHwid() {
        viewModelScope.launch {
            _deviceIdentity.value = deviceIdentityProvider.regenerateHwid()
        }
    }

    fun toggleSplitTunnelPackage(packageName: String) {
        viewModelScope.launch { repository.toggleSplitTunnelPackage(packageName) }
    }

    fun setSplitTunnelAllowListMode(allowList: Boolean) {
        viewModelScope.launch { repository.setSplitTunnelAllowListMode(allowList) }
    }

    fun setAutoCheckAppUpdates(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoCheckAppUpdates(enabled) }
    }

    fun checkForAppUpdates() {
        appUpdateManager.checkForUpdates(manual = true)
    }

    fun loadInstalledAppsIfNeeded() {
        if (_installedApps.value.isNotEmpty() || _isLoadingApps.value) return
        viewModelScope.launch {
            _isLoadingApps.value = true
            val apps = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val selfPackage = context.packageName
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .asSequence()
                    .filter { it.packageName != selfPackage }
                    .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                    .map { appInfo ->
                        InstalledAppInfo(
                            packageName = appInfo.packageName,
                            label = pm.getApplicationLabel(appInfo).toString(),
                            icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull(),
                            isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                        )
                    }
                    .sortedBy { it.label.lowercase() }
                    .toList()
            }
            _installedApps.value = apps
            _isLoadingApps.value = false
        }
    }
}
