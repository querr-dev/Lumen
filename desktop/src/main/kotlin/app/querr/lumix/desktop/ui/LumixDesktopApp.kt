package app.querr.lumix.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.querr.lumix.desktop.core.DesktopAppUpdateState
import app.querr.lumix.desktop.core.DesktopAvailableUpdate
import app.querr.lumix.desktop.core.DesktopFormatters
import app.querr.lumix.desktop.core.LUMIX_DESKTOP_VERSION
import app.querr.lumix.desktop.model.DesktopCoreEngine
import app.querr.lumix.desktop.model.DesktopLumixTheme
import app.querr.lumix.desktop.model.DesktopPingType
import app.querr.lumix.desktop.model.DesktopRoutingMode
import app.querr.lumix.desktop.model.DesktopServerProfile
import app.querr.lumix.desktop.model.DesktopSubscription
import app.querr.lumix.desktop.model.DesktopTunnelMode
import java.nio.charset.StandardCharsets

private sealed interface DesktopRoute {
    data class Tab(val tab: DesktopDockTab) : DesktopRoute
    data object Themes : DesktopRoute
    data class ThemeEditor(val editing: DesktopLumixTheme?) : DesktopRoute
    data object SplitTunneling : DesktopRoute
    data object Logs : DesktopRoute
}

private sealed interface DesktopServersTab {
    val title: String
    data object All : DesktopServersTab { override val title: String = "Все" }
    data class Sub(val subscription: DesktopSubscription) : DesktopServersTab { override val title: String = subscription.name }
    data object Manual : DesktopServersTab { override val title: String = "Вручную" }
}

private val ServerRowShape = RoundedCornerShape(18.dp)

@Composable
fun LumixDesktopApp(
    viewModel: DesktopViewModel,
    singBoxPath: String?,
    xrayPath: String? = null,
) {
    val uiState by viewModel.uiState.collectAsState()
    val logs by viewModel.logs.collectAsState()
    val appUpdateState by viewModel.appUpdateState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var route by remember { mutableStateOf<DesktopRoute>(DesktopRoute.Tab(DesktopDockTab.HOME)) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg -> snackbarHostState.showSnackbar(msg) }
    }

    LumixDesktopTheme(
        activeTheme = uiState.activeTheme,
        wallpaperPath = uiState.effectiveWallpaperPath,
        wallpaperAlpha = uiState.effectiveWallpaperAlpha,
    ) {
        val currentDockTab = (route as? DesktopRoute.Tab)?.tab

        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = route,
                transitionSpec = {
                    (fadeIn(tween(220)) + scaleIn(
                        initialScale = 0.97f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )) togetherWith fadeOut(tween(150))
                },
            ) { current ->
                when (current) {
                    is DesktopRoute.Tab -> when (current.tab) {
                        DesktopDockTab.HOME -> MobileDashboardView(
                            uiState = uiState,
                            snackbarHostState = snackbarHostState,
                            onToggleVpn = {
                                if (uiState.selectedProfile == null) {
                                    route = DesktopRoute.Tab(DesktopDockTab.SERVERS)
                                } else {
                                    viewModel.toggleConnection()
                                }
                            },
                            onOpenServers = { route = DesktopRoute.Tab(DesktopDockTab.SERVERS) },
                            onRefreshSub = viewModel::refreshSubscription,
                            onRoutingSelected = viewModel::setRoutingMode,
                        )
                        DesktopDockTab.SERVERS -> MobileServersView(
                            uiState = uiState,
                            snackbarHostState = snackbarHostState,
                            onSelectProfile = {
                                viewModel.selectProfile(it)
                                route = DesktopRoute.Tab(DesktopDockTab.HOME)
                            },
                            onEnableAutoSelect = {
                                viewModel.enableAutoSelect()
                                route = DesktopRoute.Tab(DesktopDockTab.HOME)
                            },
                            onPingAll = viewModel::pingAll,
                            onToggleExclude = viewModel::toggleExcludeAutoSelect,
                            onDeleteProfile = viewModel::deleteProfile,
                            onRefreshSub = viewModel::refreshSubscription,
                            onDeleteSub = viewModel::deleteSubscription,
                            onOpenAddScreen = { route = DesktopRoute.Tab(DesktopDockTab.ADD) },
                        )
                        DesktopDockTab.ADD -> MobileAddView(
                            uiState = uiState,
                            snackbarHostState = snackbarHostState,
                            onImport = { text, name ->
                                viewModel.importFromText(
                                    rawText = text,
                                    customName = name,
                                    onSuccessNavigate = { route = DesktopRoute.Tab(DesktopDockTab.SERVERS) },
                                )
                            },
                        )
                        DesktopDockTab.SETTINGS -> MobileSettingsView(
                            uiState = uiState,
                            appUpdateState = appUpdateState,
                            singBoxPath = singBoxPath,
                            xrayPath = xrayPath,
                            snackbarHostState = snackbarHostState,
                            onOpenThemes = { route = DesktopRoute.Themes },
                            onOpenSplitTunneling = { route = DesktopRoute.SplitTunneling },
                            onOpenLogs = { route = DesktopRoute.Logs },
                            onSetCoreEngine = viewModel::setCoreEngine,
                            onSetTunnelMode = viewModel::setTunnelMode,
                            onSetSendDeviceInfo = viewModel::setSendDeviceInfo,
                            onCopyHwid = { viewModel.notifyCopied("HWID") },
                            onSetPingType = viewModel::setPingType,
                            onSetPingTimeout = viewModel::setPingTimeoutSeconds,
                            onSetPingTestUrl = viewModel::setPingTestUrl,
                            onSetPingOnOpen = viewModel::setPingOnAppOpen,
                            onSetSubAutoUpdate = viewModel::setSubAutoUpdate,
                            onSetSubIntervalHours = viewModel::setSubUpdateIntervalHours,
                            onSetUpdateOnLaunch = viewModel::setUpdateSubOnLaunch,
                            onSetConnectOnOpen = viewModel::setConnectOnAppOpen,
                            onSetSubTimeout = viewModel::setSubRequestTimeoutSeconds,
                            onSetAutoCheckUpdates = viewModel::setAutoCheckAppUpdates,
                            onCheckUpdates = viewModel::checkForAppUpdates,
                        )
                    }

                    DesktopRoute.SplitTunneling -> DesktopSplitTunnelingScreen(
                        selectedApps = uiState.settings.splitTunnelApps,
                        allowListMode = uiState.settings.splitTunnelAllowListMode,
                        loadRunningProcesses = viewModel::getRunningProcesses,
                        onAllowListModeChange = viewModel::setSplitTunnelAllowListMode,
                        onToggleApp = viewModel::toggleSplitTunnelApp,
                        onBack = { route = DesktopRoute.Tab(DesktopDockTab.SETTINGS) },
                    )

                    DesktopRoute.Themes -> DesktopThemesScreen(
                        uiState = uiState,
                        onBack = { route = DesktopRoute.Tab(DesktopDockTab.SETTINGS) },
                        onSelectTheme = viewModel::selectTheme,
                        onSetUseMonet = viewModel::setUseMonet,
                        onCreateTheme = { route = DesktopRoute.ThemeEditor(null) },
                        onEditTheme = { theme -> route = DesktopRoute.ThemeEditor(theme) },
                        onDeleteTheme = viewModel::deleteCustomTheme,
                        onExportTheme = viewModel::exportTheme,
                        onImportTheme = viewModel::importTheme,
                        onSetWallpaper = viewModel::setGlobalWallpaper,
                        onClearWallpaper = viewModel::clearGlobalWallpaper,
                        onWallpaperAlphaChange = viewModel::setGlobalWallpaperAlpha,
                    )

                    is DesktopRoute.ThemeEditor -> DesktopThemeEditorScreen(
                        initialTheme = current.editing,
                        existingCustomCount = uiState.settings.customThemes.size,
                        onBack = { route = DesktopRoute.Themes },
                        onPickWallpaper = viewModel::copyThemeWallpaper,
                        onExportDraft = viewModel::exportTheme,
                        onImportIntoDraft = viewModel::decodeThemeForEditor,
                        onSave = viewModel::saveCustomTheme,
                    )

                    DesktopRoute.Logs -> MobileLogsView(
                        logs = logs,
                        coreEngine = uiState.settings.coreEngine,
                        onBack = { route = DesktopRoute.Tab(DesktopDockTab.SETTINGS) },
                        onClear = viewModel::clearLogs,
                    )
                }
            }

            uiState.unsupportedXrayProfilePrompt?.let { promptProfile ->
                AlertDialog(
                    onDismissRequest = viewModel::dismissUnsupportedXrayPrompt,
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    title = {
                        Text(
                            text = "Требуется ядро sing-box",
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    text = {
                        Text(
                            text = "Выбранный движок Xray (Бета) нативно не поддерживает протокол ${promptProfile.protocolBadge} («${promptProfile.name}»).\n\nПереключиться на основное рекомендуемое ядро sing-box и подключиться?",
                        )
                    },
                    confirmButton = {
                        Button(onClick = viewModel::switchToSingBoxAndConnect) {
                            Text("Переключить на sing-box")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = viewModel::dismissUnsupportedXrayPrompt) {
                            Text("Отмена")
                        }
                    },
                )
            }

            DesktopAppUpdateDialogHost(
                updateState = appUpdateState,
                onStartDownload = viewModel::startAppUpdate,
                onCancelDownload = viewModel::cancelAppUpdate,
                onDismiss = viewModel::dismissAppUpdate,
            )

            AnimatedVisibility(
                visible = currentDockTab != null,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(150)),
            ) {
                DesktopBottomNavigation(
                    selectedTab = currentDockTab ?: DesktopDockTab.HOME,
                    onTabSelected = { tab -> route = DesktopRoute.Tab(tab) },
                )
            }
        }
    }
}

/**
 * 1:1 port of Android's `DashboardScreen.kt`.
 */
@Composable
private fun MobileDashboardView(
    uiState: DesktopUiState,
    snackbarHostState: SnackbarHostState,
    onToggleVpn: () -> Unit,
    onOpenServers: () -> Unit,
    onRefreshSub: (String) -> Unit,
    onRoutingSelected: (DesktopRoutingMode) -> Unit,
) {
    val scaffoldBg = if (LumixDesktopStyle.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface
    Scaffold(
        containerColor = scaffoldBg,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(bottom = 96.dp))
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 108.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Bottom,
        ) {
            Spacer(modifier = Modifier.weight(1f, fill = true))

            Text(
                text = "Lumix",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 6.dp, bottom = 14.dp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                uiState.activeSubscription?.let { activeSub ->
                    DesktopSubscriptionSummaryCard(
                        subscription = activeSub,
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = { onRefreshSub(activeSub.id) },
                    )
                }

                DesktopSelectedServerCard(
                    profile = uiState.selectedProfile,
                    isAutoSelect = uiState.settings.autoSelectFastest,
                    onClick = onOpenServers,
                )

                DesktopConnectionHero(
                    vpnState = uiState.vpnState,
                    trafficStats = uiState.trafficStats,
                    hasSelectedProfile = uiState.selectedProfile != null,
                    onToggleClick = onToggleVpn,
                )

                Spacer(modifier = Modifier.height(2.dp))

                DesktopRoutingModeSelector(
                    selectedMode = uiState.settings.routingMode,
                    onModeSelected = onRoutingSelected,
                )
            }
        }
    }
}

/**
 * 1:1 port of Android's `ServersScreen.kt` (with a button next to each server instead of swipe to toggle auto-select exclusion).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MobileServersView(
    uiState: DesktopUiState,
    snackbarHostState: SnackbarHostState,
    onSelectProfile: (String) -> Unit,
    onEnableAutoSelect: () -> Unit,
    onPingAll: (String?, Boolean) -> Unit,
    onToggleExclude: (String, String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onRefreshSub: (String) -> Unit,
    onDeleteSub: (String) -> Unit,
    onOpenAddScreen: () -> Unit,
) {
    val listState = rememberLazyListState()
    val isListScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }

    val hasManualProfiles = remember(uiState.profiles) {
        uiState.profiles.any { it.subscriptionId == null }
    }
    val tabs = remember(uiState.subscriptions, hasManualProfiles) {
        buildList {
            add(DesktopServersTab.All)
            uiState.subscriptions.forEach { add(DesktopServersTab.Sub(it)) }
            if (hasManualProfiles) add(DesktopServersTab.Manual)
        }
    }

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val safeTabIndex = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val activeTab = tabs.getOrElse(safeTabIndex) { DesktopServersTab.All }

    val filteredProfiles = remember(uiState.profiles, activeTab) {
        when (activeTab) {
            DesktopServersTab.All -> uiState.profiles
            is DesktopServersTab.Sub -> uiState.profiles.filter { it.subscriptionId == activeTab.subscription.id }
            DesktopServersTab.Manual -> uiState.profiles.filter { it.subscriptionId == null }
        }
    }

    val activeSubId = (activeTab as? DesktopServersTab.Sub)?.subscription?.id
    val scaffoldBg = if (LumixDesktopStyle.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface
    val barBg = if (LumixDesktopStyle.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface

    Scaffold(
        containerColor = scaffoldBg,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(bottom = 96.dp))
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Серверы",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    FilledTonalIconButton(
                        onClick = { onPingAll(activeSubId, false) },
                        enabled = !uiState.isPinging && filteredProfiles.isNotEmpty(),
                    ) {
                        if (uiState.isPinging) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = "Пинг всех серверов",
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    FilledTonalIconButton(
                        onClick = { onPingAll(activeSubId, true) },
                        enabled = !uiState.isPinging && filteredProfiles.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Автовыбор лучшего узла",
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = barBg),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ),
        ) {
            if (tabs.size > 1) {
                PrimaryScrollableTabRow(
                    selectedTabIndex = safeTabIndex,
                    containerColor = barBg,
                    edgePadding = 16.dp,
                    divider = {},
                ) {
                    tabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = index == safeTabIndex,
                            onClick = { selectedTabIndex = index },
                            text = {
                                Text(
                                    text = tab.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            if (activeTab is DesktopServersTab.Sub) {
                DesktopSubscriptionSummaryCard(
                    subscription = activeTab.subscription,
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = { onRefreshSub(activeTab.subscription.id) },
                    onDelete = {
                        onDeleteSub(activeTab.subscription.id)
                        selectedTabIndex = 0
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            } else {
                Spacer(modifier = Modifier.height(6.dp))
            }

            if (isListScrolled) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                )
            }

            if (filteredProfiles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp, vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Список серверов пуст",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Добавьте URL-подписку, вставьте ключ или импортируйте конфиг",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = onOpenAddScreen) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Добавить")
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 112.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(
                        key = "auto_select_fastest_row",
                        contentType = "auto_select_row",
                    ) {
                        AutoSelectServerRow(
                            isSelected = uiState.settings.autoSelectFastest,
                            isPinging = uiState.isPinging,
                            activeProfileName = uiState.selectedProfile?.name,
                            activeLatencyMs = uiState.selectedProfile?.latencyMs,
                            onClick = onEnableAutoSelect,
                        )
                    }

                    items(
                        items = filteredProfiles,
                        key = { it.id },
                        contentType = { "server_row" },
                    ) { profile ->
                        val isSelected = !uiState.settings.autoSelectFastest && profile.id == uiState.selectedProfile?.id
                        val isExcluded = uiState.isExcludedFromAutoSelect(profile)
                        DedicatedServerRow(
                            profile = profile,
                            isSelected = isSelected,
                            isExcludedFromAutoSelect = isExcluded,
                            onClick = { onSelectProfile(profile.id) },
                            onToggleExclusion = { onToggleExclude(profile.id, profile.name) },
                            onDelete = { onDeleteProfile(profile.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoSelectServerRow(
    isSelected: Boolean,
    isPinging: Boolean,
    activeProfileName: String?,
    activeLatencyMs: Int?,
    onClick: () -> Unit,
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    }
    val borderColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ServerRowShape)
            .background(containerColor)
            .then(
                if (isSelected) {
                    Modifier.border(width = 1.5.dp, color = borderColor, shape = ServerRowShape)
                } else {
                    Modifier
                },
            )
            .clickable(enabled = !isPinging, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            if (isPinging && isSelected) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Автовыбор",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Автовыбор",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = if (isSelected && activeProfileName != null) {
                    "Самый быстрый · $activeProfileName"
                } else {
                    "Автоматически выбирать сервер с минимальным пингом"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (isSelected && activeLatencyMs != null) {
            Spacer(modifier = Modifier.width(8.dp))
            DesktopLatencyBadge(latencyMs = activeLatencyMs)
        }

        if (isSelected) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Выбрано",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun DedicatedServerRow(
    profile: DesktopServerProfile,
    isSelected: Boolean,
    isExcludedFromAutoSelect: Boolean,
    onClick: () -> Unit,
    onToggleExclusion: () -> Unit,
    onDelete: () -> Unit,
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ServerRowShape)
            .background(containerColor)
            .then(
                if (isSelected) {
                    Modifier.border(width = 1.5.dp, color = borderColor, shape = ServerRowShape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (profile.countryFlag != null) {
                Text(text = profile.countryFlag, style = MaterialTheme.typography.titleMedium)
            } else {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isExcludedFromAutoSelect) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            text = "Без авто",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = "${profile.protocolBadge} · ${profile.serverAddress}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        DesktopLatencyBadge(latencyMs = profile.latencyMs)

        Spacer(modifier = Modifier.width(2.dp))

        // Button next to server (replacing touch swipe on Windows desktop)
        if (!profile.isInfoBanner) {
            IconButton(
                onClick = onToggleExclusion,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = if (isExcludedFromAutoSelect) {
                        Icons.Rounded.AutoAwesome
                    } else {
                        Icons.Rounded.VisibilityOff
                    },
                    contentDescription = if (isExcludedFromAutoSelect) "Вернуть в автовыбор" else "Исключить из автовыбора",
                    tint = if (isExcludedFromAutoSelect) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(17.dp),
                )
            }
        }

        if (isSelected) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Выбрано",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        } else if (profile.subscriptionId == null) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Удалить",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * 1:1 port of Android's `AddConnectionScreen.kt`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MobileAddView(
    uiState: DesktopUiState,
    snackbarHostState: SnackbarHostState,
    onImport: (String, String?) -> Unit,
) {
    var inputText by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val scaffoldBg = if (LumixDesktopStyle.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface
    val barBg = if (LumixDesktopStyle.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface

    Scaffold(
        containerColor = scaffoldBg,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(bottom = 96.dp))
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Добавить",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = barBg),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                QuickImportCard(
                    title = "Из буфера",
                    subtitle = "Вставить ссылку",
                    icon = Icons.Rounded.ContentPaste,
                    onClick = {
                        val text = clipboard.getText()?.text?.trim()
                        if (!text.isNullOrBlank()) {
                            inputText = text
                            onImport(text, null)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )

                QuickImportCard(
                    title = "Из файла",
                    subtitle = ".conf / .json / .txt",
                    icon = Icons.Rounded.FolderOpen,
                    onClick = {
                        val file = pickWindowsFile("Выберите файл конфигурации (.conf, .json, .txt)")
                        if (file != null && file.exists()) {
                            val raw = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull()
                            if (!raw.isNullOrBlank()) {
                                inputText = raw
                                onImport(raw, null)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ),
                shape = RoundedCornerShape(if (LumixDesktopStyle.isExpressive) 24.dp else 12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Ссылка подписки или конфиг",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Поддерживаются URL подписок (https://...), а также VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard (.conf), SOCKS5 и HTTP(S).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        label = { Text("URL подписки или ключ") },
                        singleLine = false,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    )

                    if (inputText.trim().startsWith("http", ignoreCase = true)) {
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            label = { Text("Название подписки (необязательно)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                        )
                    }

                    Button(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onImport(inputText, customName.takeIf { it.isNotBlank() })
                                inputText = ""
                                customName = ""
                            }
                        },
                        enabled = inputText.isNotBlank() && !uiState.isImporting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (uiState.isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Импортировать")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickImportCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(if (LumixDesktopStyle.isExpressive) 24.dp else 12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                modifier = Modifier.size(28.dp),
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MobileSettingsView(
    uiState: DesktopUiState,
    appUpdateState: DesktopAppUpdateState,
    singBoxPath: String?,
    xrayPath: String?,
    snackbarHostState: SnackbarHostState,
    onOpenThemes: () -> Unit,
    onOpenSplitTunneling: () -> Unit,
    onOpenLogs: () -> Unit,
    onSetCoreEngine: (DesktopCoreEngine) -> Unit,
    onSetTunnelMode: (DesktopTunnelMode) -> Unit,
    onSetSendDeviceInfo: (Boolean) -> Unit,
    onCopyHwid: () -> Unit,
    onSetPingType: (DesktopPingType) -> Unit,
    onSetPingTimeout: (Int) -> Unit,
    onSetPingTestUrl: (String) -> Unit,
    onSetPingOnOpen: (Boolean) -> Unit,
    onSetSubAutoUpdate: (Boolean) -> Unit,
    onSetSubIntervalHours: (Int) -> Unit,
    onSetUpdateOnLaunch: (Boolean) -> Unit,
    onSetConnectOnOpen: (Boolean) -> Unit,
    onSetSubTimeout: (Int) -> Unit,
    onSetAutoCheckUpdates: (Boolean) -> Unit,
    onCheckUpdates: () -> Unit,
) {
    val corner = if (LumixDesktopStyle.isExpressive) 22.dp else 12.dp
    val clipboard = LocalClipboardManager.current
    val settings = uiState.settings
    var pingUrlDraft by remember(settings.pingTestUrl) { mutableStateOf(settings.pingTestUrl) }

    Scaffold(
        containerColor = if (LumixDesktopStyle.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.padding(bottom = 92.dp)) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Настройки", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)

            Surface(
                onClick = onOpenThemes,
                shape = RoundedCornerShape(corner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Темы и обои", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(uiState.activeTheme.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Surface(
                onClick = onOpenSplitTunneling,
                shape = RoundedCornerShape(corner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Раздельное туннелирование", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (settings.splitTunnelApps.isEmpty()) {
                                "Не настроено · выберите .exe приложения"
                            } else {
                                val modeText = if (settings.splitTunnelAllowListMode) "Только выбранные" else "Исключить"
                                "$modeText: ${settings.splitTunnelApps.size} прил."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Text(
                text = "Ядро подключения",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp),
            )
            DesktopCoreEngine.entries.forEach { engineOption ->
                val selected = settings.coreEngine == engineOption
                Surface(
                    onClick = { onSetCoreEngine(engineOption) },
                    shape = RoundedCornerShape(corner),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = engineOption.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (engineOption.isBeta) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.tertiaryContainer,
                                    ) {
                                        Text(
                                            text = "Бета",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Text(
                                            text = "По умолчанию",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Text(
                                text = engineOption.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selected) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            Text("Настройки пинга", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
            Surface(
                shape = RoundedCornerShape(corner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        DesktopPingType.entries.forEachIndexed { idx, type ->
                            SegmentedButton(
                                selected = settings.pingType == type,
                                onClick = { onSetPingType(type) },
                                shape = SegmentedButtonDefaults.itemShape(idx, DesktopPingType.entries.size),
                                label = { Text(type.title, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "Таймаут пинга: ${settings.pingTimeoutSeconds} с",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = settings.pingTimeoutSeconds.toFloat(),
                            onValueChange = { onSetPingTimeout(it.toInt()) },
                            valueRange = 5f..15f,
                            steps = 9,
                        )
                    }

                    OutlinedTextField(
                        value = pingUrlDraft,
                        onValueChange = {
                            pingUrlDraft = it
                            onSetPingTestUrl(it)
                        },
                        label = { Text("URL проверки пинга") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSetPingOnOpen(!settings.pingOnAppOpen) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Пинг при запуске", style = MaterialTheme.typography.titleSmall)
                            Text("Проверять задержку при открытии", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.pingOnAppOpen, onCheckedChange = onSetPingOnOpen)
                    }
                }
            }

            Text("Настройки подписки", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
            Surface(
                shape = RoundedCornerShape(corner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSetSubAutoUpdate(!settings.subAutoUpdate) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Автообновление подписок", style = MaterialTheme.typography.titleSmall)
                            Text("Фоновое обновление по расписанию", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.subAutoUpdate, onCheckedChange = onSetSubAutoUpdate)
                    }

                    if (settings.subAutoUpdate) {
                        Column {
                            Text(
                                text = "Интервал автообновления: каждые ${settings.subUpdateIntervalHours} ч",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Slider(
                                value = settings.subUpdateIntervalHours.toFloat(),
                                onValueChange = { onSetSubIntervalHours(it.toInt()) },
                                valueRange = 1f..72f,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSetUpdateOnLaunch(!settings.updateSubOnLaunch) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Обновлять при запуске", style = MaterialTheme.typography.titleSmall)
                            Text("Загружать свежие серверы при старте", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.updateSubOnLaunch, onCheckedChange = onSetUpdateOnLaunch)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSetConnectOnOpen(!settings.connectOnAppOpen) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Подключаться при запуске", style = MaterialTheme.typography.titleSmall)
                            Text("Автоматически запускать VPN", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.connectOnAppOpen, onCheckedChange = onSetConnectOnOpen)
                    }

                    Column {
                        Text(
                            text = "Таймаут запроса подписки: ${settings.subRequestTimeoutSeconds} с",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = settings.subRequestTimeoutSeconds.toFloat(),
                            onValueChange = { onSetSubTimeout(it.toInt()) },
                            valueRange = 5f..15f,
                            steps = 9,
                        )
                    }
                }
            }

            Text("Устройство и HWID", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
            Surface(
                shape = RoundedCornerShape(corner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSetSendDeviceInfo(!settings.sendDeviceInfo) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Отправлять HWID устройства", style = MaterialTheme.typography.titleSmall)
                            Text("Передавать x-hwid и ОС при обновлении", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.sendDeviceInfo, onCheckedChange = onSetSendDeviceInfo)
                    }

                    val hwidText = settings.deviceHwid ?: "—"
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("HWID", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = hwidText,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(hwidText))
                                    onCopyHwid()
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Скопировать HWID", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            Text("Режим подключения Windows", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
            DesktopTunnelMode.entries.forEach { mode ->
                val selected = settings.tunnelMode == mode
                Surface(
                    onClick = { onSetTunnelMode(mode) },
                    shape = RoundedCornerShape(corner),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f) else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(mode.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(mode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            val activeEngineLabel = if (settings.coreEngine.isBeta) {
                "${settings.coreEngine.title} (Бета)"
            } else {
                settings.coreEngine.title
            }
            val activeBinaryAvailable = when (settings.coreEngine) {
                DesktopCoreEngine.SING_BOX -> singBoxPath != null
                DesktopCoreEngine.XRAY -> xrayPath != null
            }
            Surface(
                onClick = onOpenLogs,
                shape = RoundedCornerShape(corner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Логи ядра $activeEngineLabel", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (activeBinaryAvailable) {
                                "${settings.coreEngine.binaryName} готов · данные в %LOCALAPPDATA%\\Querr\\Lumix"
                            } else {
                                "${settings.coreEngine.binaryName} не найден"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Text(
                text = "О приложении",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp),
            )
            Surface(
                shape = RoundedCornerShape(corner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Lumix $LUMIX_DESKTOP_VERSION", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Ядро: $activeEngineLabel · Windows x64",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetAutoCheckUpdates(!settings.autoCheckAppUpdates) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Автопроверка обновлений", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Проверять выход новых версий при запуске",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.autoCheckAppUpdates,
                            onCheckedChange = onSetAutoCheckUpdates,
                        )
                    }

                    val isCheckingUpdates = appUpdateState is DesktopAppUpdateState.Checking
                    val availableDesktopVer = (appUpdateState as? DesktopAppUpdateState.Available)?.update?.latestVersion
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isCheckingUpdates, onClick = onCheckUpdates)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isCheckingUpdates) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdateAlt,
                                contentDescription = "Проверить обновления",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Проверить обновления",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = when {
                                    isCheckingUpdates -> "Проверка новой версии…"
                                    availableDesktopVer != null -> "Доступна версия $availableDesktopVer — нажмите для установки"
                                    else -> "Нажмите для проверки актуальной версии"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (availableDesktopVer != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { openExternalUrlOnWindows(LUMIX_GITHUB_URL) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = GitHubMarkVector,
                            contentDescription = "GitHub",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Исходный код на GitHub",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = LUMIX_GITHUB_LABEL,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Открыть GitHub",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { openExternalUrlOnWindows(LUMIX_DONATION_URL) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "Поддержать проект",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Поддержать проект",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = LUMIX_DONATION_LABEL,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Открыть DonationAlerts",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MobileLogsView(
    logs: List<String>,
    coreEngine: DesktopCoreEngine,
    onBack: () -> Unit,
    onClear: () -> Unit,
) {
    val engineTitle = if (coreEngine.isBeta) "${coreEngine.title} (Бета)" else coreEngine.title
    Scaffold(
        containerColor = if (LumixDesktopStyle.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Логи $engineTitle", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад") }
                },
                actions = {
                    OutlinedButton(onClick = onClear, modifier = Modifier.padding(end = 8.dp)) { Text("Очистить") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { innerPadding ->
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(14.dp),
        ) {
            if (logs.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text("Логи появятся после подключения", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(logs) { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopAppUpdateDialogHost(
    updateState: DesktopAppUpdateState,
    onStartDownload: (DesktopAvailableUpdate) -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val activeUpdate: DesktopAvailableUpdate = when (updateState) {
        is DesktopAppUpdateState.Available -> {
            if (updateState.dismissed) return
            updateState.update
        }
        is DesktopAppUpdateState.Downloading -> updateState.update
        is DesktopAppUpdateState.Installing -> updateState.update
        is DesktopAppUpdateState.Error -> updateState.update ?: return
        else -> return
    }

    val isBusy = updateState is DesktopAppUpdateState.Downloading || updateState is DesktopAppUpdateState.Installing
    val canDismiss = !activeUpdate.isMandatory && !isBusy

    AlertDialog(
        onDismissRequest = { if (canDismiss) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.SystemUpdateAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Доступно обновление Lumix",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    val sizePart = if (activeUpdate.sizeBytes > 0L) {
                        " · ${DesktopFormatters.formatBytes(activeUpdate.sizeBytes)}"
                    } else {
                        ""
                    }
                    Text(
                        text = "${activeUpdate.currentVersion} → ${activeUpdate.latestVersion}$sizePart",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                    ) {
                        Text(
                            text = activeUpdate.changelog,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                when (updateState) {
                    is DesktopAppUpdateState.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (updateState.totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { updateState.progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    strokeCap = StrokeCap.Round,
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    strokeCap = StrokeCap.Round,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                val dlText = if (updateState.totalBytes > 0L) {
                                    "${DesktopFormatters.formatBytes(updateState.downloadedBytes)} / ${DesktopFormatters.formatBytes(updateState.totalBytes)}"
                                } else {
                                    DesktopFormatters.formatBytes(updateState.downloadedBytes)
                                }
                                Text(
                                    text = dlText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (updateState.totalBytes > 0L) {
                                    Text(
                                        text = "${(updateState.progress * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    is DesktopAppUpdateState.Installing -> {
                        Text(
                            text = "Запуск тихого обновления и перезапуск Lumix…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    is DesktopAppUpdateState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = updateState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (updateState) {
                is DesktopAppUpdateState.Downloading -> {
                    TextButton(onClick = onCancelDownload) {
                        Text("Отменить")
                    }
                }
                is DesktopAppUpdateState.Installing -> {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.2.dp)
                }
                else -> {
                    Button(onClick = { onStartDownload(activeUpdate) }) {
                        Text(if (updateState is DesktopAppUpdateState.Error) "Повторить" else "Обновить и перезапустить")
                    }
                }
            }
        },
        dismissButton = {
            if (!isBusy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (updateState is DesktopAppUpdateState.Error) {
                        TextButton(onClick = { openExternalUrlOnWindows(activeUpdate.releasePageUrl) }) {
                            Text("GitHub")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (!activeUpdate.isMandatory) {
                        TextButton(onClick = onDismiss) {
                            Text("Позже")
                        }
                    }
                }
            }
        },
    )
}
