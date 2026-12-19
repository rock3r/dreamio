package dev.rock3r.dreamine

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.rock3r.dreamine.model.AppNotification
import dev.rock3r.dreamine.model.DreamineUiState
import dev.rock3r.dreamine.navigation.AppRoute
import dev.rock3r.dreamine.navigation.ConsumablesRoute
import dev.rock3r.dreamine.navigation.HistoryRoute
import dev.rock3r.dreamine.navigation.CleanRoute
import dev.rock3r.dreamine.navigation.DeviceInfoRoute
import dev.rock3r.dreamine.navigation.DeviceRoute
import dev.rock3r.dreamine.navigation.DockRoute
import dev.rock3r.dreamine.navigation.DreamineNavigator
import dev.rock3r.dreamine.navigation.FindRobotRoute
import dev.rock3r.dreamine.navigation.HomeRoute
import dev.rock3r.dreamine.navigation.MapRoute
import dev.rock3r.dreamine.navigation.MatterRoute
import dev.rock3r.dreamine.navigation.NavigationDirection
import dev.rock3r.dreamine.navigation.OtaRoute
import dev.rock3r.dreamine.navigation.PreferencesRoute
import dev.rock3r.dreamine.navigation.TopLevelDestination
import dev.rock3r.dreamine.navigation.WifiRoute
import dev.rock3r.dreamine.navigation.rememberDreamineNavigator
import dev.rock3r.dreamine.theme.DreamineTheme
import dev.rock3r.dreamine.theme.rememberDreamineTransitions
import dev.rock3r.dreamine.ui.components.SnackbarMessage
import dev.rock3r.dreamine.ui.screens.CleanScreen
import dev.rock3r.dreamine.ui.screens.ConsumablesScreen
import dev.rock3r.dreamine.ui.screens.DeviceInfoScreen
import dev.rock3r.dreamine.ui.screens.DeviceScreen
import dev.rock3r.dreamine.ui.screens.DetailTarget
import dev.rock3r.dreamine.ui.screens.DockScreen
import dev.rock3r.dreamine.ui.screens.FindRobotScreen
import dev.rock3r.dreamine.ui.screens.HistoryScreen
import dev.rock3r.dreamine.ui.screens.HomeScreen
import dev.rock3r.dreamine.ui.screens.MapScreen
import dev.rock3r.dreamine.ui.screens.MatterScreen
import dev.rock3r.dreamine.ui.screens.OtaScreen
import dev.rock3r.dreamine.ui.screens.RobotPreferencesScreen
import dev.rock3r.dreamine.ui.screens.WifiScreen
import kotlinx.coroutines.delay

@Composable
fun DreamineApp(viewModel: DreamineViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DreamineTheme {
        DreamineShell(state, viewModel)
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun DreamineShell(state: DreamineUiState, viewModel: DreamineViewModel) {
    val navigator = rememberDreamineNavigator()
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val suiteType = NavigationSuiteScaffoldDefaults.navigationSuiteType(adaptiveInfo)
    val directive = calculatePaneScaffoldDirective(adaptiveInfo)
    val twoPane = directive.maxHorizontalPartitions > 1
    val showDetailBack = !twoPane
    val deviceDetailStrategy = rememberListDetailSceneStrategy<NavKey>(
        backNavigationBehavior = BackNavigationBehavior.PopLatest,
        directive = directive,
    )
    val transitions = rememberDreamineTransitions()
    val motion = DreamineTheme.motion
    var autoOpenedDeviceDetail by rememberSaveable { mutableStateOf(false) }
    val selectedTab = navigator.selectedTopLevel
    val topRoute = navigator.backStack.lastOrNull()
    LaunchedEffect(twoPane, selectedTab, topRoute) {
        if (selectedTab != TopLevelDestination.Device) {
            autoOpenedDeviceDetail = false
        } else if (twoPane && topRoute == DeviceRoute && !autoOpenedDeviceDetail) {
            autoOpenedDeviceDetail = true
            navigator.openDetail(DetailTarget.Dock)
        }
    }

    val context = LocalContext.current
    val statusBarTop = with(androidx.compose.ui.platform.LocalDensity.current) {
        WindowInsets.statusBars.getTop(this).toDp()
    }
    val snackbarTimeout = remember(context) {
        context.getSystemService(AccessibilityManager::class.java)?.getRecommendedTimeoutMillis(
            2600,
            AccessibilityManager.FLAG_CONTENT_CONTROLS or AccessibilityManager.FLAG_CONTENT_TEXT,
        ) ?: 2600
    }
    LaunchedEffect(state.notification?.id, state.snackbarMessage) {
        val message = state.snackbarMessage
        if (message != null) {
            delay(snackbarTimeout.toLong())
            viewModel.dismissMessage()
        }
    }

    Box(Modifier.fillMaxSize()) {
        NavigationSuiteScaffold(
            navigationItems = {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = navigator.selectedTopLevel == destination
                    NavigationSuiteItem(
                        selected = selected,
                        onClick = { navigator.selectTopLevel(destination) },
                        icon = {
                            Icon(
                                imageVector = destination.icon(),
                                contentDescription = null,
                            )
                        },
                        label = { Text(destination.label) },
                        navigationSuiteType = suiteType,
                    )
                }
            },
            navigationSuiteType = suiteType,
        ) {
            NavDisplay(
                backStack = navigator.backStack,
                modifier = Modifier.fillMaxSize().then(if (state.demoMode) Modifier.padding(top = 28.dp) else Modifier),
                onBack = { navigator.goBack() },
                transitionSpec = {
                    when (navigator.lastDirection) {
                        NavigationDirection.TopLevel -> transitions.topLevel()
                        NavigationDirection.Forward -> transitions.forward()
                        NavigationDirection.Backward -> transitions.backward()
                    }
                },
                popTransitionSpec = {
                    when (navigator.lastDirection) {
                        NavigationDirection.TopLevel -> transitions.topLevel()
                        else -> transitions.backward()
                    }
                },
                predictivePopTransitionSpec = { transitions.predictiveBack() },
                sceneStrategies = listOf(deviceDetailStrategy),
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                    rememberViewModelStoreNavEntryDecorator<NavKey>(),
                ),
                entryProvider = entryProvider<NavKey> {
                    entry<HomeRoute> {
                        HomeScreen(
                            state = state,
                            onStart = viewModel::startCleaning,
                            onPause = viewModel::togglePause,
                            onDock = viewModel::dockRobot,
                            onSelectScope = viewModel::setCleanScope,
                            onOpenMap = { navigator.selectTopLevel(TopLevelDestination.Map) },
                            onOpenClean = { navigator.selectTopLevel(TopLevelDestination.Clean) },
                            onOpenDetail = { navigator.openDetail(it) },
                            onToggleFind = viewModel::toggleFindRobot,
                            onStopStation = viewModel::stopStationCycle,
                            onRetryConnection = { viewModel.connectBackend(state.backendConfig) },
                            onOpenConnection = { navigator.openDetail(DetailTarget.DeviceInfo) },
                        )
                    }
                    entry<MapRoute> {
                        MapScreen(
                            state = state,
                            viewModel = viewModel,
                            onOpenClean = { navigator.selectTopLevel(TopLevelDestination.Clean) },
                        )
                    }
                    entry<CleanRoute> {
                        CleanScreen(
                            state = state,
                            onSetType = viewModel::setCleanType,
                            onSetScope = viewModel::setCleanScope,
                            onToggleRoom = viewModel::toggleRoom,
                            onSetSuction = viewModel::setSuction,
                            onSetWater = viewModel::setWaterLevel,
                            onSetHumidity = viewModel::setMopHumidity,
                            onSetPasses = viewModel::setPasses,
                            onSetCleanGenius = viewModel::setCleanGenius,
                            onSetEdge = viewModel::setEdgeCoverage,
                            onSetCarpetBoost = viewModel::setCarpetBoost,
                            onSetObstacle = viewModel::setObstacleAvoidance,
                            onSetOrder = viewModel::setCleanOrder,
                            schedules = state.schedules,
                            onToggleSchedule = viewModel::toggleSchedule,
                            onSaveSchedule = viewModel::upsertSchedule,
                            onDeleteSchedule = viewModel::deleteSchedule,
                            onStart = viewModel::startCleaning,
                            onPause = viewModel::togglePause,
                            onOpenMap = { navigator.selectTopLevel(TopLevelDestination.Map) },
                        )
                    }
                    entry<DeviceRoute>(
                        metadata = ListDetailSceneStrategy.listPane(
                            sceneKey = "device",
                            detailPlaceholder = {
                                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Rounded.DevicesOther, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.height(40.dp).fillMaxWidth(0.12f))
                                        Text("Device settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                        Text("Pick a setting from the list to manage dock, care, firmware and connectivity.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        val dockedWithCycle = (state.robot.activity == dev.rock3r.dreamine.model.RobotActivity.Docked || state.robot.activity == dev.rock3r.dreamine.model.RobotActivity.Charging) && state.robot.stationBusyLabel != null
                                        Text("${if (dockedWithCycle) "Station active" else state.robot.activity.label} · ${state.robot.batteryPercent}% · ${state.deviceInfo.firmware}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            },
                        ),
                    ) {
                        DeviceScreen(
                            state = state,
                            onOpenDetail = { navigator.openDetail(it) },
                            selectedTarget = navigator.backStack.lastOrNull().toDetailTarget(),
                        )
                    }
                    entry<DockRoute>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "device")) {
                        DockScreen(state, viewModel, onBack = { navigator.goBack() }, showBack = showDetailBack)
                    }
                    entry<ConsumablesRoute>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "device")) {
                        ConsumablesScreen(state, viewModel, onBack = { navigator.goBack() }, showBack = showDetailBack)
                    }
                    entry<OtaRoute>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "device")) {
                        OtaScreen(state, viewModel, onBack = { navigator.goBack() }, showBack = showDetailBack)
                    }
                    entry<WifiRoute>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "device")) {
                        WifiScreen(state, viewModel, onBack = { navigator.goBack() }, showBack = showDetailBack)
                    }
                    entry<MatterRoute>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "device")) {
                        MatterScreen(state, viewModel, onBack = { navigator.goBack() }, showBack = showDetailBack)
                    }
                    entry<FindRobotRoute>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "device")) {
                        FindRobotScreen(state, viewModel, onBack = { navigator.goBack() }, showBack = showDetailBack)
                    }
                    entry<PreferencesRoute>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "device")) {
                        RobotPreferencesScreen(state, viewModel, onBack = { navigator.goBack() }, showBack = showDetailBack)
                    }
                    entry<HistoryRoute>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "device")) {
                        HistoryScreen(state, onBack = { navigator.goBack() }, showBack = showDetailBack)
                    }
                    entry<DeviceInfoRoute>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "device")) {
                        DeviceInfoScreen(state, viewModel, onBack = { navigator.goBack() }, showBack = showDetailBack)
                    }
                },
            )
        }
        if (state.demoMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 0.dp, y = statusBarTop + 30.dp)
                    .graphicsLayer {
                        rotationZ = -28f
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                    .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(3.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    "demo mode",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, letterSpacing = 0.5.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                )
            }
        }
        AnimatedVisibility(
            visible = state.snackbarMessage != null,
            enter = fadeIn(motion.fade()) + slideInVertically(motion.containerSpatial()) { it / 3 },
            exit = fadeOut(motion.fade()) + slideOutVertically(motion.containerSpatial()) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (suiteType == NavigationSuiteType.NavigationBar) 120.dp else 32.dp),
        ) {
            state.snackbarMessage?.let { message ->
                SnackbarMessage(message = message, onDismiss = viewModel::dismissMessage)
            }
        }
    }
}

private fun TopLevelDestination.icon(): ImageVector = when (this) {
    TopLevelDestination.Home -> Icons.Rounded.Home
    TopLevelDestination.Map -> Icons.Rounded.Map
    TopLevelDestination.Clean -> Icons.Rounded.CleaningServices
    TopLevelDestination.Device -> Icons.Rounded.DevicesOther
}

private fun Any?.toDetailTarget(): DetailTarget? = when (this) {
    DockRoute -> DetailTarget.Dock
    ConsumablesRoute -> DetailTarget.Consumables
    OtaRoute -> DetailTarget.Ota
    WifiRoute -> DetailTarget.Wifi
    MatterRoute -> DetailTarget.Matter
    FindRobotRoute -> DetailTarget.FindRobot
    HistoryRoute -> DetailTarget.History
    PreferencesRoute -> DetailTarget.Preferences
    DeviceInfoRoute -> DetailTarget.DeviceInfo
    else -> null
}
