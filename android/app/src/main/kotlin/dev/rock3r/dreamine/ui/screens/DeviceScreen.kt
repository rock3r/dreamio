package dev.rock3r.dreamine.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.DryCleaning
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rock3r.dreamine.model.ConnectionState
import dev.rock3r.dreamine.model.DreamineUiState
import dev.rock3r.dreamine.model.RobotCapabilities
import dev.rock3r.dreamine.ui.components.DreamineCard
import dev.rock3r.dreamine.ui.components.quantityText
import dev.rock3r.dreamine.ui.components.InfoBanner
import dev.rock3r.dreamine.ui.components.ScreenHeader
import dev.rock3r.dreamine.ui.components.SectionHeader
import dev.rock3r.dreamine.ui.components.StatusPill

enum class DetailTarget { Dock, Consumables, Ota, Wifi, Matter, FindRobot, History, Preferences, DeviceInfo }

private data class DeviceHubItem(
    val target: DetailTarget,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

@Composable
fun DeviceScreen(
    state: DreamineUiState,
    onOpenDetail: (DetailTarget) -> Unit,
    modifier: Modifier = Modifier,
    selectedTarget: DetailTarget? = null,
) {
    val lowCount = state.consumables.count { it.isLow }
    val drySummary = if (state.dock.autoDry) "${state.dock.dryMinutes} min dry" else "dry off"
    val dockSubtitle = if (state.capabilities.supportsWaterTemperature) {
        "${state.dock.waterTemperatureC} °C wash · $drySummary"
    } else {
        val washLabel = state.dock.mopWashLevel?.let { "${RobotCapabilities.mopWashLevelLabel(it)} wash" } ?: "Dock"
        "$washLabel · $drySummary"
    }
    val robotItems = listOf(
        DeviceHubItem(DetailTarget.FindRobot, "Find robot", if (state.findRobotActive) "Locator active" else "Ring and flash the robot", Icons.AutoMirrored.Rounded.VolumeUp),
        DeviceHubItem(
            DetailTarget.History,
            "History",
            when {
                state.history.isNotEmpty() -> "${quantityText(dev.rock3r.dreamine.R.plurals.recent_runs, state.history.size)} · ${state.history.first().mode}"
                !state.demoMode && !state.capabilities.hasCleaningHistory -> "Not reported by integration"
                else -> "No completed runs yet"
            },
            Icons.Rounded.History,
        ),
        DeviceHubItem(DetailTarget.Preferences, "Robot preferences", "Quiet hours, child lock, voice and volume", Icons.Rounded.Tune),
    )
    val careItems = listOf(
        DeviceHubItem(DetailTarget.Dock, "Dock", dockSubtitle, Icons.Rounded.Settings),
        DeviceHubItem(DetailTarget.Consumables, "Parts & maintenance", if (lowCount == 0) "All parts healthy" else quantityText(dev.rock3r.dreamine.R.plurals.parts_need_attention, lowCount), Icons.Rounded.Build),
    )
    val connectivityItems = listOf(
        DeviceHubItem(DetailTarget.DeviceInfo, "Robot & connection", if (state.demoMode) "Connect to Home Assistant" else state.deviceInfo.connectionLabel, Icons.Rounded.DevicesOther),
        DeviceHubItem(DetailTarget.Wifi, "Wi-Fi", if (state.demoMode) "${state.wifi.connectedSsid} · ${state.wifi.rssiDbm} dBm" else "Unavailable through Home Assistant", Icons.Rounded.Wifi),
        DeviceHubItem(DetailTarget.Matter, "Matter", when { !state.matter.available -> if (state.demoMode) "Unavailable in local bridge" else "Unavailable through Home Assistant"; state.matter.paired -> "Paired · ${state.matter.version}"; else -> "Not paired" }, Icons.Rounded.Sensors),
    )
    val systemItems = listOf(
        DeviceHubItem(DetailTarget.Ota, "Firmware updates", otaSummaryLabel(state.ota), Icons.Rounded.Refresh),
    )
    val groups = listOf(
        "Robot" to robotItems,
        "Care" to careItems,
        "Connectivity" to connectivityItems,
        "System" to systemItems,
    )

    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth >= 760.dp
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = if (wide) 28.dp else 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ScreenHeader(
                title = "Device",
                subtitle = if (state.demoMode) "Demo mode · simulated robot" else null,
                actions = {
                    if (state.demoMode) {
                        StatusPill("Demo", leadingDot = true, containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
                        TextButton(onClick = { onOpenDetail(DetailTarget.DeviceInfo) }) { Text("Connect") }
                    } else {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { onOpenDetail(DetailTarget.DeviceInfo) },
                            contentAlignment = Alignment.Center,
                        ) {
                            StatusPill(
                                when (state.connection) {
                                    ConnectionState.Connected -> "Connected"
                                    ConnectionState.Connecting -> "Connecting"
                                    ConnectionState.Reconnecting -> "Reconnecting"
                                    ConnectionState.AuthFailed -> "Auth failed"
                                    is ConnectionState.Error -> "Offline"
                                    ConnectionState.Demo -> "Demo"
                                },
                                leadingDot = true,
                            )
                        }
                    }
                },
            )
            if (state.connection == ConnectionState.Reconnecting || state.connection == ConnectionState.AuthFailed || state.connection is ConnectionState.Error) {
                val msg = when (state.connection) {
                    ConnectionState.Reconnecting -> "Reconnecting to Home Assistant · showing last known robot state."
                    ConnectionState.AuthFailed -> "Home Assistant rejected the token · showing ${if (state.demoMode) "demo data" else "last known state"}. Tap Demo to fix."
                    else -> "Can't reach Home Assistant · showing ${if (state.demoMode) "demo data" else "last known state"}. Tap the status pill to retry."
                }
                InfoBanner(msg, tone = dev.rock3r.dreamine.ui.components.BannerTone.Warn)
            }
            DreamineCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), modifier = Modifier.size(58.dp)) {
                        BoxWithIcon(Icons.Rounded.CleaningServices)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(state.deviceInfo.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            "Firmware ${state.deviceInfo.firmware}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                        )
                        val dockedWithCycle = (state.robot.activity == dev.rock3r.dreamine.model.RobotActivity.Docked || state.robot.activity == dev.rock3r.dreamine.model.RobotActivity.Charging) && state.robot.stationBusyLabel != null
                        Text(
                            "Battery ${state.robot.batteryPercent}% · ${if (dockedWithCycle) "station active" else state.robot.activity.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                        )
                    }
                }
            }
            groups.forEach { (groupTitle, groupItems) ->
                Text(
                    groupTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
                if (wide) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        groupItems.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { item ->
                                    DeviceTile(item, onClick = { onOpenDetail(item.target) }, selected = item.target == selectedTarget, modifier = Modifier.weight(1f))
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        groupItems.forEach { item -> DeviceTile(item, onClick = { onOpenDetail(item.target) }, selected = item.target == selectedTarget, modifier = Modifier.fillMaxWidth()) }
                    }
                }
            }
            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun BoxWithIcon(icon: ImageVector) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun DeviceTile(item: DeviceHubItem, onClick: () -> Unit, selected: Boolean = false, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(shape = MaterialTheme.shapes.medium, color = if (selected) MaterialTheme.colorScheme.surface.copy(alpha = 0.7f) else MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(48.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(item.icon, contentDescription = null, tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(24.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
