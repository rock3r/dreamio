package dev.rock3r.dreamine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.rock3r.dreamine.data.BackendAuthException
import dev.rock3r.dreamine.data.BackendCommand
import dev.rock3r.dreamine.data.BackendSnapshot
import dev.rock3r.dreamine.data.BackendUnavailableException
import dev.rock3r.dreamine.data.ConnectionStore
import dev.rock3r.dreamine.data.DreamineBackend
import dev.rock3r.dreamine.data.HomeAssistantBackend
import dev.rock3r.dreamine.data.InMemoryConnectionStore
import dev.rock3r.dreamine.model.AppNotification
import dev.rock3r.dreamine.model.BackendConfig
import dev.rock3r.dreamine.model.BackendMode
import dev.rock3r.dreamine.model.CarpetZone
import dev.rock3r.dreamine.model.CleanOrder
import dev.rock3r.dreamine.model.CleanScope
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.CleaningHistoryEntry
import dev.rock3r.dreamine.model.ConnectionState
import dev.rock3r.dreamine.model.Consumable
import dev.rock3r.dreamine.model.DemoData
import dev.rock3r.dreamine.model.DeviceInfo
import dev.rock3r.dreamine.model.DockSettings
import dev.rock3r.dreamine.model.DreamineUiState
import dev.rock3r.dreamine.model.FurnitureItem
import dev.rock3r.dreamine.model.FurnitureKind
import dev.rock3r.dreamine.model.MapBackup
import dev.rock3r.dreamine.model.MapEditTool
import dev.rock3r.dreamine.model.MapPoint
import dev.rock3r.dreamine.model.MapRect
import dev.rock3r.dreamine.model.MatterState
import dev.rock3r.dreamine.model.MopHumidity
import dev.rock3r.dreamine.model.NoGoZone
import dev.rock3r.dreamine.model.NoMopZone
import dev.rock3r.dreamine.model.OtaState
import dev.rock3r.dreamine.model.RobotActivity
import dev.rock3r.dreamine.model.RobotCapabilities
import dev.rock3r.dreamine.model.RobotStatus
import dev.rock3r.dreamine.model.Room
import dev.rock3r.dreamine.model.SavedMap
import dev.rock3r.dreamine.model.ScheduleItem
import dev.rock3r.dreamine.model.StationCommand
import dev.rock3r.dreamine.model.SuctionLevel
import dev.rock3r.dreamine.model.WallSegment
import dev.rock3r.dreamine.model.WaterLevel
import dev.rock3r.dreamine.model.WifiNetwork
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DreamineViewModel(
    private val backend: DreamineBackend = HomeAssistantBackend(),
    private val store: ConnectionStore = InMemoryConnectionStore(),
) : ViewModel() {
    private val initialConfig = store.load()
    private val _uiState = MutableStateFlow(
        DreamineUiState(
            maps = listOf(DemoData.groundFloor, DemoData.upperFloor),
            consumables = DemoData.consumables,
            schedules = DemoData.schedules,
            history = DemoData.history,
            backendConfig = initialConfig,
            wifi = dev.rock3r.dreamine.model.WifiInfo(
                savedNetworks = DemoData.savedWifi,
                signalSamples = DemoData.wifiSamples,
            ),
        ),
    )
    val uiState: StateFlow<DreamineUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<List<SavedMap>>()
    private var cleanJob: Job? = null
    private var findJob: Job? = null
    private var pollJob: Job? = null
    private var notificationId = 1L
    private var liveSnapshotSeen = false
    private var mapSyncTail: Job? = null
    private var mapSyncPending = 0

    init {
        if (initialConfig.mode == BackendMode.HomeAssistant && initialConfig.token.isNotBlank()) {
            connectBackend(initialConfig)
        }
    }

    private fun update(transform: (DreamineUiState) -> DreamineUiState) {
        _uiState.update(transform)
    }

    private fun message(text: String) {
        val notification = AppNotification(notificationId++, text)
        _uiState.update { it.copy(snackbarMessage = text, notification = notification) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    // ---- backend connection ------------------------------------------------

    fun connectBackend(config: BackendConfig) {
        val cleaned = config.copy(
            baseUrl = config.baseUrl.trim().trimEnd('/'),
            token = config.token.trim(),
            vacuumEntity = config.vacuumEntity.trim().ifBlank { "vacuum.robot_vacuum" },
            cameraEntity = config.cameraEntity.trim().ifBlank { "camera.robot_map" },
        )
        store.save(cleaned)
        pollJob?.cancel()
        cleanJob?.cancel()
        mapSyncTail?.cancel()
        mapSyncPending = 0
        _uiState.update { it.copy(backendConfig = cleaned, connection = ConnectionState.Connecting) }
        viewModelScope.launch {
            try {
                backend.testConnection(cleaned)
                val first = backend.fetchSnapshot(cleaned)
                liveSnapshotSeen = false
                applyLiveSnapshot(first, first = true)
                liveSnapshotSeen = true
                _uiState.update {
                    it.copy(
                        backendConfig = cleaned.copy(mode = BackendMode.HomeAssistant),
                        demoMode = false,
                        connection = ConnectionState.Connected,
                        deviceInfo = it.deviceInfo.copy(connectionLabel = "Home Assistant live · ${cleaned.vacuumEntity}"),
                    )
                }
                store.save(cleaned.copy(mode = BackendMode.HomeAssistant))
                startPolling(cleaned.copy(mode = BackendMode.HomeAssistant))
            } catch (e: Exception) {
                val state = when (e) {
                    is BackendAuthException -> ConnectionState.AuthFailed
                    is BackendUnavailableException -> ConnectionState.Error(
                        e.message?.takeIf { it.isNotBlank() } ?: "Can't reach Home Assistant. Check the URL and try again.",
                    )
                    else -> ConnectionState.Error("Can't reach Home Assistant. Check the URL and try again.")
                }
                _uiState.update { it.copy(connection = state) }
            }
        }
    }

    fun disconnectBackend() {
        pollJob?.cancel()
        cleanJob?.cancel()
        mapSyncTail?.cancel()
        mapSyncPending = 0
        val demoConfig = _uiState.value.backendConfig.copy(mode = BackendMode.Demo)
        store.save(demoConfig)
        undoStack.clear()
        _uiState.update {
            it.copy(
                demoMode = true,
                capabilities = RobotCapabilities.Demo,
                connection = ConnectionState.Demo,
                backendConfig = demoConfig,
                robot = RobotStatus(),
                dock = DockSettings(),
                ota = OtaState(),
                matter = MatterState(),
                maps = listOf(DemoData.groundFloor, DemoData.upperFloor),
                currentMapId = 1,
                consumables = DemoData.consumables,
                schedules = DemoData.schedules,
                history = DemoData.history,
                mapImage = null,
                selectedRoomIds = emptySet(),
                cleanZone = null,
                cleanSpot = null,
                mapEditTool = MapEditTool.None,
                canUndoMapEdit = false,
                cleanTypeEditable = true,
                findRobotActive = false,
                deviceInfo = DeviceInfo(connectionLabel = "Demo data · local broker not active yet"),
            )
        }
        message("Switched back to demo state")
    }

    private fun startPolling(config: BackendConfig) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                delay(2000)
                try {
                    val snapshot = backend.fetchSnapshot(config)
                    applyLiveSnapshot(snapshot, first = false)
                    liveSnapshotSeen = true
                    if (_uiState.value.connection != ConnectionState.Connected) {
                        _uiState.update { it.copy(connection = ConnectionState.Connected) }
                    }
                } catch (e: Exception) {
                    val state = if (e is BackendAuthException) ConnectionState.AuthFailed else ConnectionState.Reconnecting
                    _uiState.update { it.copy(connection = state) }
                }
            }
        }
    }

    private fun refreshLiveNow(config: BackendConfig = _uiState.value.backendConfig) {
        if (_uiState.value.demoMode) return
        viewModelScope.launch {
            try {
                val snapshot = backend.fetchSnapshot(config)
                applyLiveSnapshot(snapshot, first = false)
            } catch (_: Exception) {
                // Polling will surface the error state; keep last known values.
            }
        }
    }

    private fun sendCommand(command: BackendCommand, successMessage: String? = null) {
        if (_uiState.value.demoMode) return
        val config = _uiState.value.backendConfig
        viewModelScope.launch {
            val result = backend.execute(config, command)
            result.onSuccess {
                if (successMessage != null) message(successMessage)
                delay(350)
                refreshLiveNow(config)
            }.onFailure { error ->
                message(error.message ?: "Home Assistant command failed")
            }
        }
    }

    private fun applyLiveSnapshot(snapshot: BackendSnapshot, first: Boolean) {
        update { state ->
            val nextCaps = snapshot.capabilities ?: state.capabilities
            val rawOrder = snapshot.cleanOrder ?: state.cleanOrder
            val safeOrder = if (nextCaps.routeOptions.isNotEmpty() && !nextCaps.supportsRoute(rawOrder)) {
                CleanOrder.entries.firstOrNull { nextCaps.supportsRoute(it) } ?: rawOrder
            } else {
                rawOrder
            }
            var next = state.copy(
                capabilities = nextCaps,
                robot = snapshot.robot ?: state.robot,
                consumables = snapshot.consumables?.takeIf { it.isNotEmpty() } ?: state.consumables,
                dock = snapshot.dock ?: state.dock,
                cleanType = snapshot.cleanType ?: state.cleanType,
                cleanTypeEditable = snapshot.cleanTypeEditable ?: state.cleanTypeEditable,
                suction = snapshot.suction ?: state.suction,
                mopHumidity = snapshot.mopHumidity ?: state.mopHumidity,
                passes = snapshot.passes ?: state.passes,
                cleanGenius = snapshot.cleanGenius ?: state.cleanGenius,
                edgeCoverage = snapshot.edgeCoverage ?: state.edgeCoverage,
                carpetBoost = snapshot.carpetBoost ?: state.carpetBoost,
                obstacleAvoidance = snapshot.obstacleAvoidance ?: state.obstacleAvoidance,
                cleanOrder = safeOrder,
                dndEnabled = snapshot.dndEnabled ?: state.dndEnabled,
                dndStart = snapshot.dndStart ?: state.dndStart,
                dndEnd = snapshot.dndEnd ?: state.dndEnd,
                childLock = snapshot.childLock ?: state.childLock,
                voiceAssistant = snapshot.voiceAssistant ?: state.voiceAssistant,
                volume = snapshot.volume ?: state.volume,
                resumeCleaning = snapshot.resumeCleaning ?: state.resumeCleaning,
                carpetPolicy = snapshot.carpetPolicy ?: state.carpetPolicy,
                schedules = when {
                    snapshot.schedules != null -> snapshot.schedules
                    first || !liveSnapshotSeen -> emptyList()
                    else -> state.schedules
                },
                history = snapshot.history ?: if (first) emptyList() else state.history,
                ota = snapshot.ota ?: state.ota,
                deviceInfo = snapshot.deviceInfo ?: state.deviceInfo,
                matter = if (first) state.matter.copy(
                    available = false,
                    paired = false,
                    note = "Matter is not exposed by the Home Assistant REST backend in this preview. Local Matter bridge status is wired with the MOVA Local cutover.",
                ) else state.matter,
            )
            if (snapshot.map != null && mapSyncPending == 0) {
                val map = snapshot.map
                val wasLive = state.demoMode || first
                val selection = if (wasLive) {
                    emptySet()
                } else {
                    state.selectedRoomIds.filter { id -> map.rooms.any { it.id == id } }.toSet()
                }
                next = next.copy(
                    maps = listOf(map),
                    currentMapId = map.id,
                    selectedRoomIds = selection,
                    cleanScope = if (wasLive && state.cleanScope != CleanScope.WholeHome && state.cleanScope != CleanScope.Rooms) CleanScope.WholeHome else state.cleanScope,
                    cleanZone = if (wasLive) null else state.cleanZone,
                    cleanSpot = if (wasLive) null else state.cleanSpot,
                    mapEditTool = if (wasLive) MapEditTool.None else state.mapEditTool,
                    canUndoMapEdit = if (wasLive) false else state.canUndoMapEdit,
                    mapImage = if (map.geometry != null) {
                        null
                    } else {
                        snapshot.mapImage ?: if (state.maps.size == 1 && state.maps.first().id == map.id) state.mapImage else null
                    },
                )
            } else if (snapshot.mapImage != null && mapSyncPending == 0) {
                next = next.copy(mapImage = snapshot.mapImage)
            }
            next
        }
    }

    // ---- cleaning controls -------------------------------------------------

    fun startCleaning() {
        val current = _uiState.value
        if (current.cleanScope == CleanScope.Rooms && current.selectedRoomIds.isEmpty()) {
            message("Select at least one room first")
            return
        }
        if (current.cleanScope == CleanScope.Zone && current.cleanZone == null) {
            message("Draw a zone on the map first")
            return
        }
        if (current.cleanScope == CleanScope.Spot && current.cleanSpot == null) {
            message("Tap a spot on the map first")
            return
        }
        if (current.robot.dockCycleActive) {
            message("Stop the dock cycle before starting a clean")
            return
        }
        if (!current.demoMode && (current.cleanScope == CleanScope.Zone || current.cleanScope == CleanScope.Spot) &&
            current.currentMap.geometry == null
        ) {
            message("Wait for the live map geometry to load before starting a zone or spot clean")
            return
        }
        cleanJob?.cancel()
        val targetRooms = when (current.cleanScope) {
            CleanScope.Rooms -> current.selectedRooms
            CleanScope.WholeHome -> current.currentMap.rooms
            CleanScope.Zone, CleanScope.Spot -> emptyList()
        }
        val targetArea = when (current.cleanScope) {
            CleanScope.WholeHome -> current.currentMap.rooms.sumOf { it.areaSqM.toDouble() }.toFloat().coerceAtLeast(1f)
            CleanScope.Rooms -> targetRooms.sumOf { it.areaSqM.toDouble() }.toFloat().coerceAtLeast(1f)
            CleanScope.Zone -> {
                val z = current.cleanZone
                if (z == null) 2f else (current.currentMap.rooms.sumOf { it.areaSqM.toDouble() }.toFloat() * z.width * z.height).coerceAtLeast(0.5f)
            }
            CleanScope.Spot -> 1.5f
        }
        val scopeLabel = when (current.cleanScope) {
            CleanScope.Zone -> "Zone clean"
            CleanScope.Spot -> "Spot clean"
            CleanScope.Rooms -> targetRooms.firstOrNull()?.name ?: "Rooms"
            CleanScope.WholeHome -> current.currentMap.rooms.firstOrNull()?.name ?: "Living Room"
        }
        update { state ->
            state.copy(
                robot = state.robot.copy(
                    activity = RobotActivity.Cleaning,
                    isCharging = false,
                    progress = 0.04f,
                    areaCleanedSqM = 0f,
                    areaTotalSqM = targetArea,
                    elapsedMinutes = 0,
                    currentRoom = scopeLabel,
                    stationBusyLabel = null,
                ),
            )
        }
        if (!current.demoMode) {
            sendCommand(
                BackendCommand.StartCleaning(
                    scope = current.cleanScope,
                    roomIds = targetRooms.map { it.id },
                    zone = current.cleanZone,
                    spot = current.cleanSpot,
                    cleanType = current.cleanType,
                    passes = current.passes,
                ),
                "Cleaning command sent to the robot",
            )
            return
        }
        cleanJob = viewModelScope.launch {
            var tick = 0
            while (true) {
                delay(900)
                tick++
                var finished = false
                update { state ->
                    if (state.robot.activity != RobotActivity.Cleaning) return@update state
                    val next = (state.robot.progress + 0.025f).coerceAtMost(1f)
                    finished = next >= 1f
                    val area = state.robot.areaTotalSqM * next
                    val rooms = when (state.cleanScope) {
                        CleanScope.Rooms -> state.selectedRooms
                        CleanScope.WholeHome -> state.currentMap.rooms
                        else -> emptyList()
                    }
                    val room = rooms.getOrNull((tick / 4) % rooms.size.coerceAtLeast(1))?.name ?: state.robot.currentRoom
                    state.copy(
                        robot = state.robot.copy(
                            progress = next,
                            areaCleanedSqM = area,
                            elapsedMinutes = tick,
                            currentRoom = room,
                            activity = if (finished) RobotActivity.Returning else RobotActivity.Cleaning,
                        ),
                    )
                }
                if (finished) {
                    delay(1000)
                    update { state ->
                        state.copy(
                            robot = state.robot.copy(
                                activity = RobotActivity.Docked,
                                isCharging = true,
                                progress = 0f,
                                stationBusyLabel = "Washing mops · 12 min left",
                                stationProgress = 0.55f,
                                lastCleanLabel = "Just now · %.0f m² · %d min".format(
                                    state.robot.areaTotalSqM, state.robot.elapsedMinutes,
                                ),
                            ),
                        )
                    }
                    message("Cleaning complete · docked")
                    break
                }
            }
        }
    }

    fun togglePause() {
        val current = _uiState.value.robot.activity
        when (current) {
            RobotActivity.Cleaning -> {
                update { it.copy(robot = it.robot.copy(activity = RobotActivity.Paused)) }
                if (!_uiState.value.demoMode) sendCommand(BackendCommand.Pause, "Cleaning paused")
            }
            RobotActivity.Paused -> {
                update { it.copy(robot = it.robot.copy(activity = RobotActivity.Cleaning)) }
                if (!_uiState.value.demoMode) sendCommand(BackendCommand.Resume, "Cleaning resumed")
            }
            RobotActivity.Docked, RobotActivity.Charging -> startCleaning()
            else -> Unit
        }
    }

    fun dockRobot() {
        cleanJob?.cancel()
        val activity = _uiState.value.robot.activity
        if (activity == RobotActivity.Docked || activity == RobotActivity.Charging) return
        update { it.copy(robot = it.robot.copy(activity = RobotActivity.Returning, stationBusyLabel = null)) }
        if (!_uiState.value.demoMode) {
            sendCommand(BackendCommand.Dock, "Returning to dock")
            return
        }
        cleanJob = viewModelScope.launch {
            delay(1200)
            update { state ->
                state.copy(
                    robot = state.robot.copy(
                        activity = RobotActivity.Docked,
                        isCharging = true,
                        progress = 0f,
                        stationBusyLabel = "Dock idle · ready",
                        stationProgress = 1f,
                    ),
                )
            }
            message("Robot docked")
        }
    }

    // ---- clean setup -------------------------------------------------------

    fun setCleanType(type: CleanType) {
        val current = _uiState.value
        if (!current.demoMode && !current.cleanTypeEditable) {
            message("Cleaning type is read-only in Home Assistant · change it on the robot")
            return
        }
        update { it.copy(cleanType = type) }
        if (!current.demoMode) sendCommand(BackendCommand.SetCleanType(type))
    }

    fun setCleanScope(scope: CleanScope) = update { state ->
        val tool = when (scope) {
            CleanScope.Zone -> MapEditTool.Zone
            CleanScope.Spot -> MapEditTool.Spot
            else -> if (state.mapEditTool == MapEditTool.Zone || state.mapEditTool == MapEditTool.Spot) MapEditTool.None else state.mapEditTool
        }
        state.copy(cleanScope = scope, mapEditTool = tool)
    }

    fun setSuction(level: SuctionLevel) {
        update { it.copy(suction = level) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSuction(level))
    }

    fun setWaterLevel(level: WaterLevel) = update { it.copy(waterLevel = level) }

    fun setMopHumidity(level: MopHumidity) {
        update { it.copy(mopHumidity = level) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetHumidity(level))
    }

    fun setPasses(passes: Int) = update { it.copy(passes = passes.coerceIn(1, 2)) }

    fun setCleanGenius(enabled: Boolean) {
        update { it.copy(cleanGenius = enabled) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetCleanGenius(enabled))
    }

    fun setEdgeCoverage(enabled: Boolean) {
        update { it.copy(edgeCoverage = enabled) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetEdgeCoverage(enabled))
    }

    fun setCarpetBoost(enabled: Boolean) {
        update { it.copy(carpetBoost = enabled) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetCarpetBoost(enabled))
    }

    fun setObstacleAvoidance(enabled: Boolean) {
        update { it.copy(obstacleAvoidance = enabled) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetObstacleAvoidance(enabled))
    }

    fun setCleanOrder(order: CleanOrder) {
        update { it.copy(cleanOrder = order) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetCleanOrder(order))
    }

    // ---- household controls -----------------------------------------------

    fun setDnd(enabled: Boolean) {
        update { it.copy(dndEnabled = enabled) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("dnd", enabled))
    }

    fun setDndTimes(start: String, end: String) {
        val current = _uiState.value
        val cleanStart = start.trim()
        val cleanEnd = end.trim()
        if (cleanStart.isBlank() || cleanEnd.isBlank()) {
            message("Enter DND start and end times")
            return
        }
        if (!current.demoMode && !current.capabilities.supportsDndTimes) {
            message("DND hours are not writable through Home Assistant for this robot")
            return
        }
        update { it.copy(dndStart = cleanStart, dndEnd = cleanEnd) }
        if (!current.demoMode) {
            sendCommand(BackendCommand.SetDndTimes(cleanStart, cleanEnd), "DND hours updated")
        } else {
            message("Do Not Disturb window saved")
        }
    }

    fun setChildLock(enabled: Boolean) {
        update { it.copy(childLock = enabled) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("childLock", enabled))
    }

    fun setVoiceAssistant(enabled: Boolean) {
        update { it.copy(voiceAssistant = enabled) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("voiceAssistant", enabled))
    }

    fun setVolume(volume: Int) {
        val value = volume.coerceIn(0, 100)
        update { it.copy(volume = value) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetNumber("volume", value.toFloat()))
    }

    fun setResumeCleaning(enabled: Boolean) {
        update { it.copy(resumeCleaning = enabled) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("resumeCleaning", enabled))
    }

    fun setCarpetPolicy(policy: String) {
        update { it.copy(carpetPolicy = policy) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetOption("carpetPolicy", policy))
    }

    fun toggleRoom(roomId: Int) {
        update { state ->
            val selected = state.selectedRoomIds.toMutableSet()
            if (!selected.add(roomId)) selected.remove(roomId)
            state.copy(selectedRoomIds = selected)
        }
    }

    /** Map/room-list tap: enter room scope on first pick and toggle selection afterwards. */
    fun toggleRoomForCleaning(roomId: Int) {
        update { state ->
            val selected = state.selectedRoomIds.toMutableSet()
            if (state.cleanScope != CleanScope.Rooms) {
                selected.clear()
                selected.add(roomId)
            } else if (!selected.add(roomId)) {
                selected.remove(roomId)
            }
            state.copy(cleanScope = CleanScope.Rooms, selectedRoomIds = selected)
        }
    }

    fun selectRoomAndShow(roomId: Int) {
        if (_uiState.value.cleanScope != CleanScope.Rooms) {
            update { it.copy(cleanScope = CleanScope.Rooms) }
        }
        update { state ->
            val selected = state.selectedRoomIds.toMutableSet().apply { add(roomId) }
            state.copy(selectedRoomIds = selected)
        }
    }

    // ---- map management / edits -------------------------------------------

    private fun mutateCurrentMap(label: String? = null, transform: (SavedMap) -> SavedMap) {
        val current = _uiState.value.currentMap
        val updated = transform(current)
        undoStack.addLast(_uiState.value.maps)
        while (undoStack.size > 20) undoStack.removeFirst()
        update { state ->
            state.copy(
                maps = state.maps.map { if (it.id == current.id) updated else it },
                canUndoMapEdit = true,
            )
        }
        if (label != null) message(label)
        syncMapDiff(current, updated)
    }

    fun undoMapEdit() {
        if (undoStack.isEmpty()) return
        val before = _uiState.value.currentMap
        val previous = undoStack.removeLast()
        update { state ->
            state.copy(
                maps = previous,
                currentMapId = if (previous.any { it.id == state.currentMapId }) state.currentMapId else previous.first().id,
                canUndoMapEdit = undoStack.isNotEmpty(),
            )
        }
        message("Map edit undone")
        syncMapDiff(before, _uiState.value.currentMap)
    }

    private fun syncMapDiff(before: SavedMap?, after: SavedMap?) {
        if (_uiState.value.demoMode || before == null || after == null) return
        val commands = mutableListOf<BackendCommand>()
        if (before.noGoZones != after.noGoZones || before.noMopZones != after.noMopZones || before.walls != after.walls) {
            commands += BackendCommand.SetRestrictedZones(
                noGoZones = after.noGoZones.map { it.rect },
                noMopZones = after.noMopZones.map { it.rect },
                walls = after.walls,
            )
        }
        if (before.carpets != after.carpets) commands += BackendCommand.SetCarpets(after.carpets)
        if (before.furniture != after.furniture) commands += BackendCommand.SetFurnitures(after.furniture)
        before.rooms.forEach { old ->
            val new = after.rooms.firstOrNull { it.id == old.id }
            if (new != null && new.name != old.name) commands += BackendCommand.RenameRoom(new.id, new.name)
        }
        val beforeOrder = before.rooms.sortedWith(compareBy<Room> { it.cleanOrder }.thenBy { it.id }).map { it.id }
        val afterOrder = after.rooms.sortedWith(compareBy<Room> { it.cleanOrder }.thenBy { it.id }).map { it.id }
        if (beforeOrder != afterOrder) commands += BackendCommand.SetRoomOrder(afterOrder)
        if (before.name != after.name) commands += BackendCommand.RenameMap(after.id, after.name)
        if (commands.isNotEmpty()) enqueueMapSync(commands)
    }

    private fun enqueueMapSync(commands: List<BackendCommand>) {
        if (commands.isEmpty() || _uiState.value.demoMode) return
        val previousJob = mapSyncTail
        mapSyncPending++
        val job = viewModelScope.launch {
            previousJob?.join()
            var failure: String? = null
            try {
                val config = _uiState.value.backendConfig
                for (command in commands) {
                    val result = backend.execute(config, command)
                    if (result.isFailure) {
                        failure = result.exceptionOrNull()?.message ?: "Home Assistant rejected the map edit"
                        break
                    }
                }
            } finally {
                mapSyncPending--
            }
            if (failure != null) {
                message(failure)
                refreshLiveNow()
            } else {
                delay(350)
                refreshLiveNow()
            }
        }
        mapSyncTail = job
    }

    fun setMapEditTool(tool: MapEditTool) = update { state ->
        val scope = when (tool) {
            MapEditTool.Zone -> CleanScope.Zone
            MapEditTool.Spot -> CleanScope.Spot
            else -> state.cleanScope
        }
        state.copy(mapEditTool = tool, cleanScope = scope)
    }

    fun setCleanZone(rect: MapRect) {
        update { it.copy(cleanZone = rect.normalized(), cleanScope = CleanScope.Zone, mapEditTool = MapEditTool.None) }
        message("Zone selected · ready to clean")
    }

    fun setCleanSpot(point: MapPoint) {
        update { it.copy(cleanSpot = point, cleanScope = CleanScope.Spot, mapEditTool = MapEditTool.None) }
        message("Spot selected · ready to clean")
    }

    fun addNoGoZone(rect: MapRect) {
        val current = _uiState.value.currentMap
        val id = (current.noGoZones.maxOfOrNull { it.id } ?: 0) + 1
        mutateCurrentMap("No-go zone added") { map ->
            map.copy(noGoZones = map.noGoZones + NoGoZone(id, rect.normalized()), updatedLabel = "Edited just now")
        }
    }

    fun addWall(start: MapPoint, end: MapPoint) {
        val current = _uiState.value.currentMap
        val id = (current.walls.maxOfOrNull { it.id } ?: 0) + 1
        mutateCurrentMap("Wall added") { map ->
            map.copy(walls = map.walls + WallSegment(id, start, end), updatedLabel = "Edited just now")
        }
    }

    fun addCarpet(rect: MapRect) {
        val current = _uiState.value.currentMap
        val id = (current.carpets.maxOfOrNull { it.id } ?: 0) + 1
        mutateCurrentMap("Carpet added") { map ->
            map.copy(carpets = map.carpets + CarpetZone(id, rect.normalized(), "Carpet"), updatedLabel = "Edited just now")
        }
    }

    fun removeNoGoZone(id: Int) = mutateCurrentMap("No-go zone removed") { map ->
        map.copy(noGoZones = map.noGoZones.filterNot { it.id == id })
    }

    fun removeWall(id: Int) = mutateCurrentMap("Wall removed") { map ->
        map.copy(walls = map.walls.filterNot { it.id == id })
    }

    fun removeCarpet(id: Int) = mutateCurrentMap("Carpet removed") { map ->
        map.copy(carpets = map.carpets.filterNot { it.id == id })
    }

    fun addNoMopZone(rect: MapRect) {
        val current = _uiState.value.currentMap
        val id = (current.noMopZones.maxOfOrNull { it.id } ?: 0) + 1
        mutateCurrentMap("No-mop zone added") { map ->
            map.copy(noMopZones = map.noMopZones + NoMopZone(id, rect.normalized()), updatedLabel = "Edited just now")
        }
    }

    fun removeNoMopZone(id: Int) = mutateCurrentMap("No-mop zone removed") { map ->
        map.copy(noMopZones = map.noMopZones.filterNot { it.id == id })
    }

    fun setSelectedFurnitureKind(kind: FurnitureKind) = update { it.copy(selectedFurnitureKind = kind) }

    fun addFurnitureAtPoint(point: MapPoint) {
        val current = _uiState.value.currentMap
        val kind = _uiState.value.selectedFurnitureKind
        val id = (current.furniture.maxOfOrNull { it.id } ?: 0) + 1
        mutateCurrentMap("${kind.label} placed") { map ->
            map.copy(furniture = map.furniture + FurnitureItem(id, point, kind, kind.label), updatedLabel = "Edited just now")
        }
    }

    fun addFurnitureAt(point: MapPoint, kind: FurnitureKind) = addFurnitureAtPoint(point).also {
        if (_uiState.value.selectedFurnitureKind != kind) setSelectedFurnitureKind(kind)
    }

    fun removeFurniture(id: Int) = mutateCurrentMap("Furniture removed") { map ->
        map.copy(furniture = map.furniture.filterNot { it.id == id })
    }

    fun clearCleanZone() {
        update { it.copy(cleanZone = null) }
        message("Zone cleared")
    }

    fun clearCleanSpot() {
        update { it.copy(cleanSpot = null) }
        message("Spot cleared")
    }

    /** Accessible fallback: place the active map tool at the centre of the current map. */
    fun placeMapToolAtCentre() {
        val state = _uiState.value
        val p = MapPoint(0.5f, 0.5f)
        when (state.mapEditTool) {
            MapEditTool.NoGoZone -> addNoGoZone(MapRect(0.42f, 0.42f, 0.58f, 0.58f))
            MapEditTool.NoMopZone -> addNoMopZone(MapRect(0.42f, 0.42f, 0.58f, 0.58f))
            MapEditTool.Carpet -> addCarpet(MapRect(0.42f, 0.42f, 0.58f, 0.58f))
            MapEditTool.Wall -> addWall(MapPoint(0.35f, 0.5f), MapPoint(0.65f, 0.5f))
            MapEditTool.Furniture -> addFurnitureAtPoint(p)
            MapEditTool.Zone -> setCleanZone(MapRect(0.35f, 0.35f, 0.65f, 0.65f))
            MapEditTool.Spot -> setCleanSpot(p)
            MapEditTool.None -> message("Pick an edit tool first")
        }
    }

    fun moveRoomOrder(roomId: Int, moveUp: Boolean) {
        val current = _uiState.value.currentMap
        val sorted = current.rooms.sortedWith(compareBy<Room> { it.cleanOrder }.thenBy { it.id }).toMutableList()
        val index = sorted.indexOfFirst { it.id == roomId }
        val swapWith = if (moveUp) index - 1 else index + 1
        if (index < 0 || swapWith !in sorted.indices) return
        val tmp = sorted[index]
        sorted[index] = sorted[swapWith]
        sorted[swapWith] = tmp
        val reordered = sorted.mapIndexed { i, room -> room.copy(cleanOrder = i + 1) }
        mutateCurrentMap("Room order updated") { map -> map.copy(rooms = reordered) }
    }

    fun selectMap(id: Int) {
        if (_uiState.value.maps.any { it.id == id }) {
            update { it.copy(currentMapId = id, selectedRoomIds = emptySet(), cleanZone = null, cleanSpot = null, mapEditTool = MapEditTool.None) }
        }
    }

    fun renameMap(id: Int, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val before = _uiState.value.maps.firstOrNull { it.id == id } ?: return
        val after = before.copy(name = clean, updatedLabel = "Renamed just now")
        undoStack.clear()
        update { state ->
            state.copy(
                canUndoMapEdit = false,
                maps = state.maps.map { if (it.id == id) after else it },
            )
        }
        message("Map renamed")
        syncMapDiff(before, after)
    }

    fun renameRoom(roomId: Int, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        mutateCurrentMap("Room renamed") { map ->
            map.copy(rooms = map.rooms.map { if (it.id == roomId) it.copy(name = clean) else it })
        }
    }

    fun addMap() {
        val nextId = (_uiState.value.maps.maxOfOrNull { it.id } ?: 0) + 1
        val base = _uiState.value.currentMap
        val newMap = base.copy(
            id = nextId,
            name = "New floor $nextId",
            floorName = "Floor ${nextId}",
            noGoZones = emptyList(),
            walls = emptyList(),
            carpets = emptyList(),
            furniture = emptyList(),
            path = emptyList(),
            updatedLabel = "Created just now",
        )
        undoStack.clear()
        update { it.copy(maps = it.maps + newMap, currentMapId = nextId, canUndoMapEdit = false) }
        message("New floor map created")
    }

    fun deleteMap(id: Int) {
        val state = _uiState.value
        if (state.maps.size <= 1) {
            message("Keep at least one map")
            return
        }
        val remaining = state.maps.filterNot { it.id == id }
        undoStack.clear()
        update { it.copy(maps = remaining, currentMapId = if (state.currentMapId == id) remaining.first().id else state.currentMapId, canUndoMapEdit = false) }
        message("Map deleted")
        if (!state.demoMode) enqueueMapSync(listOf(BackendCommand.DeleteMap(id)))
    }

    fun backupCurrentMap() {
        val state = _uiState.value
        val id = (state.backups.maxOfOrNull { it.id } ?: 0) + 1
        update { it.copy(backups = state.backups + MapBackup(id, state.currentMap.name, "Just now", state.currentMap)) }
        message("Map backup saved")
        if (!state.demoMode) enqueueMapSync(listOf(BackendCommand.BackupMap(state.currentMap.id)))
    }

    fun restoreLatestBackup() {
        val state = _uiState.value
        val backup = state.backups.lastOrNull()
        if (backup == null) {
            message("No backup to restore")
            return
        }
        undoStack.addLast(state.maps)
        val restored = backup.snapshot
        val maps = if (state.maps.any { it.id == restored.id }) {
            state.maps.map { if (it.id == restored.id) restored.copy(name = it.name) else it }
        } else {
            state.maps + restored
        }
        val before = state.maps.firstOrNull { it.id == restored.id }
        update { it.copy(maps = maps, currentMapId = restored.id, canUndoMapEdit = true) }
        message("Restored latest backup · backup kept")
        val after = maps.firstOrNull { it.id == restored.id }
        if (before != null && after != null) syncMapDiff(before, after)
    }

    // ---- dock / consumables -----------------------------------------------

    fun setAutoEmpty(enabled: Boolean) {
        update { it.copy(dock = it.dock.copy(autoEmpty = enabled)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("autoEmpty", enabled))
    }

    fun setAutoWash(enabled: Boolean) {
        update { it.copy(dock = it.dock.copy(autoWash = enabled)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("autoWash", enabled))
    }

    fun setAutoDry(enabled: Boolean) {
        update { it.copy(dock = it.dock.copy(autoDry = enabled)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("autoDry", enabled))
    }

    fun setDustBagDrying(enabled: Boolean) {
        update { it.copy(dock = it.dock.copy(dustBagDrying = enabled)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("dustBagDrying", enabled))
    }

    fun setAutoRefill(enabled: Boolean) {
        update { it.copy(dock = it.dock.copy(autoRefill = enabled)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("autoRefill", enabled))
    }

    fun setDetergentAdded(enabled: Boolean) {
        update { it.copy(dock = it.dock.copy(detergentAdded = enabled)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("detergentAdded", enabled))
    }

    fun setHotWaterWash(enabled: Boolean) {
        update { it.copy(dock = it.dock.copy(hotWaterWash = enabled)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("hotWaterWash", enabled))
    }

    fun setWaterTemperature(temp: Int) {
        val t = temp.coerceIn(40, 80)
        update { it.copy(dock = it.dock.copy(waterTemperatureC = t)) }
        if (!_uiState.value.demoMode) {
            val option = when {
                t <= 45 -> "Normal"
                t <= 55 -> "Mild"
                t <= 65 -> "Warm"
                else -> "Hot"
            }
            sendCommand(BackendCommand.SetOption("waterTemperature", option))
        }
    }

    fun setDryMinutes(minutes: Int) {
        val m = minutes.coerceIn(60, 240)
        update { it.copy(dock = it.dock.copy(dryMinutes = m)) }
        if (!_uiState.value.demoMode) {
            sendCommand(BackendCommand.SetOption("dryingTime", when { m <= 120 -> "2h"; m <= 180 -> "3h"; else -> "4h" }))
        }
    }

    fun setSilentDry(enabled: Boolean) {
        update { it.copy(dock = it.dock.copy(silentDry = enabled)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetSwitch("silentDry", enabled))
    }

    fun setEmptyFrequency(value: String) {
        update { it.copy(dock = it.dock.copy(emptyFrequency = value, autoEmpty = value != "Off")) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetOption("emptyFrequency", value))
    }

    fun setMopWashFrequency(value: String) {
        update { it.copy(dock = it.dock.copy(mopWashFrequency = value)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetOption("mopWashFrequency", value))
    }

    fun setStationMode(value: String) {
        update { it.copy(dock = it.dock.copy(stationMode = value)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetOption("stationMode", value))
    }

    fun setMopWashLevel(value: String) {
        val canonical = value.trim().lowercase().replace(Regex("[\\s-]+"), "_")
        update { it.copy(dock = it.dock.copy(mopWashLevel = canonical)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetOption("mopWashLevel", value))
    }

    fun setSelfCleanArea(areaSqm: Int) {
        val range = _uiState.value.capabilities.selfCleanAreaRange ?: (10..35)
        val clamped = areaSqm.coerceIn(range)
        update { it.copy(dock = it.dock.copy(selfCleanAreaSqm = clamped)) }
        if (!_uiState.value.demoMode) sendCommand(BackendCommand.SetNumber("selfCleanArea", clamped.toFloat()))
    }

    fun stationAction(label: String, command: StationCommand? = null) {
        val activity = _uiState.value.robot.activity
        if (activity != RobotActivity.Docked && activity != RobotActivity.Charging && activity != RobotActivity.Paused) {
            message("Dock the robot before running a station action")
            return
        }
        update { state ->
            state.copy(robot = state.robot.copy(stationBusyLabel = label, stationProgress = 0.08f))
        }
        if (!_uiState.value.demoMode && command != null) {
            sendCommand(BackendCommand.StationAction(command), label)
        } else {
            message(label)
        }
    }

    fun stopStationCycle() {
        if (!_uiState.value.demoMode) {
            message("Stop cycle is not available through Home Assistant REST")
            return
        }
        update { state ->
            state.copy(robot = state.robot.copy(stationBusyLabel = null, stationProgress = 0f))
        }
        message("Station cycle stopped")
    }

    fun resetConsumable(id: Int) {
        val kind = _uiState.value.consumables.firstOrNull { it.id == id }?.kind ?: return
        update { state ->
            state.copy(consumables = state.consumables.map { if (it.id == id) Consumable(it.id, it.name, 100, "Reset just now", it.kind) else it })
        }
        if (!_uiState.value.demoMode) {
            sendCommand(BackendCommand.ResetConsumable(kind, id), "Reset command sent")
        } else {
            message("Consumable reset")
        }
    }

    fun resetAllConsumables() {
        val items = _uiState.value.consumables
        update { state ->
            state.copy(consumables = state.consumables.map { it.copy(remainingPercent = 100, detail = "Reset just now") })
        }
        if (!_uiState.value.demoMode) {
            val config = _uiState.value.backendConfig
            viewModelScope.launch {
                var failed = 0
                items.forEach { item ->
                    backend.execute(config, BackendCommand.ResetConsumable(item.kind, item.id)).onFailure { failed++ }
                }
                refreshLiveNow(config)
                message(if (failed == 0) "All live consumable resets sent" else "Some parts have no live reset ($failed skipped)")
            }
        } else {
            message("All consumables reset")
        }
    }

    // ---- schedules (local CRUD in demo; read live when HA reports them) ----

    fun toggleSchedule(id: Int) {
        if (!_uiState.value.demoMode) {
            message("Schedules are read-only in Home Assistant mode")
            return
        }
        update { state ->
            state.copy(schedules = state.schedules.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
        }
    }

    fun upsertSchedule(id: Int?, time: String, days: String, summary: String) {
        if (!_uiState.value.demoMode) {
            message("Schedules are read-only in Home Assistant mode")
            return
        }
        val cleanTime = time.trim()
        if (cleanTime.isBlank() || days.isBlank() || summary.isBlank()) {
            message("Fill in time, days and what to clean")
            return
        }
        update { state ->
            if (id == null) {
                val nextId = (state.schedules.maxOfOrNull { it.id } ?: 0) + 1
                state.copy(schedules = state.schedules + ScheduleItem(nextId, cleanTime, days.trim(), summary.trim(), true))
            } else {
                state.copy(schedules = state.schedules.map {
                    if (it.id == id) it.copy(time = cleanTime, days = days.trim(), summary = summary.trim()) else it
                })
            }
        }
        message(if (id == null) "Schedule added" else "Schedule updated")
    }

    fun deleteSchedule(id: Int) {
        if (!_uiState.value.demoMode) {
            message("Schedules are read-only in Home Assistant mode")
            return
        }
        update { state -> state.copy(schedules = state.schedules.filterNot { it.id == id }) }
        message("Schedule deleted")
    }

    // ---- OTA / Wi-Fi / Matter / Find ---------------------------------------

    fun checkOta() {
        if (_uiState.value.ota.checking) return
        if (!_uiState.value.demoMode) {
            update {
                it.copy(
                    ota = it.ota.copy(
                        checking = false,
                        hasChecked = false,
                        lastCheckedLabel = "Not connected",
                        sidecarStatus = "Local OTA sidecar not connected",
                        note = "Home Assistant reports the installed firmware version. Checking for newer firmware needs the local OTA sidecar.",
                    ),
                )
            }
            message("Firmware sidecar not connected · Home Assistant only reports the installed version")
            return
        }
        update { it.copy(ota = it.ota.copy(checking = true)) }
        viewModelScope.launch {
            delay(1100)
            update { state ->
                state.copy(
                    ota = state.ota.copy(
                        checking = false,
                        hasChecked = true,
                        lastCheckedLabel = "Just now",
                        latestVersion = state.ota.currentVersion,
                        hasUpdate = false,
                        sidecarStatus = "Watcher ready · no newer firmware cached",
                    ),
                )
            }
            message("Firmware is up to date · ${_uiState.value.ota.currentVersion}")
        }
    }

    fun refreshWifi() {
        if (!_uiState.value.demoMode) {
            message("Wi-Fi is not exposed by Home Assistant REST")
            return
        }
        update { state ->
            val newRssi = (-54..-44).random()
            state.copy(
                wifi = state.wifi.copy(
                    rssiDbm = newRssi,
                    linkQualityPercent = (newRssi + 100).coerceIn(0, 100),
                    savedNetworks = state.wifi.savedNetworks.map { network ->
                        if (network.ssid == state.wifi.connectedSsid) network.copy(rssiDbm = newRssi) else network
                    },
                ),
            )
        }
        message("Wi-Fi scan refreshed")
    }

    fun connectWifi(ssid: String) {
        if (!_uiState.value.demoMode) {
            message("Wi-Fi is not exposed by Home Assistant REST")
            return
        }
        update { state ->
            val network = state.wifi.savedNetworks.firstOrNull { it.ssid == ssid } ?: return@update state
            state.copy(
                wifi = state.wifi.copy(
                    connectedSsid = ssid,
                    rssiDbm = network.rssiDbm,
                    linkQualityPercent = (network.rssiDbm + 100).coerceIn(0, 100),
                    band = network.band,
                    channel = network.channel,
                    savedNetworks = state.wifi.savedNetworks.map { it.copy(connected = it.ssid == ssid) },
                ),
            )
        }
        message("Connected to $ssid")
    }

    fun regenerateMatterCode() {
        if (!_uiState.value.demoMode) {
            message("Matter is not exposed by Home Assistant REST")
            return
        }
        val code = "%04d-%03d-%04d".format((1000..9999).random(), (100..999).random(), (1000..9999).random())
        update { it.copy(matter = it.matter.copy(pairingCode = code)) }
        message("New Matter pairing code generated")
    }

    fun toggleMatterPaired() {
        if (!_uiState.value.demoMode) {
            message("Matter is not exposed by Home Assistant REST")
            return
        }
        update { state ->
            val paired = !state.matter.paired
            state.copy(matter = state.matter.copy(paired = paired))
        }
    }

    fun toggleFindRobot() {
        val active = !_uiState.value.findRobotActive
        update { it.copy(findRobotActive = active) }
        findJob?.cancel()
        if (active) {
            if (!_uiState.value.demoMode) {
                sendCommand(BackendCommand.Locate, "Locator command sent")
            } else {
                message("Robot is ringing and flashing its status light")
            }
            findJob = viewModelScope.launch {
                delay(12_000)
                if (_uiState.value.findRobotActive) {
                    update { it.copy(findRobotActive = false) }
                }
            }
        } else {
            message("Robot locator stopped")
        }
    }

    fun dismissMessage() = update { it.copy(snackbarMessage = null, notification = null) }
}

private fun MapRect.normalized(): MapRect = MapRect(
    left = minOf(left, right).coerceIn(0f, 1f),
    top = minOf(top, bottom).coerceIn(0f, 1f),
    right = maxOf(left, right).coerceIn(0f, 1f),
    bottom = maxOf(top, bottom).coerceIn(0f, 1f),
)
