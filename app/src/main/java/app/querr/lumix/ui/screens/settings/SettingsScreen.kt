package app.querr.lumix.ui.screens.settings

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.querr.lumix.BuildConfig
import app.querr.lumix.R
import app.querr.lumix.core.common.AppLinks
import app.querr.lumix.core.update.AppUpdateState
import app.querr.lumix.data.local.datastore.LumixSettings
import app.querr.lumix.data.local.datastore.PingType
import app.querr.lumix.domain.model.SystemThemes
import app.querr.lumix.ui.theme.LumixTheme
import app.querr.lumix.ui.theme.tabular
import app.querr.lumix.vpn.LumixQuickSettingsTile
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onNavigateBack: (() -> Unit)? = null,
    onOpenSplitTunneling: () -> Unit,
    onOpenThemes: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val deviceIdentity by viewModel.deviceIdentity.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.updateMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    var pingUrlDraft by remember { mutableStateOf(settings.pingTestUrl) }
    LaunchedEffect(settings.pingTestUrl) {
        if (pingUrlDraft != settings.pingTestUrl) {
            pingUrlDraft = settings.pingTestUrl
        }
    }

    var pingTimeoutSlider by remember { mutableFloatStateOf(settings.pingTimeoutSeconds.toFloat()) }
    LaunchedEffect(settings.pingTimeoutSeconds) {
        pingTimeoutSlider = settings.pingTimeoutSeconds.toFloat()
    }

    var subTimeoutSlider by remember { mutableFloatStateOf(settings.subRequestTimeoutSeconds.toFloat()) }
    LaunchedEffect(settings.subRequestTimeoutSeconds) {
        subTimeoutSlider = settings.subRequestTimeoutSeconds.toFloat()
    }

    var subIntervalSlider by remember { mutableFloatStateOf(settings.subUpdateIntervalHours.toFloat()) }
    LaunchedEffect(settings.subUpdateIntervalHours) {
        subIntervalSlider = settings.subUpdateIntervalHours.toFloat()
    }

    val scaffoldBg = if (LumixTheme.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface
    val cardCorner = if (LumixTheme.isExpressive) 24.dp else 12.dp
    val activeThemeName = remember(settings.activeThemeId, settings.customThemes) {
        SystemThemes.findById(settings.activeThemeId)?.name
            ?: settings.customThemes.firstOrNull { it.id == settings.activeThemeId }?.name
            ?: SystemThemes.materialYouSystem.name
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = scaffoldBg,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = if (onNavigateBack == null) 96.dp else 0.dp),
            )
        },
        topBar = {
            LargeTopAppBar(
                title = { Text("Настройки") },
                navigationIcon = {
                    if (onNavigateBack != null) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Назад",
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = if (onNavigateBack == null) 112.dp else 20.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Ping settings section
            SettingsSectionCard(title = "Настройки пинга") {
                Text(
                    text = "Тип пинга",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PingType.entries.forEach { type ->
                        FilterChip(
                            selected = settings.pingType == type,
                            onClick = { viewModel.setPingType(type) },
                            label = { Text(type.label) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Тайм-аут пинга",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "${pingTimeoutSlider.roundToInt()} сек",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Slider(
                    value = pingTimeoutSlider,
                    onValueChange = { pingTimeoutSlider = it },
                    onValueChangeFinished = {
                        viewModel.setPingTimeoutSeconds(pingTimeoutSlider.roundToInt())
                    },
                    valueRange = 5f..15f,
                    steps = 9,
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = pingUrlDraft,
                    onValueChange = {
                        pingUrlDraft = it
                        viewModel.setPingTestUrl(it)
                    },
                    label = { Text("URL теста") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                pingUrlDraft = LumixSettings.DEFAULT_PING_TEST_URL
                                viewModel.setPingTestUrl(LumixSettings.DEFAULT_PING_TEST_URL)
                                scope.launch {
                                    snackbarHostState.showSnackbar("URL теста сброшен по умолчанию")
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Сбросить URL по умолчанию",
                            )
                        }
                    },
                )

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(modifier = Modifier.height(10.dp))

                SettingsSwitchRow(
                    title = "Автовыбор самого быстрого",
                    subtitle = "Автоматически замерять пинг и подключаться к узлу с минимальной задержкой",
                    checked = settings.autoSelectFastest,
                    onCheckedChange = viewModel::setAutoSelectFastest,
                )
            }

            // 2. Subscription settings section
            SettingsSectionCard(title = "Настройки подписки") {
                SettingsSwitchRow(
                    title = "Автообновление",
                    subtitle = "Фоновая синхронизация подписок через WorkManager",
                    checked = settings.subAutoUpdate,
                    onCheckedChange = viewModel::setSubAutoUpdate,
                )

                if (settings.subAutoUpdate) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Интервал обновления",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${subIntervalSlider.roundToInt()} ч",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Slider(
                        value = subIntervalSlider,
                        onValueChange = { subIntervalSlider = it },
                        onValueChangeFinished = {
                            viewModel.setSubUpdateIntervalHours(subIntervalSlider.roundToInt())
                        },
                        valueRange = 1f..48f,
                        steps = 46,
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(modifier = Modifier.height(8.dp))

                SettingsSwitchRow(
                    title = "Обновление при открытии",
                    subtitle = "Обновлять подписки при запуске приложения",
                    checked = settings.subUpdateOnAppOpen,
                    onCheckedChange = viewModel::setSubUpdateOnAppOpen,
                )

                Spacer(modifier = Modifier.height(10.dp))

                SettingsSwitchRow(
                    title = "Пинг при открытии",
                    subtitle = "Проверять задержку серверов при запуске",
                    checked = settings.pingOnAppOpen,
                    onCheckedChange = viewModel::setPingOnAppOpen,
                )

                Spacer(modifier = Modifier.height(10.dp))

                SettingsSwitchRow(
                    title = "Подключение при открытии",
                    subtitle = "Автоматически подключаться к последнему серверу",
                    checked = settings.connectOnAppOpen,
                    onCheckedChange = viewModel::setConnectOnAppOpen,
                )

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Тайм-аут запроса подписки",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "${subTimeoutSlider.roundToInt()} сек",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Slider(
                    value = subTimeoutSlider,
                    onValueChange = { subTimeoutSlider = it },
                    onValueChangeFinished = {
                        viewModel.setSubRequestTimeoutSeconds(subTimeoutSlider.roundToInt())
                    },
                    valueRange = 5f..15f,
                    steps = 9,
                )
            }

            // 3. Themes & Wallpapers entry card
            Surface(
                onClick = onOpenThemes,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(cardCorner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "Темы и обои",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = activeThemeName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 4. Device & HWID section
            SettingsSectionCard(title = "Устройство и HWID") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "Передавать HWID устройства",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = "Отправлять модель, ОС и HWID при обновлении подписок",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.sendDeviceInfo,
                        onCheckedChange = viewModel::setSendDeviceInfo,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = deviceIdentity?.let {
                                "${it.deviceName} · ${it.deviceOs} ${it.osVersion}"
                            } ?: "Определение устройства…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = deviceIdentity?.hwid ?: "—",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    FilledTonalIconButton(
                        onClick = {
                            val hwid = deviceIdentity?.hwid ?: return@FilledTonalIconButton
                            clipboard.setText(AnnotatedString(hwid))
                            scope.launch {
                                snackbarHostState.showSnackbar("HWID скопирован в буфер обмена")
                            }
                        },
                        enabled = deviceIdentity != null,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Скопировать HWID",
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    IconButton(
                        onClick = {
                            viewModel.regenerateHwid()
                            scope.launch {
                                snackbarHostState.showSnackbar("HWID обновлён")
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Перегенерировать HWID",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // 5. Split Tunneling section
            Surface(
                onClick = onOpenSplitTunneling,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "Раздельное туннелирование",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val count = settings.splitTunnelPackages.size
                        val modeLabel = if (settings.splitTunnelAllowListMode) {
                            "Только выбранные"
                        } else {
                            "Кроме выбранных"
                        }
                        Text(
                            text = "$modeLabel · выбрано: $count",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 6. Quick Settings Tile section
            Surface(
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val sbm = context.getSystemService(StatusBarManager::class.java)
                        sbm?.requestAddTileService(
                            ComponentName(context, LumixQuickSettingsTile::class.java),
                            "Lumix",
                            Icon.createWithResource(context, R.drawable.ic_tile_lumix),
                            ContextCompat.getMainExecutor(context),
                        ) { resultCode ->
                            val msg = when (resultCode) {
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                    "Плитка Lumix добавлена в шторку"
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                    "Плитка Lumix уже находится в шторке"
                                else -> "Добавление плитки отменено"
                            }
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    } else {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                "Откройте шторку уведомлений → «Изменить» и перетащите плитку Lumix",
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "Добавить плитку в шторку",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Включение и выключение VPN в одно нажатие из быстрых настроек",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 7. About section
            SettingsSectionCard(title = "О приложении") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.padding(start = 14.dp)) {
                        Text(
                            text = "Lumix ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Ядро: sing-box · Package: ${BuildConfig.APPLICATION_ID}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(modifier = Modifier.height(10.dp))

                SettingsSwitchRow(
                    title = "Автопроверка обновлений",
                    subtitle = "Проверять выход новых версий при запуске",
                    checked = settings.autoCheckAppUpdates,
                    onCheckedChange = viewModel::setAutoCheckAppUpdates,
                )

                Spacer(modifier = Modifier.height(8.dp))

                val isCheckingUpdates = updateState is AppUpdateState.Checking
                val availableVer = (updateState as? AppUpdateState.Available)?.update?.latestVersion
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !isCheckingUpdates, onClick = viewModel::checkForAppUpdates)
                        .padding(vertical = 6.dp),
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
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "Проверить обновления",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = when {
                                isCheckingUpdates -> "Проверка новой версии…"
                                availableVer != null -> "Доступна версия $availableVer — нажмите для установки"
                                else -> "Нажмите для проверки актуальной версии"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (availableVer != null) {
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
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(AppLinks.GITHUB_REPO_URL)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            }
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_github),
                        contentDescription = "GitHub",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "Исходный код на GitHub",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = AppLinks.GITHUB_REPO_LABEL,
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

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(AppLinks.DONATION_ALERTS_URL)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            }
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = "Поддержать проект",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "Поддержать проект",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = AppLinks.DONATION_ALERTS_LABEL,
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

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            content()
        }
    }
}
