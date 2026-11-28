package app.querr.lumix.ui.tv

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.querr.lumix.BuildConfig
import app.querr.lumix.R
import app.querr.lumix.core.common.AppLinks
import app.querr.lumix.core.common.Formatters
import app.querr.lumix.core.network.QrCodeGenerator
import app.querr.lumix.core.update.AppUpdateState
import app.querr.lumix.data.local.datastore.PingType
import app.querr.lumix.domain.model.RoutingMode
import app.querr.lumix.domain.model.Subscription
import app.querr.lumix.domain.model.VpnState
import app.querr.lumix.ui.components.LatencyBadge
import app.querr.lumix.ui.screens.dashboard.DashboardEvent
import app.querr.lumix.ui.screens.dashboard.DashboardUiState
import app.querr.lumix.ui.screens.dashboard.DashboardViewModel
import app.querr.lumix.ui.screens.settings.SettingsViewModel
import app.querr.lumix.ui.theme.LumixTheme
import app.querr.lumix.ui.theme.tabular
import app.querr.lumix.vpn.LumixVpnService

private enum class TvSection(val title: String, val icon: ImageVector) {
    HOME("Главная", Icons.Rounded.Home),
    SERVERS("Серверы", Icons.Rounded.Dns),
    PAIR_QR("Подписки", Icons.Rounded.QrCode2),
    SETTINGS("Настройки", Icons.Rounded.Settings),
}

/**
 * Dedicated 10-foot Android TV interface with full D-pad focus navigation,
 * overscan margins, and automatic QR-code subscription pairing on first launch.
 */
@Composable
fun TvAppShell(
    dashboardViewModel: DashboardViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    pairingViewModel: TvPairingViewModel = hiltViewModel(),
) {
    val uiState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    val trafficStats by dashboardViewModel.trafficStats.collectAsStateWithLifecycle()
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val updateState by settingsViewModel.updateState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var activeSection by rememberSaveable { mutableStateOf(TvSection.HOME) }
    var autoOpenedQrOnce by rememberSaveable { mutableStateOf(false) }
    var pendingProfileIdForVpn by remember { mutableStateOf<String?>(null) }

    val homeConnectFocusRequester = remember { FocusRequester() }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val profileId = pendingProfileIdForVpn
        pendingProfileIdForVpn = null
        if (result.resultCode == Activity.RESULT_OK && profileId != null) {
            LumixVpnService.start(context, profileId)
        }
    }

    // Auto-open QR pairing screen on first launch when no subscriptions/profiles exist yet
    LaunchedEffect(uiState.subscriptions.size, uiState.profileItems.size) {
        if (!autoOpenedQrOnce && uiState.subscriptions.isEmpty() && uiState.profileItems.isEmpty()) {
            autoOpenedQrOnce = true
            activeSection = TvSection.PAIR_QR
        }
    }

    LaunchedEffect(Unit) {
        dashboardViewModel.events.collect { event ->
            when (event) {
                is DashboardEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is DashboardEvent.RequestVpnStart -> {
                    val prepareIntent = VpnService.prepare(context)
                    if (prepareIntent != null) {
                        pendingProfileIdForVpn = event.profileId
                        vpnPermissionLauncher.launch(prepareIntent)
                    } else {
                        LumixVpnService.start(context, event.profileId)
                    }
                }
                is DashboardEvent.RequestSilentVpnStart -> {
                    if (VpnService.prepare(context) == null) {
                        LumixVpnService.start(context, event.profileId)
                    }
                }
                DashboardEvent.RequestVpnStop -> LumixVpnService.stop(context)
            }
        }
    }

    LaunchedEffect(Unit) {
        pairingViewModel.pairingCompleted.collect { message ->
            snackbarHostState.showSnackbar(message)
            activeSection = TvSection.HOME
            runCatching { homeConnectFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(Unit) {
        settingsViewModel.updateMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val scaffoldBg = if (LumixTheme.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface

    Scaffold(
        containerColor = scaffoldBg,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 40.dp, vertical = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            // Left D-pad Navigation Rail
            Column(
                modifier = Modifier
                    .width(236.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Lumix TV",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 10.dp, bottom = 14.dp),
                )

                TvSection.entries.forEach { section ->
                    val isSelected = section == activeSection
                    TvFocusableCard(
                        onClick = { activeSection = section },
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        cornerRadius = 18.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = section.icon,
                                contentDescription = section.title,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Right Main Content Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                when (activeSection) {
                    TvSection.HOME -> TvHomeContent(
                        uiState = uiState,
                        downloadSpeed = Formatters.formatSpeed(trafficStats.downloadSpeedBps),
                        uploadSpeed = Formatters.formatSpeed(trafficStats.uploadSpeedBps),
                        connectFocusRequester = homeConnectFocusRequester,
                        onToggleVpn = {
                            if (uiState.selectedProfile == null) {
                                activeSection = if (uiState.profileItems.isEmpty()) TvSection.PAIR_QR else TvSection.SERVERS
                            } else {
                                dashboardViewModel.onToggleConnection()
                            }
                        },
                        onOpenServers = { activeSection = TvSection.SERVERS },
                        onOpenSubscriptions = { activeSection = TvSection.PAIR_QR },
                        onRefreshSubscription = { subId -> dashboardViewModel.onRefreshSubscription(subId) },
                        onRoutingModeSelected = dashboardViewModel::onRoutingModeSelected,
                    )

                    TvSection.SERVERS -> TvServersContent(
                        uiState = uiState,
                        onEnableAutoSelect = {
                            dashboardViewModel.onEnableAutoSelectFastest()
                            activeSection = TvSection.HOME
                        },
                        onSelectServer = { id ->
                            dashboardViewModel.onSelectProfileId(id)
                            activeSection = TvSection.HOME
                        },
                        onPingAll = { dashboardViewModel.onPingAll() },
                        onToggleExclusion = dashboardViewModel::onToggleAutoSelectExclusion,
                    )

                    TvSection.PAIR_QR -> TvSubscriptionsContent(
                        uiState = uiState,
                        pairingViewModel = pairingViewModel,
                        onRefreshSubscription = dashboardViewModel::onRefreshSubscription,
                        onDeleteSubscription = dashboardViewModel::onDeleteSubscription,
                        onOpenServers = { activeSection = TvSection.SERVERS },
                    )

                    TvSection.SETTINGS -> TvSettingsContent(
                        autoSelectFastest = settings.autoSelectFastest,
                        subUpdateOnOpen = settings.subUpdateOnAppOpen,
                        pingOnOpen = settings.pingOnAppOpen,
                        connectOnOpen = settings.connectOnAppOpen,
                        sendHwid = settings.sendDeviceInfo,
                        autoCheckUpdates = settings.autoCheckAppUpdates,
                        isCheckingUpdates = updateState is AppUpdateState.Checking,
                        availableUpdateVersion = (updateState as? AppUpdateState.Available)?.update?.latestVersion,
                        pingType = settings.pingType,
                        onToggleAutoSelect = settingsViewModel::setAutoSelectFastest,
                        onToggleSubUpdateOnOpen = settingsViewModel::setSubUpdateOnAppOpen,
                        onTogglePingOnOpen = settingsViewModel::setPingOnAppOpen,
                        onToggleConnectOnOpen = settingsViewModel::setConnectOnAppOpen,
                        onToggleSendHwid = settingsViewModel::setSendDeviceInfo,
                        onToggleAutoCheckUpdates = settingsViewModel::setAutoCheckAppUpdates,
                        onCheckUpdates = settingsViewModel::checkForAppUpdates,
                        themeMode = TvThemeMode.fromThemeId(settings.activeThemeId),
                        onCycleTheme = {
                            val modes = TvThemeMode.entries
                            val current = TvThemeMode.fromThemeId(settings.activeThemeId)
                            settingsViewModel.setTvThemeMode(modes[(current.ordinal + 1) % modes.size])
                        },
                        onCyclePingType = {
                            val list = PingType.entries
                            val next = list[(list.indexOf(settings.pingType) + 1) % list.size]
                            settingsViewModel.setPingType(next)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHomeContent(
    uiState: DashboardUiState,
    downloadSpeed: String,
    uploadSpeed: String,
    connectFocusRequester: FocusRequester,
    onToggleVpn: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onRefreshSubscription: (String) -> Unit,
    onRoutingModeSelected: (RoutingMode) -> Unit,
) {
    val isConnected = uiState.vpnState is VpnState.Connected
    val isBusy = uiState.vpnState is VpnState.Connecting || uiState.vpnState is VpnState.Disconnecting
    val isMonetActive = LumixTheme.isMonetActive
    val heroCardStart = if (isConnected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val heroCardEnd = if (isConnected && isMonetActive) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        heroCardStart
    }
    val heroButtonBrush = when {
        isConnected && isMonetActive -> Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.primary,
                MaterialTheme.colorScheme.secondary,
                MaterialTheme.colorScheme.tertiary,
            ),
        )
        isConnected -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary))
        else -> Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.surfaceContainerHighest,
                MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Large Focusable VPN Toggle Hero Card
        TvFocusableCard(
            onClick = onToggleVpn,
            containerColor = Color.Transparent,
            cornerRadius = 26.dp,
            modifier = Modifier.focusRequester(connectFocusRequester),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(heroCardStart, heroCardEnd)))
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(heroButtonBrush),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp,
                        )
                    } else {
                        Icon(
                            imageVector = if (isConnected) Icons.Rounded.Shield else Icons.Rounded.PowerSettingsNew,
                            contentDescription = null,
                            tint = if (isConnected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(24.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (uiState.vpnState) {
                            is VpnState.Connected -> "Подключено"
                            is VpnState.Connecting -> "Подключение…"
                            is VpnState.Disconnecting -> "Отключение…"
                            is VpnState.Error -> "Ошибка: ${uiState.vpnState.message}"
                            is VpnState.Disconnected -> "Отключено — нажмите OK для подключения"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isConnected) {
                            "↓ $downloadSpeed   ↑ $uploadSpeed"
                        } else {
                            "Управление с пульта: OK — подключить/отключить"
                        },
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Active Server Card (D-pad focusable)
        TvFocusableCard(
            onClick = onOpenServers,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            cornerRadius = 22.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    val flag = uiState.selectedProfile?.countryFlag
                    if (flag != null) {
                        Text(text = flag, style = MaterialTheme.typography.headlineSmall)
                    } else {
                        Icon(Icons.Rounded.Public, contentDescription = null)
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            uiState.selectedProfile != null && uiState.autoSelectFastest ->
                                "Авто · ${uiState.selectedProfile.name}"
                            uiState.selectedProfile != null -> uiState.selectedProfile.name
                            else -> "Нет выбранного сервера"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = uiState.selectedProfile?.protocolBadge
                            ?: "Нажмите OK, чтобы выбрать сервер или добавить подписку по QR",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                uiState.selectedProfile?.let { profile ->
                    LatencyBadge(latencyMs = profile.latencyMs)
                }
            }
        }

        // Subscription quick bar (opens full Subscription details) + dedicated Refresh button
        val activeSub = uiState.activeSubscription
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TvFocusableCard(
                onClick = onOpenSubscriptions,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                cornerRadius = 22.dp,
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (activeSub != null) Icons.Rounded.Public else Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeSub?.name ?: "Добавить подписку с телефона по QR",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = activeSub?.userInfo?.let { info ->
                                val used = Formatters.formatBytes(info.usedBytes)
                                val total = if (info.isUnlimited) "Безлимит" else Formatters.formatBytes(info.totalBytes)
                                "Трафик: $used / $total · До: ${Formatters.formatExpireDate(info.expireTimestampSec)}"
                            } ?: if (activeSub != null) {
                                "Нажмите OK, чтобы открыть подписку и обновить серверы"
                            } else {
                                "Отсканируйте QR-код в приложении Lumix на смартфоне"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (activeSub != null) {
                TvFocusableCard(
                    onClick = { onRefreshSubscription(activeSub.id) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    cornerRadius = 22.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (uiState.isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Обновить подписку",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (uiState.isRefreshing) "Обновление…" else "Обновить",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        // Routing Mode D-pad Row
        Text(
            text = "Маршрутизация",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val labels = mapOf(
                RoutingMode.ALL_TRAFFIC to "Весь трафик",
                RoutingMode.BYPASS_RU_AND_LAN to "РФ",
                RoutingMode.PER_APP to "Приложения",
            )
            RoutingMode.entries.forEach { mode ->
                val selected = uiState.routingMode == mode
                TvFocusableCard(
                    onClick = { onRoutingModeSelected(mode) },
                    containerColor = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    cornerRadius = 16.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = labels[mode] ?: mode.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvServersContent(
    uiState: DashboardUiState,
    onEnableAutoSelect: () -> Unit,
    onSelectServer: (String) -> Unit,
    onPingAll: () -> Unit,
    onToggleExclusion: (String, String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Выбор сервера",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TvFocusableCard(
                onClick = onPingAll,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                cornerRadius = 16.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (uiState.isPinging) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Пинг всех", style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "tv_auto_select") {
                TvFocusableCard(
                    onClick = onEnableAutoSelect,
                    containerColor = if (uiState.autoSelectFastest) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                    },
                    cornerRadius = 18.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Автовыбор", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Автоматически выбирать самый быстрый доступный сервер",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (uiState.autoSelectFastest) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            items(items = uiState.profileItems, key = { it.id }, contentType = { "tv_server" }) { item ->
                val isSelected = !uiState.autoSelectFastest && item.id == uiState.selectedProfile?.id
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvFocusableCard(
                        onClick = { onSelectServer(item.id) },
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        cornerRadius = 18.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (item.countryFlag != null) {
                                Text(text = item.countryFlag, style = MaterialTheme.typography.titleLarge)
                            } else {
                                Icon(Icons.Rounded.Public, contentDescription = null)
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (item.isExcludedFromAutoSelect) "${item.name} · Без авто" else item.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            LatencyBadge(latencyMs = item.latencyMs)
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(10.dp))
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    // D-pad accessible Auto-Select exclusion button (replaces swipe-left on TV!)
                    TvFocusableCard(
                        onClick = { onToggleExclusion(item.id, item.name) },
                        containerColor = if (item.isExcludedFromAutoSelect) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        cornerRadius = 18.dp,
                    ) {
                        Box(
                            modifier = Modifier.padding(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (item.isExcludedFromAutoSelect) {
                                    Icons.Rounded.AutoAwesome
                                } else {
                                    Icons.Rounded.VisibilityOff
                                },
                                contentDescription = if (item.isExcludedFromAutoSelect) {
                                    "Вернуть в автовыбор"
                                } else {
                                    "Исключить из автовыбора"
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSubscriptionsContent(
    uiState: DashboardUiState,
    pairingViewModel: TvPairingViewModel,
    onRefreshSubscription: (String) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onOpenServers: () -> Unit,
) {
    var showQrAdd by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteSub by remember { mutableStateOf<Subscription?>(null) }

    // If user has no subscriptions yet, show QR pairing directly
    val shouldShowQr = showQrAdd || uiState.subscriptions.isEmpty()

    if (shouldShowQr) {
        TvQrPairingContent(
            pairingViewModel = pairingViewModel,
            canGoBack = uiState.subscriptions.isNotEmpty(),
            onBack = { showQrAdd = false },
        )
        return
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Подписки (${uiState.subscriptions.size})",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TvFocusableCard(
                onClick = { showQrAdd = true },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                cornerRadius = 16.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Добавить по QR",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items = uiState.subscriptions, key = { it.id }) { sub ->
                val serverCount = uiState.profileItems.count { it.subscriptionId == sub.id }
                TvSubscriptionDetailCard(
                    subscription = sub,
                    serverCount = serverCount,
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = { onRefreshSubscription(sub.id) },
                    onOpenServers = onOpenServers,
                    onRequestDelete = { pendingDeleteSub = sub },
                )
            }
        }
    }

    pendingDeleteSub?.let { sub ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSub = null },
            title = { Text("Удалить подписку?") },
            text = {
                Text("Подписка «${sub.name}» и все связанные с ней серверы будут удалены с телевизора.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSubscription(sub.id)
                        pendingDeleteSub = null
                    },
                ) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSub = null }) {
                    Text("Отмена")
                }
            },
        )
    }
}

@Composable
private fun TvSubscriptionDetailCard(
    subscription: Subscription,
    serverCount: Int,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenServers: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subscription.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subscription.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = "$serverCount серв.",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            subscription.userInfo?.let { info ->
                val usedText = Formatters.formatBytes(info.usedBytes)
                val totalText = if (info.isUnlimited) "Безлимит" else Formatters.formatBytes(info.totalBytes)
                val expireText = Formatters.formatExpireDate(info.expireTimestampSec)

                if (!info.isUnlimited && info.totalBytes > 0L) {
                    val progress = (info.usedBytes.toFloat() / info.totalBytes.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Трафик: $usedText / $totalText",
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Действует до: $expireText",
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // D-pad action row: Refresh, Open Servers, Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TvFocusableCard(
                    onClick = onRefresh,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    cornerRadius = 16.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRefreshing) "Обновление…" else "Обновить подписку",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }

                TvFocusableCard(
                    onClick = onOpenServers,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    cornerRadius = 16.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Серверы",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                TvFocusableCard(
                    onClick = onRequestDelete,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    cornerRadius = 16.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Удалить подписку",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Удалить",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvQrPairingContent(
    pairingViewModel: TvPairingViewModel,
    canGoBack: Boolean = false,
    onBack: () -> Unit = {},
) {
    val state by pairingViewModel.uiState.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        pairingViewModel.startPairingSession()
        onDispose { pairingViewModel.stopPairingSession() }
    }

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Large crisp ZXing QR code on high-contrast white surface
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color.White,
            modifier = Modifier.size(300.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = state.qrBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "QR-код для передачи подписки на ТВ",
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    CircularProgressIndicator()
                }
            }
        }

        // Step-by-step instructions + refresh button
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Передайте подписку со смартфона",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )

            Text(
                text = "1. Убедитесь, что смартфон и телевизор подключены к одной Wi-Fi сети.\n" +
                    "2. Откройте приложение Lumix на телефоне и перейдите во вкладку «+» (Добавить).\n" +
                    "3. Нажмите «QR-код», наведите камеру на экран ТВ и подтвердите отправку подписки.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = state.statusText,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                    if (state.hostPortLabel.isNotEmpty()) {
                        Text(
                            text = "Локальный адрес: ${state.hostPortLabel} · Сессия: ${state.sessionId}",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    state.error?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvFocusableCard(
                    onClick = pairingViewModel::startPairingSession,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    cornerRadius = 16.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Обновить QR-код", style = MaterialTheme.typography.titleSmall)
                    }
                }

                if (canGoBack) {
                    TvFocusableCard(
                        onClick = onBack,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        cornerRadius = 16.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("К подпискам", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
}

enum class TvThemeMode(val label: String, val themeId: String) {
    SYSTEM("Системная", "sys_classic_system"),
    LIGHT("Светлая", "sys_classic_light"),
    DARK("Тёмная", "sys_classic_dark");

    companion object {
        fun fromThemeId(id: String): TvThemeMode = when (id) {
            "sys_classic_light", "sys_material_you_light" -> LIGHT
            "sys_classic_dark", "sys_material_you_dark" -> DARK
            else -> SYSTEM
        }
    }
}

@Composable
private fun TvSettingsContent(
    autoSelectFastest: Boolean,
    subUpdateOnOpen: Boolean,
    pingOnOpen: Boolean,
    connectOnOpen: Boolean,
    sendHwid: Boolean,
    autoCheckUpdates: Boolean,
    isCheckingUpdates: Boolean,
    availableUpdateVersion: String?,
    pingType: PingType,
    onToggleAutoSelect: (Boolean) -> Unit,
    onToggleSubUpdateOnOpen: (Boolean) -> Unit,
    onTogglePingOnOpen: (Boolean) -> Unit,
    onToggleConnectOnOpen: (Boolean) -> Unit,
    onToggleSendHwid: (Boolean) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onCheckUpdates: () -> Unit,
    onCyclePingType: () -> Unit,
    themeMode: TvThemeMode,
    onCycleTheme: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Настройки ТВ",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )

        TvToggleSettingRow(
            title = "Автовыбор самого быстрого сервера",
            subtitle = "Автоматически подбирать узел с минимальным пингом",
            checked = autoSelectFastest,
            onToggle = { onToggleAutoSelect(!autoSelectFastest) },
        )

        TvFocusableCard(
            onClick = onCycleTheme,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            cornerRadius = 18.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Тема оформления", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Нажмите OK для переключения: Системная → Светлая → Тёмная",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = themeMode.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        TvFocusableCard(
            onClick = onCyclePingType,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            cornerRadius = 18.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Тип пинга", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Нажмите OK для переключения режима",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = pingType.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        TvToggleSettingRow(
            title = "Обновлять подписки при открытии",
            subtitle = "Синхронизация списка серверов при запуске Lumix TV",
            checked = subUpdateOnOpen,
            onToggle = { onToggleSubUpdateOnOpen(!subUpdateOnOpen) },
        )

        TvToggleSettingRow(
            title = "Пинг при открытии",
            subtitle = "Автоматический замер задержки при запуске",
            checked = pingOnOpen,
            onToggle = { onTogglePingOnOpen(!pingOnOpen) },
        )

        TvToggleSettingRow(
            title = "Подключаться при открытии",
            subtitle = "Автоматический запуск VPN при открытии приложения",
            checked = connectOnOpen,
            onToggle = { onToggleConnectOnOpen(!connectOnOpen) },
        )

        TvToggleSettingRow(
            title = "Передавать HWID устройства",
            subtitle = "Отправлять модель ТВ и HWID при обновлении подписки",
            checked = sendHwid,
            onToggle = { onToggleSendHwid(!sendHwid) },
        )

        var showGitHubQrDialog by remember { mutableStateOf(false) }
        var showDonateQrDialog by remember { mutableStateOf(false) }
        val context = LocalContext.current

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "О приложении",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 6.dp),
        )

        TvToggleSettingRow(
            title = "Автопроверка обновлений",
            subtitle = "Проверять выход новых версий при запуске Lumix TV",
            checked = autoCheckUpdates,
            onToggle = { onToggleAutoCheckUpdates(!autoCheckUpdates) },
        )

        TvFocusableCard(
            onClick = { if (!isCheckingUpdates) onCheckUpdates() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            cornerRadius = 18.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isCheckingUpdates) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdateAlt,
                        contentDescription = "Проверить обновления",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Проверить обновления",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when {
                            isCheckingUpdates -> "Проверка новой версии…"
                            availableUpdateVersion != null -> "Доступна версия $availableUpdateVersion — нажмите OK для установки"
                            else -> "Текущая версия: ${BuildConfig.VERSION_NAME} · Нажмите OK для проверки"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (availableUpdateVersion != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }

        TvFocusableCard(
            onClick = { showGitHubQrDialog = true },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            cornerRadius = 18.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_github),
                    contentDescription = "GitHub",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lumix TV ${BuildConfig.VERSION_NAME} · GitHub",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${AppLinks.GITHUB_REPO_LABEL} · Нажмите OK, чтобы показать QR-код или открыть",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = "QR-код GitHub",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        TvFocusableCard(
            onClick = { showDonateQrDialog = true },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            cornerRadius = 18.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = "Поддержать проект",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Поддержать проект",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${AppLinks.DONATION_ALERTS_LABEL} · Нажмите OK, чтобы показать QR-код или открыть",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = "QR-код DonationAlerts",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        if (showDonateQrDialog) {
            val donateQrBitmap = remember {
                QrCodeGenerator.generate(AppLinks.DONATION_ALERTS_URL, sizePx = 420)?.asImageBitmap()
            }
            AlertDialog(
                onDismissRequest = { showDonateQrDialog = false },
                title = {
                    Text(
                        text = "Поддержать проект",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        if (donateQrBitmap != null) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color.White,
                                modifier = Modifier.size(176.dp),
                            ) {
                                Image(
                                    bitmap = donateQrBitmap,
                                    contentDescription = "QR-код DonationAlerts",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(10.dp),
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Отсканируйте QR-код камерой смартфона, чтобы открыть страницу поддержки проекта:",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = AppLinks.DONATION_ALERTS_URL,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(AppLinks.DONATION_ALERTS_URL)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            }
                            showDonateQrDialog = false
                        },
                    ) {
                        Text("Открыть в браузере ТВ")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDonateQrDialog = false }) {
                        Text("Закрыть")
                    }
                },
            )
        }

        if (showGitHubQrDialog) {
            val qrBitmap = remember {
                QrCodeGenerator.generate(AppLinks.GITHUB_REPO_URL, sizePx = 420)?.asImageBitmap()
            }
            AlertDialog(
                onDismissRequest = { showGitHubQrDialog = false },
                title = {
                    Text(
                        text = "Lumix на GitHub",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        if (qrBitmap != null) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color.White,
                                modifier = Modifier.size(176.dp),
                            ) {
                                Image(
                                    bitmap = qrBitmap,
                                    contentDescription = "QR-код GitHub",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(10.dp),
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Отсканируйте QR-код камерой смартфона, чтобы открыть репозиторий проекта:",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = AppLinks.GITHUB_REPO_URL,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(AppLinks.GITHUB_REPO_URL)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            }
                            showGitHubQrDialog = false
                        },
                    ) {
                        Text("Открыть в браузере ТВ")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showGitHubQrDialog = false }) {
                        Text("Закрыть")
                    }
                },
            )
        }
    }
}

@Composable
private fun TvToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    TvFocusableCard(
        onClick = onToggle,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        cornerRadius = 18.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

/**
 * Reusable D-pad focusable Material 3 TV surface with clear animated border & gentle focus scale.
 */
@Composable
private fun TvFocusableCard(
    onClick: () -> Unit,
    containerColor: Color,
    cornerRadius: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.03f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "tvFocusScale",
    )

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "tvFocusBorder",
    )

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = if (isFocused) BorderStroke(3.dp, borderColor) else null,
        tonalElevation = if (isFocused) 6.dp else 1.dp,
        content = content,
    )
}
