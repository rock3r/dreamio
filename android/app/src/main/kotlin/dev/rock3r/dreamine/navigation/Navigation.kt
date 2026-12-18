package dev.rock3r.dreamine.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import dev.rock3r.dreamine.ui.screens.DetailTarget
import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute : NavKey

@Serializable
data object HomeRoute : AppRoute

@Serializable
data object MapRoute : AppRoute

@Serializable
data object CleanRoute : AppRoute

@Serializable
data object DeviceRoute : AppRoute

@Serializable
data object DockRoute : AppRoute

@Serializable
data object ConsumablesRoute : AppRoute

@Serializable
data object OtaRoute : AppRoute

@Serializable
data object WifiRoute : AppRoute

@Serializable
data object MatterRoute : AppRoute

@Serializable
data object FindRobotRoute : AppRoute

@Serializable
data object DeviceInfoRoute : AppRoute

@Serializable
data object HistoryRoute : AppRoute

@Serializable
data object PreferencesRoute : AppRoute

enum class TopLevelDestination(val label: String, val root: AppRoute) {
    Home("Home", HomeRoute),
    Map("Map", MapRoute),
    Clean("Clean", CleanRoute),
    Device("Device", DeviceRoute),
}

enum class NavigationDirection { Forward, Backward, TopLevel }

fun DetailTarget.route(): AppRoute = when (this) {
    DetailTarget.Dock -> DockRoute
    DetailTarget.Consumables -> ConsumablesRoute
    DetailTarget.Ota -> OtaRoute
    DetailTarget.Wifi -> WifiRoute
    DetailTarget.Matter -> MatterRoute
    DetailTarget.FindRobot -> FindRobotRoute
    DetailTarget.DeviceInfo -> DeviceInfoRoute
    DetailTarget.History -> HistoryRoute
    DetailTarget.Preferences -> PreferencesRoute
}

class DreamineNavigator(val backStack: NavBackStack<NavKey>) {
    var lastDirection: NavigationDirection = NavigationDirection.TopLevel
        private set

    private val tabStacks = mutableMapOf<TopLevelDestination, List<AppRoute>>()

    private fun currentTabRoutes(): List<AppRoute> =
        backStack.filterIsInstance<AppRoute>().filter { it != HomeRoute }

    val selectedTopLevel: TopLevelDestination
        get() {
            val routes = backStack.toList()
            return when {
                MapRoute in routes -> TopLevelDestination.Map
                CleanRoute in routes -> TopLevelDestination.Clean
                DeviceRoute in routes -> TopLevelDestination.Device
                else -> TopLevelDestination.Home
            }
        }

    fun selectTopLevel(destination: TopLevelDestination) {
        if (selectedTopLevel == destination) {
            val keep = if (destination == TopLevelDestination.Home) 1 else 2
            if (backStack.size <= keep && backStack.lastOrNull() == destination.root) return
            while (backStack.size > keep) backStack.removeAt(backStack.lastIndex)
            if (backStack.lastOrNull() == destination.root) {
                tabStacks[destination] = currentTabRoutes()
                lastDirection = NavigationDirection.Backward
                return
            }
        }
        tabStacks[selectedTopLevel] = currentTabRoutes()
        val restored = tabStacks[destination]?.takeIf { it.isNotEmpty() } ?: listOf(destination.root)
        backStack.clear()
        if (destination != TopLevelDestination.Home) backStack.add(HomeRoute)
        backStack.addAll(restored)
        lastDirection = NavigationDirection.TopLevel
    }

    fun navigate(route: AppRoute) {
        backStack.add(route)
        lastDirection = NavigationDirection.Forward
    }

    fun openDetail(target: DetailTarget) {
        val route = target.route()
        if (selectedTopLevel == TopLevelDestination.Device) {
            // Replace the right-pane detail route instead of stacking every visited setting.
            while (backStack.size > 2) backStack.removeAt(backStack.lastIndex)
            if (backStack.lastOrNull() == route) return
            if (backStack.lastOrNull() == DeviceRoute) backStack.add(route)
            else if (backStack.size >= 2) backStack[backStack.lastIndex] = route
            else backStack.add(route)
            lastDirection = NavigationDirection.Forward
        } else {
            if (selectedTopLevel == TopLevelDestination.Home && backStack.lastOrNull() == HomeRoute) backStack.add(DeviceRoute)
            navigate(route)
        }
    }

    fun goBack(): Boolean {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            lastDirection = NavigationDirection.Backward
            return true
        }
        return false
    }
}

@Composable
fun rememberDreamineNavigator(): DreamineNavigator {
    val backStack = rememberNavBackStack(HomeRoute)
    return remember(backStack) { DreamineNavigator(backStack) }
}
