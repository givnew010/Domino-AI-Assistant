package com.domino.aiassistant.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.ui.localization.LocalAppStrings
import com.domino.aiassistant.ui.localization.stringsFor
import com.domino.aiassistant.ui.screens.GameAnalysisScreen
import com.domino.aiassistant.ui.screens.HistoryScreen
import com.domino.aiassistant.ui.screens.HomeScreen
import com.domino.aiassistant.ui.screens.SettingsScreen
import com.domino.aiassistant.ui.theme.DominoAssistantTheme
import com.domino.aiassistant.ui.viewmodel.MainViewModel

const val ROUTE_HOME = "home"
const val ROUTE_ANALYSIS = "analysis"
const val ROUTE_HISTORY = "history"
const val ROUTE_SETTINGS = "settings"

private data class NavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun DominoAssistantRoot(
    viewModel: MainViewModel,
    onStartAssistant: () -> Unit,
    onStopAssistant: () -> Unit,
    onToggleOverlayPreview: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = stringsFor(uiState.settings.language)
    val layoutDirection = if (uiState.settings.language == AppLanguage.AR) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }

    DominoAssistantTheme(themeMode = uiState.settings.themeMode) {
        CompositionLocalProvider(
            LocalAppStrings provides strings,
            LocalLayoutDirection provides layoutDirection
        ) {
            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_HOME

            val navigateTo: (String) -> Unit = { route ->
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            LaunchedEffect(uiState.pendingRoute) {
                uiState.pendingRoute?.let { targetRoute ->
                    navigateTo(targetRoute)
                    viewModel.consumePendingRoute()
                }
            }

            val navItems = listOf(
                NavItem(
                    route = ROUTE_HOME,
                    label = strings.navHome,
                    selectedIcon = Icons.Filled.Home,
                    unselectedIcon = Icons.Outlined.Home,
                    testTag = "nav_home"
                ),
                NavItem(
                    route = ROUTE_ANALYSIS,
                    label = strings.navAnalysis,
                    selectedIcon = Icons.Filled.Analytics,
                    unselectedIcon = Icons.Outlined.Analytics,
                    testTag = "nav_analysis"
                ),
                NavItem(
                    route = ROUTE_HISTORY,
                    label = strings.navHistory,
                    selectedIcon = Icons.Filled.History,
                    unselectedIcon = Icons.Outlined.History,
                    testTag = "nav_history"
                ),
                NavItem(
                    route = ROUTE_SETTINGS,
                    label = strings.navSettings,
                    selectedIcon = Icons.Filled.Settings,
                    unselectedIcon = Icons.Outlined.Settings,
                    testTag = "nav_settings"
                )
            )

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 600.dp

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar {
                                navItems.forEach { item ->
                                    val selected = currentRoute == item.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTo(item.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        },
                                        label = { Text(item.label) },
                                        modifier = Modifier.testTag(item.testTag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavRail) {
                            NavigationRail {
                                navItems.forEach { item ->
                                    val selected = currentRoute == item.route
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTo(item.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        },
                                        label = { Text(item.label) },
                                        modifier = Modifier.testTag(item.testTag)
                                    )
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_HOME,
                            modifier = Modifier.weight(1f)
                        ) {
                            composable(ROUTE_HOME) {
                                HomeScreen(
                                    uiState = uiState,
                                    onStartAssistant = onStartAssistant,
                                    onStopAssistant = onStopAssistant,
                                    onToggleOverlayPreview = onToggleOverlayPreview,
                                    onRequestOverlayPermission = onRequestOverlayPermission,
                                    onRequestNotificationPermission = onRequestNotificationPermission,
                                    onNavigateToAnalysis = { navigateTo(ROUTE_ANALYSIS) },
                                    onNavigateToHistory = { navigateTo(ROUTE_HISTORY) },
                                    onNavigateToSettings = { navigateTo(ROUTE_SETTINGS) }
                                )
                            }
                            composable(ROUTE_ANALYSIS) {
                                val context = androidx.compose.ui.platform.LocalContext.current
                                GameAnalysisScreen(
                                    uiState = uiState,
                                    onAnalyzeScreenshot = { uri ->
                                        viewModel.analyzeScreenshotUri(context, uri)
                                    },
                                    onCorrectTile = viewModel::correctDetectedTile,
                                    onAdjustOpponentCount = viewModel::adjustOpponentTileCount,
                                    onResetRound = viewModel::resetCurrentAnalysis,
                                    onOpenSettings = { navigateTo(ROUTE_SETTINGS) }
                                )
                            }
                            composable(ROUTE_HISTORY) {
                                HistoryScreen(
                                    uiState = uiState,
                                    onSelectSession = viewModel::selectSession,
                                    onDeleteSession = viewModel::deleteSession,
                                    onClearHistory = viewModel::clearHistory
                                )
                            }
                            composable(ROUTE_SETTINGS) {
                                SettingsScreen(
                                    settings = uiState.settings,
                                    onPlayerCountChange = viewModel::updatePlayerCount,
                                    onInitialTilesChange = viewModel::updateInitialTiles,
                                    onDrawRuleChange = viewModel::updateDrawRule,
                                    onSimulationCountChange = viewModel::updateSimulationCount,
                                    onFrameRefreshChange = viewModel::updateFrameRefreshInterval,
                                    onConfidenceThresholdChange = viewModel::updateConfidenceThreshold,
                                    onOverlaySizeChange = viewModel::updateOverlaySize,
                                    onLanguageChange = viewModel::updateLanguage,
                                    onThemeModeChange = viewModel::updateThemeMode,
                                    onResetDefaults = viewModel::resetSettings
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
