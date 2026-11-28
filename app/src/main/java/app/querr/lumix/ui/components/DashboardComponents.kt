package app.querr.lumix.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import app.querr.lumix.R
import app.querr.lumix.core.common.Formatters
import app.querr.lumix.domain.model.RoutingMode
import app.querr.lumix.domain.model.ServerProfile
import app.querr.lumix.domain.model.Subscription
import app.querr.lumix.domain.model.TrafficStats
import app.querr.lumix.domain.model.VpnState
import app.querr.lumix.ui.theme.LumixTheme
import app.querr.lumix.ui.theme.tabular
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.sin

private class MorphPolygonShape(
    private val morph: Morph,
    private val progressProvider: () -> Float,
) : Shape {
    private val androidPath = android.graphics.Path()
    private val matrix = Matrix()

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        androidPath.reset()
        morph.toPath(progressProvider(), androidPath)
        matrix.reset()
        matrix.postScale(size.width / 2f, size.height / 2f)
        matrix.postTranslate(size.width / 2f, size.height / 2f)
        androidPath.transform(matrix)
        return Outline.Generic(androidPath.asComposePath())
    }
}

private val ExpressiveSizeSpring = spring<androidx.compose.ui.unit.IntSize>(
    dampingRatio = Spring.DampingRatioLowBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/**
 * Material 3 Expressive compact connection capsule card (`28.dp`):
 * - Left: organic `RoundedPolygon` -> multi-petal flower `Morph` toggle button with haptics & rotation
 * - Right: status, compact live speed (`↓` / `↑`), flowing `Canvas` wave, and rolling-digit timer
 *
 * Animations and timer ticks are strictly isolated inside this composable so sibling cards
 * and the server list never recompose on timer or wave frames.
 */
@Composable
fun LumixConnectionHero(
    vpnState: VpnState,
    trafficStats: TrafficStats,
    hasSelectedProfile: Boolean,
    onToggleClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val isExpressive = LumixTheme.isExpressive
    val isMonetActive = LumixTheme.isMonetActive
    val isConnected = vpnState is VpnState.Connected
    val isBusy = vpnState is VpnState.Connecting || vpnState is VpnState.Disconnecting

    val cardStartColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> MaterialTheme.colorScheme.primaryContainer
            is VpnState.Connecting, is VpnState.Disconnecting -> MaterialTheme.colorScheme.secondaryContainer
            is VpnState.Error -> MaterialTheme.colorScheme.errorContainer
            is VpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "expressiveCardStartColor",
    )

    val cardEndColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> if (isMonetActive) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer
            }
            is VpnState.Connecting, is VpnState.Disconnecting -> MaterialTheme.colorScheme.secondaryContainer
            is VpnState.Error -> MaterialTheme.colorScheme.errorContainer
            is VpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "expressiveCardEndColor",
    )

    val cardContentColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> MaterialTheme.colorScheme.onPrimaryContainer
            is VpnState.Connecting, is VpnState.Disconnecting -> MaterialTheme.colorScheme.onSecondaryContainer
            is VpnState.Error -> MaterialTheme.colorScheme.onErrorContainer
            is VpnState.Disconnected -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "expressiveCardContentColor",
    )

    val btnStartColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> MaterialTheme.colorScheme.primary
            is VpnState.Connecting, is VpnState.Disconnecting -> MaterialTheme.colorScheme.secondary
            is VpnState.Error -> MaterialTheme.colorScheme.error
            is VpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "expressiveBtnStartColor",
    )

    val btnMidColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> if (isMonetActive) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.primary
            }
            is VpnState.Connecting, is VpnState.Disconnecting -> MaterialTheme.colorScheme.secondary
            is VpnState.Error -> MaterialTheme.colorScheme.error
            is VpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "expressiveBtnMidColor",
    )

    val btnEndColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> if (isMonetActive) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.primary
            }
            is VpnState.Connecting, is VpnState.Disconnecting -> MaterialTheme.colorScheme.secondary
            is VpnState.Error -> MaterialTheme.colorScheme.error
            is VpnState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "expressiveBtnEndColor",
    )

    val buttonIconColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> MaterialTheme.colorScheme.onPrimary
            is VpnState.Connecting, is VpnState.Disconnecting -> MaterialTheme.colorScheme.onSecondary
            is VpnState.Error -> MaterialTheme.colorScheme.onError
            is VpnState.Disconnected -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "expressiveButtonIconColor",
    )

    val cardBrush = Brush.linearGradient(colors = listOf(cardStartColor, cardEndColor))
    val buttonBrush = Brush.linearGradient(colors = listOf(btnStartColor, btnMidColor, btnEndColor))

    // Pre-allocated organic polygons & Morph for Material 3 Expressive shape transition
    val morph = remember {
        val squircle = RoundedPolygon(
            numVertices = 4,
            rounding = CornerRounding(radius = 0.34f, smoothing = 0.6f),
        )
        val flower = RoundedPolygon.star(
            numVerticesPerRadius = 10,
            innerRadius = 0.84f,
            rounding = CornerRounding(radius = 0.35f),
        )
        Morph(start = squircle, end = flower)
    }

    val morphProgressState = animateFloatAsState(
        targetValue = if (isConnected) 1f else if (isBusy) 0.5f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "morphProgress",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "expressiveMotion")
    val busyRotationState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "busyRotation",
    )
    val breatheScaleState = infiniteTransition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breatheScale",
    )

    // Single remembered Shape instance — reads progress lazily in draw/outline phase (0 recompositions)
    val buttonShape = remember(morph) {
        MorphPolygonShape(morph) { morphProgressState.value }
    }

    val cardCorner = if (isExpressive) 28.dp else 12.dp

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = ExpressiveSizeSpring),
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
                // Expressive Morphing Toggle Button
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
                        .clickable(enabled = !isBusy) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleClick()
                        },
                ) {
                    Box(
                        modifier = Modifier.graphicsLayer {
                            rotationZ = if (isBusy) -busyRotationState.value else if (isConnected) 0f else -45f
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(30.dp),
                                color = buttonIconColor,
                                strokeWidth = 3.dp,
                            )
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
                // Classic strict toggle button (12.dp rounded square, no morph/breathing)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(buttonBrush)
                        .clickable(enabled = !isBusy) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleClick()
                        },
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = buttonIconColor,
                            strokeWidth = 2.5.dp,
                        )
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

            // Right: Status + Speed + Live Wave + Rolling Timer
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
                            is VpnState.Connected -> "Подключено"
                            is VpnState.Connecting -> "Подключение…"
                            is VpnState.Disconnecting -> "Отключение…"
                            is VpnState.Error -> "Ошибка"
                            is VpnState.Disconnected -> if (hasSelectedProfile) "Отключено" else "Выберите узел"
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
                                text = "↓ ${Formatters.formatSpeed(trafficStats.downloadSpeedBps)}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = cardContentColor.copy(alpha = 0.85f),
                            )
                            Text(
                                text = "↑ ${Formatters.formatSpeed(trafficStats.uploadSpeedBps)}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = cardContentColor.copy(alpha = 0.75f),
                            )
                        }
                    }
                }

                // Expressive wavy line vs Classic strict straight line
                if (isExpressive) {
                    WavyTrafficIndicator(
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
                                if (isConnected || isBusy) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    cardContentColor.copy(alpha = 0.25f)
                                },
                            ),
                    )
                }

                // Isolated rolling-digit session timer or contextual hint
                if (vpnState is VpnState.Connected) {
                    IsolatedSessionTimer(
                        connectedSinceMillis = vpnState.connectedSinceMillis,
                        color = cardContentColor,
                    )
                } else {
                    Text(
                        text = when (vpnState) {
                            is VpnState.Error -> vpnState.message
                            is VpnState.Connecting -> "Установка защищённого туннеля…"
                            is VpnState.Disconnecting -> "Завершение сессии…"
                            else -> "Нажмите кнопку слева для подключения"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (vpnState is VpnState.Error) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            cardContentColor.copy(alpha = 0.72f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Isolated 1-second session timer with per-character vertical rolling digit transitions.
 */
@Composable
private fun IsolatedSessionTimer(
    connectedSinceMillis: Long,
    color: Color,
) {
    var elapsedMillis by remember(connectedSinceMillis) {
        mutableLongStateOf((System.currentTimeMillis() - connectedSinceMillis).coerceAtLeast(0L))
    }

    LaunchedEffect(connectedSinceMillis) {
        while (true) {
            elapsedMillis = (System.currentTimeMillis() - connectedSinceMillis).coerceAtLeast(0L)
            delay(1_000L)
        }
    }

    val formatted = Formatters.formatDuration(elapsedMillis)
    val style = MaterialTheme.typography.headlineSmall.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
    ).tabular()

    Row(verticalAlignment = Alignment.CenterVertically) {
        formatted.forEachIndexed { index, ch ->
            if (ch == ':') {
                Text(
                    text = ":",
                    style = style,
                    color = color.copy(alpha = 0.7f),
                )
            } else {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        (slideInVertically(animationSpec = tween(220)) { height -> height / 2 } +
                            fadeIn(animationSpec = tween(200))) togetherWith
                            (slideOutVertically(animationSpec = tween(220)) { height -> -height / 2 } +
                                fadeOut(animationSpec = tween(180)))
                    },
                    label = "timerDigit_$index",
                ) { digit ->
                    Text(
                        text = digit.toString(),
                        style = style,
                        color = color,
                    )
                }
            }
        }
    }
}

/**
 * Zero-allocation, draw-phase-only sine-wave indicator (`Modifier.drawWithCache`).
 * - Clearly readable expressive wave crests (`waveCount = 5.5f`).
 * - Disconnected: completely static, motionless wavy line (no animation, no phase shift, no breathing).
 * - Connected / Busy: smoothly flowing wave reacting softly to live traffic speed.
 */
@Composable
private fun WavyTrafficIndicator(
    isConnected: Boolean,
    isBusy: Boolean,
    totalSpeedBps: Long,
    activeColor: Color,
    idleColor: Color,
    modifier: Modifier = Modifier,
) {
    val isActive = isConnected || isBusy

    // Only run the infinite phase animation while connected or connecting;
    // when disconnected, phase stays completely frozen (0f) with zero CPU/GPU wakeups.
    val phaseState = if (isActive) {
        val infiniteTransition = rememberInfiniteTransition(label = "waveTransition")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "wavePhase",
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    }

    val targetAmplitude = when {
        isConnected -> {
            if (totalSpeedBps <= 1024L) {
                0.78f
            } else {
                (0.78f + (ln(totalSpeedBps.toDouble() / 1024.0).toFloat() / 32f)).coerceIn(0.78f, 1.0f)
            }
        }
        isBusy -> 0.72f
        else -> 0f // Straight motionless line when disconnected
    }

    val amplitudeState = animateFloatAsState(
        targetValue = targetAmplitude,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "waveAmplitude",
    )

    val lineColorState = animateColorAsState(
        targetValue = if (isActive) activeColor else idleColor,
        animationSpec = tween(durationMillis = 320),
        label = "waveColor",
    )

    Box(
        modifier = modifier.drawWithCache {
            val wavePath = Path()
            val stroke = Stroke(
                width = 7f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )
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
                        if (i == 0) {
                            wavePath.moveTo(x, y)
                        } else {
                            wavePath.lineTo(x, y)
                        }
                    }
                }

                drawPath(
                    path = wavePath,
                    color = lineColorState.value,
                    style = stroke,
                )
            }
        },
    )
}

/**
 * Interactive server selector card (24.dp rounded M3 surface) opening the Profiles sheet.
 */
@Composable
fun SelectedServerCard(
    profile: ServerProfile?,
    onClick: () -> Unit,
    isAutoSelect: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val corner = if (LumixTheme.isExpressive) 24.dp else 12.dp
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(corner),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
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
                    Text(
                        text = profile.countryFlag,
                        style = MaterialTheme.typography.titleLarge,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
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
                LatencyBadge(latencyMs = profile.latencyMs)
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
 * Compact real-time Download/Upload speed & session traffic card using `surfaceContainerLow`.
 */
@Composable
fun RealtimeStatsCard(
    stats: TrafficStats,
    modifier: Modifier = Modifier,
) {
    val cardCorner = if (LumixTheme.isExpressive) 24.dp else 12.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cardCorner),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatColumn(
                label = "Загрузка",
                speed = Formatters.formatSpeed(stats.downloadSpeedBps),
                total = Formatters.formatBytes(stats.sessionDownloadBytes),
                icon = Icons.Rounded.ArrowDownward,
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )

            Box(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .width(1.dp)
                    .height(36.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            )

            StatColumn(
                label = "Отдача",
                speed = Formatters.formatSpeed(stats.uploadSpeedBps),
                total = Formatters.formatBytes(stats.sessionUploadBytes),
                icon = Icons.Rounded.ArrowUpward,
                accentColor = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatColumn(
    label: String,
    speed: String,
    total: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = speed,
            style = MaterialTheme.typography.titleMedium.tabular(),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = total,
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Material 3 SingleChoiceSegmentedButtonRow for quick routing mode switching on Dashboard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutingModeSelector(
    selectedMode: RoutingMode,
    onModeSelected: (RoutingMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modes = RoutingMode.entries
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Маршрутизация",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth(),
        ) {
            modes.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = mode == selectedMode,
                    onClick = { onModeSelected(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    icon = {},
                ) {
                    Text(
                        text = when (mode) {
                            RoutingMode.ALL_TRAFFIC -> "Весь трафик"
                            RoutingMode.BYPASS_RU_AND_LAN -> "РФ"
                            RoutingMode.PER_APP -> "Приложения"
                        },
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
 * Subscription info card with:
 * - Left button: horizontal link icon opening subscription web/info URL in browser
 * - Right button: Telegram icon (for t.me / telegram.me) or horizontal link icon for support URL
 * - Centered, shorter traffic progress bar (GB)
 * - Subscription description displayed directly below the GB traffic row
 */
@Composable
fun SubscriptionSummaryCard(
    subscription: Subscription,
    isRefreshing: Boolean,
    onRefresh: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val userInfo = subscription.userInfo
    val infoUrl = subscription.webPageUrl?.takeIf { it.isNotBlank() } ?: subscription.url
    val supportUrl = subscription.supportUrl?.takeIf { it.isNotBlank() }
    val isTelegramSupport = remember(supportUrl) { isTelegramUrl(supportUrl) }

    val cardCorner = if (LumixTheme.isExpressive) 24.dp else 12.dp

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
                    onClick = { openExternalUrl(context, infoUrl) },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_link_horizontal),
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
                        text = "До: ${Formatters.formatExpireDate(userInfo?.expireTimestampSec)}",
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
                            onClick = { openExternalUrl(context, supportUrl) },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        ) {
                            Icon(
                                painter = painterResource(
                                    id = if (isTelegramSupport) R.drawable.ic_telegram else R.drawable.ic_link_horizontal,
                                ),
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
                        "${Formatters.formatBytes(userInfo.usedBytes)} / Безлимит"
                    } else {
                        "${Formatters.formatBytes(userInfo.usedBytes)} / ${Formatters.formatBytes(userInfo.totalBytes)}"
                    },
                    style = MaterialTheme.typography.labelSmall.tabular(),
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

private fun isTelegramUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.trim().lowercase()
    val host = runCatching { Uri.parse(lower).host }.getOrNull().orEmpty()
    return host == "t.me" ||
        host.endsWith(".t.me") ||
        host == "telegram.me" ||
        host.endsWith(".telegram.me") ||
        lower.startsWith("tg://")
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

/**
 * Color-coded latency badge (`42 мс`, `Таймаут`, `—`).
 */
@Composable
fun LatencyBadge(
    latencyMs: Int?,
    modifier: Modifier = Modifier,
) {
    val extended = LumixTheme.extendedColors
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
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
