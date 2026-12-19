package dev.rock3r.dreamine.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rock3r.dreamine.DreamineViewModel
import dev.rock3r.dreamine.model.BackendConfig
import dev.rock3r.dreamine.model.BackendMode
import dev.rock3r.dreamine.model.ConnectionState
import dev.rock3r.dreamine.model.Consumable
import dev.rock3r.dreamine.model.DockSettings
import dev.rock3r.dreamine.model.DreamineUiState
import dev.rock3r.dreamine.model.MapPoint
import dev.rock3r.dreamine.model.OtaState
import dev.rock3r.dreamine.model.RobotActivity
import dev.rock3r.dreamine.model.RobotCapabilities
import dev.rock3r.dreamine.model.RobotStatus
import dev.rock3r.dreamine.model.SavedMap
import dev.rock3r.dreamine.model.StationCommand
import dev.rock3r.dreamine.model.MapEditTool
import dev.rock3r.dreamine.model.WifiInfo
import dev.rock3r.dreamine.model.WifiSample
import dev.rock3r.dreamine.theme.DreamineTheme
import dev.rock3r.dreamine.ui.components.BannerTone
import dev.rock3r.dreamine.ui.components.DreamineCard
import dev.rock3r.dreamine.ui.components.quantityText
import dev.rock3r.dreamine.ui.components.InfoBanner
import dev.rock3r.dreamine.ui.components.LinearValueBar
import dev.rock3r.dreamine.ui.components.OptionChips
import dev.rock3r.dreamine.ui.components.ProgressRing
import dev.rock3r.dreamine.ui.components.ScreenHeader
import dev.rock3r.dreamine.ui.components.SectionHeader
import dev.rock3r.dreamine.ui.components.StatusPill
import dev.rock3r.dreamine.ui.components.ToggleRow
import dev.rock3r.dreamine.ui.components.ValueSliderRow
import dev.rock3r.dreamine.ui.map.DreamineMapCanvas

@Composable
private fun DetailScaffold(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    showBack: Boolean = true,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth >= 840.dp
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.fillMaxHeight().widthIn(max = 920.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = if (wide) 28.dp else 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ScreenHeader(title = title, subtitle = subtitle, onBack = if (showBack) onBack else null)
                content()
                Spacer(Modifier.height(96.dp))
            }
        }
    }
}

// ---- Dock ------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DockScreen(state: DreamineUiState, viewModel: DreamineViewModel, onBack: () -> Unit, showBack: Boolean = true) {
    val caps = state.capabilities
    DetailScaffold("Dock & station", "Wash, dry, empty and refill settings", onBack, showBack) {
        DreamineCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Station status", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    Text(state.robot.stationBusyLabel ?: "Idle on dock", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("Battery ${state.robot.batteryPercent}% · ${batteryChargingLabel(state.robot)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
                }
                val modeBadge = when {
                    caps.supportsStationMode -> "${state.dock.stationMode} mode"
                    state.dock.mopWashLevel != null -> "${RobotCapabilities.mopWashLevelLabel(state.dock.mopWashLevel)} wash"
                    else -> null
                }
                if (modeBadge != null) {
                    Text(modeBadge, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
                }
            }
            if (state.robot.stationBusyLabel != null) {
                Spacer(Modifier.height(12.dp))
                LinearValueBar(state.robot.stationProgress, color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            }
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (state.robot.stationBusyLabel != null && state.demoMode) {
                    FilledTonalButton(
                        onClick = viewModel::stopStationCycle,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text("Stop cycle") }
                }
                FilledTonalButton(onClick = { viewModel.stationAction("Washing mops", StationCommand.WashMops) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Wash mops") }
                FilledTonalButton(onClick = { viewModel.stationAction("Emptying dust", StationCommand.EmptyDust) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Empty dust") }
                FilledTonalButton(onClick = { viewModel.stationAction("Drying mops · ${state.dock.dryMinutes} min", StationCommand.DryMops) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Dry mops") }
                FilledTonalButton(
                    onClick = { viewModel.stationAction("Emptying waste water", StationCommand.EmptyWater) },
                    enabled = caps.supportsWaterTankDrain && (!caps.supportsDirtyWaterTankStatus || state.dock.dirtyWaterTank != "Not installed"),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("Empty water") }
                FilledTonalButton(onClick = { viewModel.stationAction("Self-cleaning base station", StationCommand.SelfClean) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Clean base") }
            }
        }
        DreamineCard {
            val supplies = dockSupplyRows(state.dock, caps)
            SectionHeader(title = "Tank & supplies", subtitle = "Live status reported by the dock")
            InfoRow("Clean water tank", supplies.cleanWaterTank)
            InfoRow("Dirty water tank", supplies.dirtyWaterTank)
            InfoRow("Dust bag", supplies.dustBag)
            InfoRow("Detergent", supplies.detergent)
            Spacer(Modifier.height(4.dp))
            Text(
                "Tank and bag presence comes from the robot. Fill levels require a local broker connection.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DreamineCard {
            SectionHeader(title = "Automation", subtitle = "What the dock does after each task")
            if (caps.autoEmptyModeOptions.isNotEmpty() || state.demoMode) {
                ToggleRow("Auto empty", "Empty the dustbin into the bag after a clean", state.dock.autoEmpty, viewModel::setAutoEmpty)
            }
            ToggleRow("Auto wash", "Wash the mop pads at the dock", state.dock.autoWash, viewModel::setAutoWash)
            ToggleRow("Auto dry", "Blow-dry the mop pads after washing", state.dock.autoDry, viewModel::setAutoDry)
            if (state.demoMode) {
                ToggleRow("Dust bag drying", "Keep the dust bag compartment dry", state.dock.dustBagDrying, viewModel::setDustBagDrying)
            }
            ToggleRow("Auto refill", "Refill the water tank from the dock supply", state.dock.autoRefill, viewModel::setAutoRefill)
            if (caps.supportsDetergentMix) {
                ToggleRow("Detergent added", "Mix detergent during mop washing", state.dock.detergentAdded, viewModel::setDetergentAdded)
            }
            if (caps.supportsWaterTemperature) {
                ToggleRow("Hot water wash", "Use heated water for pad washing", state.dock.hotWaterWash, viewModel::setHotWaterWash)
            }
            if (caps.supportsSilentDry) {
                ToggleRow("Silent dry", "Run drying quietly", state.dock.silentDry, viewModel::setSilentDry, enabled = state.dock.autoDry)
            }
        }
        val showAutoEmptyFreq = caps.autoEmptyModeOptions.isNotEmpty()
        val showMopWashFreq = caps.supportsMopWashFrequency
        val selfCleanRange = if (!showMopWashFreq) caps.selfCleanAreaRange else null
        val showStationMode = caps.supportsStationMode
        val showMopWashLevel = caps.mopWashLevelOptions.isNotEmpty()
        if (showAutoEmptyFreq || showMopWashFreq || selfCleanRange != null || showStationMode || showMopWashLevel) {
            DreamineCard {
                SectionHeader(title = "Station frequencies & mode", subtitle = "How often the dock empties, washes and dries")
                var hasPrevious = false
                if (showAutoEmptyFreq) {
                    val emptyLabels = caps.autoEmptyModeOptions.map { RobotCapabilities.autoEmptyModeLabel(it) }
                    SettingLabel("Auto-empty frequency")
                    OptionChips(
                        options = emptyLabels,
                        selected = state.dock.emptyFrequency,
                        onSelect = viewModel::setEmptyFrequency,
                        label = { it },
                    )
                    hasPrevious = true
                }
                if (showMopWashFreq) {
                    if (hasPrevious) Spacer(Modifier.height(12.dp))
                    SettingLabel("Mop wash frequency")
                    OptionChips(
                        options = listOf("By area", "By time", "By room"),
                        selected = state.dock.mopWashFrequency,
                        onSelect = viewModel::setMopWashFrequency,
                        label = { it },
                    )
                    hasPrevious = true
                } else if (selfCleanRange != null) {
                    if (hasPrevious) Spacer(Modifier.height(12.dp))
                    val area = (state.dock.selfCleanAreaSqm ?: 20).coerceIn(selfCleanRange)
                    ValueSliderRow(
                        title = "Self-clean area",
                        valueLabel = "$area m²",
                        onDecrease = { viewModel.setSelfCleanArea((area - 5).coerceAtLeast(selfCleanRange.first)) },
                        onIncrease = { viewModel.setSelfCleanArea((area + 5).coerceAtMost(selfCleanRange.last)) },
                        canDecrease = area > selfCleanRange.first,
                        canIncrease = area < selfCleanRange.last,
                    )
                    hasPrevious = true
                }
                if (showStationMode) {
                    if (hasPrevious) Spacer(Modifier.height(12.dp))
                    SettingLabel("Station washing mode")
                    OptionChips(
                        options = listOf("Light", "Standard", "Deep"),
                        selected = state.dock.stationMode,
                        onSelect = viewModel::setStationMode,
                        label = { it },
                    )
                    hasPrevious = true
                }
                if (showMopWashLevel) {
                    if (hasPrevious) Spacer(Modifier.height(12.dp))
                    SettingLabel("Mop wash level")
                    OptionChips(
                        options = caps.mopWashLevelOptions,
                        selected = state.dock.mopWashLevel ?: caps.mopWashLevelOptions.first(),
                        onSelect = viewModel::setMopWashLevel,
                        label = { RobotCapabilities.mopWashLevelLabel(it) },
                    )
                }
            }
        }
        val showWaterTemp = caps.supportsWaterTemperature
        val showDryingTime = caps.dryingTimeOptions.isNotEmpty()
        if (showWaterTemp || showDryingTime) {
            DreamineCard {
                SectionHeader(title = "Temperatures & timing", subtitle = "Dock cycle parameters")
                if (showWaterTemp) {
                    if (state.dock.hotWaterWash) {
                        ValueSliderRow(
                            title = "Wash temperature",
                            valueLabel = "${state.dock.waterTemperatureC} °C",
                            onDecrease = { viewModel.setWaterTemperature(state.dock.waterTemperatureC - 5) },
                            onIncrease = { viewModel.setWaterTemperature(state.dock.waterTemperatureC + 5) },
                            canDecrease = state.dock.waterTemperatureC > 40,
                            canIncrease = state.dock.waterTemperatureC < 80,
                        )
                    } else {
                        InfoRow("Wash temperature", "Off · hot water wash disabled")
                    }
                }
                if (showDryingTime) {
                    if (state.dock.autoDry) {
                        ValueSliderRow(
                            title = "Dry duration",
                            valueLabel = "${state.dock.dryMinutes} min",
                            onDecrease = { viewModel.setDryMinutes(state.dock.dryMinutes - 10) },
                            onIncrease = { viewModel.setDryMinutes(state.dock.dryMinutes + 10) },
                            canDecrease = state.dock.dryMinutes > 60,
                            canIncrease = state.dock.dryMinutes < 240,
                        )
                    } else {
                        InfoRow("Dry duration", "Off · auto dry disabled")
                    }
                }
            }
        }
    }
}

// ---- Consumables -----------------------------------------------------------

@Composable
fun ConsumablesScreen(state: DreamineUiState, viewModel: DreamineViewModel, onBack: () -> Unit, showBack: Boolean = true) {
    var pendingResetId by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingResetAll by rememberSaveable { mutableStateOf(false) }
    val pendingReset = pendingResetId?.let { id -> state.consumables.firstOrNull { it.id == id } }
    DetailScaffold("Consumables", "Remaining life and resets", onBack, showBack) {
        val sortedConsumables = state.consumables.sortedBy { it.remainingPercent }
        val low = state.consumables.count { it.isLow }
        DreamineCard(containerColor = if (low > 0) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    if (low > 0) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = if (low > 0) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Column(Modifier.weight(1f)) {
                    Text(if (low > 0) quantityText(dev.rock3r.dreamine.R.plurals.parts_need_attention, low) else "All parts healthy", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = if (low > 0) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(if (state.demoMode) "Resets are recorded locally on the robot" else "Resets are sent to Home Assistant", style = MaterialTheme.typography.bodySmall, color = (if (low > 0) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer).copy(alpha = 0.8f))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            sortedConsumables.forEach { item ->
                DreamineCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        val color = when {
                            item.remainingPercent <= 20 -> MaterialTheme.colorScheme.error
                            item.remainingPercent <= 40 -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        }
                        ProgressRing(
                            progress = item.remainingPercent / 100f,
                            modifier = Modifier.size(58.dp),
                            ringColor = color,
                            strokeWidth = 6.dp,
                            contentDescription = "${item.name} ${item.remainingPercent}% remaining",
                        ) {
                            Text("${item.remainingPercent}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                            Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (item.isLow) {
                                Text("Replace or reset soon", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        FilledTonalButton(
                            onClick = { pendingResetId = item.id },
                            enabled = item.remainingPercent < 100,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text("Reset") }
                    }
                }
            }
            TextButton(
                onClick = { pendingResetAll = true },
                modifier = Modifier.align(Alignment.End).defaultMinSize(minHeight = 48.dp),
            ) { Text("Reset all consumables") }
        }
    }
    if (pendingResetAll) {
        AlertDialog(
            onDismissRequest = { pendingResetAll = false },
            title = { Text("Reset all consumables?") },
            text = { Text("Mark every part as new. Reset only after actually replacing or cleaning the parts.") },
            confirmButton = { Button(
                onClick = { viewModel.resetAllConsumables(); pendingResetAll = false },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text("Reset all") } },
            dismissButton = { TextButton(onClick = { pendingResetAll = false }) { Text("Cancel") } },
        )
    }
    pendingReset?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingResetId = null },
            title = { Text("Reset ${item.name}?") },
            text = { Text("This tells the robot the part is new. Reset only after replacing or cleaning it.") },
            confirmButton = {
                Button(
                    onClick = { viewModel.resetConsumable(item.id); pendingResetId = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { pendingResetId = null }) { Text("Cancel") } },
        )
    }
}

// ---- OTA -------------------------------------------------------------------

@Composable
fun OtaScreen(state: DreamineUiState, viewModel: DreamineViewModel, onBack: () -> Unit, showBack: Boolean = true) {
    val motion = DreamineTheme.motion
    DetailScaffold("Firmware & OTA", "Local metadata watcher and update cache", onBack, showBack) {
        DreamineCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Installed firmware", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    Text(state.ota.currentVersion, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        when {
                            !state.ota.hasChecked -> "Not checked yet"
                            state.ota.hasUpdate -> "Update ${state.ota.latestVersion} is available"
                            else -> "Up to date · checked ${state.ota.lastCheckedLabel}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f),
                    )
                }
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f), modifier = Modifier.size(54.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = state.ota.checking,
                            transitionSpec = { motion.contentSwap() },
                            label = "otaCheckIcon",
                        ) { checking ->
                            if (checking) {
                                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                            } else {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = viewModel::checkOta,
                enabled = !state.ota.checking && state.demoMode,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        !state.demoMode -> "OTA sidecar not connected"
                        state.ota.checking -> "Checking firmware metadata…"
                        else -> "Check for firmware updates"
                    },
                )
            }
        }
        DreamineCard {
            SectionHeader(title = "Release notes", subtitle = "${state.ota.firmwareType} · ${state.ota.currentVersion}")
            Text(if (state.ota.hasChecked) state.ota.changelog else "Run a check to load firmware metadata and release notes.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            SettingsRow("Last checked", if (state.ota.hasChecked) state.ota.lastCheckedLabel else "Never")
            SettingsRow("Firmware channel", state.ota.firmwareType)
            SettingsRow("Local image cache", state.ota.cachedImageVersion ?: "No newer image cached")
        }
        DreamineCard {
            SectionHeader(title = "Local OTA sidecar", subtitle = state.ota.sidecarStatus)
            InfoBanner(state.ota.note)
            Spacer(Modifier.height(10.dp))
            Text(
                "The sidecar polls the vendor cloud for firmware metadata and caches an image when a new release appears. Installing an update is not triggered from this screen yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---- Wi-Fi -----------------------------------------------------------------

@Composable
fun WifiScreen(state: DreamineUiState, viewModel: DreamineViewModel, onBack: () -> Unit, showBack: Boolean = true) {
    val wifi = state.wifi
    var pendingSsid by rememberSaveable { mutableStateOf<String?>(null) }
    pendingSsid?.let { ssid ->
        AlertDialog(
            onDismissRequest = { pendingSsid = null },
            title = { Text("Switch Wi-Fi network?") },
            text = { Text("Connecting the robot to $ssid can drop its LAN connection for a moment. If this is a live robot, make sure the dock can still reach it before switching.") },
            confirmButton = {
                Button(onClick = { viewModel.connectWifi(ssid); pendingSsid = null }) { Text("Connect") }
            },
            dismissButton = { TextButton(onClick = { pendingSsid = null }) { Text("Cancel") } },
        )
    }
    DetailScaffold("Wi-Fi management", "Connection, saved networks and signal map", onBack, showBack) {
        if (!state.demoMode) {
            DreamineCard {
                SectionHeader(title = "Not available in live mode", subtitle = "Home Assistant's REST API does not expose robot Wi-Fi scanning")
                Text(
                    "The robot is connected through Home Assistant right now. Live Wi-Fi details, saved networks and the signal heatmap become available with MOVA Local.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@DetailScaffold
        }
        DreamineCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(52.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(wifi.connectedSsid, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("${wifi.ipAddress} · ${wifi.band}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill("${wifi.linkQualityPercent}%", containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.height(14.dp))
            LinearValueBar(wifi.linkQualityPercent / 100f, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            InfoRow("MAC address", wifi.mac)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                InfoCell("Channel", wifi.channel, Modifier.weight(1f))
                InfoCell("Quality", "${wifi.linkQualityPercent}%", Modifier.weight(1f))
                InfoCell("Signal", "${wifi.rssiDbm} dBm", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = viewModel::refreshWifi, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Refresh Wi-Fi scan")
            }
        }
        DreamineCard {
            SectionHeader(title = "Wi-Fi signal map", subtitle = "Measured signal overlaid on ${state.currentMap.name}")
            WifiSignalMap(wifi, state.currentMap, Modifier.fillMaxWidth().height(280.dp))
            Spacer(Modifier.height(10.dp))
            InfoBanner(wifi.recommendation, tone = BannerTone.Success)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SignalLegend("Strong", MaterialTheme.colorScheme.primary)
                SignalLegend("Fair", MaterialTheme.colorScheme.tertiary)
                SignalLegend("Weak", MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(6.dp))
            val strong = wifi.signalSamples.count { it.strength > 0.8f }
            val fair = wifi.signalSamples.count { it.strength > 0.55f && it.strength <= 0.8f }
            val weak = wifi.signalSamples.count { it.strength <= 0.55f }
            Text(
                "Measured rooms: $strong strong · $fair fair · $weak weak signal. Unmeasured rooms are unknown.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DreamineCard {
            SectionHeader(title = "Saved networks", subtitle = "Switch the robot to a known network")
            wifi.savedNetworks.forEach { network ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(network.ssid, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            if (network.connected) StatusPill("Connected", containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                        }
                        Text("${network.band} · channel ${network.channel} · ${network.rssiDbm} dBm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!network.connected) {
                        FilledTonalButton(
                            onClick = { pendingSsid = network.ssid },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text("Connect") }
                    }
                }
            }
        }
    }
}

@Composable
private fun WifiSignalMap(wifi: WifiInfo, map: SavedMap, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val textMeasurer = rememberTextMeasurer()
    val ap = MapPoint(0.30f, 0.72f)
    val robot = map.robotPosition
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(scheme.surfaceContainerLow)
            .semantics { contentDescription = "Wi-Fi signal map on ${map.name}: access point at lower left, robot at its room position, ${wifi.rssiDbm} dBm" },
    ) {
        Canvas(Modifier.fillMaxSize().padding(12.dp)) {
            val pad = 8.dp.toPx()
            val side = minOf(size.width, size.height) - pad * 2
            val ox = (size.width - side) / 2f
            val oy = (size.height - side) / 2f
            fun px(p: MapPoint) = Offset(ox + p.x * side, oy + p.y * side)

            // Actual floor-plan rooms
            map.rooms.forEachIndexed { idx, room ->
                val path = androidx.compose.ui.graphics.Path().apply {
                    room.polygon.forEachIndexed { i, p ->
                        val o = px(p)
                        if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
                    }
                    close()
                }
                drawPath(path, color = scheme.surfaceContainerHighest.copy(alpha = 0.55f))
                drawPath(path, color = scheme.outline.copy(alpha = 0.55f), style = Stroke(1.3.dp.toPx()))
                val cx = room.polygon.map { it.x }.average().toFloat()
                val cy = room.polygon.map { it.y }.average().toFloat()
                val center = px(MapPoint(cx, cy))
                val roomLabel = textMeasurer.measure(AnnotatedString(room.name), style = TextStyle(color = scheme.onSurfaceVariant, fontSize = 8.sp, fontWeight = FontWeight.Medium), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (side * 0.24f).toInt().coerceAtLeast(1)))
                drawText(roomLabel, topLeft = Offset(center.x - roomLabel.size.width / 2f, center.y - roomLabel.size.height / 2f))
            }

            // Signal blobs aligned with room geometry
            wifi.signalSamples.forEach { s ->
                val center = px(MapPoint(s.x, s.y))
                val color = when {
                    s.strength > 0.8f -> scheme.primary
                    s.strength > 0.55f -> scheme.tertiary
                    else -> scheme.error
                }
                drawCircle(color.copy(alpha = 0.08f + s.strength * 0.10f), radius = side * 0.11f, center = center)
                drawCircle(color.copy(alpha = 0.22f), radius = side * 0.042f, center = center)
                drawCircle(color, radius = 3.dp.toPx(), center = center)
            }

            // Range rings from the AP
            val apPx = px(ap)
            for (i in 1..3) {
                drawCircle(scheme.primary.copy(alpha = 0.20f), radius = side * 0.16f * i, center = apPx, style = Stroke(1.dp.toPx()))
            }
            drawCircle(scheme.surfaceContainerLowest, radius = 10.dp.toPx(), center = apPx)
            drawCircle(scheme.primary, radius = 8.dp.toPx(), center = apPx)
            drawLine(scheme.onPrimary, apPx + Offset(-4.dp.toPx(), 0f), apPx + Offset(4.dp.toPx(), 0f), strokeWidth = 2.dp.toPx())
            drawLine(scheme.onPrimary, apPx + Offset(0f, -4.dp.toPx()), apPx + Offset(0f, 4.dp.toPx()), strokeWidth = 2.dp.toPx())
            // Robot marker
            val robotPx = px(robot)
            drawCircle(scheme.surfaceContainerLowest, radius = 11.dp.toPx(), center = robotPx)
            drawCircle(scheme.primary, radius = 7.dp.toPx(), center = robotPx)
            drawCircle(scheme.onPrimary.copy(alpha = 0.7f), radius = 2.5.dp.toPx(), center = robotPx)
            drawLine(scheme.primary.copy(alpha = 0.5f), apPx, robotPx, strokeWidth = 1.3.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5f, 6f)))

            val labelStyle = TextStyle(color = scheme.onSurface, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            val apLabel = textMeasurer.measure(AnnotatedString("AP"), style = labelStyle)
            val robotLabel = textMeasurer.measure(AnnotatedString("Robot"), style = labelStyle)
            drawText(apLabel, topLeft = Offset((apPx.x - apLabel.size.width / 2f).coerceIn(0f, size.width - apLabel.size.width), (apPx.y + 12.dp.toPx()).coerceAtMost(size.height - apLabel.size.height)))
            drawText(robotLabel, topLeft = Offset((robotPx.x - robotLabel.size.width / 2f).coerceIn(0f, size.width - robotLabel.size.width), (robotPx.y - 14.dp.toPx() - robotLabel.size.height).coerceAtLeast(0f)))
        }
    }
}

@Composable
private fun SignalLegend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- Matter ----------------------------------------------------------------

@Composable
fun MatterScreen(state: DreamineUiState, viewModel: DreamineViewModel, onBack: () -> Unit, showBack: Boolean = true) {
    var pendingUnpair by rememberSaveable { mutableStateOf(false) }
    if (pendingUnpair) {
        AlertDialog(
            onDismissRequest = { pendingUnpair = false },
            title = { Text("Unpair Matter?") },
            text = { Text("Connected Matter controllers will lose access until you pair again with the current code.") },
            confirmButton = { Button(
                onClick = { viewModel.toggleMatterPaired(); pendingUnpair = false },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text("Unpair") } },
            dismissButton = { TextButton(onClick = { pendingUnpair = false }) { Text("Cancel") } },
        )
    }
    DetailScaffold("Matter", "Local Matter bridge status and pairing", onBack, showBack) {
        DreamineCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), modifier = Modifier.size(52.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Sensors, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text("Matter bridge", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(state.matter.bridgeName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
                    Text(state.matter.version, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
                }
                StatusPill(
                    if (state.matter.paired) "Paired" else "Not paired",
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        if (!state.matter.available) {
            DreamineCard {
                SectionHeader(title = "Not available", subtitle = "Matter bridge is not exposed by this broker right now")
                Text("Enable Matter in the local bridge to pair Dreamine with Home Assistant or another controller.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@DetailScaffold
        }
        DreamineCard {
            val context = LocalContext.current
            SectionHeader(title = "Pairing code", subtitle = "Use this code in Home Assistant or another Matter controller")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SelectionContainer(Modifier.weight(1f)) {
                    Text(
                        state.matter.pairingCode,
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                FilledTonalButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Matter pairing code", state.matter.pairingCode))
                        Toast.makeText(context, "Pairing code copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("Copy") }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = viewModel::regenerateMatterCode,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 50.dp),
                ) { Text("New code") }
                OutlinedButton(
                    onClick = { if (state.matter.paired) pendingUnpair = true else viewModel.toggleMatterPaired() },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = if (state.matter.paired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 50.dp),
                ) { Text(if (state.matter.paired) "Unpair" else "Mark paired") }
            }
        }
        DreamineCard {
            SectionHeader(title = "How it works", subtitle = "Local-only Matter")
            Text(state.matter.note, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            InfoBanner("The local broker exposes Matter through Home Assistant. Keeping the robot offline from the vendor cloud does not disable local Matter control.")
        }
    }
}

// ---- Find robot ------------------------------------------------------------

@Composable
fun FindRobotScreen(state: DreamineUiState, viewModel: DreamineViewModel, onBack: () -> Unit, showBack: Boolean = true) {
    val activeCardColor by animateColorAsState(
        if (state.findRobotActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        DreamineTheme.motion.colour(),
        label = "findRobotCard",
    )
    val iconScale by animateFloatAsState(
        if (state.findRobotActive) 1.14f else 1f,
        DreamineTheme.motion.fastSpatial(),
        label = "findRobotIcon",
    )
    DetailScaffold("Find robot", "Locate the vacuum by sound and light", onBack, showBack) {
        DreamineCard(containerColor = activeCardColor) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Surface(shape = CircleShape, color = if (state.findRobotActive) MaterialTheme.colorScheme.surface.copy(alpha = 0.75f) else MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(82.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = if (state.findRobotActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(38.dp))
                    }
                }
                Text(
                    if (state.findRobotActive) "Ringing in ${state.robot.currentRoom}" else "Robot is ready to locate",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state.findRobotActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    if (state.findRobotActive) "The robot will stop automatically in a few seconds. Tap below to stop it now."
                    else "The robot plays a sound and flashes its status light. The locator stops automatically after 12 seconds.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = (if (state.findRobotActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.85f),
                )
                Button(
                    onClick = viewModel::toggleFindRobot,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 54.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.findRobotActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        contentColor = if (state.findRobotActive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                    ),
                ) { Text(if (state.findRobotActive) "Stop locator" else "Ring robot") }
            }
        }
        DreamineCard {
            SectionHeader(title = "Where it is", subtitle = "${state.robot.currentRoom} · ${state.currentMap.name}")
            DreamineMapCanvas(
                map = state.currentMap,
                selectedRoomIds = emptySet(),
                editTool = MapEditTool.None,
                findRobotActive = state.findRobotActive,
                mapImage = state.mapImage,
                modifier = Modifier.fillMaxWidth().height(260.dp),
                compact = true,
                showControls = false,
                interactive = false,
            )
            Spacer(Modifier.height(10.dp))
            SettingsRow("Battery", "${state.robot.batteryPercent}% · ${batteryChargingLabel(state.robot)}")
            SettingsRow("Status", state.robot.activity.label)
        }
    }
}

// ---- Robot preferences -----------------------------------------------------

@Composable
fun RobotPreferencesScreen(state: DreamineUiState, viewModel: DreamineViewModel, onBack: () -> Unit, showBack: Boolean = true) {
    var showDndDialog by rememberSaveable { mutableStateOf(false) }
    var startDraft by rememberSaveable { mutableStateOf(state.dndStart) }
    var endDraft by rememberSaveable { mutableStateOf(state.dndEnd) }
    if (showDndDialog) {
        AlertDialog(
            onDismissRequest = { showDndDialog = false },
            title = { Text("Do Not Disturb hours") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = startDraft, onValueChange = { startDraft = it }, label = { Text("Start (HH:mm)") }, singleLine = true)
                    OutlinedTextField(value = endDraft, onValueChange = { endDraft = it }, label = { Text("End (HH:mm)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.setDndTimes(startDraft, endDraft); showDndDialog = false },
                    enabled = startDraft.isNotBlank() && endDraft.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showDndDialog = false }) { Text("Cancel") } },
        )
    }
    DetailScaffold("Robot preferences", "Quiet hours, safety and voice controls", onBack, showBack) {
        DreamineCard {
            SectionHeader(title = "Do Not Disturb", subtitle = "Quiet hours · ${state.dndStart}–${state.dndEnd}")
            ToggleRow("Quiet hours", "Mute prompts and reduce dock noise", state.dndEnabled, viewModel::setDnd)
            if (state.demoMode || state.capabilities.supportsDndTimes) {
                OutlinedButton(
                    onClick = { startDraft = state.dndStart; endDraft = state.dndEnd; showDndDialog = true },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("Edit hours") }
            } else {
                Text(
                    "DND hours aren't writable through Home Assistant for this robot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DreamineCard {
            SectionHeader(title = "Safety & behavior")
            ToggleRow("Child lock", "Block physical button presses on the robot", state.childLock, viewModel::setChildLock)
            ToggleRow("Auto-resume", "Continue cleaning after recharging or moving", state.resumeCleaning, viewModel::setResumeCleaning)
        }
        DreamineCard {
            SectionHeader(title = "Voice & sound")
            ToggleRow("Voice assistant", "Robot listens for voice prompts", state.voiceAssistant, viewModel::setVoiceAssistant)
            ValueSliderRow(
                title = "Prompt volume",
                valueLabel = "${state.volume}%",
                onDecrease = { viewModel.setVolume(state.volume - 10) },
                onIncrease = { viewModel.setVolume(state.volume + 10) },
                canDecrease = state.volume > 0,
                canIncrease = state.volume < 100,
            )
        }
        val carpetOptions = state.capabilities.carpetCleaningOptions.map { RobotCapabilities.carpetPolicyLabel(it) }
        if (carpetOptions.isNotEmpty()) {
            DreamineCard {
                SectionHeader(title = "Carpet policy", subtitle = "Default behavior on detected carpets")
                OptionChips(
                    options = carpetOptions,
                    selected = state.carpetPolicy,
                    onSelect = viewModel::setCarpetPolicy,
                    label = { it },
                )
            }
        }
    }
}

// ---- History ---------------------------------------------------------------

@Composable
fun HistoryScreen(state: DreamineUiState, onBack: () -> Unit, showBack: Boolean = true) {
    DetailScaffold("Cleaning history", "Recent runs and recorded totals", onBack, showBack) {
        if (state.history.isEmpty()) {
            DreamineCard {
                if (!state.demoMode && !state.capabilities.hasCleaningHistory) {
                    SectionHeader(title = "Not reported", subtitle = "Cleaning history sensor is not exposed by Home Assistant")
                    Text("Expose sensor.*_cleaning_history in the Home Assistant integration to see recent runs here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    SectionHeader(title = "No runs yet", subtitle = "Complete a clean to see it here")
                    Text("History appears once a cleaning task finishes and the robot syncs its map.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            val totalArea = state.history.sumOf { it.areaSqM.toDouble() }.toFloat()
            val totalMinutes = state.history.sumOf { it.durationMinutes }
            DreamineCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Recent cleanings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("${quantityText(dev.rock3r.dreamine.R.plurals.recent_runs, state.history.size)}${if (state.demoMode) "" else " · live from Home Assistant"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
                        }
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    if (totalArea > 0f || totalMinutes > 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            HistoryStat("Recorded runs", state.history.size.toString(), Modifier.weight(1f))
                            HistoryStat("Area", "%.0f m²".format(totalArea), Modifier.weight(1f))
                            HistoryStat("Time", "${totalMinutes} min", Modifier.weight(1f))
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.history.forEach { entry ->
                    DreamineCard(contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(42.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp))
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(entry.dateLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(entry.mode, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (entry.areaSqM > 0f || entry.durationMinutes > 0) {
                                    Text(buildString {
                                        if (entry.areaSqM > 0f) append("%.1f m²".format(entry.areaSqM))
                                        if (entry.areaSqM > 0f && entry.durationMinutes > 0) append(" · ")
                                        if (entry.durationMinutes > 0) append("${entry.durationMinutes} min")
                                    }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.status.isNotBlank() && !entry.status.equals("Completed", ignoreCase = true)) {
                                StatusPill(entry.status, containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)).padding(10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

// ---- Device info & connection ----------------------------------------------

@Composable
fun DeviceInfoScreen(state: DreamineUiState, viewModel: DreamineViewModel, onBack: () -> Unit, showBack: Boolean = true) {
    val info = state.deviceInfo
    val config = state.backendConfig
    var baseUrl by rememberSaveable(config.mode, config.baseUrl) { mutableStateOf(config.baseUrl) }
    var token by rememberSaveable(config.mode, config.token) { mutableStateOf(config.token) }
    var vacuumEntity by rememberSaveable(config.mode, config.vacuumEntity) { mutableStateOf(config.vacuumEntity) }
    var cameraEntity by rememberSaveable(config.mode, config.cameraEntity) { mutableStateOf(config.cameraEntity) }
    var showToken by rememberSaveable { mutableStateOf(false) }
    val connection = state.connection
    DetailScaffold("Device information", "Identity, firmware and backend connection", onBack, showBack) {
        DreamineCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(info.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(info.model, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Region ${info.region} · ${info.connectionLabel}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
            }
        }
        DreamineCard {
            SectionHeader(title = "Backend connection", subtitle = when (connection) {
                ConnectionState.Demo -> "Demo state · controls are simulated"
                ConnectionState.Connecting -> "Connecting and testing the token…"
                ConnectionState.Connected -> "Live · polling the real vacuum through Home Assistant"
                ConnectionState.Reconnecting -> "Reconnecting to Home Assistant…"
                ConnectionState.AuthFailed -> "Authentication failed · check the long-lived token"
                is ConnectionState.Error -> connection.message
            })
            StatusPill(
                when (connection) {
                    ConnectionState.Demo -> "Demo"
                    ConnectionState.Connecting -> "Connecting"
                    ConnectionState.Connected -> "Live"
                    ConnectionState.Reconnecting -> "Reconnecting"
                    ConnectionState.AuthFailed -> "Auth failed"
                    is ConnectionState.Error -> "Offline"
                },
                containerColor = if (connection == ConnectionState.Connected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (connection == ConnectionState.Connected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            InfoBanner("Connect to Home Assistant to test on the live robot without changing its cloud setup. Status and map are read live; controls call the existing integration.", tone = BannerTone.Info)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("Home Assistant URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("Long-lived access token") },
                singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showToken = !showToken }) { Text(if (showToken) "Hide" else "Show") }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = vacuumEntity,
                onValueChange = { vacuumEntity = it },
                label = { Text("Vacuum entity") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = cameraEntity,
                onValueChange = { cameraEntity = it },
                label = { Text("Map camera entity") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        viewModel.connectBackend(
                            BackendConfig(
                                mode = BackendMode.HomeAssistant,
                                baseUrl = baseUrl,
                                token = token,
                                vacuumEntity = vacuumEntity,
                                cameraEntity = cameraEntity,
                            ),
                        )
                    },
                    enabled = baseUrl.isNotBlank() && token.isNotBlank() && connection != ConnectionState.Connecting,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 50.dp),
                ) { Text(if (connection == ConnectionState.Connected) "Reconnect" else "Connect & test") }
                if (!state.demoMode) {
                    OutlinedButton(
                        onClick = viewModel::disconnectBackend,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 50.dp),
                    ) { Text("Use demo") }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Token and URL are stored in this app's private preferences on this device. Nothing is sent anywhere except your Home Assistant URL.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DreamineCard {
            SectionHeader(title = "Robot")
            InfoRow("Name", info.name)
            InfoRow("Model", info.model)
            InfoRow("Firmware", info.firmware)
            InfoRow("Hardware", info.hardware)
            InfoRow("Device ID", info.did)
            InfoRow("Serial", info.serialMasked)
            InfoRow("MAC address", info.mac)
            InfoRow("IP address", info.ip)
            InfoRow("Region", info.region)
        }
        DreamineCard {
            SectionHeader(title = "MOVA Local (staging)", subtitle = "Configured in the MOVA Local add-on")
            InfoRow("HTTPS API", "${info.localBrokerHost}:${info.localBrokerPort}")
            InfoRow("MQTT broker", "${info.localBrokerHost}:${info.mqttPort}")
            InfoRow("Current backend", if (state.demoMode) "Demo data (robot still on vendor cloud)" else "Home Assistant live / vendor cloud")
            InfoRow("OTA sidecar", state.ota.sidecarStatus)
            Spacer(Modifier.height(4.dp))
            Text("Camera and live video are not included.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---- shared rows -----------------------------------------------------------

@Composable
private fun SettingsRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }
}

@Composable
private fun InfoCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
private fun SettingLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(6.dp))
}

internal data class DockSupplyRows(
    val cleanWaterTank: String,
    val dirtyWaterTank: String,
    val dustBag: String,
    val detergent: String,
)

internal fun dockSupplyRows(dock: DockSettings, caps: RobotCapabilities): DockSupplyRows = DockSupplyRows(
    cleanWaterTank = supplyStatus(if (caps.supportsCleanWaterTankStatus) dock.cleanWaterTank else "Not reported"),
    dirtyWaterTank = supplyStatus(if (caps.supportsDirtyWaterTankStatus) dock.dirtyWaterTank else "Not reported"),
    dustBag = supplyStatus(if (caps.supportsDustBagStatus) dock.dustBag else "Not reported"),
    detergent = supplyStatus(if (caps.supportsDetergentStatus) dock.detergent else "Not reported"),
)

internal fun batteryChargingLabel(robot: RobotStatus): String = when {
    robot.isCharging || robot.activity == RobotActivity.Charging -> "charging"
    robot.activity == RobotActivity.Docked -> "ready on dock"
    else -> "on battery"
}

internal fun supplyStatus(value: String): String = when {
    value.equals("Installed", ignoreCase = true) -> "Detected · level unknown"
    value.equals("Not reported", ignoreCase = true) || value.isBlank() -> "Not reported by integration"
    else -> value
}

internal fun otaSummaryLabel(ota: OtaState): String = when {
    ota.hasUpdate -> "Update available · ${ota.latestVersion}"
    !ota.hasChecked -> "Firmware ${ota.currentVersion} · not checked"
    else -> "Up to date · ${ota.currentVersion}"
}
