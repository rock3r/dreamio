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
import dev.rock3r.dreamine.model.RobotCapabilities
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
                            RobotHeroCard(state, onStart, onPause, onDock, onStopStation, onOpenMap)
                            DockCard(state, onOpenDetail)
                        }
                        Column(Modifier.weight(0.85f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            MapCard(state, onOpenMap)
                            ConsumablesCard(state, onOpenDetail)
                            QuickActionsCard(state, onOpenDetail, onToggleFind)
                        }
                    }
                } else {
                    RobotHeroCard(state, onStart, onPause, onDock, onStopStation, onOpenMap)
                    MapCard(state, onOpenMap)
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
        is ConnectionState.Error -> "Offline"
        ConnectionState.Connected -> "Connected"
        ConnectionState.Demo -> "Demo"
    }
    val subtitle = if (state.demoMode) null else state.backendConfig.baseUrl.removePrefix("http://").removePrefix("https://").trimEnd('/')
    val largeText = LocalDensity.current.fontScale >= 1.4f
    val titleBlock: @Composable () -> Unit = {
        Column {
            Text(
                "Dreamine",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    val actionBlock: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (state.demoMode) {
                TextButton(onClick = onOpenConnection, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text("Connect")
                }
            } else {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onOpenConnection),
                    contentAlignment = Alignment.Center,
                ) {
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
        }
    }
    if (largeText) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            titleBlock()
            actionBlock()
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.weight(1f)) { titleBlock() }
            actionBlock()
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

private val HeroDeep = Color(0xFF042F33)
private val HeroMid = Color(0xFF0B4D4B)
private val HeroMint = Color(0xFF9BF4E6)
private val HeroText = Color(0xFFF4FFFD)
private val HeroMuted = Color(0xFFC2E4DF)
private val HeroCoral = Color(0xFFFFC8BC)
private val HeroErrorDeep = Color(0xFF4B1B1B)
private val HeroErrorMid = Color(0xFF7A2A24)

@Composable
private fun RobotHeroCard(
    state: DreamineUiState,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onDock: () -> Unit,
    onStopStation: () -> Unit,
    onOpenMap: () -> Unit,
) {
    val robot = state.robot
    val motion = DreamineTheme.motion
    val isBusy = robot.activity == RobotActivity.Cleaning || robot.activity == RobotActivity.Paused
    val isError = robot.activity == RobotActivity.Error
    val isOnDock = robot.activity == RobotActivity.Docked || robot.activity == RobotActivity.Charging
    val dockCycle = robot.dockCycleActive
    val headline = when {
        isError -> "Needs attention"
        dockCycle -> "Dock cycle active"
        robot.activity == RobotActivity.Docked || robot.activity == RobotActivity.Charging -> "Ready to clean"
        else -> robot.activity.label
    }
    val heroTitle = if (dockCycle) robot.stationBusyLabel?.substringBefore(" · ") ?: "Dock cycle active" else robot.name
    val targetReady = state.cleanTargetReady
    val lastClean = robot.lastCleanLabel.let {
        if (it.startsWith("Last clean", ignoreCase = true)) it else "Last clean · $it"
    }
    val statusLine = when {
        isError -> robot.faultMessage ?: "Check the robot in Home Assistant"
        isBusy -> "${robot.currentRoom} · ${(robot.progress * 100).toInt()}% complete"
        dockCycle -> robot.stationBusyLabel?.substringAfter(" · ", "")?.takeIf { it.isNotBlank() } ?: "Station cycle active"
        else -> "${state.cleanType.label} · ${state.cleanTargetSummary}"
    }
    val largeText = LocalDensity.current.fontScale >= 1.4f
    val heroBrush = if (isError) Brush.linearGradient(listOf(HeroErrorDeep, HeroErrorMid)) else Brush.linearGradient(listOf(HeroDeep, HeroMid))
    val shape = MaterialTheme.shapes.extraLarge
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(heroBrush)
            .padding(20.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = headline,
                        transitionSpec = { motion.contentSwap() },
                        label = "heroHeadline",
                    ) { pillText ->
                        StatusPill(
                            text = pillText,
                            containerColor = if (isError) HeroCoral else Color.White.copy(alpha = 0.14f),
                            contentColor = if (isError) Color(0xFF55120C) else HeroText,
                            leadingDot = true,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    AnimatedContent(
                        targetState = heroTitle,
                        transitionSpec = { motion.contentSwap() },
                        label = "heroTitle",
                    ) { title ->
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = HeroText,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        statusLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = HeroMuted,
                    )
                }
                if (!largeText) {
                    RobotHeroArt(
                        activity = robot.activity,
                        battery = robot.batteryPercent,
                        modifier = Modifier.size(104.dp),
                        showBatteryText = true,
                    )
                }
            }
            if (isBusy) {
                Spacer(Modifier.height(16.dp))
                LinearValueBar(
                    value = robot.progress,
                    color = HeroMint,
                    trackColor = Color.White.copy(alpha = 0.16f),
                    contentDescription = "Cleaning progress ${(robot.progress * 100).toInt()}%",
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("%.0f m² cleaned".format(robot.areaCleanedSqM), style = MaterialTheme.typography.labelMedium, color = HeroText.copy(alpha = 0.9f))
                    Text("${robot.elapsedMinutes} min · ${robot.batteryPercent}% battery", style = MaterialTheme.typography.labelMedium, color = HeroText.copy(alpha = 0.9f))
                }
            } else {
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (isError) HeroCoral else HeroMint,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        if (isError) robot.faultMessage ?: "Open Home Assistant for the fault details" else lastClean,
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroText.copy(alpha = 0.9f),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isBusy) {
                    Button(
                        onClick = onPause,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HeroMint, contentColor = HeroDeep),
                    ) {
                        Icon(if (robot.activity == RobotActivity.Paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (robot.activity == RobotActivity.Paused) "Resume" else "Pause")
                    }
                    FilledTonalButton(
                        onClick = onDock,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.16f), contentColor = HeroText),
                    ) {
                        Icon(Icons.Rounded.Home, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Dock")
                    }
                } else if (dockCycle) {
                    if (state.demoMode) {
                        Button(
                            onClick = onStopStation,
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HeroCoral, contentColor = Color(0xFF55120C)),
                        ) {
                            Icon(Icons.Rounded.StopCircle, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Stop dock cycle")
                        }
                    } else {
                        Text(
                            "Station cycle runs on the dock · wait for it to finish",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HeroMuted,
                        )
                    }
                } else {
                    Button(
                        onClick = if (targetReady) onStart else onOpenMap,
                        enabled = robot.activity != RobotActivity.Returning,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HeroMint,
                            contentColor = HeroDeep,
                            disabledContainerColor = HeroMint.copy(alpha = 0.36f),
                            disabledContentColor = HeroDeep.copy(alpha = 0.62f),
                        ),
                    ) {
                        Icon(if (targetReady) Icons.Rounded.PlayArrow else Icons.Rounded.Map, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (robot.activity == RobotActivity.Returning) "Returning…" else state.cleanTargetActionLabel)
                    }
                    if (!isOnDock && robot.activity != RobotActivity.Returning) {
                        FilledTonalButton(
                            onClick = onDock,
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.16f), contentColor = HeroText),
                        ) {
                            Icon(Icons.Rounded.Home, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Dock now")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RobotHeroArt(activity: RobotActivity, battery: Int, modifier: Modifier = Modifier, showBatteryText: Boolean = true) {
    val isError = activity == RobotActivity.Error
    val isActive = activity == RobotActivity.Cleaning || activity == RobotActivity.Paused || activity == RobotActivity.Returning
    Box(modifier.semantics { contentDescription = "Battery $battery percent" }) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val s = size.minDimension
            val eyeColor = if (isError) HeroCoral else HeroMint
            // Soft radar halo behind the robot.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(HeroMint.copy(alpha = 0.24f), HeroMint.copy(alpha = 0.05f), Color.Transparent),
                    center = Offset(c.x, c.y - s * 0.04f),
                    radius = s * 0.54f,
                ),
                radius = s * 0.54f,
                center = Offset(c.x, c.y - s * 0.04f),
            )
            drawArc(
                color = HeroMint.copy(alpha = 0.34f),
                startAngle = -70f,
                sweepAngle = 92f,
                useCenter = false,
                topLeft = Offset(c.x - s * 0.43f, c.y - s * 0.45f),
                size = Size(s * 0.86f, s * 0.86f),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = HeroMint.copy(alpha = 0.16f),
                startAngle = -58f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(c.x - s * 0.50f, c.y - s * 0.50f),
                size = Size(s * 1.0f, s * 1.0f),
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
            )

            // Dock pad and shadow.
            val baseY = c.y + s * 0.34f
            drawOval(
                color = Color.Black.copy(alpha = 0.24f),
                topLeft = Offset(c.x - s * 0.27f, baseY - s * 0.055f),
                size = Size(s * 0.54f, s * 0.14f),
            )
            drawRoundRect(
                color = HeroMint.copy(alpha = 0.30f),
                topLeft = Offset(c.x - s * 0.22f, baseY - s * 0.04f),
                size = Size(s * 0.44f, s * 0.085f),
                cornerRadius = CornerRadius(s * 0.045f),
                style = Stroke(width = 1.5.dp.toPx()),
            )

            // Robot chassis.
            val bodyW = s * 0.54f
            val bodyH = s * 0.45f
            val bodyLeft = c.x - bodyW / 2f
            val bodyTop = c.y - s * 0.23f
            drawOval(
                color = Color.Black.copy(alpha = 0.20f),
                topLeft = Offset(c.x - bodyW * 0.43f, bodyTop + bodyH * 0.90f),
                size = Size(bodyW * 0.86f, s * 0.11f),
            )
            // Side mop pads / wheels peeking out.
            drawRoundRect(
                color = Color(0xFF083C3E),
                topLeft = Offset(bodyLeft - s * 0.035f, bodyTop + bodyH * 0.58f),
                size = Size(s * 0.09f, bodyH * 0.28f),
                cornerRadius = CornerRadius(s * 0.035f),
            )
            drawRoundRect(
                color = Color(0xFF083C3E),
                topLeft = Offset(bodyLeft + bodyW - s * 0.055f, bodyTop + bodyH * 0.58f),
                size = Size(s * 0.09f, bodyH * 0.28f),
                cornerRadius = CornerRadius(s * 0.035f),
            )
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFE9FFFB), HeroMint, Color(0xFF72D7CB)),
                    startY = bodyTop,
                    endY = bodyTop + bodyH,
                ),
                topLeft = Offset(bodyLeft, bodyTop),
                size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(s * 0.19f),
            )
            drawRoundRect(
                color = HeroDeep.copy(alpha = 0.38f),
                topLeft = Offset(bodyLeft, bodyTop),
                size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(s * 0.19f),
                style = Stroke(width = 1.2.dp.toPx()),
            )
            // Top LiDAR puck.
            val puckW = s * 0.27f
            val puckH = s * 0.115f
            drawRoundRect(
                color = HeroDeep,
                topLeft = Offset(c.x - puckW / 2f, bodyTop - s * 0.052f),
                size = Size(puckW, puckH),
                cornerRadius = CornerRadius(s * 0.052f),
            )
            drawRoundRect(
                color = HeroMint.copy(alpha = 0.58f),
                topLeft = Offset(c.x - puckW * 0.32f, bodyTop - s * 0.040f),
                size = Size(puckW * 0.64f, puckH * 0.23f),
                cornerRadius = CornerRadius(s * 0.020f),
            )
            // Dark visor with expressive eyes.
            val visorW = s * 0.34f
            val visorH = s * 0.16f
            val visorTop = bodyTop + s * 0.105f
            drawRoundRect(
                color = Color(0xFF062B2D),
                topLeft = Offset(c.x - visorW / 2f, visorTop),
                size = Size(visorW, visorH),
                cornerRadius = CornerRadius(s * 0.065f),
            )
            val eyeY = visorTop + visorH * 0.50f
            val eyeOffset = s * 0.07f
            val eyeRadius = s * 0.026f
            if (isActive) {
                listOf(-eyeOffset, eyeOffset).forEach { dx ->
                    drawArc(
                        color = eyeColor,
                        startAngle = 200f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(c.x + dx - eyeRadius, eyeY - eyeRadius),
                        size = Size(eyeRadius * 2f, eyeRadius * 2f),
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            } else {
                drawCircle(eyeColor, radius = eyeRadius, center = Offset(c.x - eyeOffset, eyeY))
                drawCircle(eyeColor, radius = eyeRadius, center = Offset(c.x + eyeOffset, eyeY))
                drawCircle(Color.White.copy(alpha = 0.85f), radius = eyeRadius * 0.34f, center = Offset(c.x - eyeOffset - eyeRadius * 0.3f, eyeY - eyeRadius * 0.3f))
                drawCircle(Color.White.copy(alpha = 0.85f), radius = eyeRadius * 0.34f, center = Offset(c.x + eyeOffset - eyeRadius * 0.3f, eyeY - eyeRadius * 0.3f))
            }
            // Front bumper detail and status light.
            drawRoundRect(
                color = HeroDeep.copy(alpha = 0.45f),
                topLeft = Offset(c.x - s * 0.075f, bodyTop + bodyH - s * 0.060f),
                size = Size(s * 0.15f, s * 0.026f),
                cornerRadius = CornerRadius(s * 0.018f),
            )
            drawCircle(eyeColor, radius = s * 0.018f, center = Offset(bodyLeft + bodyW - s * 0.055f, bodyTop + s * 0.050f))
            // Active cleaning sparkle.
            if (isActive) {
                drawArc(
                    color = HeroMint.copy(alpha = 0.7f),
                    startAngle = -25f,
                    sweepAngle = 50f,
                    useCenter = false,
                    topLeft = Offset(c.x + s * 0.20f, c.y - s * 0.34f),
                    size = Size(s * 0.23f, s * 0.23f),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Surface(
            color = Color(0xCC05292C),
            shape = RoundedCornerShape(50),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(Icons.Rounded.BatteryFull, contentDescription = null, tint = HeroMint, modifier = Modifier.size(14.dp))
                if (showBatteryText) {
                    Text("$battery%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = HeroText, maxLines = 1)
                }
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
        val scopes = CleanScope.entries
        OptionChips(
            options = scopes,
            selected = state.cleanScope.takeIf { it in scopes } ?: CleanScope.WholeHome,
            onSelect = onSelectScope,
            label = { it.label },
        )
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
            title = "Floor map",
            subtitle = "${state.currentMap.name} · ${state.currentMap.rooms.size} rooms",
            trailing = {
                TextButton(onClick = onOpenMap, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Open map") }
            },
        )
        DreamineMapCanvas(
            map = state.currentMap,
            selectedRoomIds = if (state.cleanScope == CleanScope.Rooms) state.selectedRoomIds else emptySet(),
            editTool = MapEditTool.None,
            findRobotActive = state.findRobotActive,
            mapImage = state.mapImage,
            cleanZone = if (state.cleanScope == CleanScope.Zone) state.cleanZone else null,
            cleanSpot = if (state.cleanScope == CleanScope.Spot) state.cleanSpot else null,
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
            title = "Parts & maintenance",
            subtitle = run { val low = state.consumables.count { it.isLow }; if (low == 0) "All parts healthy" else quantityText(dev.rock3r.dreamine.R.plurals.parts_need_attention, low) },
            trailing = {
                TextButton(onClick = { onOpenDetail(DetailTarget.Consumables) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("View care") }
            },
        )
        val sorted = state.consumables.sortedBy { it.remainingPercent }
        val focus = sorted.firstOrNull { it.isLow } ?: sorted.firstOrNull()
        if (focus != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProgressRing(
                    progress = focus.remainingPercent / 100f,
                    modifier = Modifier.size(48.dp),
                    ringColor = if (focus.isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeWidth = 5.dp,
                    contentDescription = "${focus.name} ${focus.remainingPercent}% estimated life remaining",
                ) {
                    Text("${focus.remainingPercent}%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(focus.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    Text(
                        if (focus.isLow) "Replace soon · ${focus.remainingPercent}% estimated life left"
                        else "${focus.remainingPercent}% estimated life left · ${focus.detail}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (focus.isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
            title = "Dock",
            subtitle = state.robot.stationBusyLabel ?: "Ready to clean",
            trailing = { TextButton(onClick = { onOpenDetail(DetailTarget.Dock) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Open") } },
        )
        if (state.robot.stationBusyLabel != null) {
            LinearValueBar(value = state.robot.stationProgress, color = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (state.capabilities.supportsWaterTemperature) {
                DockStat("Water temp", "${state.dock.waterTemperatureC} °C", Modifier.weight(1f))
            } else if (state.dock.mopWashLevel != null) {
                DockStat("Mop wash", RobotCapabilities.mopWashLevelLabel(state.dock.mopWashLevel), Modifier.weight(1f))
            } else if (state.dock.selfCleanAreaSqm != null) {
                DockStat("Wash area", "${state.dock.selfCleanAreaSqm} m²", Modifier.weight(1f))
            }
            if (state.capabilities.dryingTimeOptions.isNotEmpty() || state.demoMode) {
                DockStat("Auto dry", if (state.dock.autoDry) "${state.dock.dryMinutes} min" else "Off", Modifier.weight(1f))
            }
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
                    otaSummaryLabel(state.ota),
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
