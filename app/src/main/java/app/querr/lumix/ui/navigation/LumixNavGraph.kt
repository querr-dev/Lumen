package app.querr.lumix.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.querr.lumix.ui.components.DockTab
import app.querr.lumix.ui.components.LumixBottomNavigation
import app.querr.lumix.ui.screens.dashboard.DashboardScreen
import app.querr.lumix.ui.screens.dashboard.DashboardViewModel
import app.querr.lumix.ui.screens.profiles.AddConnectionScreen
import app.querr.lumix.ui.screens.profiles.ServersScreen
import app.querr.lumix.ui.screens.scanner.QrScannerScreen
import app.querr.lumix.ui.screens.settings.SettingsScreen
import app.querr.lumix.ui.screens.settings.SplitTunnelingScreen
import app.querr.lumix.ui.screens.themes.ThemeEditorScreen
import app.querr.lumix.ui.screens.themes.ThemeSettingsScreen
import app.querr.lumix.ui.screens.themes.ThemeViewModel

private object Routes {
    const val SPLIT_TUNNELING = "split_tunneling"
    const val QR_SCANNER = "qr_scanner"
    const val THEMES = "themes"
    const val THEME_EDITOR = "theme_editor"
    const val ARG_THEME_ID = "themeId"
    const val KEY_QR_RESULT = "qr_scan_result"
}

@Composable
fun LumixNavGraph(
    initialDeepLinkUri: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
    autoConnectRequested: Boolean = false,
    onAutoConnectConsumed: () -> Unit = {},
) {
    val navController = rememberNavController()
    val sharedDashboardViewModel: DashboardViewModel = hiltViewModel()
    val sharedThemeViewModel: ThemeViewModel = hiltViewModel()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentDockTab = DockTab.entries.firstOrNull { it.route == currentRoute }

    fun navigateToDockTab(tab: DockTab) {
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = DockTab.HOME.route,
            enterTransition = {
                fadeIn(animationSpec = tween(220)) + scaleIn(
                    initialScale = 0.97f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            },
            exitTransition = {
                fadeOut(animationSpec = tween(160))
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(220)) + scaleIn(
                    initialScale = 0.97f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            },
            popExitTransition = {
                fadeOut(animationSpec = tween(160))
            },
        ) {
            composable(DockTab.HOME.route) { entry ->
                val qrResult by entry.savedStateHandle
                    .getStateFlow<String?>(Routes.KEY_QR_RESULT, null)
                    .collectAsStateWithLifecycle()

                val effectivePayload = qrResult ?: initialDeepLinkUri

                DashboardScreen(
                    viewModel = sharedDashboardViewModel,
                    onOpenServers = { navigateToDockTab(DockTab.SERVERS) },
                    scannedQrPayload = effectivePayload,
                    onQrPayloadConsumed = {
                        if (qrResult != null) {
                            entry.savedStateHandle[Routes.KEY_QR_RESULT] = null
                        } else if (initialDeepLinkUri != null) {
                            onDeepLinkConsumed()
                        }
                    },
                    autoConnectRequested = autoConnectRequested,
                    onAutoConnectConsumed = onAutoConnectConsumed,
                )
            }

            composable(DockTab.SERVERS.route) {
                ServersScreen(
                    viewModel = sharedDashboardViewModel,
                    onServerSelected = { navigateToDockTab(DockTab.HOME) },
                    onOpenAddScreen = { navigateToDockTab(DockTab.ADD) },
                )
            }

            composable(DockTab.ADD.route) {
                AddConnectionScreen(
                    viewModel = sharedDashboardViewModel,
                    onOpenQrScanner = { navController.navigate(Routes.QR_SCANNER) },
                    onImportCompleted = { navigateToDockTab(DockTab.HOME) },
                )
            }

            composable(DockTab.SETTINGS.route) {
                SettingsScreen(
                    onNavigateBack = null,
                    onOpenSplitTunneling = { navController.navigate(Routes.SPLIT_TUNNELING) },
                    onOpenThemes = { navController.navigate(Routes.THEMES) },
                )
            }

            composable(Routes.THEMES) {
                ThemeSettingsScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onCreateTheme = { navController.navigate(Routes.THEME_EDITOR) },
                    onEditTheme = { id -> navController.navigate("${Routes.THEME_EDITOR}?${Routes.ARG_THEME_ID}=$id") },
                    viewModel = sharedThemeViewModel,
                )
            }

            composable(
                route = "${Routes.THEME_EDITOR}?${Routes.ARG_THEME_ID}={${Routes.ARG_THEME_ID}}",
                arguments = listOf(
                    navArgument(Routes.ARG_THEME_ID) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                val editingId = entry.arguments?.getString(Routes.ARG_THEME_ID)
                ThemeEditorScreen(
                    editingThemeId = editingId,
                    onNavigateBack = { navController.popBackStack() },
                    viewModel = sharedThemeViewModel,
                )
            }

            composable(Routes.SPLIT_TUNNELING) {
                SplitTunnelingScreen(
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable(Routes.QR_SCANNER) {
                QrScannerScreen(
                    onQrScanned = { rawValue ->
                        sharedDashboardViewModel.onQrPayloadScanned(rawValue)
                        navController.popBackStack()
                        navigateToDockTab(DockTab.HOME)
                    },
                    onNavigateBack = { navController.popBackStack() },
                )
            }
        }

        AnimatedVisibility(
            visible = currentDockTab != null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(animationSpec = tween(180)) { it } + fadeOut(tween(150)),
        ) {
            LumixBottomNavigation(
                selectedTab = currentDockTab ?: DockTab.HOME,
                onTabSelected = ::navigateToDockTab,
            )
        }
    }
}
