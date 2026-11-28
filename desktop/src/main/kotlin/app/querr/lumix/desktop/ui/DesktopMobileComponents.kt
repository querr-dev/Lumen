package app.querr.lumix.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.querr.lumix.desktop.core.DesktopFormatters
import app.querr.lumix.desktop.model.DesktopRoutingMode
import app.querr.lumix.desktop.model.DesktopServerProfile
import app.querr.lumix.desktop.model.DesktopSubscription
import app.querr.lumix.desktop.model.DesktopTrafficStats
import app.querr.lumix.desktop.model.DesktopVpnState
import kotlinx.coroutines.delay
import java.awt.Desktop
import java.net.URI
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

enum class DesktopDockTab(
    val label: String,
    val icon: ImageVector,
    val showLabelWhenSelected: Boolean,
) {
    HOME("Главная", Icons.Rounded.Home, showLabelWhenSelected = false),
    SERVERS("Серверы", Icons.Rounded.Dns, showLabelWhenSelected = true),
    ADD("Добавить", Icons.Rounded.Add, showLabelWhenSelected = true),
    SETTINGS("Настройки", Icons.Rounded.Settings, showLabelWhenSelected = true),
}

private val DockPillShape = RoundedCornerShape(50)
private val DockSizeSpring = spring<IntSize>(
    dampingRatio = Spring.DampingRatioLowBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/**
 * Exact 1:1 port of Android's `res/drawable/ic_link_horizontal.xml`.
 */
val HorizontalLinkVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "HorizontalLink",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        val strokeBrush = SolidColor(Color.White)
        addPath(
            pathData = PathParser().parsePathString("M10.5,7.5H7.5C5.01,7.5 3,9.51 3,12C3,14.49 5.01,16.5 7.5,16.5H10.5").toNodes(),
            stroke = strokeBrush,
            strokeLineWidth = 2.1f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            pathData = PathParser().parsePathString("M13.5,7.5H16.5C18.99,7.5 21,9.51 21,12C21,14.49 18.99,16.5 16.5,16.5H13.5").toNodes(),
            stroke = strokeBrush,
            strokeLineWidth = 2.1f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            pathData = PathParser().parsePathString("M8.5,12H15.5").toNodes(),
            stroke = strokeBrush,
            strokeLineWidth = 2.1f,
            strokeLineCap = StrokeCap.Round,
        )
    }.build()
}

const val LUMIX_GITHUB_URL = "https://github.com/querr-dev/Lumix"
const val LUMIX_GITHUB_LABEL = "github.com/querr-dev/Lumix"
const val LUMIX_DONATION_URL = "https://www.donationalerts.com/r/querrka"
const val LUMIX_DONATION_LABEL = "donationalerts.com/r/querrka"

val GitHubMarkVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "GitHubMark",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(
                "M12,2C6.477,2 2,6.484 2,12.017C2,16.443 4.865,20.197 8.839,21.522C9.339,21.613 9.521,21.304 9.521,21.038C9.521,20.8 9.512,20.005 9.508,19.162C6.726,19.769 6.139,17.981 6.139,17.981C5.685,16.824 5.029,16.516 5.029,16.516C4.121,15.895 5.098,15.908 5.098,15.908C6.101,15.979 6.629,16.94 6.629,16.94C7.521,18.47 8.97,18.028 9.539,17.771C9.631,17.124 9.889,16.682 10.175,16.432C7.954,16.178 5.62,15.32 5.62,11.482C5.62,10.389 6.01,9.495 6.649,8.795C6.546,8.542 6.203,7.523 6.747,6.145C6.747,6.145 7.586,5.876 9.497,7.172C10.31,6.95 11.16,6.838 12.005,6.834C12.85,6.838 13.7,6.95 14.515,7.172C16.424,5.876 17.261,6.145 17.261,6.145C17.807,7.523 17.464,8.542 17.361,8.795C18.002,9.495 18.389,10.389 18.389,11.482C18.389,15.33 16.051,16.175 13.822,16.424C14.181,16.735 14.501,17.347 14.501,18.284C14.501,19.627 14.489,20.71 14.489,21.038C14.489,21.307 14.668,21.618 15.176,21.52C19.148,20.193 22,16.441 22,12.017C22,6.484 17.523,2 12,2Z",
            ).toNodes(),
            fill = SolidColor(Color.White),
        )
    }.build()
}

/**
 * Exact 1:1 port of Android's `res/drawable/ic_telegram.xml`.
 */
val TelegramPaperPlaneVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "TelegramPaperPlane",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(
                "M20.665,3.717L2.935,10.554C1.725,11.04 1.732,11.715 2.713,12.016L7.265,13.436L17.797,6.791C18.295,6.488 18.75,6.651 18.376,6.983L9.843,14.684H9.841L9.843,14.685L9.529,19.377C9.989,19.377 10.192,19.166 10.45,18.917L12.661,16.767L17.26,20.164C18.108,20.631 18.717,20.391 18.928,19.379L21.947,5.151C22.256,3.912 21.474,3.351 20.665,3.717Z",
            ).toNodes(),
            fill = SolidColor(Color.White),
        )
    }.build()
}

fun openExternalUrlOnWindows(url: String) {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return
    val openedViaDesktop = runCatching {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(trimmed))
            true
        } else {
            false
        }
    }.getOrDefault(false)
    if (!openedViaDesktop) {
        runCatching {
            ProcessBuilder("cmd", "/c", "start", "", trimmed).start()
        }
    }
}

private fun isTelegramSupportUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.trim().lowercase()
    if (lower.startsWith("tg://")) return true
    val host = runCatching { URI(lower).host }.getOrNull().orEmpty()
    return host == "t.me" ||
        host.endsWith(".t.me") ||
        host == "telegram.me" ||
        host.endsWith(".telegram.me")
}

private class ExpressiveMorphFlowerShape(
    private val progressProvider: () -> Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val progress = progressProvider().coerceIn(0f, 1f)
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = minOf(cx, cy)
        val path = Path()
        val steps = 120
        val twoPi = (2.0 * PI).toFloat()

        for (i in 0..steps) {
            val theta = (i.toFloat() / steps.toFloat()) * twoPi
            val cosT = cos(theta)
            val sinT = sin(theta)

            val n = 3.6f
            val rSquircle = (abs(cosT).pow(n) + abs(sinT).pow(n)).pow(-1f / n) * 0.90f

            val petalWave = sin(5f * theta)
            val rFlower = 0.87f + 0.13f * (petalWave * petalWave)

            val r = (rSquircle + (rFlower - rSquircle) * progress) * radius
            val x = cx + r * cosT
            val y = cy + r * sinT
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

@Composable
fun DesktopBottomNavigation(
    selectedTab: DesktopDockTab,
    onTabSelected: (DesktopDockTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LumixDesktopStyle.isExpressive) {
        DesktopFloatingDockIsland(
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            modifier = modifier,
        )
    } else {
        NavigationBar(
            modifier = modifier,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 0.dp,
        ) {
            DesktopDockTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                NavigationBarItem(
                    selected = isSelected,
                    onClick = { if (!isSelected) onTabSelected(tab) },
                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                )
            }
        }
    }
}

@Composable
fun DesktopFloatingDockIsland(
    selectedTab: DesktopDockTab,
    onTabSelected: (DesktopDockTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = DockPillShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .animateContentSize(animationSpec = DockSizeSpring),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesktopDockTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    DesktopDockTabItem(
                        tab = tab,
                        isSelected = isSelected,
                        onClick = { if (!isSelected) onTabSelected(tab) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopDockTabItem(
    tab: DesktopDockTab,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
    )
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .clip(DockPillShape)
            .background(containerColor)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .animateContentSize(animationSpec = DockSizeSpring)
            .padding(horizontal = 15.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = contentColor,
            modifier = Modifier.size(21.dp),
        )
        AnimatedVisibility(
            visible = isSelected && tab.showLabelWhenSelected,
            enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                expandHorizontally(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                shrinkHorizontally(spring(stiffness = Spring.StiffnessMedium)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun DesktopConnectionHero(
    vpnState: DesktopVpnState,
    trafficStats: DesktopTrafficStats,
    hasSelectedProfile: Boolean,
    onToggleClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = LumixDesktopStyle.isExpressive
    val isMonetActive = LumixDesktopStyle.isMonetActive
    val isConnected = vpnState is DesktopVpnState.Connected
    val isBusy = vpnState is DesktopVpnState.Connecting

    val cardStartColor by animateColorAsState(
        targetValue = when (vpnState) {
            is DesktopVpnState.Connected -> MaterialTheme.colorScheme.primaryContainer
            is DesktopVpnState.Connecting -> MaterialTheme.colorScheme.secondaryContainer
            is DesktopVpnState.Error -> MaterialTheme.colorScheme.errorContainer
            DesktopVpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    )
    val cardEndColor by animateColorAsState(
        targetValue = when (vpnState) {
            is DesktopVpnState.Connected -> if (isMonetActive) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer
            }
            is DesktopVpnState.Connecting -> MaterialTheme.colorScheme.secondaryContainer
            is DesktopVpnState.Error -> MaterialTheme.colorScheme.errorContainer
            DesktopVpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    )
    val cardContentColor by animateColorAsState(
        targetValue = when (vpnState) {
            is DesktopVpnState.Connected -> MaterialTheme.colorScheme.onPrimaryContainer
            is DesktopVpnState.Connecting -> MaterialTheme.colorScheme.onSecondaryContainer
            is DesktopVpnState.Error -> MaterialTheme.colorScheme.onErrorContainer
            DesktopVpnState.Disconnected -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    )
    val btnStartColor by animateColorAsState(
        targetValue = when (vpnState) {
            is DesktopVpnState.Connected -> MaterialTheme.colorScheme.primary
            is DesktopVpnState.Connecting -> MaterialTheme.colorScheme.secondary
            is DesktopVpnState.Error -> MaterialTheme.colorScheme.error
            DesktopVpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    )
    val btnMidColor by animateColorAsState(
        targetValue = when (vpnState) {
            is DesktopVpnState.Connected -> if (isMonetActive) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.primary
            }
            is DesktopVpnState.Connecting -> MaterialTheme.colorScheme.secondary
            is DesktopVpnState.Error -> MaterialTheme.colorScheme.error
            DesktopVpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    )
    val btnEndColor by animateColorAsState(
        targetValue = when (vpnState) {
            is DesktopVpnState.Connected -> if (isMonetActive) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.primary
            }
            is DesktopVpnState.Connecting -> MaterialTheme.colorScheme.secondary
            is DesktopVpnState.Error -> MaterialTheme.colorScheme.error
            DesktopVpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    )
    val buttonIconColor by animateColorAsState(
        targetValue = when (vpnState) {
            is DesktopVpnState.Connected -> MaterialTheme.colorScheme.onPrimary
            is DesktopVpnState.Connecting -> MaterialTheme.colorScheme.onSecondary
            is DesktopVpnState.Error -> MaterialTheme.colorScheme.onError
            DesktopVpnState.Disconnected -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    )

    val cardBrush = Brush.linearGradient(colors = listOf(cardStartColor, cardEndColor))
    val buttonBrush = Brush.linearGradient(colors = listOf(btnStartColor, btnMidColor, btnEndColor))

    val morphProgressState = animateFloatAsState(
        targetValue = if (isConnected) 1f else if (isBusy) 0.5f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
    )
    val infiniteTransition = rememberInfiniteTransition()
    val busyRotationState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
    )
    val breatheScaleState = infiniteTransition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    )

    val buttonShape = remember { ExpressiveMorphFlowerShape { morphProgressState.value } }
    val cardCorner = if (isExpressive) 28.dp else 12.dp

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = DockSizeSpring),
        shape = RoundedCornerShape(cardCorner),
        color = Color.Transparent,
        contentColor = cardContentColor,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBrush)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isExpressive) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(78.dp)
                        .graphicsLayer {
                            val scale = if (isConnected || isBusy) breatheScaleState.value else 1f
                            scaleX = scale
                            scaleY = scale
                            rotationZ = if (isBusy) busyRotationState.value else if (isConnected) 0f else 45f
                            shape = buttonShape
                            clip = true
                        }
                        .background(buttonBrush)
                        .clickable(enabled = !isBusy, onClick = onToggleClick),
                ) {
                    Box(
                        modifier = Modifier.graphicsLayer {
                            rotationZ = if (isBusy) -busyRotationState.value else if (isConnected) 0f else -45f
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(30.dp), color = buttonIconColor, strokeWidth = 3.dp)
                        } else {
                            Icon(
                                imageVector = if (isConnected) Icons.Rounded.Shield else Icons.Rounded.PowerSettingsNew,
                                contentDescription = if (isConnected) "Отключить VPN" else "Подключить VPN",
                                tint = buttonIconColor,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(buttonBrush)
                        .clickable(enabled = !isBusy, onClick = onToggleClick),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), color = buttonIconColor, strokeWidth = 2.5.dp)
                    } else {
                        Icon(
                            imageVector = if (isConnected) Icons.Rounded.Shield else Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (isConnected) "Отключить VPN" else "Подключить VPN",
                            tint = buttonIconColor,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = when (vpnState) {
                            is DesktopVpnState.Connected -> "Подключено"
                            is DesktopVpnState.Connecting -> "Подключение…"
                            is DesktopVpnState.Error -> "Ошибка"
                            DesktopVpnState.Disconnected -> if (hasSelectedProfile) "Отключено" else "Выберите узел"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (isConnected) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "↓ ${DesktopFormatters.formatSpeed(trafficStats.downloadSpeedBps)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = cardContentColor.copy(alpha = 0.85f),
                            )
                            Text(
                                text = "↑ ${DesktopFormatters.formatSpeed(trafficStats.uploadSpeedBps)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = cardContentColor.copy(alpha = 0.75f),
                            )
                        }
                    }
                }

                if (isExpressive) {
                    DesktopWavyTrafficIndicator(
                        isConnected = isConnected,
                        isBusy = isBusy,
                        totalSpeedBps = trafficStats.downloadSpeedBps + trafficStats.uploadSpeedBps,
                        activeColor = MaterialTheme.colorScheme.primary,
                        idleColor = cardContentColor.copy(alpha = 0.30f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (isConnected || isBusy) MaterialTheme.colorScheme.primary
                                else cardContentColor.copy(alpha = 0.25f),
                            ),
                    )
                }

                if (vpnState is DesktopVpnState.Connected) {
                    DesktopRollingSessionTimer(
                        connectedSinceMillis = vpnState.connectedSinceMs,
                        color = cardContentColor,
                    )
                } else {
                    Text(
                        text = when (vpnState) {
                            is DesktopVpnState.Error -> vpnState.message
                            is DesktopVpnState.Connecting -> "Установка защищённого туннеля…"
                            else -> "Нажмите кнопку слева для подключения"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (vpnState is DesktopVpnState.Error) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            cardContentColor.copy(alpha = 0.72f)
                        },
                        maxLines = if (vpnState is DesktopVpnState.Error) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopRollingSessionTimer(
    connectedSinceMillis: Long,
    color: Color,
) {
    var elapsedMillis by remember(connectedSinceMillis) {
        mutableLongStateOf((System.currentTimeMillis() - connectedSinceMillis).coerceAtLeast(0L))
    }
    LaunchedEffect(connectedSinceMillis) {
        while (true) {
            elapsedMillis = (System.currentTimeMillis() - connectedSinceMillis).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    val formatted = DesktopFormatters.formatDuration(elapsedMillis)
    val style = MaterialTheme.typography.headlineSmall.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        formatted.forEach { ch ->
            if (ch == ':') {
                Text(text = ":", style = style, color = color.copy(alpha = 0.7f))
            } else {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        (slideInVertically(tween(220)) { h -> h / 2 } + fadeIn(tween(200))) togetherWith
                            (slideOutVertically(tween(220)) { h -> -h / 2 } + fadeOut(tween(180)))
                    },
                ) { digit ->
                    Text(text = digit.toString(), style = style, color = color)
                }
            }
        }
    }
}

@Composable
private fun DesktopWavyTrafficIndicator(
    isConnected: Boolean,
    isBusy: Boolean,
    totalSpeedBps: Long,
    activeColor: Color,
    idleColor: Color,
    modifier: Modifier = Modifier,
) {
    val isActive = isConnected || isBusy
    val phaseState = if (isActive) {
        val infiniteTransition = rememberInfiniteTransition()
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val targetAmplitude = when {
        isConnected -> {
            if (totalSpeedBps <= 1024L) 0.78f
            else (0.78f + (ln(totalSpeedBps.toDouble() / 1024.0).toFloat() / 32f)).coerceIn(0.78f, 1.0f)
        }
        isBusy -> 0.72f
        else -> 0f
    }

    val amplitudeState = animateFloatAsState(
        targetValue = targetAmplitude,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
    )
    val lineColorState = animateColorAsState(
        targetValue = if (isActive) activeColor else idleColor,
        animationSpec = tween(320),
    )

    Box(
        modifier = modifier.drawWithCache {
            val wavePath = Path()
            val stroke = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val steps = 72
            val waveCount = 5.5f
            val twoPi = (2.0 * PI).toFloat()

            onDrawBehind {
                val width = size.width
                val centerY = size.height / 2f
                val amp = amplitudeState.value
                val maxAmpPx = (size.height * 0.38f) * amp
                val currentPhase = phaseState.value

                wavePath.reset()
                if (amp < 0.005f) {
                    wavePath.moveTo(0f, centerY)
                    wavePath.lineTo(width, centerY)
                } else {
                    for (i in 0..steps) {
                        val fraction = i.toFloat() / steps.toFloat()
                        val x = fraction * width
                        val edgeTaper = when {
                            fraction < 0.08f -> fraction / 0.08f
                            fraction > 0.92f -> (1f - fraction) / 0.08f
                            else -> 1f
                        }
                        val y = centerY + sin(fraction * waveCount * twoPi - currentPhase) * maxAmpPx * edgeTaper
                        if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                    }
                }
                drawPath(path = wavePath, color = lineColorState.value, style = stroke)
            }
        },
    )
}

/**
 * 1:1 port of Android's `SubscriptionSummaryCard` (`DashboardComponents.kt`):
 * - Left tonal button: horizontal link icon opening subscription web page (`webPageUrl` or `url`)
 * - Center: subscription name + expiration date (`До: ...`, error color when expired)
 * - Right: Refresh icon button, optional Delete icon button (on Servers sub tab), and Support / Telegram tonal button (`supportUrl`)
 * - Centered 78%-width rounded traffic progress bar + `used / total` (or `Безлимит`)
 * - Subscription `description` (`announce`) displayed directly below the traffic row
 */
@Composable
fun DesktopSubscriptionSummaryCard(
    subscription: DesktopSubscription,
    isRefreshing: Boolean,
    onRefresh: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val userInfo = subscription.userInfo
    val infoUrl = subscription.webPageUrl?.takeIf { it.isNotBlank() } ?: subscription.url
    val supportUrl = subscription.supportUrl?.takeIf { it.isNotBlank() }
    val isTelegramSupport = remember(supportUrl) { isTelegramSupportUrl(supportUrl) }
    val cardCorner = if (LumixDesktopStyle.isExpressive) 24.dp else 12.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cardCorner),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = { openExternalUrlOnWindows(infoUrl) },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) {
                    Icon(
                        imageVector = HorizontalLinkVector,
                        contentDescription = "Открыть страницу подписки",
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = subscription.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "До: ${DesktopFormatters.formatExpireDate(userInfo?.expireTimestampSec)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (userInfo?.isExpired() == true) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (onRefresh != null) {
                        IconButton(
                            onClick = onRefresh,
                            enabled = !isRefreshing,
                            modifier = Modifier.size(36.dp),
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Обновить подписку",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Удалить подписку",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    if (supportUrl != null) {
                        FilledTonalIconButton(
                            onClick = { openExternalUrlOnWindows(supportUrl) },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        ) {
                            Icon(
                                imageVector = if (isTelegramSupport) TelegramPaperPlaneVector else HorizontalLinkVector,
                                contentDescription = "Поддержка",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            if (userInfo != null) {
                Spacer(modifier = Modifier.height(12.dp))
                val progress = if (userInfo.isUnlimited) 0f else userInfo.usageFraction

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    strokeCap = StrokeCap.Round,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (userInfo.isUnlimited) {
                        "${DesktopFormatters.formatBytes(userInfo.usedBytes)} / Безлимит"
                    } else {
                        "${DesktopFormatters.formatBytes(userInfo.usedBytes)} / ${DesktopFormatters.formatBytes(userInfo.totalBytes)}"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            val desc = subscription.description?.takeIf { it.isNotBlank() }
            if (desc != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

/**
 * 1:1 port of Android's `SelectedServerCard` (`DashboardComponents.kt`).
 */
@Composable
fun DesktopSelectedServerCard(
    profile: DesktopServerProfile?,
    isAutoSelect: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val corner = if (LumixDesktopStyle.isExpressive) 24.dp else 12.dp
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(corner),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (profile?.countryFlag != null) {
                    Text(profile.countryFlag, style = MaterialTheme.typography.titleLarge)
                } else {
                    Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        profile != null && isAutoSelect -> "Авто · ${profile.name}"
                        profile != null -> profile.name
                        isAutoSelect -> "Автовыбор лучшего сервера"
                        else -> "Нет выбранного сервера"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = profile?.protocolBadge ?: "Нажмите, чтобы добавить подписку или ключ",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (profile != null) {
                Spacer(modifier = Modifier.width(10.dp))
                DesktopLatencyBadge(latencyMs = profile.latencyMs)
            }

            Spacer(modifier = Modifier.width(6.dp))

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Выбрать сервер",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 1:1 port of Android's `RoutingModeSelector` (`DashboardComponents.kt`):
 * Includes `"Маршрутизация"` caption and clean `icon = {}` segmented pills.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesktopRoutingModeSelector(
    selectedMode: DesktopRoutingMode,
    onModeSelected: (DesktopRoutingMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modes = DesktopRoutingMode.entries
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Маршрутизация",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = selectedMode == mode,
                    onClick = { onModeSelected(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    icon = {},
                ) {
                    Text(
                        text = mode.shortTitle,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 1:1 port of Android's `LatencyBadge` (`42 мс`, `Таймаут`, `—`).
 */
@Composable
fun DesktopLatencyBadge(
    latencyMs: Int?,
    modifier: Modifier = Modifier,
) {
    val extended = LumixDesktopStyle.extendedColors
    val (text, color) = when {
        latencyMs == null -> "—" to MaterialTheme.colorScheme.onSurfaceVariant
        latencyMs < 0 -> "Таймаут" to extended.latencyPoor
        latencyMs <= 120 -> "$latencyMs мс" to extended.latencyGood
        latencyMs <= 280 -> "$latencyMs мс" to extended.latencyMedium
        else -> "$latencyMs мс" to extended.latencyPoor
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.12f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
