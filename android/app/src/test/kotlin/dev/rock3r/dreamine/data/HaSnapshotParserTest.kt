package dev.rock3r.dreamine.data

import dev.rock3r.dreamine.model.CleanOrder
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.ConsumableKind
import dev.rock3r.dreamine.model.DeviceInfo
import dev.rock3r.dreamine.model.FurnitureKind
import dev.rock3r.dreamine.model.MopHumidity
import dev.rock3r.dreamine.model.RobotActivity
import dev.rock3r.dreamine.model.RoomKind
import dev.rock3r.dreamine.model.SuctionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class HaSnapshotParserTest {
    private val l20States = HaStates.parse(loadFixture("ha_l20_states.json"))
    private val x50States = HaStates.parse(loadFixture("ha_x50_states.json"))

    private fun loadFixture(name: String): String =
        checkNotNull(javaClass.classLoader?.getResourceAsStream(name)).bufferedReader().use { it.readText() }

    @Test
    fun l20DockHasNoFabricatedStatusesAndIncludesMopWashLevelAndSelfCleanArea() {
        val snap = HaSnapshotParser.snapshot(l20States, "vacuum.test_robot", "camera.test_robot_map")
        val dock = checkNotNull(snap.dock)

        assertEquals("Not reported", dock.cleanWaterTank)
        assertEquals("Not reported", dock.dirtyWaterTank)
        assertEquals("Not reported", dock.dustBag)
        assertEquals("Not reported", dock.detergent)

        assertFalse(dock.hotWaterWash)
        assertFalse(dock.silentDry)
        assertFalse(dock.detergentAdded)
        assertFalse(dock.dustBagDrying)

        assertTrue(dock.autoEmpty)
        assertEquals("Standard", dock.emptyFrequency)
        assertTrue(dock.autoWash)
        assertTrue(dock.autoDry)
        assertFalse(dock.autoRefill)
        assertEquals(180, dock.dryMinutes)
        assertEquals("daily", dock.mopWashLevel)
        assertEquals(25, dock.selfCleanAreaSqm)
    }

    @Test
    fun l20ConsumablesIncludeSevenReportedPartsAndExcludeWheelAndScaleInhibitor() {
        val snap = HaSnapshotParser.snapshot(l20States, "vacuum.test_robot", "camera.test_robot_map")
        val consumables = checkNotNull(snap.consumables)

        assertEquals(7, consumables.size)
        val byKind = consumables.associateBy { it.kind }
        assertFalse(ConsumableKind.Wheel in byKind)
        assertFalse(ConsumableKind.ScaleInhibitor in byKind)

        assertEquals(80, byKind.getValue(ConsumableKind.MainBrush).remainingPercent)
        assertTrue(byKind.getValue(ConsumableKind.MainBrush).detail.contains("240"))
        assertEquals(65, byKind.getValue(ConsumableKind.SideBrush).remainingPercent)
        assertTrue(byKind.getValue(ConsumableKind.SideBrush).detail.contains("120"))
        assertEquals(90, byKind.getValue(ConsumableKind.Filter).remainingPercent)
        assertTrue(byKind.getValue(ConsumableKind.Filter).detail.contains("180"))
        assertEquals(50, byKind.getValue(ConsumableKind.Sensor).remainingPercent)
        assertTrue(byKind.getValue(ConsumableKind.Sensor).detail.contains("12"))
        assertEquals(40, byKind.getValue(ConsumableKind.MopPad).remainingPercent)
        assertTrue(byKind.getValue(ConsumableKind.MopPad).detail.contains("20"))
        assertEquals(70, byKind.getValue(ConsumableKind.SilverIon).remainingPercent)
        assertTrue(byKind.getValue(ConsumableKind.SilverIon).detail.contains("200"))
        assertEquals(35, byKind.getValue(ConsumableKind.Detergent).remainingPercent)
        assertTrue(byKind.getValue(ConsumableKind.Detergent).detail.contains("15"))
    }

    @Test
    fun l20HistoryParsesCleaningHistorySensorSortedByTimestampDescAndIgnoresCameraPictureKeys() {
        val snap = HaSnapshotParser.snapshot(
            l20States,
            "vacuum.test_robot",
            "camera.test_robot_map",
            historyZone = ZoneId.of("Europe/Rome"),
        )
        val history = checkNotNull(snap.history)

        assertEquals(3, history.size)
        val newest = history[0]
        assertEquals(15, newest.durationMinutes)
        assertEquals(12f, newest.areaSqM, 0.01f)
        assertEquals("Room cleaning", newest.mode)
        assertEquals("Abnormal docking", newest.status)
        assertEquals("10 Jan, 10:00", newest.dateLabel)

        val utcSnap = HaSnapshotParser.snapshot(
            l20States,
            "vacuum.test_robot",
            "camera.test_robot_map",
            historyZone = ZoneId.of("UTC"),
        )
        assertEquals("10 Jan, 09:00", checkNotNull(utcSnap.history).first().dateLabel)

        val second = history[1]
        assertEquals(20, second.durationMinutes)
        assertEquals(10.5f, second.areaSqM, 0.01f)
        assertEquals("Completed", second.status)

        val oldest = history[2]
        assertEquals(30, oldest.durationMinutes)
        assertEquals(18f, oldest.areaSqM, 0.01f)
        assertEquals("Cruising", oldest.mode)
        assertEquals("Completed", oldest.status)
    }

    @Test
    fun historyTimestampUsesInjectedZoneForKnownEpoch() {
        // 1736499600 epoch seconds == 2025-01-10T09:00:00Z
        val json = """
            [
              {"entity_id": "vacuum.bot", "state": "docked", "attributes": {"friendly_name": "Bot"}},
              {
                "entity_id": "sensor.bot_cleaning_history",
                "state": "2025-01-10T09:00:00+00:00",
                "attributes": {
                  "run_1": {
                    "timestamp": 1736499600,
                    "cleaning_time": "25 min",
                    "cleaned_area": "20 m²",
                    "status": "Whole home",
                    "completed": true
                  }
                }
              }
            ]
        """.trimIndent()
        val states = HaStates.parse(json)
        val utcHistory = checkNotNull(
            HaSnapshotParser.snapshot(states, "vacuum.bot", "camera.bot_map", ZoneId.of("UTC")).history,
        )
        val nyHistory = checkNotNull(
            HaSnapshotParser.snapshot(states, "vacuum.bot", "camera.bot_map", ZoneId.of("America/New_York")).history,
        )
        assertEquals("10 Jan, 09:00", utcHistory.single().dateLabel)
        assertEquals("10 Jan, 04:00", nyHistory.single().dateLabel)
    }

    @Test
    fun l20LastCleanLabelFormatsIsoTimestampInHistoryZoneAndFallsBackOnNonIsoString() {
        val romeRobot = checkNotNull(
            HaSnapshotParser.snapshot(
                l20States,
                "vacuum.test_robot",
                "camera.test_robot_map",
                historyZone = ZoneId.of("Europe/Rome"),
            ).robot,
        )
        assertTrue(
            "Expected Rome local time in '${romeRobot.lastCleanLabel}'",
            romeRobot.lastCleanLabel.contains("2025-01-10 10:00"),
        )

        val utcRobot = checkNotNull(
            HaSnapshotParser.snapshot(
                l20States,
                "vacuum.test_robot",
                "camera.test_robot_map",
                historyZone = ZoneId.of("UTC"),
            ).robot,
        )
        assertTrue(
            "Expected UTC time in '${utcRobot.lastCleanLabel}'",
            utcRobot.lastCleanLabel.contains("2025-01-10 09:00"),
        )

        val nonIsoStates = HaStates.parse(
            """
            [
              {"entity_id": "vacuum.bot", "state": "docked", "attributes": {"friendly_name": "Bot"}},
              {"entity_id": "sensor.bot_cleaning_history", "state": "2025-01-10T09:45_custom", "attributes": {}}
            ]
            """.trimIndent(),
        )
        val fallbackRobot = checkNotNull(
            HaSnapshotParser.snapshot(nonIsoStates, "vacuum.bot", "camera.bot_map", ZoneId.of("Europe/Rome")).robot,
        )
        assertEquals("Last clean 2025-01-10 09:45", fallbackRobot.lastCleanLabel)
    }

    @Test
    fun l20RobotDeviceInfoAndPreferencesReflectLiveStateWithoutX50Hardcoding() {
        val snap = HaSnapshotParser.snapshot(l20States, "vacuum.test_robot", "camera.test_robot_map")
        val robot = checkNotNull(snap.robot)
        val info = checkNotNull(snap.deviceInfo)
        val ota = checkNotNull(snap.ota)

        assertEquals("Test Robot", robot.name)
        assertEquals(100, robot.batteryPercent)
        assertTrue(robot.isCharging)
        assertEquals(RobotActivity.Docked, robot.activity)
        assertNull(robot.faultMessage)
        assertNull(robot.stationBusyLabel)
        assertEquals("Living Room", robot.currentRoom)

        assertEquals("Test Robot", info.name)
        assertEquals("Not exposed by Home Assistant REST", info.model)
        assertEquals("Not exposed by Home Assistant", info.hardware)
        assertEquals("Linux · ARM64", DeviceInfo().hardware)
        assertEquals("1234", info.firmware)
        assertEquals("1234", ota.currentVersion)
        assertFalse(ota.hasChecked)
        assertFalse(ota.hasUpdate)

        assertEquals(CleanType.VacuumThenMop, snap.cleanType)
        assertEquals(SuctionLevel.Strong, snap.suction)
        assertEquals(MopHumidity.Normal, snap.mopHumidity)
        assertEquals(CleanOrder.ByRoom, snap.cleanOrder)
        assertEquals("Vacuum and mop", snap.carpetPolicy)
        assertEquals(true, snap.cleanGenius)
        assertEquals(true, snap.edgeCoverage)
        assertEquals(true, snap.dndEnabled)
        assertEquals("23:00", snap.dndStart)
        assertEquals("07:00", snap.dndEnd)
        assertEquals(70, snap.volume)
        assertNotNull(snap.capabilities)
    }

    @Test
    fun l20MapResolvesSavedMapNameAndLocalizedRoomsAndFurniture() {
        val snap = HaSnapshotParser.snapshot(l20States, "vacuum.test_robot", "camera.test_robot_map")
        val map = checkNotNull(snap.map)

        assertEquals("Test Map", map.name)
        assertEquals(6, map.rooms.size)
        val roomKinds = map.rooms.associate { it.name to it.kind }
        assertEquals(RoomKind.Kitchen, roomKinds["Cucina"])
        assertEquals(RoomKind.LivingRoom, roomKinds["Living Room"])
        assertEquals(RoomKind.Bedroom, roomKinds["Camera"])
        assertEquals(RoomKind.Bathroom, roomKinds["Bagno"])
        assertEquals(RoomKind.Other, roomKinds["Cabina armadio"])
        assertEquals(RoomKind.Balcony, roomKinds["Balcone"])

        assertEquals(RoomKind.Office, HaSnapshotParser.roomKind("Studio"))
        assertEquals(RoomKind.Hallway, HaSnapshotParser.roomKind("Corridoio"))
        assertEquals(RoomKind.Other, HaSnapshotParser.roomKind("Storage"))

        val furnitureKinds = map.furniture.associate { it.label to it.kind }
        assertEquals(FurnitureKind.Table, furnitureKinds["Tavolo"])
        assertEquals(FurnitureKind.Sofa, furnitureKinds["Divano"])
        assertEquals(FurnitureKind.Cabinet, furnitureKinds["Comodino"])
        assertEquals(FurnitureKind.Bed, furnitureKinds["Letto matrimoniale"])
        assertEquals(FurnitureKind.Desk, HaSnapshotParser.furnitureKind("Scrivania"))
    }

    @Test
    fun robotErrorSensorSurfacesLocalizedDescriptionOnlyWhenNotNoError() {
        val faultJson = """
            [
              {"entity_id": "vacuum.test_robot", "state": "error", "attributes": {"friendly_name": "Test Robot  Test Robot"}},
              {"entity_id": "sensor.test_robot_charging_status", "state": "not_charging", "attributes": {}},
              {"entity_id": "sensor.test_robot_error", "state": "brush_entangled", "attributes": {"description": "Spazzola principale bloccata"}}
            ]
        """.trimIndent()
        val snap = HaSnapshotParser.snapshot(HaStates.parse(faultJson), "vacuum.test_robot", "camera.test_robot_map")
        val robot = checkNotNull(snap.robot)
        assertEquals(RobotActivity.Error, robot.activity)
        assertFalse(robot.isCharging)
        assertEquals("Spazzola principale bloccata", robot.faultMessage)
        assertNull(snap.history)
    }

    @Test
    fun x50SnapshotPreservesTankStatusesHotWaterAndStationModes() {
        val snap = HaSnapshotParser.snapshot(x50States, "vacuum.x50", "camera.x50_map")
        val dock = checkNotNull(snap.dock)
        val map = checkNotNull(snap.map)
        val consumables = checkNotNull(snap.consumables)

        assertEquals("Installed", dock.cleanWaterTank)
        assertEquals("Installed", dock.dirtyWaterTank)
        assertEquals("Installed", dock.dustBag)
        assertEquals("Installed", dock.detergent)
        assertTrue(dock.hotWaterWash)
        assertEquals(60, dock.waterTemperatureC)
        assertEquals("Deep", dock.stationMode)
        assertEquals("By room", dock.mopWashFrequency)
        assertTrue(dock.silentDry)
        assertTrue(dock.detergentAdded)
        assertEquals(9, consumables.size)

        assertEquals("Ground Floor", map.name)
        val furnitureKinds = map.furniture.associate { it.label to it.kind }
        assertEquals(FurnitureKind.Chair, furnitureKinds["Armchair"])
        assertEquals(FurnitureKind.Table, furnitureKinds["Dining table"])
        assertNotNull(snap.history)
        assertEquals(1, snap.history?.size)
        assertEquals("X50 Ultra Complete", snap.deviceInfo?.name)
        assertEquals("Not exposed by Home Assistant REST", snap.deviceInfo?.model)
        assertEquals("Not exposed by Home Assistant", snap.deviceInfo?.hardware)
    }
}
