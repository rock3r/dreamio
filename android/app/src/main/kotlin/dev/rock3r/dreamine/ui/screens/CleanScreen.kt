package dev.rock3r.dreamine.ui.screens

import android.app.TimePickerDialog

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DryCleaning
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rock3r.dreamine.model.CleanOrder
import dev.rock3r.dreamine.model.CleanScope
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.DreamineUiState
import dev.rock3r.dreamine.model.MopHumidity
import dev.rock3r.dreamine.model.RobotActivity
import dev.rock3r.dreamine.model.SuctionLevel
import dev.rock3r.dreamine.model.WaterLevel
import dev.rock3r.dreamine.theme.DreamineTheme
import dev.rock3r.dreamine.ui.components.BannerTone
import dev.rock3r.dreamine.ui.components.DreamineCard
import dev.rock3r.dreamine.ui.components.quantityText
import dev.rock3r.dreamine.ui.components.InfoBanner
import dev.rock3r.dreamine.ui.components.OptionChips
import dev.rock3r.dreamine.ui.components.ScreenHeader
import dev.rock3r.dreamine.ui.components.SectionHeader
import dev.rock3r.dreamine.ui.components.ToggleRow
import dev.rock3r.dreamine.ui.components.ValueSliderRow

@Composable
fun CleanScreen(
    state: DreamineUiState,
    onSetType: (CleanType) -> Unit,
    onSetScope: (CleanScope) -> Unit,
    onToggleRoom: (Int) -> Unit,
    onSetSuction: (SuctionLevel) -> Unit,
    onSetWater: (WaterLevel) -> Unit,
    onSetHumidity: (MopHumidity) -> Unit,
    onSetPasses: (Int) -> Unit,
    onSetCleanGenius: (Boolean) -> Unit,
    onSetEdge: (Boolean) -> Unit,
    onSetCarpetBoost: (Boolean) -> Unit,
    onSetObstacle: (Boolean) -> Unit,
    onSetOrder: (CleanOrder) -> Unit,
    schedules: List<dev.rock3r.dreamine.model.ScheduleItem> = emptyList(),
    onToggleSchedule: (Int) -> Unit = {},
    onSaveSchedule: (Int?, String, String, String) -> Unit = { _, _, _, _ -> },
    onDeleteSchedule: (Int) -> Unit = {},
    onStart: () -> Unit,
    onPause: () -> Unit,
    onOpenMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth >= 760.dp
        val scroll = rememberScrollState()
        val left: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ScreenHeader(title = "Clean")
                CleanTypeCard(state.cleanType, state.cleanTypeEditable, onSetType)
                ScopeCard(state, onSetScope, onToggleRoom, onOpenMap)
            }
        }
        val right: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (wide) Spacer(Modifier.height(12.dp))
                SchedulesCard(state.schedules, onToggleSchedule, onSaveSchedule, onDeleteSchedule, live = !state.demoMode)
                SettingsCard(
                    state,
                    onSetSuction, onSetWater, onSetHumidity, onSetPasses,
                    onSetCleanGenius, onSetEdge, onSetCarpetBoost, onSetObstacle, onSetOrder,
                )
            }
        }
        Column(modifier = Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (wide) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        Column(Modifier.weight(1f).verticalScroll(scroll)) {
                            left(Modifier.fillMaxWidth())
                            Spacer(Modifier.height(32.dp))
                        }
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            right(Modifier.fillMaxWidth())
                            Spacer(Modifier.height(32.dp))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        left(Modifier)
                        right(Modifier)
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
            SummaryCard(
                state = state,
                onStart = onStart,
                onPause = onPause,
                onOpenMap = onOpenMap,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = if (wide) 16.dp else 12.dp),
            )
        }
    }
}

@Composable
private fun CleanTypeCard(selected: CleanType, editable: Boolean, onSelect: (CleanType) -> Unit) {
    val motion = DreamineTheme.motion
    DreamineCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        SectionHeader(
            title = "Cleaning method",
            subtitle = if (editable) null else "View only · change it on the robot",
        )
        val stacked = LocalDensity.current.fontScale >= 1.3f
        val rows = if (stacked) CleanType.entries.map { listOf(it) } else CleanType.entries.chunked(2)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.selectableGroup()) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { type ->
                        val isSelected = type == selected
                        val icon: ImageVector = when (type) {
                            CleanType.Vacuum -> Icons.Rounded.Air
                            CleanType.Mop -> Icons.Rounded.WaterDrop
                            CleanType.VacuumThenMop -> Icons.Rounded.CleaningServices
                            CleanType.MopAfterSweep -> Icons.Rounded.Layers
                        }
                        val cardColor by animateColorAsState(
                            if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            motion.colour(),
                            label = "cleanTypeColor",
                        )
                        val borderColor by animateColorAsState(
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            motion.colour(),
                            label = "cleanTypeBorder",
                        )
                        Surface(
                            onClick = { onSelect(type) },
                            enabled = editable,
                            shape = RoundedCornerShape(20.dp),
                            color = cardColor,
                            border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
                            modifier = (if (stacked) Modifier.fillMaxWidth() else Modifier.weight(1f)).defaultMinSize(minHeight = 96.dp).semantics {
                                contentDescription = "${type.label}: ${type.description}"
                                role = Role.RadioButton
                                this.selected = isSelected
                            },
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(icon, contentDescription = null, tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                    Text(type.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    AnimatedVisibility(
                                        visible = isSelected,
                                        enter = fadeIn(motion.fade()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f),
                                        exit = fadeOut(motion.fade()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f),
                                    ) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Text(type.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (row.size == 1 && !stacked) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ScopeCard(
    state: DreamineUiState,
    onSetScope: (CleanScope) -> Unit,
    onToggleRoom: (Int) -> Unit,
    onOpenMap: () -> Unit,
) {
    DreamineCard {
        SectionHeader(title = "Where to clean", subtitle = "${state.currentMap.name} · ${state.currentMap.floorName}")
        val scopes = CleanScope.entries
        OptionChips(
            options = scopes,
            selected = state.cleanScope.takeIf { it in scopes } ?: CleanScope.WholeHome,
            onSelect = onSetScope,
            label = { it.label },
        )
        Spacer(Modifier.height(10.dp))
        when (state.cleanScope) {
            CleanScope.WholeHome -> {
                Text(
                    "All ${state.currentMap.rooms.size} rooms on ${state.currentMap.name}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            CleanScope.Rooms -> {
                Text(
                    "Tap rooms to include them. Selected rooms are highlighted on the map.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.currentMap.rooms.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { room ->
                                val selected = room.id in state.selectedRoomIds
                                FilterChip(
                                    selected = selected,
                                    onClick = { onToggleRoom(room.id) },
                                    label = { Text(room.name) },
                                    leadingIcon = if (selected) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                    } else null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            CleanScope.Zone, CleanScope.Spot -> {
                Surface(
                    onClick = onOpenMap,
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Map, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (state.cleanScope == CleanScope.Zone) "Pick a zone on the map" else "Pick a spot on the map",
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                            )
                            Text("Open the interactive map to place the area", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    state: DreamineUiState,
    onSetSuction: (SuctionLevel) -> Unit,
    onSetWater: (WaterLevel) -> Unit,
    onSetHumidity: (MopHumidity) -> Unit,
    onSetPasses: (Int) -> Unit,
    onSetCleanGenius: (Boolean) -> Unit,
    onSetEdge: (Boolean) -> Unit,
    onSetCarpetBoost: (Boolean) -> Unit,
    onSetObstacle: (Boolean) -> Unit,
    onSetOrder: (CleanOrder) -> Unit,
) {
    val motion = DreamineTheme.motion
    DreamineCard {
        SectionHeader(title = "Cleaning options")
        if (!state.demoMode) {
            Text(
                "Changes apply to the robot immediately.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }
        ToggleRow(
            title = "Automatic settings",
            subtitle = "CleanGenius adjusts suction and moisture automatically",
            checked = state.cleanGenius,
            onCheckedChange = onSetCleanGenius,
        )
        val usesWater = state.cleanType != CleanType.Vacuum
        val usesSuction = state.cleanType != CleanType.Mop
        AnimatedContent(
            targetState = state.cleanGenius,
            transitionSpec = { motion.contentSwap() },
            label = "cleanGeniusMode",
        ) { auto ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (auto) {
                    Text(
                        "The robot adjusts suction and moisture for each floor type.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (usesSuction) {
                        SettingLabel("Suction power")
                        OptionChips(SuctionLevel.entries, state.suction, onSetSuction, { it.label })
                        Spacer(Modifier.height(12.dp))
                    }
                    if (usesWater) {
                        SettingLabel("Water flow")
                        OptionChips(
                            options = WaterLevel.entries,
                            selected = state.waterLevel,
                            onSelect = onSetWater,
                            label = { it.label },
                            enabled = state.demoMode,
                        )
                        if (!state.demoMode) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Not available in Home Assistant mode",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingLabel("Mop humidity")
                        OptionChips(MopHumidity.entries, state.mopHumidity, onSetHumidity, { it.label })
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
        SettingLabel("Number of passes")
        val canSetPasses = passesEnabled(state.demoMode, state.cleanScope)
        OptionChips(
            options = listOf(1, 2),
            selected = effectivePasses(state.demoMode, state.cleanScope, state.passes),
            onSelect = onSetPasses,
            label = { if (it == 1) "1 pass" else "2 passes" },
            enabled = canSetPasses,
        )
        passesHint(state.demoMode, state.cleanScope)?.let { hint ->
            Spacer(Modifier.height(4.dp))
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        val supportedRoutes = CleanOrder.entries.filter { state.capabilities.supportsRoute(it) }
        if (supportedRoutes.isNotEmpty()) {
            SettingLabel("Cleaning route")
            OptionChips(
                options = supportedRoutes,
                selected = state.cleanOrder.takeIf { it in supportedRoutes } ?: supportedRoutes.first(),
                onSelect = onSetOrder,
                label = { it.label },
            )
            Spacer(Modifier.height(6.dp))
        }
        ToggleRow(
            title = "Edge coverage",
            subtitle = "Extra pass along walls and skirting boards",
            checked = state.edgeCoverage,
            onCheckedChange = onSetEdge,
        )
        ToggleRow(
            title = "Carpet boost",
            subtitle = "Max suction on detected carpet",
            checked = state.carpetBoost && state.cleanType != CleanType.Mop,
            onCheckedChange = onSetCarpetBoost,
            enabled = state.cleanType != CleanType.Mop,
        )
        ToggleRow(
            title = "Obstacle avoidance",
            subtitle = "Keep a wider margin around furniture and cables",
            checked = state.obstacleAvoidance,
            onCheckedChange = onSetObstacle,
        )
    }
}

@Composable
private fun SettingLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun SummaryCard(
    state: DreamineUiState,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onOpenMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = state.robot.activity == RobotActivity.Cleaning || state.robot.activity == RobotActivity.Paused
    val dockCycle = state.robot.dockCycleActive
    val ready = !dockCycle && state.cleanTargetReady
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = 6.dp,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    state.cleanTargetSummary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                )
                Text(
                    if (dockCycle) "Dock cycle running · wait for it to finish before cleaning" else state.cleanType.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                    maxLines = 2,
                )
            }
            if (busy) {
                Button(
                    onClick = onPause,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                ) {
                    Icon(if (state.robot.activity == RobotActivity.Paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.robot.activity == RobotActivity.Paused) "Resume" else "Pause")
                }
            } else {
                Button(
                    onClick = if (ready) onStart else onOpenMap,
                    enabled = !dockCycle,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                ) {
                    Icon(if (ready) Icons.Rounded.PlayArrow else Icons.Rounded.Map, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            dockCycle -> "Dock busy"
                            ready -> state.cleanActionLabel
                            else -> state.cleanTargetActionLabel
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchedulesCard(
    schedules: List<dev.rock3r.dreamine.model.ScheduleItem>,
    onToggle: (Int) -> Unit,
    onSave: (Int?, String, String, String) -> Unit,
    onDelete: (Int) -> Unit,
    live: Boolean = false,
) {
    val context = LocalContext.current
    var editingId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var deleteId by rememberSaveable { mutableStateOf<Int?>(null) }
    var timeDraft by rememberSaveable { mutableStateOf("08:30") }
    var daysMask by rememberSaveable { mutableStateOf(127) }
    var summaryDraft by rememberSaveable { mutableStateOf("Entire floor · Vacuum & mop") }

    val dayLabels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val summaryOptions = listOf(
        "Entire floor · Vacuum & mop",
        "Entire floor · Vacuum",
        "Dock only · Wash & dry",
    ).let { base -> if (summaryDraft.isNotBlank() && summaryDraft !in base) base + summaryDraft else base }

    fun openEditor(item: dev.rock3r.dreamine.model.ScheduleItem?) {
        if (live) return
        editingId = item?.id
        timeDraft = item?.time ?: "08:30"
        daysMask = parseDaysMask(item?.days ?: "Daily")
        summaryDraft = item?.summary ?: "Entire floor · Vacuum & mop"
        showDialog = true
    }

    fun openTimePicker() {
        val parts = timeDraft.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
        val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 30
        TimePickerDialog(context, { _, h, m -> timeDraft = "%02d:%02d".format(h, m) }, hour, minute, true).show()
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editingId == null) "Add schedule" else "Edit schedule") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("When", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton(
                        onClick = { openTimePicker() },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    ) { Text(timeDraft) }
                    Text("Repeat", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        dayLabels.forEachIndexed { index, label ->
                            val selected = (daysMask and (1 shl index)) != 0
                            FilterChip(
                                selected = selected,
                                onClick = { daysMask = daysMask xor (1 shl index) },
                                label = { Text(label) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { daysMask = 31 }) { Text("Weekdays") }
                        TextButton(onClick = { daysMask = 96 }) { Text("Weekends") }
                        TextButton(onClick = { daysMask = 127 }) { Text("Daily") }
                    }
                    if (daysMask == 0) {
                        Text("Choose at least one day", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Text("What to clean", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OptionChips(
                        options = summaryOptions,
                        selected = summaryDraft,
                        onSelect = { summaryDraft = it },
                        label = { it },
                    )
                    Text(
                        "${summaryDraft} · ${formatDays(daysMask)} at $timeDraft",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSave(editingId, timeDraft, formatDays(daysMask), summaryDraft)
                        showDialog = false
                    },
                    enabled = daysMask != 0 && summaryDraft.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (editingId != null) {
                        TextButton(
                            onClick = { deleteId = editingId; showDialog = false },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text("Delete") }
                    }
                    TextButton(onClick = { showDialog = false }) { Text("Cancel") }
                }
            },
        )
    }
    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("Delete schedule?") },
            text = { Text("This removes the scheduled cleaning from Dreamine.") },
            confirmButton = { Button(
                onClick = { onDelete(id); deleteId = null },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } },
        )
    }

    DreamineCard {
        if (live) {
            InfoBanner("Schedules are read-only in Home Assistant mode.", tone = BannerTone.Info)
            Spacer(Modifier.height(10.dp))
        }
        SectionHeader(
            title = "Schedules",
            subtitle = if (schedules.isEmpty()) "No schedules yet" else "${quantityText(dev.rock3r.dreamine.R.plurals.active_schedules, schedules.count { it.enabled })} · ${schedules.size} total",
            trailing = if (!live) {
                {
                    FilledTonalButton(onClick = { openEditor(null) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            } else null,
        )
        schedules.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.defaultMinSize(minWidth = 68.dp, minHeight = 48.dp),
                ) {
                    Box(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Text(item.time, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(item.days, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    Text(item.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!live) {
                    IconButton(onClick = { openEditor(item) }) { Icon(Icons.Rounded.Edit, contentDescription = "Edit schedule ${item.time}") }
                    Switch(
                        checked = item.enabled,
                        onCheckedChange = { onToggle(item.id) },
                        modifier = Modifier.semantics { contentDescription = "Toggle schedule ${item.time}" },
                    )
                } else {
                    Text(
                        if (item.enabled) "On" else "Off",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

internal fun parseDaysMask(days: String): Int {
    val d = days.lowercase()
    if ("daily" in d || "every day" in d) return 127
    if ("weekday" in d || "mon–fri" in d || "mon-fri" in d) return 31
    if ("weekend" in d) return 96
    val tokens = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
    var mask = 0
    Regex("[a-z]+").findAll(d).forEach { match ->
        val token = match.value
        tokens.forEachIndexed { i, t ->
            if (token.startsWith(t)) mask = mask or (1 shl i)
        }
    }
    return if (mask != 0) mask else 127
}

private fun formatDays(mask: Int): String {
    val labels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    return when (mask) {
        127 -> "Daily"
        31 -> "Weekdays (Mon–Fri)"
        96 -> "Weekends (Sat–Sun)"
        else -> labels.mapIndexedNotNull { i, l -> l.takeIf { (mask and (1 shl i)) != 0 } }.joinToString(", ")
    }
}

internal fun passesEnabled(demoMode: Boolean, scope: CleanScope): Boolean =
    demoMode || scope == CleanScope.Rooms

internal fun effectivePasses(demoMode: Boolean, scope: CleanScope, passes: Int): Int =
    if (passesEnabled(demoMode, scope)) passes else 1

internal fun passesHint(demoMode: Boolean, scope: CleanScope): String? =
    if (passesEnabled(demoMode, scope)) null else "Passes apply to room cleaning in Home Assistant mode"

