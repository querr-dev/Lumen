package app.querr.lumix.ui.screens.themes

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.querr.lumix.domain.model.LumixTheme as LumixThemeModel
import app.querr.lumix.ui.components.WallpaperBackground
import app.querr.lumix.ui.theme.ColorSchemeGenerator
import app.querr.lumix.ui.theme.LumixTheme
import java.util.UUID
import kotlin.math.roundToInt

private val QuickSeedColors = listOf(
    0xFF4355B9L, // Indigo
    0xFF006A6AL, // Teal
    0xFF6750A4L, // Purple
    0xFF2E6B38L, // Forest Green
    0xFF9C4146L, // Rose
    0xFF9A4522L, // Terracotta
    0xFF0061A4L, // Ocean Blue
    0xFF6E5D00L, // Amber Gold
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThemeEditorScreen(
    editingThemeId: String?,
    onNavigateBack: () -> Unit,
    viewModel: ThemeViewModel = hiltViewModel(),
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val existing = remember(editingThemeId, snapshot.customThemes) {
        editingThemeId?.let { id -> snapshot.customThemes.firstOrNull { it.id == id } }
    }

    val themeId = rememberSaveable(editingThemeId) {
        existing?.id ?: UUID.randomUUID().toString()
    }
    var name by rememberSaveable(editingThemeId) {
        mutableStateOf(existing?.name ?: "Пользовательская ${snapshot.customThemes.size + 1}")
    }
    var isDynamic by rememberSaveable(editingThemeId) {
        mutableStateOf(existing?.isDynamic ?: false)
    }
    var isDark by rememberSaveable(editingThemeId) {
        mutableStateOf(existing?.isDark ?: true)
    }
    var isExpressive by rememberSaveable(editingThemeId) {
        mutableStateOf(existing?.isExpressiveMaterialYou ?: true)
    }
    var seedColor by rememberSaveable(editingThemeId) {
        mutableLongStateOf(existing?.seedColor ?: LumixThemeModel.DEFAULT_SEED_COLOR)
    }
    var wallpaperPath by rememberSaveable(editingThemeId) {
        mutableStateOf(existing?.wallpaperPath)
    }
    var wallpaperAlpha by rememberSaveable(editingThemeId) {
        mutableFloatStateOf(existing?.wallpaperAlpha ?: 0.25f)
    }
    var menuExpanded by remember { mutableStateOf(false) }

    val draftTheme = remember(name, isDynamic, isDark, isExpressive, seedColor, wallpaperPath, wallpaperAlpha) {
        LumixThemeModel(
            id = themeId,
            name = name.trim().ifEmpty { "Пользовательская тема" },
            isDynamic = isDynamic,
            seedColor = seedColor,
            isDark = isDark,
            followSystemDark = false,
            isExpressiveMaterialYou = isExpressive,
            wallpaperPath = wallpaperPath,
            wallpaperAlpha = wallpaperAlpha,
        )
    }

    val context = LocalContext.current

    val fallbackWallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val pfd = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")
                    ?: context.contentResolver.openTypedAssetFileDescriptor(uri, "image/*", null)?.parcelFileDescriptor
            }.getOrNull()
            viewModel.copyWallpaperForEditor(uri, pfd) { copiedPath ->
                wallpaperPath = copiedPath
            }
        }
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val pfd = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")
                    ?: context.contentResolver.openTypedAssetFileDescriptor(uri, "image/*", null)?.parcelFileDescriptor
            }.getOrNull()
            viewModel.copyWallpaperForEditor(uri, pfd) { copiedPath ->
                wallpaperPath = copiedPath
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        viewModel.exportTheme(draftTheme, uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importTheme(uri) { imported ->
                name = imported.name
                isDynamic = imported.isDynamic
                isDark = imported.isDark
                isExpressive = imported.isExpressiveMaterialYou
                seedColor = imported.seedColor
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg -> snackbarHostState.showSnackbar(msg) }
    }

    val scaffoldBg = if (LumixTheme.hasWallpaper) Color.Transparent else MaterialTheme.colorScheme.surface
    val cardCorner = if (LumixTheme.isExpressive) 24.dp else 12.dp

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = scaffoldBg,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(if (existing != null) "Редактировать тему" else "Новая тема") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Опции")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Экспортировать тему") },
                                onClick = {
                                    menuExpanded = false
                                    val fileName = "lumix_theme_${draftTheme.id}.json"
                                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_TITLE, fileName)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            val initialUri = Uri.parse(
                                                "content://com.android.externalstorage.documents/document/primary%3A${Environment.DIRECTORY_DOWNLOADS}%2FLumix%2Fthemes",
                                            )
                                            putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                                        }
                                    }
                                    exportLauncher.launch(intent)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Импортировать тему") },
                                onClick = {
                                    menuExpanded = false
                                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Live ThemePreviewer
            ThemePreviewer(
                theme = draftTheme,
                modifier = Modifier.fillMaxWidth(),
            )

            // Name & Style
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(cardCorner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Название темы") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    EditorSwitchRow(
                        title = "Стиль Material You Expressive",
                        subtitle = if (isExpressive) "Морфинг-кнопка, волна и док-островок" else "Классический строгий интерфейс",
                        checked = isExpressive,
                        onCheckedChange = { isExpressive = it },
                    )

                    EditorSwitchRow(
                        title = "Тёмная тема",
                        subtitle = "Тёмные поверхности и контрастный текст",
                        checked = isDark,
                        onCheckedChange = { isDark = it },
                    )
                }
            }

            // Colors section (Dynamic Color toggle + Seed ColorPicker)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(cardCorner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Цвета",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    EditorSwitchRow(
                        title = "Динамические цвета (Monet)",
                        subtitle = "Брать палитру из системных обоев Android 12+",
                        checked = isDynamic,
                        onCheckedChange = { isDynamic = it },
                    )

                    if (!isDynamic) {
                        SeedColorPicker(
                            selectedColor = Color(seedColor.toInt()),
                            onColorChanged = { newColor ->
                                seedColor = newColor.toArgb().toLong() and 0xFFFFFFFFL
                            },
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            QuickSeedColors.forEach { presetArgb ->
                                val selected = presetArgb == seedColor
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(Color(presetArgb.toInt()))
                                        .then(
                                            if (selected) {
                                                Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clickable { seedColor = presetArgb },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Wallpaper section
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(cardCorner),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Обои темы",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                runCatching {
                                    wallpaperPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                }.onFailure {
                                    fallbackWallpaperPicker.launch(arrayOf("image/*"))
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (wallpaperPath != null) "Сменить" else "Выбрать обои")
                        }
                        if (wallpaperPath != null) {
                            OutlinedButton(
                                onClick = { wallpaperPath = null },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Убрать обои")
                            }
                        }
                    }

                    if (wallpaperPath != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Яркость обоев",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${(wallpaperAlpha * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = wallpaperAlpha,
                            onValueChange = { wallpaperAlpha = it },
                            valueRange = 0.08f..0.60f,
                        )
                    }
                }
            }

            Button(
                onClick = {
                    viewModel.saveCustomTheme(draftTheme, makeActive = true) {
                        onNavigateBack()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("Сохранить тему", fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ThemePreviewer(
    theme: LumixThemeModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val previewScheme = remember(theme.isDynamic, theme.seedColor, theme.isDark, theme.isExpressiveMaterialYou) {
        ColorSchemeGenerator.resolveColorScheme(context, theme, theme.isDark)
    }
    val corner = if (theme.isExpressiveMaterialYou) 24.dp else 12.dp

    MaterialTheme(colorScheme = previewScheme) {
        Surface(
            modifier = modifier.height(152.dp),
            shape = RoundedCornerShape(corner),
            color = previewScheme.surface,
        ) {
            WallpaperBackground(
                wallpaperPath = theme.wallpaperPath,
                wallpaperAlpha = theme.wallpaperAlpha,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Lumix",
                        style = MaterialTheme.typography.titleLarge,
                        color = previewScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )

                    Surface(
                        shape = RoundedCornerShape(if (theme.isExpressiveMaterialYou) 20.dp else 10.dp),
                        color = previewScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(if (theme.isExpressiveMaterialYou) CircleShape else RoundedCornerShape(8.dp))
                                    .background(previewScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = previewScheme.onPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Подключено",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = previewScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = "00:12:45 · 42 мс",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = previewScheme.onPrimaryContainer.copy(alpha = 0.78f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeedColorPicker(
    selectedColor: Color,
    onColorChanged: (Color) -> Unit,
) {
    val hsvInit = remember(selectedColor) {
        val out = FloatArray(3)
        android.graphics.Color.colorToHSV(selectedColor.toArgb(), out)
        out
    }
    var hue by remember { mutableFloatStateOf(hsvInit[0]) }
    var sat by remember { mutableFloatStateOf(hsvInit[1].coerceIn(0.15f, 1f)) }
    var value by remember { mutableFloatStateOf(hsvInit[2].coerceIn(0.25f, 1f)) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Saturation / Brightness Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(16.dp))
                .pointerInput(hue) {
                    detectTapGestures { offset ->
                        sat = (offset.x / size.width).coerceIn(0.05f, 1f)
                        value = (1f - offset.y / size.height).coerceIn(0.15f, 1f)
                        onColorChanged(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))))
                    }
                }
                .pointerInput(hue) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        sat = (change.position.x / size.width).coerceIn(0.05f, 1f)
                        value = (1f - change.position.y / size.height).coerceIn(0.15f, 1f)
                        onColorChanged(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))))
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val hueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                drawRect(brush = Brush.horizontalGradient(listOf(Color.White, hueColor)))
                drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val cx = sat * size.width
                val cy = (1f - value) * size.height
                drawCircle(color = Color.White, radius = 10.dp.toPx(), center = Offset(cx, cy))
                drawCircle(
                    color = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))),
                    radius = 7.dp.toPx(),
                    center = Offset(cx, cy),
                )
            }
        }

        // Hue Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .pointerInput(sat, value) {
                    detectTapGestures { offset ->
                        hue = ((offset.x / size.width) * 360f).coerceIn(0f, 359f)
                        onColorChanged(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))))
                    }
                }
                .pointerInput(sat, value) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        hue = ((change.position.x / size.width) * 360f).coerceIn(0f, 359f)
                        onColorChanged(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))))
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rainbow = listOf(
                    Color.Red,
                    Color.Yellow,
                    Color.Green,
                    Color.Cyan,
                    Color.Blue,
                    Color.Magenta,
                    Color.Red,
                )
                drawRect(brush = Brush.horizontalGradient(rainbow))
                val x = (hue / 360f) * size.width
                drawCircle(color = Color.White, radius = 11.dp.toPx(), center = Offset(x, size.height / 2f))
                drawCircle(
                    color = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f))),
                    radius = 8.dp.toPx(),
                    center = Offset(x, size.height / 2f),
                )
            }
        }
    }
}

@Composable
private fun EditorSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
