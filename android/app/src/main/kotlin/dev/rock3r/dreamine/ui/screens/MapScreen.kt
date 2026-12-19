package dev.rock3r.dreamine.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rock3r.dreamine.DreamineViewModel
import dev.rock3r.dreamine.model.DreamineUiState
import dev.rock3r.dreamine.model.MapEditTool
import dev.rock3r.dreamine.model.SavedMap
import dev.rock3r.dreamine.ui.components.ActionTile
import dev.rock3r.dreamine.ui.components.DreamineCard
import dev.rock3r.dreamine.ui.components.quantityText
import dev.rock3r.dreamine.ui.components.InfoBanner
import dev.rock3r.dreamine.ui.components.LinearValueBar
import dev.rock3r.dreamine.ui.components.OptionChips
import dev.rock3r.dreamine.ui.components.ScreenHeader
import dev.rock3r.dreamine.ui.components.SectionHeader
import dev.rock3r.dreamine.ui.components.StatusPill
import dev.rock3r.dreamine.ui.map.DreamineMapCanvas

@Composable
fun MapScreen(
    state: DreamineUiState,
    viewModel: DreamineViewModel,
    onOpenClean: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showLiveMarkups by rememberSaveable { mutableStateOf(false) }
    var editMode by rememberSaveable { mutableStateOf(false) }
    var renameRoomId by rememberSaveable { mutableStateOf<Int?>(null) }
    var renameMapId by rememberSaveable { mutableStateOf<Int?>(null) }
    var roomNameDraft by rememberSaveable { mutableStateOf("") }
    var mapNameDraft by rememberSaveable { mutableStateOf("") }

    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth >= 840.dp
        val map: SavedMap = state.currentMap
        val mapPane: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MapTopBar(
                    state = state,
                    onUndo = viewModel::undoMapEdit,
                    onBackup = viewModel::backupCurrentMap,
                )
                DreamineMapCanvas(
                    map = map,
                    selectedRoomIds = if (!editMode && state.cleanScope == dev.rock3r.dreamine.model.CleanScope.Rooms) state.selectedRoomIds else emptySet(),
                    editTool = state.mapEditTool,
                    findRobotActive = state.findRobotActive,
                    cleanZone = state.cleanZone,
                    cleanSpot = state.cleanSpot,
                    mapImage = state.mapImage,
                    onRoomTap = if (editMode) ({}) else viewModel::toggleRoomForCleaning,
                    onCreateNoGo = viewModel::addNoGoZone,
                    onCreateWall = viewModel::addWall,
                    onCreateCarpet = viewModel::addCarpet,
                    onCreateNoMop = viewModel::addNoMopZone,
                    onCreateFurniture = viewModel::addFurnitureAtPoint,
                    onCreateZone = viewModel::setCleanZone,
                    onCreateSpot = viewModel::setCleanSpot,
                    modifier = Modifier.fillMaxWidth().then(if (wide) Modifier.weight(1f) else Modifier.height(330.dp)),
                )
                val permanentTools = listOf(MapEditTool.NoGoZone, MapEditTool.Wall, MapEditTool.Carpet, MapEditTool.NoMopZone, MapEditTool.Furniture)
                val selectionTools = listOf(MapEditTool.None, MapEditTool.Zone, MapEditTool.Spot)
                val showPermanentTools = if (state.demoMode) editMode else showLiveMarkups
                if (showPermanentTools) {
                    OptionChips(
                        options = permanentTools,
                        selected = state.mapEditTool.takeIf { it in permanentTools } ?: MapEditTool.NoGoZone,
                        onSelect = viewModel::setMapEditTool,
                        label = { it.label },
                    )
                    if (state.mapEditTool == MapEditTool.Furniture) {
                        OptionChips(
                            options = dev.rock3r.dreamine.model.FurnitureKind.entries,
                            selected = state.selectedFurnitureKind,
                            onSelect = viewModel::setSelectedFurnitureKind,
                            label = { it.label },
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (state.demoMode) editMode = false else showLiveMarkups = false
                            viewModel.setMapEditTool(MapEditTool.None)
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text(if (state.demoMode) "Done editing map" else "Done with local markups") }
                } else if (state.demoMode) {
                    OptionChips(
                        options = selectionTools,
                        selected = state.mapEditTool.takeIf { it in selectionTools } ?: MapEditTool.None,
                        onSelect = viewModel::setMapEditTool,
                        label = { when (it) { MapEditTool.Zone -> "Zone"; MapEditTool.Spot -> "Spot"; else -> "View" } },
                    )
                    FilledTonalButton(
                        onClick = { editMode = true; viewModel.setMapEditTool(MapEditTool.NoGoZone) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text("Edit map") }
                } else {
                    FilledTonalButton(
                        onClick = { showLiveMarkups = true; viewModel.setMapEditTool(MapEditTool.NoGoZone) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text("Local markups (optional)") }
                }
                val activeHint = when (state.mapEditTool) {
                    MapEditTool.None -> "Tap a room to select it · pinch to zoom"
                    MapEditTool.NoGoZone -> "Drag on the map to draw a no-go rectangle"
                    MapEditTool.Wall -> "Drag along a boundary to add a virtual wall"
                    MapEditTool.Carpet -> "Drag around a rug to mark carpet"
                    MapEditTool.NoMopZone -> "Drag around an area the robot should not mop"
                    MapEditTool.Furniture -> "Tap the map to place the selected furniture"
                    MapEditTool.Zone -> "Drag a rectangle for a one-off zone clean"
                    MapEditTool.Spot -> "Tap the map to place a spot clean target"
                }
                Text(activeHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        LegendDot(MaterialTheme.colorScheme.primaryContainer, "Room", Modifier.weight(1f))
                        LegendDot(MaterialTheme.colorScheme.tertiaryContainer, "Carpet", Modifier.weight(1f))
                        LegendDot(MaterialTheme.colorScheme.error.copy(alpha = 0.35f), "No-go", Modifier.weight(1f))
                        LegendDot(MaterialTheme.colorScheme.outline, "Wall", Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        LegendDot(MaterialTheme.colorScheme.secondary, "No-mop", Modifier.weight(1f))
                        LegendDot(MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f), "Furniture", Modifier.weight(1f))
                        Spacer(Modifier.weight(2f))
                    }
                }
            }
        }
        val controls: @Composable (Modifier) -> Unit = { m ->
            MapControls(
                state = state,
                viewModel = viewModel,
                onOpenClean = onOpenClean,
                onRenameRoom = { id, name -> renameRoomId = id; roomNameDraft = name },
                onRenameMap = { id, name -> renameMapId = id; mapNameDraft = name },
                showCleanCta = !editMode && !showLiveMarkups,
                modifier = m,
            )
        }
        if (wide) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                mapPane(Modifier.weight(1.5f).fillMaxHeight())
                Column(
                    Modifier.weight(0.85f).fillMaxHeight().verticalScroll(rememberScrollState()),
                ) {
                    controls(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(92.dp))
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                mapPane(Modifier.fillMaxWidth())
                controls(Modifier.fillMaxWidth())
                Spacer(Modifier.height(96.dp))
            }
        }
    }

    renameRoomId?.let { roomId ->
        val room = state.currentMap.rooms.firstOrNull { it.id == roomId }
        AlertDialog(
            onDismissRequest = { renameRoomId = null },
            title = { Text("Rename room") },
            text = {
                OutlinedTextField(
                    value = roomNameDraft,
                    onValueChange = { roomNameDraft = it },
                    label = { Text("Room name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameRoom(roomId, roomNameDraft)
                    renameRoomId = null
                }, enabled = roomNameDraft.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameRoomId = null }) { Text("Cancel") } },
        )
    }
    renameMapId?.let { mapId ->
        AlertDialog(
            onDismissRequest = { renameMapId = null },
            title = { Text("Rename map") },
            text = {
                OutlinedTextField(
                    value = mapNameDraft,
                    onValueChange = { mapNameDraft = it },
                    label = { Text("Map name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameMap(mapId, mapNameDraft)
                    renameMapId = null
                }, enabled = mapNameDraft.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameMapId = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun MapTopBar(
    state: DreamineUiState,
    onUndo: () -> Unit,
    onBackup: () -> Unit,
) {
    ScreenHeader(
        title = "Map",
        subtitle = "${state.currentMap.name} · ${state.currentMap.floorName} · ${state.currentMap.rooms.size} rooms",
        actions = {
            if (state.canUndoMapEdit) {
                IconButton(onClick = onUndo) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo map edit")
                }
            }
            IconButton(onClick = onBackup) {
                Icon(Icons.Rounded.Save, contentDescription = "Backup current map")
            }
        },
    )
}

@Composable
private fun MapControls(
    state: DreamineUiState,
    viewModel: DreamineViewModel,
    onOpenClean: () -> Unit,
    onRenameRoom: (Int, String) -> Unit,
    onRenameMap: (Int, String) -> Unit,
    showCleanCta: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var showLayers by rememberSaveable { mutableStateOf(false) }
    var manageRooms by rememberSaveable { mutableStateOf(false) }
    val largeText = LocalDensity.current.fontScale >= 1.4f
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${state.currentMap.name}?") },
            text = { Text("This removes the floor map from Dreamine. Back up first if you may want it back.") },
            confirmButton = {
                Button(
                    onClick = { confirmDelete = false; viewModel.deleteMap(state.currentMap.id) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    pendingRemoval?.let { (label, action) ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("Remove $label?") },
            text = { Text("You can undo this from the map header right after removing it.") },
            confirmButton = {
                Button(
                    onClick = { action(); pendingRemoval = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { pendingRemoval = null }) { Text("Cancel") } },
        )
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!state.demoMode) {
            InfoBanner("Live map from Home Assistant · edits stay on this device.", tone = dev.rock3r.dreamine.ui.components.BannerTone.Info)
        }
        if (showCleanCta) {
            MapCleanCta(state, viewModel)
        } else {
            InfoBanner("Editing the map · finish editing before starting a clean.", tone = dev.rock3r.dreamine.ui.components.BannerTone.Info)
        }

        // Layers & accessible actions for the active tool.
        DreamineCard {
            SectionHeader(title = "Map layers", subtitle = if (state.demoMode) "Placed elements and accessible tool actions" else "Custom layers are stored on this device")
            if (state.mapEditTool != MapEditTool.None) {
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = viewModel::placeMapToolAtCentre,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Place, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Accessible place: ${state.mapEditTool.label} at map centre")
                }
            }
            val edits = state.currentMap.noGoZones.size + state.currentMap.walls.size + state.currentMap.carpets.size +
                state.currentMap.noMopZones.size + state.currentMap.furniture.size
            if (edits > 0) {
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = { showLayers = !showLayers },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        if (showLayers) "Hide custom layers (${quantityText(dev.rock3r.dreamine.R.plurals.custom_map_layers, edits)})"
                        else "Manage custom layers (${quantityText(dev.rock3r.dreamine.R.plurals.custom_map_layers, edits)})",
                    )
                }
            }
            if (showLayers || edits == 0) {
                Spacer(Modifier.height(6.dp))
                state.currentMap.noGoZones.forEach { zone ->
                    LayerRow(zone.label, "No-go zone", MaterialTheme.colorScheme.error) {
                        pendingRemoval = zone.label to { viewModel.removeNoGoZone(zone.id) }
                    }
                }
                state.currentMap.noMopZones.forEach { zone ->
                    LayerRow(zone.label, "No-mop zone", MaterialTheme.colorScheme.secondary) {
                        pendingRemoval = zone.label to { viewModel.removeNoMopZone(zone.id) }
                    }
                }
                state.currentMap.walls.forEach { wall ->
                    LayerRow("Virtual wall ${wall.id}", "Wall segment", MaterialTheme.colorScheme.outline) {
                        pendingRemoval = "Virtual wall ${wall.id}" to { viewModel.removeWall(wall.id) }
                    }
                }
                state.currentMap.carpets.forEach { carpet ->
                    LayerRow(carpet.label, "Carpet", MaterialTheme.colorScheme.tertiary) {
                        pendingRemoval = carpet.label to { viewModel.removeCarpet(carpet.id) }
                    }
                }
                state.currentMap.furniture.forEach { item ->
                    LayerRow(item.label, "Furniture · ${item.kind.label}", MaterialTheme.colorScheme.secondary) {
                        pendingRemoval = item.label to { viewModel.removeFurniture(item.id) }
                    }
                }
            }
        }

        // Selected rooms and cleaning
        DreamineCard {
            SectionHeader(
                title = "Rooms",
                subtitle = if (state.cleanScope != dev.rock3r.dreamine.model.CleanScope.Rooms) "Switch scope to Rooms and tap rooms" else if (state.selectedRoomIds.isEmpty()) "Tap rooms on the map or pick below" else quantityText(dev.rock3r.dreamine.R.plurals.rooms_selected, state.selectedRoomIds.size),
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { manageRooms = !manageRooms }) { Text(if (manageRooms) "Done" else "Manage") }
                        if (!manageRooms && state.selectedRoomIds.isNotEmpty()) {
                            TextButton(onClick = onOpenClean) { Text("Clean setup") }
                        }
                    }
                },
            )
            state.currentMap.rooms.forEachIndexed { index, room ->
                val selected = state.cleanScope == dev.rock3r.dreamine.model.CleanScope.Rooms && room.id in state.selectedRoomIds
                val swatch = listOf(
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.secondary,
                    MaterialTheme.colorScheme.tertiary,
                )[index % 3]
                Surface(
                    onClick = { viewModel.toggleRoomForCleaning(room.id) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).defaultMinSize(minHeight = 56.dp)
                        .semantics { this.selected = selected },
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(swatch))
                        Column(Modifier.weight(1f)) {
                            Text(room.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 2)
                            Text("${"%.1f".format(room.areaSqM)} m² · ${room.floorMaterial}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (manageRooms) {
                            IconButton(onClick = { viewModel.moveRoomOrder(room.id, true) }) {
                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move ${room.name} earlier in cleaning order", modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { viewModel.moveRoomOrder(room.id, false) }) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move ${room.name} later in cleaning order", modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { onRenameRoom(room.id, room.name) }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Rename ${room.name}", modifier = Modifier.size(18.dp))
                            }
                        } else if (selected) {
                            if (largeText) {
                                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            } else {
                                StatusPill("Selected", containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }
        }

        // Saved maps
        DreamineCard(contentPadding = PaddingValues(14.dp)) {
            SectionHeader(
                title = "Maps & backups",
                subtitle = "${quantityText(dev.rock3r.dreamine.R.plurals.floors, state.maps.size)} · ${quantityText(dev.rock3r.dreamine.R.plurals.backups, state.backups.size)}",
            )
            OptionChips(
                options = state.maps,
                selected = state.currentMap,
                onSelect = { viewModel.selectMap(it.id) },
                label = { it.name },
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = { onRenameMap(state.currentMap.id, state.currentMap.name) },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Rename")
                }
                FilledTonalButton(
                    onClick = viewModel::addMap,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Add floor")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = viewModel::backupCurrentMap,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Backup")
                }
                FilledTonalButton(
                    onClick = viewModel::restoreLatestBackup,
                    enabled = state.backups.isNotEmpty(),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Restore")
                }
            }
            if (state.backups.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                state.backups.takeLast(2).forEach { backup ->
                    Text(
                        "Backup: ${backup.mapName} · ${backup.savedLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.maps.size > 1) {
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete this map")
                }
            }
        }
    }
}

@Composable
private fun MapCleanCta(state: DreamineUiState, viewModel: DreamineViewModel) {
    val dockCycle = state.robot.dockCycleActive
    val ready = !dockCycle && when (state.cleanScope) {
        dev.rock3r.dreamine.model.CleanScope.WholeHome -> true
        dev.rock3r.dreamine.model.CleanScope.Rooms -> state.selectedRoomIds.isNotEmpty()
        dev.rock3r.dreamine.model.CleanScope.Zone -> state.cleanZone != null
        dev.rock3r.dreamine.model.CleanScope.Spot -> state.cleanSpot != null
    }
    val detail = when (state.cleanScope) {
        dev.rock3r.dreamine.model.CleanScope.WholeHome -> "Whole home · ${state.currentMap.rooms.size} rooms"
        dev.rock3r.dreamine.model.CleanScope.Rooms -> if (state.selectedRoomIds.isEmpty()) "Tap rooms below or on the map" else quantityText(dev.rock3r.dreamine.R.plurals.rooms_selected, state.selectedRoomIds.size)
        dev.rock3r.dreamine.model.CleanScope.Zone -> if (state.cleanZone == null) "Use Zone clean tool and drag an area" else "Zone ready · ${"%.1f".format(state.cleanZone.width * state.cleanZone.height * 100)}% of floor"
        dev.rock3r.dreamine.model.CleanScope.Spot -> if (state.cleanSpot == null) "Use Spot clean tool and tap a point" else "Spot ready on the map"
    }
    DreamineCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(if (dockCycle) "Dock cycle active" else "Clean from map", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("${state.cleanType.label} · $detail", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.84f))
                }
                val cleaning = state.robot.activity == dev.rock3r.dreamine.model.RobotActivity.Cleaning
                val paused = state.robot.activity == dev.rock3r.dreamine.model.RobotActivity.Paused
                val returning = state.robot.activity == dev.rock3r.dreamine.model.RobotActivity.Returning
                Button(
                    onClick = { if (paused) viewModel.togglePause() else viewModel.startCleaning() },
                    enabled = (ready && !cleaning && !returning) || paused,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        when {
                            cleaning -> "Cleaning"
                            paused -> "Resume"
                            returning -> "Returning"
                            dockCycle -> "Dock busy"
                            !ready -> "Select target"
                            else -> state.cleanActionLabel
                        },
                    )
                }
            }
            if (state.cleanScope == dev.rock3r.dreamine.model.CleanScope.Zone && state.cleanZone != null) {
                TextButton(onClick = viewModel::clearCleanZone, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Clear zone") }
            }
            if (state.cleanScope == dev.rock3r.dreamine.model.CleanScope.Spot && state.cleanSpot != null) {
                TextButton(onClick = viewModel::clearCleanSpot, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Clear spot") }
            }
        }
    }
}

@Composable
private fun LayerRow(title: String, kind: String, color: Color, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(kind, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove $title", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
