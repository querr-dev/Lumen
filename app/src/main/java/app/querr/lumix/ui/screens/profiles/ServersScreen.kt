package app.querr.lumix.ui.screens.profiles

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.querr.lumix.domain.model.Subscription
import app.querr.lumix.ui.components.LatencyBadge
import app.querr.lumix.ui.components.SubscriptionSummaryCard
import app.querr.lumix.ui.screens.dashboard.DashboardEvent
import app.querr.lumix.ui.screens.dashboard.DashboardViewModel
import app.querr.lumix.ui.screens.dashboard.ServerProfileUiItem
import app.querr.lumix.ui.theme.LumixTheme
import androidx.compose.ui.graphics.Color

private sealed interface ServersTab {
    val title: String
    data object All : ServersTab { override val title: String = "Все" }
    data class Sub(val subscription: Subscription) : ServersTab { override val title: String = subscription.name }
    data object Manual : ServersTab { override val title: String = "Вручную" }
}

private val ServerRowShape = RoundedCornerShape(18.dp)

/**
 * Full dedicated server & subscription selector screen with 60/120 FPS LazyColumn scrolling.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServersScreen(
    viewModel: DashboardViewModel,
    onServerSelected: () -> Unit,
    onOpenAddScreen: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current

    val isListScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            if (event is DashboardEvent.ShowMessage) {
                snackbarHostState.showSnackbar(event.message)
            }
        }
    }

    val hasManualProfiles = remember(uiState.profileItems) {
        uiState.profileItems.any { it.subscriptionId == null }
    }
    val tabs = remember(uiState.subscriptions, hasManualProfiles) {
        buildList {
            add(ServersTab.All)
            uiState.subscriptions.forEach { add(ServersTab.Sub(it)) }
            if (hasManualProfiles) add(ServersTab.Manual)
        }
    }

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val safeTabIndex = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val activeTab = tabs.getOrElse(safeTabIndex) { ServersTab.All }

    val filteredItems = remember(uiState.profileItems, activeTab) {
        when (activeTab) {
            ServersTab.All -> uiState.profileItems
            is ServersTab.Sub -> uiState.profileItems.filter { it.subscriptionId == activeTab.subscription.id }
            ServersTab.Manual -> uiState.profileItems.filter { it.subscriptionId == null }
        }
    }

    val activeSubId = (activeTab as? ServersTab.Sub)?.subscription?.id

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
                        onClick = { viewModel.onPingAll(activeSubId, autoSelectBest = false) },
                        enabled = !uiState.isPinging && filteredItems.isNotEmpty(),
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
                        onClick = { viewModel.onPingAll(activeSubId, autoSelectBest = true) },
                        enabled = !uiState.isPinging && filteredItems.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Автовыбор лучшего узла",
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    PrimaryScrollableTabRow(
                        selectedTabIndex = safeTabIndex,
                        containerColor = Color.Transparent,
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
            }

            if (activeTab is ServersTab.Sub) {
                SubscriptionSummaryCard(
                    subscription = activeTab.subscription,
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = { viewModel.onRefreshSubscription(activeTab.subscription.id) },
                    onDelete = {
                        viewModel.onDeleteSubscription(activeTab.subscription.id)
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

            if (filteredItems.isEmpty()) {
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
                            text = "Добавьте URL-подписку, вставьте ключ или отсканируйте QR-код",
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
                        bottom = 112.dp, // Clearance for Floating Dock Island
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(
                        key = "auto_select_fastest_row",
                        contentType = "auto_select_row",
                    ) {
                        AutoSelectServerRow(
                            isSelected = uiState.autoSelectFastest,
                            isPinging = uiState.isPinging,
                            activeProfileName = uiState.selectedProfile?.name,
                            activeLatencyMs = uiState.selectedProfile?.latencyMs,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.onEnableAutoSelectFastest()
                                onServerSelected()
                            },
                        )
                    }

                    items(
                        items = filteredItems,
                        key = { it.id },
                        contentType = { "server_row" },
                    ) { item ->
                        val isSelected = !uiState.autoSelectFastest && item.id == uiState.selectedProfile?.id
                        val onClick = remember(item.id) {
                            {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.onSelectProfileId(item.id)
                                onServerSelected()
                            }
                        }
                        val onDelete = remember(item.id) {
                            { viewModel.onDeleteProfile(item.id) }
                        }
                        val onToggleExclusion = remember(item.id, item.name) {
                            {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.onToggleAutoSelectExclusion(item.id, item.name)
                            }
                        }
                        SwipeableServerRow(
                            item = item,
                            isSelected = isSelected,
                            onClick = onClick,
                            onDelete = onDelete,
                            onToggleExclusion = onToggleExclusion,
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
            LatencyBadge(latencyMs = activeLatencyMs)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableServerRow(
    item: ServerProfileUiItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onToggleExclusion: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onToggleExclusion()
            }
            // Return false so the card springs back cleanly instead of dismissing from the list
            false
        },
        positionalThreshold = { totalDistance -> totalDistance * 0.28f },
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            val bgColor = if (item.isExcludedFromAutoSelect) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
            val fgColor = if (item.isExcludedFromAutoSelect) {
                MaterialTheme.colorScheme.onTertiaryContainer
            } else {
                MaterialTheme.colorScheme.onErrorContainer
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(ServerRowShape)
                    .background(bgColor)
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (item.isExcludedFromAutoSelect) {
                        Icons.Rounded.AutoAwesome
                    } else {
                        Icons.Rounded.VisibilityOff
                    },
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (item.isExcludedFromAutoSelect) "В автовыбор" else "Исключить",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor,
                )
            }
        },
    ) {
        DedicatedServerRow(
            item = item,
            isSelected = isSelected,
            onClick = onClick,
            onDelete = onDelete,
        )
    }
}

@Composable
private fun DedicatedServerRow(
    item: ServerProfileUiItem,
    isSelected: Boolean,
    onClick: () -> Unit,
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
            if (item.countryFlag != null) {
                Text(text = item.countryFlag, style = MaterialTheme.typography.titleMedium)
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
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.isExcludedFromAutoSelect) {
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
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        LatencyBadge(latencyMs = item.latencyMs)

        if (isSelected) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Выбрано",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        } else if (item.canDelete) {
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
