package app.querr.lumix.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.querr.lumix.desktop.core.DesktopRepository
import app.querr.lumix.desktop.core.DesktopSingBoxEngine
import app.querr.lumix.desktop.model.DesktopVpnState
import app.querr.lumix.desktop.ui.DesktopViewModel
import app.querr.lumix.desktop.ui.LumixDesktopApp
import app.querr.lumix.desktop.ui.LumixDesktopTheme
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.system.exitProcess

private var singleInstanceLock: FileLock? = null

private fun acquireSingleInstanceOrExit(): Boolean {
    return runCatching {
        val localAppData = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
        val dir = File(localAppData, "Querr\\Lumix").apply { mkdirs() }
        val lockFile = File(dir, "lumix-instance.lock")
        val channel = RandomAccessFile(lockFile, "rw").channel
        val lock = channel.tryLock()
        if (lock == null) {
            false
        } else {
            singleInstanceLock = lock
            true
        }
    }.getOrDefault(true)
}

private fun isRunningAsAdministrator(): Boolean = runCatching {
    ProcessBuilder("cmd", "/c", "net session >nul 2>&1").start().waitFor() == 0
}.getOrDefault(false)

private fun relaunchAsAdministratorIfNeeded() {
    if (isRunningAsAdministrator()) return
    val currentExe = runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull() ?: return
    if (!currentExe.endsWith("Lumix.exe", ignoreCase = true)) return
    val escaped = currentExe.replace("'", "''")
    val launched = runCatching {
        ProcessBuilder(
            "powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command",
            "Start-Process -FilePath '$escaped' -Verb RunAs",
        ).start().waitFor() == 0
    }.getOrDefault(false)
    if (launched) {
        exitProcess(0)
    }
}

fun main() {
    relaunchAsAdministratorIfNeeded()
    if (!acquireSingleInstanceOrExit()) {
        exitProcess(0)
    }
    application {
        val localAppData = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
        val appDataDir = File(localAppData, "Querr\\Lumix")
        val repository = remember { DesktopRepository(appDataDir) }
        val engine = remember { DesktopSingBoxEngine(appDataDir) }
        val viewModel = remember { DesktopViewModel(repository, engine) }
        val singBoxPath = remember { engine.resolveSingBoxExecutable()?.absolutePath }
        val xrayPath = remember { engine.resolveXrayExecutable()?.absolutePath }
        val uiState by viewModel.uiState.collectAsState()

        var isWindowVisible by remember { mutableStateOf(true) }
        var isTrayMenuOpen by remember { mutableStateOf(false) }
        var trayMenuPos by remember { mutableStateOf<WindowPosition>(WindowPosition.Aligned(Alignment.BottomEnd)) }

        val iconPainter = remember {
            runCatching {
                val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("lumix.png")
                stream?.use { BitmapPainter(loadImageBitmap(it)) }
            }.getOrNull()
        }

        // Modern System Tray icon (no 2006 AWT PopupMenu — opens a Material 3 Compose popup!)
        DisposableEffect(Unit) {
            var trayIcon: TrayIcon? = null
            if (SystemTray.isSupported()) {
                runCatching {
                    val imgStream = Thread.currentThread().contextClassLoader.getResourceAsStream("lumix.png")
                    val awtImg = imgStream?.use { ImageIO.read(it) }
                    if (awtImg != null) {
                        val icon = TrayIcon(awtImg, "Lumix").apply {
                            isImageAutoSize = true
                            addMouseListener(
                                object : MouseAdapter() {
                                    override fun mouseReleased(e: MouseEvent) {
                                        if (SwingUtilities.isRightMouseButton(e)) {
                                            val screenBounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
                                                .maximumWindowBounds
                                            val scale = Toolkit.getDefaultToolkit().screenResolution / 96f
                                            val menuW = 248
                                            val menuH = 216
                                            val rawX = (e.xOnScreen / scale).toInt() - (menuW / 2)
                                            val rawY = (e.yOnScreen / scale).toInt() - menuH - 12
                                            val maxX = (screenBounds.width / scale).toInt() - menuW - 8
                                            val clampedX = rawX.coerceIn(8, maxX.coerceAtLeast(8))
                                            val clampedY = rawY.coerceAtLeast(8)
                                            trayMenuPos = WindowPosition(clampedX.dp, clampedY.dp)
                                            isTrayMenuOpen = true
                                        } else if (SwingUtilities.isLeftMouseButton(e)) {
                                            isTrayMenuOpen = false
                                            isWindowVisible = true
                                        }
                                    }
                                },
                            )
                        }
                        SystemTray.getSystemTray().add(icon)
                        trayIcon = icon
                    }
                }
            }
            onDispose {
                trayIcon?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
            }
        }

        // Modern 2026 Material 3 Tray Popup Menu
        if (isTrayMenuOpen) {
            val trayState = rememberWindowState(
                size = DpSize(248.dp, 216.dp),
                position = trayMenuPos,
            )
            Window(
                onCloseRequest = { isTrayMenuOpen = false },
                state = trayState,
                undecorated = true,
                transparent = true,
                resizable = false,
                alwaysOnTop = true,
                focusable = true,
                title = "Lumix Tray",
            ) {
                DisposableEffect(window) {
                    val listener = object : WindowFocusListener {
                        override fun windowGainedFocus(e: WindowEvent?) = Unit
                        override fun windowLostFocus(e: WindowEvent?) {
                            isTrayMenuOpen = false
                        }
                    }
                    window.addWindowFocusListener(listener)
                    window.toFront()
                    window.requestFocus()
                    onDispose { window.removeWindowFocusListener(listener) }
                }

                LumixDesktopTheme(activeTheme = uiState.activeTheme) {
                    val isConnected = uiState.vpnState is DesktopVpnState.Connected
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            // Status header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(if (isConnected) Color(0xFF4CE0A8) else MaterialTheme.colorScheme.outline),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isConnected) {
                                        uiState.selectedProfile?.name ?: "Подключено"
                                    } else {
                                        "Lumix · Отключено"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            TrayMenuItemRow(
                                icon = if (isConnected) Icons.Rounded.Shield else Icons.Rounded.PowerSettingsNew,
                                label = if (isConnected) "Отключить VPN" else "Подключить VPN",
                                highlighted = true,
                                onClick = {
                                    isTrayMenuOpen = false
                                    viewModel.toggleConnection()
                                },
                            )

                            TrayMenuItemRow(
                                icon = if (isWindowVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.OpenInNew,
                                label = if (isWindowVisible) "Свернуть в трей" else "Открыть Lumix",
                                onClick = {
                                    isTrayMenuOpen = false
                                    isWindowVisible = !isWindowVisible
                                },
                            )

                            TrayMenuItemRow(
                                icon = Icons.AutoMirrored.Rounded.Logout,
                                label = "Выход",
                                isDestructive = true,
                                onClick = {
                                    isTrayMenuOpen = false
                                    viewModel.shutdown()
                                    exitApplication()
                                },
                            )
                        }
                    }
                }
            }
        }

        // Compact mobile-proportioned window (420x820) with smooth resizing
        val windowState = rememberWindowState(
            size = DpSize(420.dp, 820.dp),
            position = WindowPosition.Aligned(Alignment.Center),
        )

        Window(
            visible = isWindowVisible,
            onCloseRequest = {
                viewModel.shutdown()
                exitApplication()
            },
            state = windowState,
            title = "Lumix",
            icon = iconPainter,
            onPreviewKeyEvent = { event ->
                if (event.type == KeyEventType.KeyDown && event.isCtrlPressed) {
                    when (event.key) {
                        Key.K -> {
                            viewModel.toggleConnection()
                            true
                        }
                        Key.P -> {
                            viewModel.pingAll()
                            true
                        }
                        Key.R -> {
                            viewModel.refreshAllSubscriptions()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
        ) {
            window.minimumSize = Dimension(380, 680)
            LumixDesktopApp(
                viewModel = viewModel,
                singBoxPath = singBoxPath,
                xrayPath = xrayPath,
            )
        }
    }
}

@Composable
private fun TrayMenuItemRow(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = when {
        highlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
        else -> Color.Transparent
    }
    val tint = when {
        isDestructive -> MaterialTheme.colorScheme.error
        highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
        )
    }
}
