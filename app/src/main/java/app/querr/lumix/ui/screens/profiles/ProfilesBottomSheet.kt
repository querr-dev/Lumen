package app.querr.lumix.ui.screens.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.querr.lumix.domain.model.Subscription
import app.querr.lumix.ui.components.LatencyBadge
import app.querr.lumix.ui.components.SubscriptionSummaryCard
import app.querr.lumix.ui.screens.dashboard.ServerProfileUiItem

private sealed interface ProfileTab {
    val title: String
    data object All : ProfileTab { override val title: String = "Все" }
    data class Sub(val subscription: Subscription) : ProfileTab { override val title: String = subscription.name }
    data object Manual : ProfileTab { override val title: String = "Вручную" }
}

private val RowShape = RoundedCornerShape(18.dp)

/**
 * Consumes leftover vertical scroll and fling inside the server list so dragging the list
 * NEVER triggers ModalBottomSheet dismissal; the sheet can still be dragged/closed cleanly
 * from its top handle / header border area.
 */
private val ConsumeListScrollForSheet = object : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = Offset(x = 0f, y = available.y)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        Velocity(x = 0f, y = available.y)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesBottomSheet(
    subscriptions: List<Subscription>,
    profileItems: List<ServerProfileUiItem>,
    selectedProfileId: String?,
    isPinging: Boolean,
    isRefreshing: Boolean,
    onDismiss: () -> Unit,
    onSelectProfileId: (String) -> Unit,
    onPingClick: (subscriptionId: String?, autoSelectBest: Boolean) -> Unit,
    onRefreshSubscription: (String) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onOpenImportDialog: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()
    val isListScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }

    val hasManualProfiles = remember(profileItems) { profileItems.any { it.subscriptionId == null } }
    val tabs = remember(subscriptions, hasManualProfiles) {
        buildList {
            add(ProfileTab.All)
            subscriptions.forEach { add(ProfileTab.Sub(it)) }
            if (hasManualProfiles) add(ProfileTab.Manual)
        }
    }

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val safeTabIndex = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val activeTab = tabs.getOrElse(safeTabIndex) { ProfileTab.All }

    val filteredItems = remember(profileItems, activeTab) {
        when (activeTab) {
            ProfileTab.All -> profileItems
            is ProfileTab.Sub -> profileItems.filter { it.subscriptionId == activeTab.subscription.id }
            ProfileTab.Manual -> profileItems.filter { it.subscriptionId == null }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding(),
        ) {
            // Top header area (dragging here or on the drag handle closes the sheet)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Серверы",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )

                val activeSubId = (activeTab as? ProfileTab.Sub)?.subscription?.id

                FilledTonalIconButton(
                    onClick = { onPingClick(activeSubId, false) },
                    enabled = !isPinging && filteredItems.isNotEmpty(),
                ) {
                    if (isPinging) {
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
                    onClick = { onPingClick(activeSubId, true) },
                    enabled = !isPinging && filteredItems.isNotEmpty(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Автовыбор лучшего сервера",
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                FilledTonalIconButton(onClick = onOpenImportDialog) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Добавить подписку или сервер",
                    )
                }
            }

            if (tabs.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                PrimaryScrollableTabRow(
                    selectedTabIndex = safeTabIndex,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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

            if (activeTab is ProfileTab.Sub) {
                SubscriptionSummaryCard(
                    subscription = activeTab.subscription,
                    isRefreshing = isRefreshing,
                    onRefresh = { onRefreshSubscription(activeTab.subscription.id) },
                    onDelete = {
                        onDeleteSubscription(activeTab.subscription.id)
                        selectedTabIndex = 0
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (isListScrolled) {
                androidx.compose.material3.HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }

            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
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
                            text = "Добавьте URL-подписку, вставьте ключ из буфера или отсканируйте QR-код",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = onOpenImportDialog) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Добавить")
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .nestedScroll(ConsumeListScrollForSheet),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = filteredItems,
                        key = { it.id },
                        contentType = { "server_profile_row" },
                    ) { item ->
                        val isSelected = item.id == selectedProfileId
                        val onRowClick = remember(item.id) {
                            {
                                onSelectProfileId(item.id)
                                onDismiss()
                            }
                        }
                        val onRowDelete = remember(item.id) {
                            { onDeleteProfile(item.id) }
                        }
                        ServerProfileRow(
                            item = item,
                            isSelected = isSelected,
                            onClick = onRowClick,
                            onDelete = onRowDelete,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Lightweight, allocation-free server row for buttery-smooth 120Hz LazyColumn scrolling.
 */
@Composable
private fun ServerProfileRow(
    item: ServerProfileUiItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val borderColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RowShape)
            .background(containerColor)
            .then(
                if (isSelected) {
                    Modifier.border(width = 1.5.dp, color = borderColor, shape = RowShape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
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
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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

@Composable
fun AddImportDialog(
    isImporting: Boolean,
    onDismiss: () -> Unit,
    onImportText: (text: String, name: String?) -> Unit,
    onOpenQrScanner: () -> Unit,
) {
    var inputText by rememberSaveable { mutableStateOf("") }
    var customName by rememberSaveable { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        shape = RoundedCornerShape(28.dp),
        title = { Text("Добавить подключение") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Вставьте URL подписки (https://...) или ключ vless/vmess/trojan/ss/hy2/tuic/wireguard",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("URL подписки или ключ") },
                    singleLine = false,
                    maxLines = 4,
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.getText()?.text?.let { pasted ->
                                inputText = pasted
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Буфер")
                    }

                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenQrScanner()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("QR-код")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onImportText(inputText, customName.takeIf { it.isNotBlank() })
                    onDismiss()
                },
                enabled = inputText.isNotBlank() && !isImporting,
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text("Импортировать")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isImporting) {
                Text("Отмена")
            }
        },
    )
}
