package dev.rock3r.dreamine

import dev.rock3r.dreamine.data.BackendCommand
import dev.rock3r.dreamine.data.BackendSnapshot
import dev.rock3r.dreamine.data.DreamineBackend
import dev.rock3r.dreamine.data.InMemoryConnectionStore
import dev.rock3r.dreamine.model.BackendConfig
import dev.rock3r.dreamine.model.BackendMode
import dev.rock3r.dreamine.model.CleanOrder
import dev.rock3r.dreamine.model.CleanScope
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.ConnectionState
import dev.rock3r.dreamine.model.DockSettings
import dev.rock3r.dreamine.model.FurnitureKind
import dev.rock3r.dreamine.model.RobotCapabilities
import dev.rock3r.dreamine.model.RobotStatus
import dev.rock3r.dreamine.model.SavedMap
import dev.rock3r.dreamine.model.StationCommand
import dev.rock3r.dreamine.model.MapEditTool
import dev.rock3r.dreamine.model.MapGeometry
import dev.rock3r.dreamine.model.MapPoint
import dev.rock3r.dreamine.model.MapRect
import dev.rock3r.dreamine.model.OtaState
import dev.rock3r.dreamine.model.RobotActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DreamineViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var viewModel: DreamineViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = DreamineViewModel()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialStateHasSeededMapsAndConsumables() {
        val state = viewModel.uiState.value
        assertEquals(2, state.maps.size)
        assertEquals("Ground floor", state.currentMap.name)
        assertEquals(7, state.currentMap.rooms.size)
        assertTrue(state.consumables.isNotEmpty())
        assertEquals(RobotActivity.Docked, state.robot.activity)
    }

    @Test
    fun toggleRoomSelectionUpdatesSelection() {
        val initial = viewModel.uiState.value.selectedRoomIds
        assertTrue(initial.isEmpty())
        viewModel.toggleRoom(1)
        assertTrue(1 in viewModel.uiState.value.selectedRoomIds)
        viewModel.toggleRoom(1)
        assertEquals(initial, viewModel.uiState.value.selectedRoomIds)
    }

    @Test
    fun roomScopeWithNoRoomsRefusesToStart() {
        viewModel.setCleanScope(CleanScope.Rooms)
        viewModel.startCleaning()
        val state = viewModel.uiState.value
        assertEquals(RobotActivity.Docked, state.robot.activity)
        assertEquals("Select at least one room first", state.snackbarMessage)
    }

    @Test
    fun zoneSelectionSetsScopeAndStartsCleaning() {
        viewModel.stopStationCycle()
        val rect = MapRect(0.2f, 0.2f, 0.4f, 0.35f)
        viewModel.setMapEditTool(MapEditTool.Zone)
        viewModel.setCleanZone(rect)
        val afterZone = viewModel.uiState.value
        assertEquals(CleanScope.Zone, afterZone.cleanScope)
        assertEquals(rect, afterZone.cleanZone)
        assertEquals(MapEditTool.None, afterZone.mapEditTool)
        viewModel.startCleaning()
        assertEquals(RobotActivity.Cleaning, viewModel.uiState.value.robot.activity)
        viewModel.togglePause()
        assertEquals(RobotActivity.Paused, viewModel.uiState.value.robot.activity)
    }

    @Test
    fun spotSelectionRecordsPoint() {
        viewModel.setCleanSpot(MapPoint(0.3f, 0.4f))
        val state = viewModel.uiState.value
        assertEquals(CleanScope.Spot, state.cleanScope)
        assertEquals(MapPoint(0.3f, 0.4f), state.cleanSpot)
    }

    @Test
    fun addNoGoZoneCanBeUndone() {
        val before = viewModel.uiState.value.currentMap.noGoZones.size
        viewModel.addNoGoZone(MapRect(0.1f, 0.1f, 0.2f, 0.2f))
        assertEquals(before + 1, viewModel.uiState.value.currentMap.noGoZones.size)
        assertTrue(viewModel.uiState.value.canUndoMapEdit)
        viewModel.undoMapEdit()
        assertEquals(before, viewModel.uiState.value.currentMap.noGoZones.size)
        assertFalse(viewModel.uiState.value.canUndoMapEdit)
    }

    @Test
    fun resetConsumableRestoresPercent() {
        val id = viewModel.uiState.value.consumables.first { it.remainingPercent < 100 }.id
        viewModel.resetConsumable(id)
        val item = viewModel.uiState.value.consumables.first { it.id == id }
        assertEquals(100, item.remainingPercent)
        assertEquals("Reset just now", item.detail)
    }

    @Test
    fun selectUpperFloorClearsTransientZoneAndSpot() {
        viewModel.setCleanZone(MapRect(0.2f, 0.2f, 0.4f, 0.4f))
        viewModel.setCleanSpot(MapPoint(0.5f, 0.5f))
        viewModel.selectMap(2)
        val state = viewModel.uiState.value
        assertEquals(2, state.currentMapId)
        assertNull(state.cleanZone)
        assertNull(state.cleanSpot)
    }

    @Test
    fun mapRenameRejectsBlankAndAppliesTrimmedName() {
        viewModel.renameMap(1, "   ")
        assertEquals("Ground floor", viewModel.uiState.value.currentMap.name)
        viewModel.renameMap(1, "  Garden level  ")
        assertEquals("Garden level", viewModel.uiState.value.currentMap.name)
    }

    @Test
    fun refreshWifiDoesNotCrashAndUpdatesConnectedNetwork() {
        viewModel.connectWifi("Home Wi-Fi 2.4")
        assertEquals("2.4 GHz", viewModel.uiState.value.wifi.band)
        assertEquals("6", viewModel.uiState.value.wifi.channel)
        viewModel.refreshWifi()
        val state = viewModel.uiState.value
        assertTrue(state.wifi.rssiDbm in -54..-44)
        val connected = state.wifi.savedNetworks.first { it.connected }
        assertEquals("Home Wi-Fi 2.4", connected.ssid)
        assertEquals(state.wifi.rssiDbm, connected.rssiDbm)
    }

    @Test
    fun mapBackupSnapshotRestoresEditsAndKeepsBackup() {
        val originalRooms = viewModel.uiState.value.currentMap.rooms.size
        viewModel.backupCurrentMap()
        viewModel.renameRoom(1, "Lounge")
        assertEquals("Lounge", viewModel.uiState.value.currentMap.rooms.first().name)
        viewModel.restoreLatestBackup()
        assertEquals(originalRooms, viewModel.uiState.value.currentMap.rooms.size)
        assertEquals("Living Room", viewModel.uiState.value.currentMap.rooms.first().name)
        assertEquals(1, viewModel.uiState.value.backups.size)
        assertTrue(viewModel.uiState.value.canUndoMapEdit)
    }

    @Test
    fun addingFloorClearsStaleUndoHistory() {
        viewModel.addNoGoZone(MapRect(0.1f, 0.1f, 0.2f, 0.2f))
        assertTrue(viewModel.uiState.value.canUndoMapEdit)
        viewModel.addMap()
        assertFalse(viewModel.uiState.value.canUndoMapEdit)
        assertEquals(3, viewModel.uiState.value.maps.size)
        // Invalid undo when stack is empty must not delete the new map.
        viewModel.undoMapEdit()
        assertEquals(3, viewModel.uiState.value.maps.size)
    }

    @Test
    fun toggleRoomForCleaningEntersRoomScope() {
        viewModel.toggleRoomForCleaning(2)
        val state = viewModel.uiState.value
        assertEquals(CleanScope.Rooms, state.cleanScope)
        assertEquals(setOf(2), state.selectedRoomIds)
        viewModel.toggleRoomForCleaning(2)
        assertTrue(viewModel.uiState.value.selectedRoomIds.isEmpty())
    }

    @Test
    fun stationActionRequiresDock() {
        viewModel.stopStationCycle()
        viewModel.startCleaning()
        viewModel.stationAction("Washing mops")
        assertEquals("Dock the robot before running a station action", viewModel.uiState.value.snackbarMessage)
        assertNotNull(viewModel.uiState.value.robot.activity)
    }

    @Test
    fun matterRegenerateUpdatesCodeAndPairingToggles() {
        val start = viewModel.uiState.value.matter.pairingCode
        viewModel.regenerateMatterCode()
        val regenerated = viewModel.uiState.value.matter.pairingCode
        assertNotNull(regenerated)
        assertTrue(regenerated.matches(Regex("\\d{4}-\\d{3}-\\d{4}")))
        assertNotEquals(start, regenerated)
        viewModel.toggleMatterPaired()
        assertFalse(viewModel.uiState.value.matter.paired)
    }

    @Test
    fun schedulesCrudAddsEditsTogglesAndDeletes() {
        val initial = viewModel.uiState.value.schedules.size
        viewModel.upsertSchedule(null, " 06:45 ", "Weekdays", "Kitchen · Vacuum")
        val added = viewModel.uiState.value.schedules.last()
        assertEquals(initial + 1, viewModel.uiState.value.schedules.size)
        assertEquals("06:45", added.time)
        assertEquals("Weekdays", added.days)
        viewModel.toggleSchedule(added.id)
        assertFalse(viewModel.uiState.value.schedules.last().enabled)
        viewModel.upsertSchedule(added.id, "07:00", "Weekends", "Whole home · Mop")
        assertEquals("07:00", viewModel.uiState.value.schedules.last().time)
        assertEquals("Whole home · Mop", viewModel.uiState.value.schedules.last().summary)
        viewModel.deleteSchedule(added.id)
        assertEquals(initial, viewModel.uiState.value.schedules.size)
    }

    @Test
    fun scheduleRejectsBlankFields() {
        val initial = viewModel.uiState.value.schedules.size
        viewModel.upsertSchedule(null, "", "Daily", "Vacuum")
        assertEquals(initial, viewModel.uiState.value.schedules.size)
        assertEquals("Fill in time, days and what to clean", viewModel.uiState.value.snackbarMessage)
    }

    @Test
    fun noMopZoneFurnitureAndRoomOrderAreEditableAndUndoable() {
        val initialNoMop = viewModel.uiState.value.currentMap.noMopZones.size
        viewModel.addNoMopZone(MapRect(0.2f, 0.2f, 0.3f, 0.3f))
        assertEquals(initialNoMop + 1, viewModel.uiState.value.currentMap.noMopZones.size)
        viewModel.setSelectedFurnitureKind(FurnitureKind.Plant)
        val initialFurniture = viewModel.uiState.value.currentMap.furniture.size
        viewModel.addFurnitureAtPoint(MapPoint(0.45f, 0.45f))
        assertEquals(initialFurniture + 1, viewModel.uiState.value.currentMap.furniture.size)
        assertEquals(FurnitureKind.Plant, viewModel.uiState.value.currentMap.furniture.last().kind)
        val beforeOrder = viewModel.uiState.value.currentMap.rooms.sortedBy { it.cleanOrder }.map { it.id }
        viewModel.moveRoomOrder(beforeOrder[1], moveUp = true)
        val afterOrder = viewModel.uiState.value.currentMap.rooms.sortedBy { it.cleanOrder }.map { it.id }
        assertEquals(listOf(beforeOrder[1], beforeOrder[0]), afterOrder.take(2))
        viewModel.removeFurniture(viewModel.uiState.value.currentMap.furniture.last().id)
        assertEquals(initialFurniture, viewModel.uiState.value.currentMap.furniture.size)
    }

    @Test
    fun accessiblePlaceMapToolCoversEveryTool() {
        for (tool in MapEditTool.entries.filter { it != MapEditTool.None }) {
            viewModel.setMapEditTool(tool)
            viewModel.placeMapToolAtCentre()
            assertNotNull(viewModel.uiState.value.snackbarMessage)
            if (tool == MapEditTool.Zone) assertNotNull(viewModel.uiState.value.cleanZone)
            if (tool == MapEditTool.Spot) assertNotNull(viewModel.uiState.value.cleanSpot)
        }
        viewModel.setCleanZone(MapRect(0.1f, 0.1f, 0.2f, 0.2f))
        viewModel.clearCleanZone()
        assertNull(viewModel.uiState.value.cleanZone)
        viewModel.setCleanSpot(MapPoint(0.5f, 0.5f))
        viewModel.clearCleanSpot()
        assertNull(viewModel.uiState.value.cleanSpot)
    }

    @Test
    fun dockOptionsAndHouseholdControlsUpdateState() {
        viewModel.setEmptyFrequency("Low frequency")
        viewModel.setMopWashFrequency("By room")
        viewModel.setStationMode("Deep")
        assertEquals("Low frequency", viewModel.uiState.value.dock.emptyFrequency)
        assertTrue(viewModel.uiState.value.dock.autoEmpty)
        viewModel.setEmptyFrequency("Off")
        assertFalse(viewModel.uiState.value.dock.autoEmpty)
        assertEquals("By room", viewModel.uiState.value.dock.mopWashFrequency)
        assertEquals("Deep", viewModel.uiState.value.dock.stationMode)

        viewModel.setDnd(true)
        viewModel.setDndTimes("23:00", "06:30")
        viewModel.setChildLock(true)
        viewModel.setVoiceAssistant(true)
        viewModel.setVolume(150)
        viewModel.setResumeCleaning(false)
        viewModel.setCarpetPolicy("Avoidance")
        val state = viewModel.uiState.value
        assertTrue(state.dndEnabled)
        assertEquals("23:00", state.dndStart)
        assertEquals("06:30", state.dndEnd)
        assertTrue(state.childLock)
        assertTrue(state.voiceAssistant)
        assertEquals(100, state.volume)
        assertFalse(state.resumeCleaning)
        assertEquals("Avoidance", state.carpetPolicy)
    }

    @Test
    fun stationCommandAndResetAreSentWhenLive() = runTest(dispatcher) {
        val fake = FakeBackend()
        val liveVm = DreamineViewModel(fake, InMemoryConnectionStore())
        try {
            liveVm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()
            assertEquals(ConnectionState.Connected, liveVm.uiState.value.connection)
            assertFalse(liveVm.uiState.value.demoMode)
            assertEquals(55, liveVm.uiState.value.robot.batteryPercent)
            assertEquals("Kitchen", liveVm.uiState.value.currentMap.rooms.last().name)
            assertFalse(liveVm.uiState.value.matter.available)
            assertTrue(liveVm.uiState.value.schedules.isEmpty())

            liveVm.setSuction(dev.rock3r.dreamine.model.SuctionLevel.Max)
            liveVm.stationAction("Wash mops", StationCommand.WashMops)
            liveVm.resetConsumable(1)
            liveVm.setDnd(true)
            runCurrent()
            advanceTimeBy(500)
            runCurrent()
            liveVm.startCleaning()
            runCurrent()
            assertTrue(fake.commands.any { it is BackendCommand.SetSuction })
            assertTrue(fake.commands.any { it is BackendCommand.StationAction && it.command == StationCommand.WashMops })
            assertTrue(fake.commands.any { it is BackendCommand.ResetConsumable })
            assertTrue(fake.commands.any { it is BackendCommand.SetSwitch && it.key == "dnd" })
            assertTrue(fake.commands.filterIsInstance<BackendCommand.StartCleaning>().isNotEmpty())
        } finally {
            liveVm.disconnectBackend()
            runCurrent()
        }
        assertTrue(liveVm.uiState.value.demoMode)
        assertEquals(ConnectionState.Demo, liveVm.uiState.value.connection)
    }

    @Test
    fun liveMapEditsSyncBackToBackend() = runTest(dispatcher) {
        val fake = FakeBackend()
        val liveVm = DreamineViewModel(fake, InMemoryConnectionStore())
        try {
            liveVm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()
            liveVm.addNoGoZone(MapRect(0.2f, 0.2f, 0.3f, 0.3f))
            liveVm.addCarpet(MapRect(0.1f, 0.1f, 0.4f, 0.4f))
            liveVm.renameRoom(1, "Den")
            runCurrent()
            advanceTimeBy(1_500)
            runCurrent()
            assertTrue(fake.commands.any { it is BackendCommand.SetRestrictedZones && it.noGoZones.size == 1 })
            assertTrue(fake.commands.any { it is BackendCommand.SetCarpets && it.carpets.size == 1 })
            assertTrue(fake.commands.any { it is BackendCommand.RenameRoom && it.roomId == 1 && it.name == "Den" })
        } finally {
            liveVm.disconnectBackend()
            runCurrent()
        }
    }

    @Test
    fun readOnlyCleaningModeIsRejectedWithoutSendingCommand() = runTest(dispatcher) {
        val commands = mutableListOf<BackendCommand>()
        val readOnly = object : DreamineBackend {
            override suspend fun testConnection(config: BackendConfig) = Unit
            override suspend fun fetchSnapshot(config: BackendConfig) = BackendSnapshot(
                robot = RobotStatus(activity = RobotActivity.Docked, batteryPercent = 90),
                cleanType = CleanType.MopAfterSweep,
                cleanTypeEditable = false,
            )
            override suspend fun execute(config: BackendConfig, command: BackendCommand): Result<String?> {
                commands += command
                return Result.success(null)
            }
        }
        val vm = DreamineViewModel(readOnly, InMemoryConnectionStore())
        vm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
        runCurrent()
        assertFalse(vm.uiState.value.cleanTypeEditable)
        assertEquals(CleanType.MopAfterSweep, vm.uiState.value.cleanType)
        vm.setCleanType(CleanType.Vacuum)
        runCurrent()
        assertEquals(CleanType.MopAfterSweep, vm.uiState.value.cleanType)
        assertTrue(commands.isEmpty())
        assertEquals("Cleaning type is read-only in Home Assistant · change it on the robot", vm.uiState.value.snackbarMessage)
        vm.disconnectBackend()
        runCurrent()
    }

    private class FakeBackend : DreamineBackend {
        val commands = mutableListOf<BackendCommand>()

        override suspend fun testConnection(config: BackendConfig) = Unit

        override suspend fun fetchSnapshot(config: BackendConfig): BackendSnapshot {
            val map = SavedMap(
                id = 3,
                name = "1F",
                floorName = "Live map #3",
                rooms = listOf(
                    dev.rock3r.dreamine.model.Room(1, "Living Room", dev.rock3r.dreamine.model.RoomKind.LivingRoom, listOf(MapPoint(0.1f, 0.1f), MapPoint(0.5f, 0.1f), MapPoint(0.5f, 0.5f), MapPoint(0.1f, 0.5f)), 20f),
                    dev.rock3r.dreamine.model.Room(2, "Kitchen", dev.rock3r.dreamine.model.RoomKind.Kitchen, listOf(MapPoint(0.6f, 0.1f), MapPoint(0.9f, 0.1f), MapPoint(0.9f, 0.5f), MapPoint(0.6f, 0.5f)), 12f),
                ),
                robotPosition = MapPoint(0.3f, 0.3f),
                dockPosition = MapPoint(0.2f, 0.8f),
                geometry = MapGeometry(
                    gridWidth = 10,
                    gridHeight = 10,
                    gridOriginX = -500f,
                    gridOriginY = -500f,
                    gridSizeMm = 100f,
                    floorRuns = emptyMap(),
                ),
            )
            return BackendSnapshot(
                robot = RobotStatus(name = "Test Robot", activity = RobotActivity.Docked, batteryPercent = 55, isCharging = true, stationBusyLabel = null),
                dock = DockSettings(autoDry = true, dryMinutes = 180, mopWashLevel = "daily", selfCleanAreaSqm = 25),
                consumables = listOf(dev.rock3r.dreamine.model.Consumable(1, "Main brush", 80, "~ 240 h left", dev.rock3r.dreamine.model.ConsumableKind.MainBrush)),
                dndStart = "23:00",
                dndEnd = "07:00",
                schedules = emptyList(),
                map = map,
                capabilities = RobotCapabilities(
                    deviceName = "Test Robot",
                    firmwareLabel = "1234",
                    routeOptions = listOf("quick", "standard"),
                    carpetCleaningOptions = listOf("avoidance", "adaptation", "remove_mop", "vacuum_and_mop", "ignore"),
                    mopWashLevelOptions = listOf("deep", "daily", "water_saving"),
                    selfCleanAreaRange = 10..35,
                    supportsWaterTankDrain = true,
                    supportsDndTimes = true,
                    hasCleaningHistory = true,
                ),
            )
        }

        override suspend fun execute(config: BackendConfig, command: BackendCommand): Result<String?> {
            commands.add(command)
            return Result.success(null)
        }
    }

    @Test
    fun dustBagAt33PercentIsLowAndResetClearsWarning() {
        val bag = viewModel.uiState.value.consumables.first { it.kind == dev.rock3r.dreamine.model.ConsumableKind.DustBag }
        assertTrue(bag.isLow)
        viewModel.resetConsumable(bag.id)
        val reset = viewModel.uiState.value.consumables.first { it.id == bag.id }
        assertFalse(reset.isLow)
        assertEquals(100, reset.remainingPercent)
    }

    @Test
    fun liveConnectClearsUnsupportedScopeAndDemoSelection() = runTest(dispatcher) {
        val fake = FakeBackend()
        val liveVm = DreamineViewModel(fake, InMemoryConnectionStore())
        liveVm.setCleanScope(CleanScope.Zone)
        liveVm.setCleanZone(MapRect(0.1f, 0.1f, 0.2f, 0.2f))
        try {
            liveVm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()
            val state = liveVm.uiState.value
            assertEquals(CleanScope.WholeHome, state.cleanScope)
            assertTrue(state.selectedRoomIds.isEmpty())
            assertNull(state.cleanZone)
            assertTrue(state.schedules.isEmpty())
        } finally {
            liveVm.disconnectBackend()
            runCurrent()
        }
        assertTrue(liveVm.uiState.value.demoMode)
        assertTrue(liveVm.uiState.value.selectedRoomIds.isEmpty())
    }

    @Test
    fun authFailureSurfacesAuthFailedStateWithoutCrashing() = runTest(dispatcher) {
        val failing = object : DreamineBackend {
            override suspend fun testConnection(config: BackendConfig) { throw dev.rock3r.dreamine.data.BackendAuthException("bad token") }
            override suspend fun fetchSnapshot(config: BackendConfig) = BackendSnapshot()
            override suspend fun execute(config: BackendConfig, command: BackendCommand): Result<String?> = Result.success(null)
        }
        val vm = DreamineViewModel(failing, InMemoryConnectionStore())
        vm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "bad"))
        runCurrent()
        assertEquals(ConnectionState.AuthFailed, vm.uiState.value.connection)
        assertTrue(vm.uiState.value.demoMode)
        assertNull(vm.uiState.value.snackbarMessage)
    }

    @Test
    fun dockCycleBlocksCleaningUntilStopped() {
        viewModel.setCleanScope(CleanScope.WholeHome)
        assertTrue(viewModel.uiState.value.robot.dockCycleActive)
        viewModel.startCleaning()
        assertEquals(RobotActivity.Docked, viewModel.uiState.value.robot.activity)
        assertEquals("Stop the dock cycle before starting a clean", viewModel.uiState.value.snackbarMessage)
        assertTrue(viewModel.uiState.value.cleanActionLabel.startsWith("Clean"))
        viewModel.stopStationCycle()
        assertFalse(viewModel.uiState.value.robot.dockCycleActive)
        viewModel.startCleaning()
        assertEquals(RobotActivity.Cleaning, viewModel.uiState.value.robot.activity)
    }

    @Test
    fun cleanActionLabelNamesTheActiveScope() {
        assertEquals("Clean entire floor", viewModel.uiState.value.cleanActionLabel)
        viewModel.setCleanScope(CleanScope.Rooms)
        assertEquals("Choose rooms", viewModel.uiState.value.cleanActionLabel)
        viewModel.toggleRoom(1)
        viewModel.toggleRoom(3)
        assertEquals("Clean 2 rooms", viewModel.uiState.value.cleanActionLabel)
        viewModel.toggleRoomForCleaning(1)
        viewModel.toggleRoomForCleaning(3)
        assertEquals(CleanScope.Rooms, viewModel.uiState.value.cleanScope)
        assertEquals("Choose rooms", viewModel.uiState.value.cleanActionLabel)
        viewModel.setCleanScope(CleanScope.Zone)
        assertEquals("Clean zone", viewModel.uiState.value.cleanActionLabel)
        viewModel.setCleanScope(CleanScope.Spot)
        assertEquals("Clean spot", viewModel.uiState.value.cleanActionLabel)
    }

    @Test
    fun otaCheckMarksStateChecked() = runTest(dispatcher) {
        assertFalse(viewModel.uiState.value.ota.hasChecked)
        viewModel.checkOta()
        advanceTimeBy(1200)
        runCurrent()
        assertTrue(viewModel.uiState.value.ota.hasChecked)
        assertEquals("Just now", viewModel.uiState.value.ota.lastCheckedLabel)
    }

    @Test
    fun liveCapabilitiesApplyAndResetOnDisconnect() = runTest(dispatcher) {
        val fake = FakeBackend()
        val liveVm = DreamineViewModel(fake, InMemoryConnectionStore())
        assertEquals(RobotCapabilities.Demo, liveVm.uiState.value.capabilities)
        assertTrue(liveVm.uiState.value.capabilities.supportsRoute(CleanOrder.EdgeFirst))

        try {
            liveVm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()

            val liveCaps = liveVm.uiState.value.capabilities
            assertFalse(liveCaps.demo)
            assertEquals(listOf("quick", "standard"), liveCaps.routeOptions)
            assertFalse(liveCaps.supportsRoute(CleanOrder.EdgeFirst))
            assertTrue("vacuum_and_mop" in liveCaps.carpetCleaningOptions)
        } finally {
            liveVm.disconnectBackend()
            runCurrent()
        }

        assertEquals(RobotCapabilities.Demo, liveVm.uiState.value.capabilities)
        assertTrue(liveVm.uiState.value.capabilities.supportsRoute(CleanOrder.EdgeFirst))
        assertEquals("X50 Ultra Complete", liveVm.uiState.value.robot.name)
    }

    @Test
    fun passesChangesAreLocalUntilNextStart() = runTest(dispatcher) {
        val fake = FakeBackend()
        val liveVm = DreamineViewModel(fake, InMemoryConnectionStore())
        try {
            liveVm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()
            fake.commands.clear()

            liveVm.setPasses(2)
            runCurrent()
            assertTrue("Changing passes must not trigger a backend command", fake.commands.isEmpty())
            assertEquals(2, liveVm.uiState.value.passes)

            liveVm.toggleRoomForCleaning(1)
            liveVm.startCleaning()
            runCurrent()

            val startCmd = fake.commands.filterIsInstance<BackendCommand.StartCleaning>().single()
            assertEquals(CleanScope.Rooms, startCmd.scope)
            assertEquals(listOf(1), startCmd.roomIds)
            assertEquals(2, startCmd.passes)
        } finally {
            liveVm.disconnectBackend()
            runCurrent()
        }
    }

    @Test
    fun mopWashLevelAndSelfCleanAreaSendExpectedCommands() = runTest(dispatcher) {
        val fake = FakeBackend()
        val liveVm = DreamineViewModel(fake, InMemoryConnectionStore())
        try {
            liveVm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()
            fake.commands.clear()

            liveVm.setMopWashLevel("deep")
            liveVm.setSelfCleanArea(25)
            runCurrent()

            assertEquals("deep", liveVm.uiState.value.dock.mopWashLevel)
            assertEquals(25, liveVm.uiState.value.dock.selfCleanAreaSqm)
            assertTrue(fake.commands.contains(BackendCommand.SetOption("mopWashLevel", "deep")))
            assertTrue(fake.commands.contains(BackendCommand.SetNumber("selfCleanArea", 25f)))
        } finally {
            liveVm.disconnectBackend()
            runCurrent()
        }
    }

    @Test
    fun liveDndTimesWritesBackWhenSupported() = runTest(dispatcher) {
        val fake = FakeBackend()
        val liveVm = DreamineViewModel(fake, InMemoryConnectionStore())
        try {
            liveVm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()
            assertEquals("23:00", liveVm.uiState.value.dndStart)
            assertEquals("07:00", liveVm.uiState.value.dndEnd)

            liveVm.setDndTimes("01:00", "05:00")
            runCurrent()

            assertEquals("01:00", liveVm.uiState.value.dndStart)
            assertEquals("05:00", liveVm.uiState.value.dndEnd)
            assertTrue(fake.commands.contains(BackendCommand.SetDndTimes("01:00", "05:00")))
        } finally {
            liveVm.disconnectBackend()
            runCurrent()
        }
    }

    @Test
    fun liveSchedulesAreReadOnlyAndDoNotMutate() = runTest(dispatcher) {
        val fake = FakeBackend()
        val liveVm = DreamineViewModel(fake, InMemoryConnectionStore())
        try {
            liveVm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()
            liveVm.upsertSchedule(null, "06:00", "Daily", "Whole home · Vacuum")
            runCurrent()
            assertTrue(liveVm.uiState.value.schedules.isEmpty())
            assertEquals("Schedules are read-only in Home Assistant mode", liveVm.uiState.value.snackbarMessage)
        } finally {
            liveVm.disconnectBackend()
            runCurrent()
        }
    }

    @Test
    fun liveZoneCleanSendsZoneCommand() = runTest(dispatcher) {
        val fake = FakeBackend()
        val liveVm = DreamineViewModel(fake, InMemoryConnectionStore())
        try {
            liveVm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()
            liveVm.setCleanScope(CleanScope.Zone)
            liveVm.setCleanZone(MapRect(0.1f, 0.1f, 0.3f, 0.3f))
            liveVm.startCleaning()
            runCurrent()
            assertTrue(fake.commands.any { it is BackendCommand.StartCleaning && it.scope == CleanScope.Zone })
        } finally {
            liveVm.disconnectBackend()
            runCurrent()
        }
    }

    @Test
    fun missingEntityDuringConnectSurfacesBackendErrorState() = runTest(dispatcher) {
        val failing = object : DreamineBackend {
            override suspend fun testConnection(config: BackendConfig) {
                throw dev.rock3r.dreamine.data.BackendUnavailableException("Entity vacuum.missing not found in Home Assistant")
            }
            override suspend fun fetchSnapshot(config: BackendConfig) = BackendSnapshot()
            override suspend fun execute(config: BackendConfig, command: BackendCommand): Result<String?> = Result.success(null)
        }
        val vm = DreamineViewModel(failing, InMemoryConnectionStore())
        vm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "ok", vacuumEntity = "vacuum.missing"))
        runCurrent()
        assertEquals(ConnectionState.Error("Entity vacuum.missing not found in Home Assistant"), vm.uiState.value.connection)
        assertTrue(vm.uiState.value.demoMode)
    }

    @Test
    fun supplyStatusAndCapabilityLabelsFormatReportedAndUnreportedStatesHonestly() {
        assertEquals("Detected · level unknown", dev.rock3r.dreamine.ui.screens.supplyStatus("Installed"))
        assertEquals("Not reported by integration", dev.rock3r.dreamine.ui.screens.supplyStatus("Not reported"))
        assertEquals("Missing", dev.rock3r.dreamine.ui.screens.supplyStatus("Missing"))

        assertEquals("Vacuum and mop", RobotCapabilities.carpetPolicyLabel("vacuum_and_mop"))
        assertEquals("Water saving", RobotCapabilities.mopWashLevelLabel("water_saving"))
        assertEquals("High frequency", RobotCapabilities.autoEmptyModeLabel("high_frequency"))
        assertEquals(
            listOf("Avoidance", "Adaptation", "Remove mop", "Ignore", "Cross"),
            RobotCapabilities.Demo.carpetCleaningOptions.map { RobotCapabilities.carpetPolicyLabel(it) },
        )
    }

    @Test
    fun perSensorDockSupplyGatingHandlesNonePartialAndFullProfiles() {
        // 1. L20 profile: none of the 4 supply status sensors present -> all 4 "Not reported by integration"
        // Even if dock settings carried stale "Installed" values, capability gating shows "Not reported by integration".
        val noneCaps = RobotCapabilities(
            supportsCleanWaterTankStatus = false,
            supportsDirtyWaterTankStatus = false,
            supportsDustBagStatus = false,
            supportsDetergentStatus = false,
        )
        val noneRows = dev.rock3r.dreamine.ui.screens.dockSupplyRows(DockSettings(), noneCaps)
        assertEquals("Not reported by integration", noneRows.cleanWaterTank)
        assertEquals("Not reported by integration", noneRows.dirtyWaterTank)
        assertEquals("Not reported by integration", noneRows.dustBag)
        assertEquals("Not reported by integration", noneRows.detergent)

        // 2. Partial profile: only clean_water_tank + dust_bag sensors present
        val partialCaps = RobotCapabilities(
            supportsCleanWaterTankStatus = true,
            supportsDirtyWaterTankStatus = false,
            supportsDustBagStatus = true,
            supportsDetergentStatus = false,
        )
        val partialDock = DockSettings(
            cleanWaterTank = "Installed",
            dirtyWaterTank = "Installed",
            dustBag = "Full",
            detergent = "Installed",
        )
        val partialRows = dev.rock3r.dreamine.ui.screens.dockSupplyRows(partialDock, partialCaps)
        assertEquals("Detected · level unknown", partialRows.cleanWaterTank)
        assertEquals("Not reported by integration", partialRows.dirtyWaterTank)
        assertEquals("Full", partialRows.dustBag)
        assertEquals("Not reported by integration", partialRows.detergent)

        // 3. Demo / X50 full set: all four sensors supported
        assertTrue(RobotCapabilities.Demo.supportsCleanWaterTankStatus)
        assertTrue(RobotCapabilities.Demo.supportsDirtyWaterTankStatus)
        assertTrue(RobotCapabilities.Demo.supportsDustBagStatus)
        assertTrue(RobotCapabilities.Demo.supportsDetergentStatus)
        val demoRows = dev.rock3r.dreamine.ui.screens.dockSupplyRows(DockSettings(), RobotCapabilities.Demo)
        assertEquals("Detected · level unknown", demoRows.cleanWaterTank)
        assertEquals("Detected · level unknown", demoRows.dirtyWaterTank)
        assertEquals("Detected · level unknown", demoRows.dustBag)
        assertEquals("Detected · level unknown", demoRows.detergent)
    }

    @Test
    fun batteryChargingLabelDistinguishesChargingDockedReadyAndOnBattery() {
        // Demo default remains "charging"
        val demoRobot = RobotStatus()
        assertTrue(demoRobot.isCharging)
        assertEquals("charging", dev.rock3r.dreamine.ui.screens.batteryChargingLabel(demoRobot))

        // Docked with charging_completed (isCharging = false) -> "ready on dock", not "charging" or "on battery"
        val chargedDocked = RobotStatus(activity = RobotActivity.Docked, batteryPercent = 100, isCharging = false)
        assertEquals("Ready on dock", chargedDocked.activity.label)
        assertEquals("ready on dock", dev.rock3r.dreamine.ui.screens.batteryChargingLabel(chargedDocked))

        // Actively cleaning off dock -> "on battery"
        val cleaning = RobotStatus(activity = RobotActivity.Cleaning, batteryPercent = 74, isCharging = false)
        assertEquals("on battery", dev.rock3r.dreamine.ui.screens.batteryChargingLabel(cleaning))
    }

    @Test
    fun otaSummaryLabelDoesNotClaimUpToDateUntilChecked() {
        val unchecked = OtaState(currentVersion = "1234", latestVersion = "1234", hasUpdate = false, hasChecked = false)
        val uncheckedLabel = dev.rock3r.dreamine.ui.screens.otaSummaryLabel(unchecked)
        assertFalse(
            "Unchecked OTA label must not contain 'Up to date', got: $uncheckedLabel",
            uncheckedLabel.contains("Up to date", ignoreCase = true),
        )
        assertEquals("Firmware 1234 · not checked", uncheckedLabel)

        val checkedCurrent = OtaState(currentVersion = "1234", latestVersion = "1234", hasUpdate = false, hasChecked = true)
        val checkedLabel = dev.rock3r.dreamine.ui.screens.otaSummaryLabel(checkedCurrent)
        assertTrue(checkedLabel.startsWith("Up to date"))
        assertEquals("Up to date · 1234", checkedLabel)

        val updateAvailable = OtaState(currentVersion = "1234", latestVersion = "1300", hasUpdate = true, hasChecked = true)
        assertEquals("Update available · 1300", dev.rock3r.dreamine.ui.screens.otaSummaryLabel(updateAvailable))
    }

    @Test
    fun cleanPassesAreDisabledWithHintForLiveWholeHomeAndEnabledForRoomsOrDemo() {
        assertTrue(dev.rock3r.dreamine.ui.screens.passesEnabled(demoMode = true, scope = CleanScope.WholeHome))
        assertEquals(2, dev.rock3r.dreamine.ui.screens.effectivePasses(demoMode = true, scope = CleanScope.WholeHome, passes = 2))
        assertNull(dev.rock3r.dreamine.ui.screens.passesHint(demoMode = true, scope = CleanScope.WholeHome))

        assertFalse(dev.rock3r.dreamine.ui.screens.passesEnabled(demoMode = false, scope = CleanScope.WholeHome))
        assertEquals(1, dev.rock3r.dreamine.ui.screens.effectivePasses(demoMode = false, scope = CleanScope.WholeHome, passes = 2))
        assertEquals(
            "Passes apply to room cleaning in Home Assistant mode",
            dev.rock3r.dreamine.ui.screens.passesHint(demoMode = false, scope = CleanScope.WholeHome),
        )

        assertTrue(dev.rock3r.dreamine.ui.screens.passesEnabled(demoMode = false, scope = CleanScope.Rooms))
        assertEquals(2, dev.rock3r.dreamine.ui.screens.effectivePasses(demoMode = false, scope = CleanScope.Rooms, passes = 2))
        assertNull(dev.rock3r.dreamine.ui.screens.passesHint(demoMode = false, scope = CleanScope.Rooms))
    }

    @Test
    fun vectorGeometrySnapshotClearsStaleFallbackMapImage() = runTest(dispatcher) {
        val stubBitmap = object : androidx.compose.ui.graphics.ImageBitmap {
            override val width: Int = 32
            override val height: Int = 32
            override val config = androidx.compose.ui.graphics.ImageBitmapConfig.Argb8888
            override val colorSpace = androidx.compose.ui.graphics.colorspace.ColorSpaces.Srgb
            override val hasAlpha: Boolean = true
            override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
            override fun prepareToDraw() = Unit
        }
        val baseMap = SavedMap(
            id = 7,
            name = "Test Map",
            floorName = "Live map #7",
            rooms = listOf(
                dev.rock3r.dreamine.model.Room(
                    1,
                    "Living Room",
                    dev.rock3r.dreamine.model.RoomKind.LivingRoom,
                    listOf(MapPoint(0.1f, 0.1f), MapPoint(0.9f, 0.1f), MapPoint(0.9f, 0.9f), MapPoint(0.1f, 0.9f)),
                    20f,
                ),
            ),
        )
        val geometry = dev.rock3r.dreamine.model.MapGeometry(
            gridWidth = 10,
            gridHeight = 10,
            gridOriginX = 0f,
            gridOriginY = 0f,
            gridSizeMm = 100f,
            floorRuns = mapOf(1 to listOf(dev.rock3r.dreamine.model.MapRun(0, 0, 10))),
        )
        var emitGeometry = false
        val dynamicBackend = object : DreamineBackend {
            override suspend fun testConnection(config: BackendConfig) = Unit
            override suspend fun fetchSnapshot(config: BackendConfig): BackendSnapshot {
                return if (!emitGeometry) {
                    BackendSnapshot(map = baseMap, mapImage = stubBitmap)
                } else {
                    BackendSnapshot(map = baseMap.copy(geometry = geometry), mapImage = null)
                }
            }
            override suspend fun execute(config: BackendConfig, command: BackendCommand): Result<String?> =
                Result.success(null)
        }
        val vm = DreamineViewModel(dynamicBackend, InMemoryConnectionStore())
        try {
            vm.connectBackend(BackendConfig(mode = BackendMode.HomeAssistant, baseUrl = "http://ha", token = "token"))
            runCurrent()
            assertEquals(stubBitmap, vm.uiState.value.mapImage)
            assertNull(vm.uiState.value.currentMap.geometry)

            emitGeometry = true
            advanceTimeBy(2200)
            runCurrent()
            assertEquals(geometry, vm.uiState.value.currentMap.geometry)
            assertNull("Vector geometry map must clear stale fallback bitmap", vm.uiState.value.mapImage)
        } finally {
            vm.disconnectBackend()
            runCurrent()
        }
    }

}
