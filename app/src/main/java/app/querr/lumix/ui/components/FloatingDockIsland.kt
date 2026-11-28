package app.querr.lumix.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.querr.lumix.ui.theme.LumixTheme

enum class DockTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val showLabelWhenSelected: Boolean,
) {
    HOME(
        route = "dashboard",
        label = "Главная",
        icon = Icons.Rounded.Home,
        showLabelWhenSelected = false, // Clean icon-only pill for Home
    ),
    SERVERS(
        route = "servers",
        label = "Серверы",
        icon = Icons.Rounded.Dns,
        showLabelWhenSelected = true,
    ),
    ADD(
        route = "add",
        label = "Добавить",
        icon = Icons.Rounded.Add,
        showLabelWhenSelected = true,
    ),
    SETTINGS(
        route = "settings",
        label = "Настройки",
        icon = Icons.Rounded.Settings,
        showLabelWhenSelected = true,
    ),
}

private val DockPillShape = RoundedCornerShape(50)
private val DockSizeSpring = spring<androidx.compose.ui.unit.IntSize>(
    dampingRatio = Spring.DampingRatioLowBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/**
 * Adaptive bottom navigation:
 * - Material You Expressive -> Floating Dock Island with expanding capsule pills (icon-only Home)
 * - Classic Strict theme -> Standard Material 3 NavigationBar
 */
@Composable
fun LumixBottomNavigation(
    selectedTab: DockTab,
    onTabSelected: (DockTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LumixTheme.isExpressive) {
        FloatingDockIsland(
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
            DockTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                NavigationBarItem(
                    selected = isSelected,
                    onClick = { if (!isSelected) onTabSelected(tab) },
                    icon = {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    },
                )
            }
        }
    }
}

/**
 * Material 3 Expressive Floating Dock Island positioned at the bottom of the screen.
 * Tab order strictly: Home -> Servers -> Add -> Settings.
 */
@Composable
fun FloatingDockIsland(
    selectedTab: DockTab,
    onTabSelected: (DockTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = DockPillShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 4.dp,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            ),
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .animateContentSize(animationSpec = DockSizeSpring),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DockTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    DockTabItem(
                        tab = tab,
                        isSelected = isSelected,
                        onClick = {
                            if (!isSelected) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTabSelected(tab)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DockTabItem(
    tab: DockTab,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "dockContainerColor_${tab.name}",
    )

    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "dockContentColor_${tab.name}",
    )

    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .clip(DockPillShape)
            .background(containerColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .animateContentSize(animationSpec = DockSizeSpring)
            .padding(
                horizontal = if (isSelected && tab.showLabelWhenSelected) 16.dp else 16.dp,
                vertical = 11.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )

        AnimatedVisibility(
            visible = isSelected && tab.showLabelWhenSelected,
            enter = fadeIn(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            ) + expandHorizontally(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
            exit = fadeOut(
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            ) + shrinkHorizontally(
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(8.dp))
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
