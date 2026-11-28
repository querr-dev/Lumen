package app.querr.lumix.ui.screens.dashboard

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.querr.lumix.domain.model.TrafficStats
import app.querr.lumix.domain.model.VpnState
import app.querr.lumix.ui.components.LumixConnectionHero
import app.querr.lumix.ui.components.RoutingModeSelector
import app.querr.lumix.ui.components.SelectedServerCard
import app.querr.lumix.ui.components.SubscriptionSummaryCard
import app.querr.lumix.ui.theme.LumixTheme
import app.querr.lumix.vpn.LumixVpnService
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenServers: () -> Unit,
    scannedQrPayload: String? = null,
    onQrPayloadConsumed: () -> Unit = {},
    autoConnectRequested: Boolean = false,
    onAutoConnectConsumed: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingTvTarget by viewModel.pendingTvTarget.collectAsStateWithLifecycle()
    val isSendingToTv by viewModel.isSendingToTv.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingProfileIdForVpn by remember { mutableStateOf<String?>(null) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val profileId = pendingProfileIdForVpn
        pendingProfileIdForVpn = null
        if (result.resultCode == Activity.RESULT_OK && profileId != null) {
            LumixVpnService.start(context, profileId)
        }
    }

    LaunchedEffect(scannedQrPayload) {
        if (!scannedQrPayload.isNullOrBlank()) {
            viewModel.onQrPayloadScanned(scannedQrPayload)
            onQrPayloadConsumed()
        }
    }

    LaunchedEffect(autoConnectRequested, uiState.selectedProfile) {
        if (autoConnectRequested && uiState.selectedProfile != null) {
            onAutoConnectConsumed()
            viewModel.onToggleConnection()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is DashboardEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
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
                DashboardEvent.RequestVpnStop -> {
                    LumixVpnService.stop(context)
                }
            }
        }
    }

    val scaffoldBg = if (LumixTheme.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface

    Scaffold(
        contentWindowInsets = WindowInsets.statusBars,
        containerColor = scaffoldBg,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 96.dp),
            )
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

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                uiState.activeSubscription?.let { activeSub ->
                    SubscriptionSummaryCard(
                        subscription = activeSub,
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = { viewModel.onRefreshSubscription(activeSub.id) },
                    )
                }

                SelectedServerCard(
                    profile = uiState.selectedProfile,
                    isAutoSelect = uiState.autoSelectFastest,
                    onClick = onOpenServers,
                )

                IsolatedConnectionHero(
                    vpnState = uiState.vpnState,
                    trafficStatsFlow = viewModel.trafficStats,
                    hasSelectedProfile = uiState.selectedProfile != null,
                    onToggleClick = {
                        if (uiState.selectedProfile == null) {
                            onOpenServers()
                        } else {
                            viewModel.onToggleConnection()
                        }
                    },
                )

                Spacer(modifier = Modifier.height(2.dp))

                RoutingModeSelector(
                    selectedMode = uiState.routingMode,
                    onModeSelected = viewModel::onRoutingModeSelected,
                )
            }
        }
    }

    if (pendingTvTarget != null) {
        val options = remember(uiState.subscriptions, uiState.selectedProfile) {
            buildList {
                uiState.subscriptions.forEach { sub ->
                    add(Triple(sub.id, sub.name, sub.url))
                }
                if (isEmpty() && uiState.selectedProfile != null) {
                    val p = uiState.selectedProfile!!
                    add(Triple(p.id, p.name, p.rawUri))
                }
            }
        }
        var selectedIdx by remember(options) { mutableStateOf(0) }

        AlertDialog(
            onDismissRequest = { if (!isSendingToTv) viewModel.onDismissTvTransfer() },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Отправить на Android TV") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "ТВ найден по адресу ${pendingTvTarget!!.host}:${pendingTvTarget!!.port}. Выберите подписку для отправки:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (options.isEmpty()) {
                        Text(
                            text = "Сначала добавьте подписку или сервер на телефоне.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        options.forEachIndexed { idx, (_, title, _) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedIdx = idx }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selectedIdx == idx,
                                    onClick = { selectedIdx = idx },
                                )
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosen = options.getOrNull(selectedIdx) ?: return@Button
                        viewModel.onConfirmSendToTv(url = chosen.third, name = chosen.second)
                    },
                    enabled = options.isNotEmpty() && !isSendingToTv,
                ) {
                    if (isSendingToTv) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Отправить")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::onDismissTvTransfer,
                    enabled = !isSendingToTv,
                ) {
                    Text("Отмена")
                }
            },
        )
    }
}

@Composable
private fun IsolatedConnectionHero(
    vpnState: VpnState,
    trafficStatsFlow: StateFlow<TrafficStats>,
    hasSelectedProfile: Boolean,
    onToggleClick: () -> Unit,
) {
    val stats by trafficStatsFlow.collectAsStateWithLifecycle()
    LumixConnectionHero(
        vpnState = vpnState,
        trafficStats = stats,
        hasSelectedProfile = hasSelectedProfile,
        onToggleClick = onToggleClick,
    )
}
