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
        assertFalse(robot.isCharging)
        assertEquals(RobotActivity.Docked, robot.activity)
        assertEquals("Ready on dock", robot.activity.label)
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
        assertTrue(checkNotNull(snap.robot).isCharging)
        assertEquals(RobotActivity.Docked, checkNotNull(snap.robot).activity)
    }

    @Test
    fun partialSupplySensorsShowReportedValuesForPresentSensorsAndNotReportedForMissingOnes() {
        // L20 fixture: none of the 4 sensors -> all 4 "Not reported" / "Not reported by integration"
        val l20Snap = HaSnapshotParser.snapshot(l20States, "vacuum.test_robot", "camera.test_robot_map")
        val l20Rows = dev.rock3r.dreamine.ui.screens.dockSupplyRows(
            checkNotNull(l20Snap.dock),
            checkNotNull(l20Snap.capabilities),
        )
        assertEquals("Not reported by integration", l20Rows.cleanWaterTank)
        assertEquals("Not reported by integration", l20Rows.dirtyWaterTank)
        assertEquals("Not reported by integration", l20Rows.dustBag)
        assertEquals("Not reported by integration", l20Rows.detergent)

        // Partial fixture: only clean_water_tank + dust_bag sensors present
        val partialJson = """
            [
              {"entity_id": "vacuum.bot", "state": "docked", "attributes": {"friendly_name": "Bot"}},
              {"entity_id": "sensor.bot_clean_water_tank_status", "state": "installed", "attributes": {}},
              {"entity_id": "sensor.bot_dust_bag_status", "state": "not_installed", "attributes": {}}
            ]
        """.trimIndent()
        val partialSnap = HaSnapshotParser.snapshot(HaStates.parse(partialJson), "vacuum.bot", "camera.bot_map")
        val partialDock = checkNotNull(partialSnap.dock)
        val partialCaps = checkNotNull(partialSnap.capabilities)
        assertEquals("Installed", partialDock.cleanWaterTank)
        assertEquals("Not reported", partialDock.dirtyWaterTank)
        assertEquals("Not installed", partialDock.dustBag)
        assertEquals("Not reported", partialDock.detergent)

        val partialRows = dev.rock3r.dreamine.ui.screens.dockSupplyRows(partialDock, partialCaps)
        assertEquals("Detected · level unknown", partialRows.cleanWaterTank)
        assertEquals("Not reported by integration", partialRows.dirtyWaterTank)
        assertEquals("Not installed", partialRows.dustBag)
        assertEquals("Not reported by integration", partialRows.detergent)

        // X50 full set -> all four reported
        val x50Snap = HaSnapshotParser.snapshot(x50States, "vacuum.x50", "camera.x50_map")
        val x50Rows = dev.rock3r.dreamine.ui.screens.dockSupplyRows(
            checkNotNull(x50Snap.dock),
            checkNotNull(x50Snap.capabilities),
        )
        assertEquals("Detected · level unknown", x50Rows.cleanWaterTank)
        assertEquals("Detected · level unknown", x50Rows.dirtyWaterTank)
        assertEquals("Detected · level unknown", x50Rows.dustBag)
        assertEquals("Detected · level unknown", x50Rows.detergent)
    }

    @Test
    fun chargingStatusTreatsOnlyChargingAsTrueAndUsesFallbacksOnlyWhenSensorAbsent() {
        // 1. Dedicated sensor "charging" (case-insensitive) -> isCharging = true
        val chargingJson = """
            [
              {"entity_id": "vacuum.bot", "state": "docked", "attributes": {"friendly_name": "Bot"}},
              {"entity_id": "sensor.bot_charging_status", "state": "Charging", "attributes": {}},
              {"entity_id": "binary_sensor.bot_charging_state", "state": "off", "attributes": {}}
            ]
        """.trimIndent()
        val chargingRobot = checkNotNull(
            HaSnapshotParser.snapshot(HaStates.parse(chargingJson), "vacuum.bot", "camera.bot_map").robot,
        )
        assertTrue(chargingRobot.isCharging)
        assertEquals(RobotActivity.Docked, chargingRobot.activity)
        assertEquals("charging", dev.rock3r.dreamine.ui.screens.batteryChargingLabel(chargingRobot))

        // 2. Dedicated sensor "charging_completed" -> docked, isCharging = false, ready on dock (even if raw state is charging)
        val completedJson = """
            [
              {"entity_id": "vacuum.bot", "state": "charging", "attributes": {"friendly_name": "Bot"}},
              {"entity_id": "sensor.bot_charging_status", "state": "charging_completed", "attributes": {}},
              {"entity_id": "binary_sensor.bot_charging_state", "state": "on", "attributes": {}}
            ]
        """.trimIndent()
        val completedRobot = checkNotNull(
            HaSnapshotParser.snapshot(HaStates.parse(completedJson), "vacuum.bot", "camera.bot_map").robot,
        )
        assertFalse(completedRobot.isCharging)
        assertEquals(RobotActivity.Docked, completedRobot.activity)
        assertEquals("Ready on dock", completedRobot.activity.label)
        assertEquals("ready on dock", dev.rock3r.dreamine.ui.screens.batteryChargingLabel(completedRobot))

        // 3. Fallbacks when dedicated status sensor is absent/unavailable
        val binaryFallbackOn = checkNotNull(
            HaSnapshotParser.snapshot(
                HaStates.parse(
                    """
                    [
                      {"entity_id": "vacuum.bot", "state": "docked", "attributes": {}},
                      {"entity_id": "binary_sensor.bot_charging_state", "state": "on", "attributes": {}}
                    ]
                    """.trimIndent(),
                ),
                "vacuum.bot",
                "camera.bot_map",
            ).robot,
        )
        assertTrue(binaryFallbackOn.isCharging)

        val binaryFallbackOffDocked = checkNotNull(
            HaSnapshotParser.snapshot(
                HaStates.parse(
                    """
                    [
                      {"entity_id": "vacuum.bot", "state": "docked", "attributes": {}},
                      {"entity_id": "binary_sensor.bot_charging_state", "state": "off", "attributes": {}}
                    ]
                    """.trimIndent(),
                ),
                "vacuum.bot",
                "camera.bot_map",
            ).robot,
        )
        assertFalse(binaryFallbackOffDocked.isCharging)
        assertEquals("ready on dock", dev.rock3r.dreamine.ui.screens.batteryChargingLabel(binaryFallbackOffDocked))

        val rawChargingFallback = checkNotNull(
            HaSnapshotParser.snapshot(
                HaStates.parse("""[{"entity_id": "vacuum.bot", "state": "charging", "attributes": {}}]"""),
                "vacuum.bot",
                "camera.bot_map",
            ).robot,
        )
        assertTrue(rawChargingFallback.isCharging)
    }

    @Test
    fun batteryPrefersDedicatedSensorThenBatteryAttributeThenBatteryLevelAttributeClamped() {
        // 1. Only attributes.battery_level = 42 -> 42%
        val batteryLevelOnly = HaStates.parse(
            """
            [
              {"entity_id": "vacuum.bot", "state": "docked", "attributes": {"battery_level": 42}},
              {"entity_id": "sensor.bot_battery_level", "state": "unavailable", "attributes": {}}
            ]
            """.trimIndent(),
        )
        assertEquals(
            42,
            checkNotNull(HaSnapshotParser.snapshot(batteryLevelOnly, "vacuum.bot", "camera.bot_map").robot).batteryPercent,
        )

        // 2. attributes.battery still works and takes precedence over attributes.battery_level when sensor is non-numeric
        val batteryAttr = HaStates.parse(
            """
            [
              {"entity_id": "vacuum.bot", "state": "docked", "attributes": {"battery": 67, "battery_level": 42}},
              {"entity_id": "sensor.bot_battery_level", "state": "not_a_number", "attributes": {}}
            ]
            """.trimIndent(),
        )
        assertEquals(
            67,
            checkNotNull(HaSnapshotParser.snapshot(batteryAttr, "vacuum.bot", "camera.bot_map").robot).batteryPercent,
        )

        // 3. Dedicated sensor wins when available
        val sensorWins = HaStates.parse(
            """
            [
              {"entity_id": "vacuum.bot", "state": "docked", "attributes": {"battery": 67, "battery_level": 42}},
              {"entity_id": "sensor.bot_battery_level", "state": "89", "attributes": {}}
            ]
            """.trimIndent(),
        )
        assertEquals(
            89,
            checkNotNull(HaSnapshotParser.snapshot(sensorWins, "vacuum.bot", "camera.bot_map").robot).batteryPercent,
        )

        // 4. Clamping 0..100 for out-of-range attributes.battery_level
        val overMax = HaStates.parse(
            """[{"entity_id": "vacuum.bot", "state": "docked", "attributes": {"battery_level": 135}}]""",
        )
        assertEquals(
            100,
            checkNotNull(HaSnapshotParser.snapshot(overMax, "vacuum.bot", "camera.bot_map").robot).batteryPercent,
        )
        val belowMin = HaStates.parse(
            """[{"entity_id": "vacuum.bot", "state": "docked", "attributes": {"battery_level": -10}}]""",
        )
        assertEquals(
            0,
            checkNotNull(HaSnapshotParser.snapshot(belowMin, "vacuum.bot", "camera.bot_map").robot).batteryPercent,
        )
    }

    @Test
    fun geometryMapCombinesRawGridWithSavedMapNameMdiRoomKindsAndCleanTypeEditability() {
        val rawPayload = org.json.JSONObject()
            .put("empty_map", false)
            .put(
                "size",
                org.json.JSONArray().put(0).put(0).put(0).put(0)
                    .put(60).put(40).put(100),
            )
            .put(
                "segments",
                org.json.JSONArray()
                    .put(org.json.JSONArray().put(1).apply { repeat(11) { put(org.json.JSONObject.NULL) }; put(2) })
                    .put(org.json.JSONArray().put(2).apply { repeat(11) { put(org.json.JSONObject.NULL) }; put(1) }),
            )
            .put(
                "data",
                org.json.JSONObject()
                    .put("1", org.json.JSONArray().put(0).put(20).put(20).put(0).put(21).put(20))
                    .put("2", org.json.JSONArray().put(20).put(20).put(20))
                    .put("255", org.json.JSONArray().put(0).put(39).put(40)),
            )
            .put("robot_position", org.json.JSONArray().put(1500).put(2000).put(135))
            .put("charger_position", org.json.JSONArray().put(300).put(3800).put(0))

        val parsedRaw = checkNotNull(RawMapParser.parse(rawPayload))
        val snap = HaSnapshotParser.snapshot(
            states = l20States,
            vacuumEntity = "vacuum.test_robot",
            cameraEntity = "camera.test_robot_map",
            rawMap = parsedRaw,
        )
        assertEquals(true, snap.cleanTypeEditable)
        val map = checkNotNull(snap.map)
        assertEquals(7, map.id)
        assertEquals("Test Map", map.name)
        val geometry = checkNotNull(map.geometry)
        assertEquals(60, geometry.gridWidth)
        assertEquals(40, geometry.gridHeight)
        assertEquals(135f, map.robotHeadingDeg, 0.001f)
        assertEquals(0.25f, map.robotPosition.x, 0.001f)
        assertEquals(0.5f, map.robotPosition.y, 0.001f)

        val kitchen = map.rooms.first { it.id == 1 }
        assertEquals("Cucina", kitchen.name)
        assertEquals(RoomKind.Kitchen, kitchen.kind)
        assertEquals("Tile", kitchen.floorMaterial)
        assertNotNull(kitchen.labelPosition)

        val furnitureKinds = map.furniture.associate { it.label to it.kind }
        assertEquals(FurnitureKind.Sofa, furnitureKinds["Divano"])
        assertEquals(FurnitureKind.Cabinet, furnitureKinds["Comodino"])

        // When select.*_cleaning_mode is unavailable, cleanType falls back to vacuum attribute and cleanTypeEditable = false
        val readOnlyCleanStates = HaStates.parse(
            """
            [
              {"entity_id": "vacuum.bot", "state": "docked", "attributes": {"friendly_name": "Bot", "cleaning_mode": "Mopping after sweeping"}},
              {"entity_id": "select.bot_cleaning_mode", "state": "unavailable", "attributes": {"options": ["sweeping", "mopping", "sweeping_and_mopping", "mopping_after_sweeping"]}}
            ]
            """.trimIndent(),
        )
        val readOnlySnap = HaSnapshotParser.snapshot(readOnlyCleanStates, "vacuum.bot", "camera.bot_map")
        assertEquals(CleanType.MopAfterSweep, readOnlySnap.cleanType)
        assertEquals(false, readOnlySnap.cleanTypeEditable)
    }
}
