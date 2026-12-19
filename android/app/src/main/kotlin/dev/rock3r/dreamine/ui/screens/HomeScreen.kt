package dev.rock3r.dreamine.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rock3r.dreamine.model.CleanScope
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.ConnectionState
import dev.rock3r.dreamine.model.Consumable
import dev.rock3r.dreamine.model.DreamineUiState
import dev.rock3r.dreamine.model.MapEditTool
import dev.rock3r.dreamine.model.RobotActivity
import dev.rock3r.dreamine.ui.components.ActionTile
import dev.rock3r.dreamine.ui.components.BannerTone
import dev.rock3r.dreamine.ui.components.DreamineCard
import dev.rock3r.dreamine.ui.components.quantityText
import dev.rock3r.dreamine.ui.components.InfoBanner
import dev.rock3r.dreamine.ui.components.LinearValueBar
import dev.rock3r.dreamine.ui.components.OptionChips
import dev.rock3r.dreamine.ui.components.ProgressRing
import dev.rock3r.dreamine.ui.components.SectionHeader
import dev.rock3r.dreamine.ui.components.StatusPill
import dev.rock3r.dreamine.ui.map.DreamineMapCanvas
import dev.rock3r.dreamine.theme.DreamineTheme

@Composable
fun HomeScreen(
    state: DreamineUiState,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onDock: () -> Unit,
    onSelectScope: (CleanScope) -> Unit,
    onOpenMap: () -> Unit,
    onOpenClean: () -> Unit,
    onOpenDetail: (DetailTarget) -> Unit,
    onToggleFind: () -> Unit,
    onStopStation: () -> Unit = {},
    onRetryConnection: () -> Unit = {},
    onOpenConnection: () -> Unit = { onOpenDetail(DetailTarget.DeviceInfo) },
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth >= 720.dp
        val scroll = rememberScrollState()
        val content: @Composable (Modifier) -> Unit = { m ->
            Column(
                modifier = m.fillMaxSize().verticalScroll(scroll)
                    .padding(horizontal = if (wide) 28.dp else 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                HomeHeader(state, onOpenConnection)
                ConnectionStatusBanner(state, onRetryConnection, onOpenConnection)
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column(Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            RobotHeroCard(state, onStart, onPause, onDock, onStopStation)
                            QuickScopeCard(state, onSelectScope, onOpenClean)
                            DockCard(state, onOpenDetail)
                        }
                        Column(Modifier.weight(0.85f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            MapCard(state, onOpenMap)
                            ConsumablesCard(state, onOpenDetail)
                            QuickActionsCard(state, onOpenDetail, onToggleFind)
                        }
                    }
                } else {
                    RobotHeroCard(state, onStart, onPause, onDock, onStopStation)
                    MapCard(state, onOpenMap)
                    QuickScopeCard(state, onSelectScope, onOpenClean)
                    ConsumablesCard(state, onOpenDetail)
                    DockCard(state, onOpenDetail)
                    QuickActionsCard(state, onOpenDetail, onToggleFind)
                }
                Spacer(Modifier.height(86.dp))
            }
        }
        content(Modifier)
    }
}

@Composable
private fun HomeHeader(state: DreamineUiState, onOpenConnection: () -> Unit) {
    val connectionLabel = when (state.connection) {
        ConnectionState.Connecting -> "Connecting…"
        ConnectionState.Reconnecting -> "Reconnecting"
        ConnectionState.AuthFailed -> "Auth failed"
        is ConnectionState.Error -> "Offline · Connect"
        ConnectionState.Connected -> if (state.demoMode) "Demo · Connected" else "Live HA"
        ConnectionState.Demo -> if (state.demoMode) "Demo · Connect" else "Connect"
    }
    val backend = if (state.demoMode && state.connection == ConnectionState.Demo) {
        "Demo mode · simulated controls"
    } else {
        state.backendConfig.baseUrl.removePrefix("http://").removePrefix("https://").trimEnd('/')
    }
    val largeText = LocalDensity.current.fontScale >= 1.4f
    val titleBlock: @Composable () -> Unit = {
        Column {
            Text(
                "Dreamine",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                "X50 Ultra Complete · $backend",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val pillBlock: @Composable () -> Unit = {
        Box(modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onOpenConnection)) {
            StatusPill(
                text = connectionLabel,
                containerColor = when (state.connection) {
                    ConnectionState.AuthFailed, is ConnectionState.Error -> MaterialTheme.colorScheme.errorContainer
                    ConnectionState.Connected -> MaterialTheme.colorScheme.primaryContainer
                    ConnectionState.Connecting, ConnectionState.Reconnecting -> MaterialTheme.colorScheme.secondaryContainer
                    ConnectionState.Demo -> MaterialTheme.colorScheme.tertiaryContainer
                },
                contentColor = when (state.connection) {
                    ConnectionState.AuthFailed, is ConnectionState.Error -> MaterialTheme.colorScheme.onErrorContainer
                    ConnectionState.Connected -> MaterialTheme.colorScheme.onPrimaryContainer
                    ConnectionState.Connecting, ConnectionState.Reconnecting -> MaterialTheme.colorScheme.onSecondaryContainer
                    ConnectionState.Demo -> MaterialTheme.colorScheme.onTertiaryContainer
                },
                leadingDot = true,
            )
        }
    }
    if (largeText) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            titleBlock()
            pillBlock()
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.weight(1f)) { titleBlock() }
            pillBlock()
        }
    }
}

@Composable
private fun ConnectionStatusBanner(state: DreamineUiState, onRetry: () -> Unit, onOpenConnection: () -> Unit) {
    val message = when (state.connection) {
        ConnectionState.Reconnecting -> "Can't reach Home Assistant · showing last known robot state."
        ConnectionState.AuthFailed -> "Home Assistant rejected the token · showing ${if (state.demoMode) "demo data" else "last known state"}."
        is ConnectionState.Error -> "Can't reach Home Assistant · showing ${if (state.demoMode) "demo data" else "last known state"}."
        else -> return
    }
    val actionLabel = if (state.connection == ConnectionState.AuthFailed) "Update token" else "Retry"
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                if (state.connection == ConnectionState.AuthFailed) onOpenConnection() else onRetry()
            }) { Text(actionLabel) }
        }
    }
}

@Composable
private fun RobotHeroCard(state: DreamineUiState, onStart: () -> Unit, onPause: () -> Unit, onDock: () -> Unit, onStopStation: () -> Unit) {
    val robot = state.robot
    val scheme = MaterialTheme.colorScheme
    val motion = DreamineTheme.motion
    val isBusy = robot.activity == RobotActivity.Cleaning || robot.activity == RobotActivity.Paused
    val isError = robot.activity == RobotActivity.Error
    val isOnDock = robot.activity == RobotActivity.Docked || robot.activity == RobotActivity.Charging
    val dockCycle = robot.dockCycleActive
    val headline = when {
        isError -> "Needs attention"
        dockCycle -> "Dock cycle active"
        else -> robot.activity.label
    }
    val heroTitle = if (dockCycle) robot.stationBusyLabel?.substringBefore(" · ") ?: "Dock cycle active" else robot.name
    DreamineCard(
        containerColor = scheme.primaryContainer,
        contentPadding = PaddingValues(20.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = headline,
                    transitionSpec = { motion.contentSwap() },
                    label = "heroHeadline",
                ) { pillText ->
                    StatusPill(
                        text = pillText,
                        containerColor = if (isError) scheme.errorContainer else scheme.surface.copy(alpha = 0.62f),
                        contentColor = if (isError) scheme.onErrorContainer else scheme.onPrimaryContainer,
                        leadingDot = true,
                    )
                }
                Spacer(Modifier.height(10.dp))
                AnimatedContent(
                    targetState = heroTitle,
                    transitionSpec = { motion.contentSwap() },
                    label = "heroTitle",
                ) { title ->
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer,
                    )
                }
                Text(
                    when {
                        isBusy -> "${robot.currentRoom} · ${(robot.progress * 100).toInt()}% complete"
                        dockCycle -> (robot.stationBusyLabel?.substringAfter(" · ", "")?.takeIf { it.isNotBlank() }?.plus(" · ") ?: "") + "stop before cleaning · ${robot.batteryPercent}% battery"
                        else -> (robot.faultMessage ?: "Dock idle · ready") + " · ${robot.batteryPercent}% battery"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.82f),
                )
            }
            RobotHeroArt(robot.activity, robot.batteryPercent, Modifier.size(108.dp), showBatteryText = LocalDensity.current.fontScale < 1.4f)
        }
        if (isBusy) {
            Spacer(Modifier.height(14.dp))
            LinearValueBar(
                value = robot.progress,
                color = scheme.primary,
                trackColor = scheme.surface.copy(alpha = 0.55f),
                contentDescription = "Cleaning progress ${(robot.progress * 100).toInt()}%",
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("%.0f m² cleaned".format(robot.areaCleanedSqM), style = MaterialTheme.typography.labelMedium, color = scheme.onPrimaryContainer)
                Text("${robot.elapsedMinutes} min · ${robot.batteryPercent}% battery", style = MaterialTheme.typography.labelMedium, color = scheme.onPrimaryContainer)
            }
        } else {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = if (isError) scheme.error else scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    if (isError) robot.faultMessage ?: "Open Home Assistant for the fault details" else robot.lastCleanLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (isBusy) {
                Button(
                    onClick = onPause,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = scheme.primary, contentColor = scheme.onPrimary),
                ) {
                    Icon(if (robot.activity == RobotActivity.Paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (robot.activity == RobotActivity.Paused) "Resume" else "Pause")
                }
                FilledTonalButton(onClick = onDock, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp)) {
                    Icon(Icons.Rounded.Home, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Dock")
                }
            } else if (dockCycle) {
                Button(
                    onClick = onStopStation,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = scheme.errorContainer, contentColor = scheme.onErrorContainer),
                ) {
                    Icon(Icons.Rounded.StopCircle, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Stop dock cycle")
                }
            } else {
                Button(
                    onClick = onStart,
                    enabled = robot.activity != RobotActivity.Returning,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = scheme.primary, contentColor = scheme.onPrimary),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (robot.activity == RobotActivity.Returning) "Returning…" else state.cleanActionLabel)
                }
                if (!isOnDock && robot.activity != RobotActivity.Returning) {
                    FilledTonalButton(onClick = onDock, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp)) {
                        Icon(Icons.Rounded.Home, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Dock now")
                    }
                }
            }
        }
    }
}

@Composable
private fun RobotHeroArt(activity: RobotActivity, battery: Int, modifier: Modifier = Modifier, showBatteryText: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.semantics { contentDescription = "Battery $battery percent" }) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(scheme.surface.copy(alpha = 0.65f), radius = size.minDimension * 0.46f, center = c)
            drawCircle(scheme.primary.copy(alpha = 0.12f), radius = size.minDimension * 0.38f, center = c)
            drawCircle(scheme.primary, radius = size.minDimension * 0.27f, center = c)
            drawCircle(scheme.onPrimary.copy(alpha = 0.78f), radius = size.minDimension * 0.10f, center = c)
            drawLine(scheme.onPrimary, c, Offset(c.x + size.width * 0.25f, c.y - size.height * 0.06f), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            // scanner arc
            drawArc(
                color = scheme.primary.copy(alpha = 0.55f),
                startAngle = -68f,
                sweepAngle = 136f,
                useCenter = false,
                topLeft = Offset(size.width * 0.10f, size.height * 0.14f),
                size = Size(size.width * 0.80f, size.height * 0.72f),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        ProgressRing(
            progress = battery / 100f,
            modifier = Modifier.align(Alignment.BottomEnd).size(48.dp),
            ringColor = scheme.primary,
            trackColor = scheme.surface.copy(alpha = 0.65f),
            strokeWidth = 5.dp,
            contentDescription = "Battery $battery percent",
        ) {
            if (showBatteryText) {
                Text("$battery%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = scheme.onPrimaryContainer, maxLines = 1)
            }
        }
        Surface(
            color = scheme.surface.copy(alpha = 0.88f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.align(Alignment.TopStart).size(34.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = when (activity) {
                        RobotActivity.Cleaning, RobotActivity.Paused, RobotActivity.Returning -> Icons.Rounded.CleaningServices
                        else -> Icons.Rounded.BatteryFull
                    },
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickScopeCard(state: DreamineUiState, onSelectScope: (CleanScope) -> Unit, onOpenClean: () -> Unit) {
    DreamineCard {
        SectionHeader(
            title = "Cleaning scope",
            subtitle = "${state.cleanType.label} · ${if (state.cleanType == CleanType.Mop) "mop only" else if (state.cleanGenius) "CleanGenius auto" else "${state.suction.label} suction"} · ${state.cleanScope.label}",
            trailing = {
                TextButton(onClick = onOpenClean) { Text("All settings") }
            },
        )
        val scopes = if (state.demoMode) CleanScope.entries else listOf(CleanScope.WholeHome, CleanScope.Rooms)
        OptionChips(
            options = scopes,
            selected = state.cleanScope.takeIf { it in scopes } ?: CleanScope.WholeHome,
            onSelect = onSelectScope,
            label = { it.label },
        )
        if (!state.demoMode) {
            Spacer(Modifier.height(6.dp))
            Text("Zone and Spot clean become available with MOVA Local", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            when (state.cleanScope) {
                CleanScope.WholeHome -> "All ${state.currentMap.rooms.size} rooms on ${state.currentMap.name}"
                CleanScope.Rooms -> if (state.selectedRoomIds.isEmpty()) "No rooms selected" else "Cleaning ${state.selectedRooms.joinToString { it.name }}"
                CleanScope.Zone -> "Draw a zone on the map to target a specific area"
                CleanScope.Spot -> "Place a spot on the map for a local clean"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MapCard(state: DreamineUiState, onOpenMap: () -> Unit) {
    DreamineCard(contentPadding = PaddingValues(14.dp)) {
        SectionHeader(
            title = "Live map",
            subtitle = "${state.currentMap.name} · ${state.currentMap.rooms.size} rooms",
            trailing = {
                TextButton(onClick = onOpenMap) { Text("Open map") }
            },
        )
        DreamineMapCanvas(
            map = state.currentMap,
            selectedRoomIds = state.selectedRoomIds,
            editTool = MapEditTool.None,
            findRobotActive = state.findRobotActive,
            mapImage = state.mapImage,
            onRoomTap = { onOpenMap() },
            modifier = Modifier.fillMaxWidth().height(230.dp),
            compact = true,
            showControls = false,
            interactive = false,
        )
    }
}

@Composable
private fun ConsumablesCard(state: DreamineUiState, onOpenDetail: (DetailTarget) -> Unit) {
    DreamineCard(contentPadding = PaddingValues(14.dp)) {
        SectionHeader(
            title = "Consumables",
            subtitle = run { val low = state.consumables.count { it.isLow }; if (low == 0) "All parts healthy" else quantityText(dev.rock3r.dreamine.R.plurals.parts_need_attention, low) },
            trailing = {
                TextButton(onClick = { onOpenDetail(DetailTarget.Consumables) }) { Text("View all") }
            },
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.consumables.sortedBy { it.remainingPercent }, key = { it.id }) { item ->
                ConsumableMini(item, Modifier.width(124.dp))
            }
        }
    }
}

@Composable
fun ConsumableMini(item: Consumable, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val ringColor = when {
        item.remainingPercent <= 20 -> scheme.error
        item.remainingPercent <= 40 -> scheme.tertiary
        else -> scheme.primary
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerLow)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ProgressRing(
            progress = item.remainingPercent / 100f,
            modifier = Modifier.size(58.dp),
            ringColor = ringColor,
            trackColor = scheme.surfaceContainerHighest,
            strokeWidth = 6.dp,
            contentDescription = "${item.name} ${item.remainingPercent}% remaining",
        ) {
            Text("${item.remainingPercent}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
        if (item.isLow) {
            Text("Low", style = MaterialTheme.typography.labelSmall, color = scheme.error, fontWeight = FontWeight.Bold)
        }
        Text(item.name, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DockCard(state: DreamineUiState, onOpenDetail: (DetailTarget) -> Unit) {
    DreamineCard {
        SectionHeader(
            title = "Dock & station",
            subtitle = state.robot.stationBusyLabel ?: "Ready on dock",
            trailing = { TextButton(onClick = { onOpenDetail(DetailTarget.Dock) }) { Text("Settings") } },
        )
        if (state.robot.stationBusyLabel != null) {
            LinearValueBar(value = state.robot.stationProgress, color = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DockStat("Water temp", "${state.dock.waterTemperatureC} °C", Modifier.weight(1f))
            DockStat("Auto dry", if (state.dock.autoDry) "${state.dock.dryMinutes} min" else "Off", Modifier.weight(1f))
            DockStat("Wash", if (state.dock.autoWash) "Auto" else "Manual", Modifier.weight(1f))
        }
    }
}

@Composable
private fun DockStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun OtaCard(state: DreamineUiState, onCheckOta: () -> Unit, onOpenDetail: (DetailTarget) -> Unit) {
    DreamineCard(onClick = { onOpenDetail(DetailTarget.Ota) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(46.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Column(Modifier.weight(1f)) {
                Text("Firmware", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (state.ota.hasUpdate) "Update available · ${state.ota.latestVersion}" else "Up to date · ${state.ota.currentVersion}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(
                onClick = onCheckOta,
                enabled = !state.ota.checking,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                if (state.ota.checking) Text("Checking…") else Text("Check")
            }
        }
    }
}

@Composable
private fun QuickActionsCard(
    state: DreamineUiState,
    onOpenDetail: (DetailTarget) -> Unit,
    onToggleFind: () -> Unit,
) {
    DreamineCard {
        SectionHeader(title = "Quick action", subtitle = "Dock-side tools")
        ActionTile(
            title = if (state.findRobotActive) "Stop locator" else "Find robot",
            subtitle = if (state.findRobotActive) "Robot is ringing and flashing" else "Ring and flash the robot",
            onClick = onToggleFind,
            leading = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        )
    }
}
