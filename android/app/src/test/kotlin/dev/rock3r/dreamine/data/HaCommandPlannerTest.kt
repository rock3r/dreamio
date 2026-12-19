package dev.rock3r.dreamine.data

import dev.rock3r.dreamine.model.CarpetZone
import dev.rock3r.dreamine.model.CleanOrder
import dev.rock3r.dreamine.model.CleanScope
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.ConsumableKind
import dev.rock3r.dreamine.model.MapGeometry
import dev.rock3r.dreamine.model.MapPoint
import dev.rock3r.dreamine.model.MapRect
import dev.rock3r.dreamine.model.RobotCapabilities
import dev.rock3r.dreamine.model.StationCommand
import dev.rock3r.dreamine.model.WallSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HaCommandPlannerTest {
    private val l20States = HaStates.parse(loadFixture("ha_l20_states.json"))
    private val l20Caps = RobotProfileParser.capabilities(l20States, "vacuum.test_robot")
    private val x50States = HaStates.parse(loadFixture("ha_x50_states.json"))
    private val x50Caps = RobotProfileParser.capabilities(x50States, "vacuum.x50")

    private fun loadFixture(name: String): String =
        checkNotNull(javaClass.classLoader?.getResourceAsStream(name)).bufferedReader().use { it.readText() }

    private fun assertCall(plan: HaPlan, domain: String, service: String): HaServiceCall {
        assertTrue("Expected HaPlan.Call but got $plan", plan is HaPlan.Call)
        val call = (plan as HaPlan.Call).call
        assertEquals(domain, call.domain)
        assertEquals(service, call.service)
        return call
    }

    @Test
    fun l20RejectsEdgeFirstRouteAndAllowsStandardAndQuick() {
        val rejected = HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetCleanOrder(CleanOrder.EdgeFirst))
        assertTrue(rejected is HaPlan.Unsupported)

        val byRoom = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetCleanOrder(CleanOrder.ByRoom)),
            "select",
            "select_option",
        )
        assertEquals("select.test_robot_cleaning_route", byRoom.body.getString("entity_id"))
        assertEquals("standard", byRoom.body.getString("option"))

        val efficient = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetCleanOrder(CleanOrder.Efficient)),
            "select",
            "select_option",
        )
        assertEquals("quick", efficient.body.getString("option"))
    }

    @Test
    fun l20RejectsMissingX50StationOptionsAndSwitches() {
        val unsupported = listOf(
            BackendCommand.SetOption("stationMode", "Deep"),
            BackendCommand.SetOption("mopWashFrequency", "By room"),
            BackendCommand.SetOption("waterTemperature", "Hot"),
            BackendCommand.SetSwitch("hotWaterWash", true),
            BackendCommand.SetSwitch("silentDry", true),
            BackendCommand.SetSwitch("detergentAdded", true),
            BackendCommand.SetSwitch("dustBagDrying", true),
        )
        for (cmd in unsupported) {
            val plan = HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, cmd)
            assertTrue("Expected $cmd to be Unsupported on L20, got $plan", plan is HaPlan.Unsupported)
        }
    }

    @Test
    fun l20SupportsMopWashLevelAndClampsSelfCleanArea() {
        val washCall = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetOption("mopWashLevel", "deep")),
            "select",
            "select_option",
        )
        assertEquals("select.test_robot_mop_wash_level", washCall.body.getString("entity_id"))
        assertEquals("deep", washCall.body.getString("option"))

        val savingCall = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetOption("mopWashLevel", "Water saving")),
            "select",
            "select_option",
        )
        assertEquals("water_saving", savingCall.body.getString("option"))

        val clampedHigh = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetNumber("selfCleanArea", 50f)),
            "number",
            "set_value",
        )
        assertEquals("number.test_robot_self_clean_area", clampedHigh.body.getString("entity_id"))
        assertEquals(35, clampedHigh.body.getInt("value"))

        val clampedLow = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetNumber("selfCleanArea", 5f)),
            "number",
            "set_value",
        )
        assertEquals(10, clampedLow.body.getInt("value"))
    }

    @Test
    fun l20CarpetPolicySupportsVacuumAndMopAndNeverFallsBackToRemoveMop() {
        val vacAndMop = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetOption("carpetPolicy", "Vacuum and mop")),
            "select",
            "select_option",
        )
        assertEquals("select.test_robot_carpet_cleaning", vacAndMop.body.getString("entity_id"))
        assertEquals("vacuum_and_mop", vacAndMop.body.getString("option"))

        val bogus = HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetOption("carpetPolicy", "bogus"))
        assertTrue(bogus is HaPlan.Unsupported)

        val crossOnL20 = HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.SetOption("carpetPolicy", "Cross"))
        assertTrue(crossOnL20 is HaPlan.Unsupported)
    }

    @Test
    fun l20EmptyWaterUsesWaterTankDrainingAndConsumableResetsMatchExistingButtons() {
        val drain = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.StationAction(StationCommand.EmptyWater)),
            "button",
            "press",
        )
        assertEquals("button.test_robot_water_tank_draining", drain.body.getString("entity_id"))

        val mopPadReset = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.ResetConsumable(ConsumableKind.MopPad, 7)),
            "button",
            "press",
        )
        assertEquals("button.test_robot_reset_mop_pad", mopPadReset.body.getString("entity_id"))

        val silverIonReset = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.ResetConsumable(ConsumableKind.SilverIon, 8)),
            "button",
            "press",
        )
        assertEquals("button.test_robot_reset_silver_ion", silverIonReset.body.getString("entity_id"))

        val detergentReset = assertCall(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.ResetConsumable(ConsumableKind.Detergent, 9)),
            "button",
            "press",
        )
        assertEquals("button.test_robot_reset_detergent", detergentReset.body.getString("entity_id"))

        assertTrue(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.ResetConsumable(ConsumableKind.Wheel, 5))
                is HaPlan.Unsupported,
        )
        assertTrue(
            HaCommandPlanner.plan(l20States, "vacuum.test_robot", l20Caps, BackendCommand.ResetConsumable(ConsumableKind.ScaleInhibitor, 6))
                is HaPlan.Unsupported,
        )
    }

    @Test
    fun startCleaningAppliesRepeatsToRoomSegmentsAndRejectsEmptyOrZoneScope() {
        val roomsCall = assertCall(
            HaCommandPlanner.plan(
                l20States,
                "vacuum.test_robot",
                l20Caps,
                BackendCommand.StartCleaning(CleanScope.Rooms, listOf(1, 5), null, null, CleanType.VacuumThenMop, passes = 2),
            ),
            "dreame_vacuum",
            "vacuum_clean_segment",
        )
        assertEquals("vacuum.test_robot", roomsCall.body.getString("entity_id"))
        assertEquals(2, roomsCall.body.getInt("repeats"))
        val segments = roomsCall.body.getJSONArray("segments")
        assertEquals(2, segments.length())
        assertEquals(1, segments.getInt(0))
        assertEquals(5, segments.getInt(1))

        assertTrue(
            HaCommandPlanner.plan(
                l20States,
                "vacuum.test_robot",
                l20Caps,
                BackendCommand.StartCleaning(CleanScope.Rooms, emptyList(), null, null, CleanType.Vacuum, passes = 1),
            ) is HaPlan.Unsupported,
        )
        val geometry = MapGeometry(
            gridWidth = 10,
            gridHeight = 10,
            gridOriginX = -500f,
            gridOriginY = -500f,
            gridSizeMm = 100f,
            floorRuns = emptyMap(),
        )
        val noGeometry = HaCommandPlanner.plan(
            l20States, "vacuum.test_robot", l20Caps,
            BackendCommand.StartCleaning(CleanScope.Zone, emptyList(), MapRect(0.1f, 0.1f, 0.3f, 0.3f), null, CleanType.Vacuum, passes = 1),
        )
        assertTrue(noGeometry is HaPlan.Unsupported)

        val zone = assertCall(
            HaCommandPlanner.plan(
                l20States, "vacuum.test_robot", l20Caps,
                BackendCommand.StartCleaning(CleanScope.Zone, emptyList(), MapRect(0.1f, 0.1f, 0.3f, 0.3f), null, CleanType.Vacuum, passes = 2),
                geometry,
            ),
            "dreame_vacuum",
            "vacuum_clean_zone",
        )
        assertEquals(2, zone.body.getInt("repeats"))
        assertEquals(-400, zone.body.getJSONArray("zone").getInt(0))

        val spot = assertCall(
            HaCommandPlanner.plan(
                l20States, "vacuum.test_robot", l20Caps,
                BackendCommand.StartCleaning(CleanScope.Spot, emptyList(), null, MapPoint(0.25f, 0.75f), CleanType.Vacuum, passes = 1),
                geometry,
            ),
            "dreame_vacuum",
            "vacuum_clean_spot",
        )
        assertEquals(-250, spot.body.getJSONArray("points").getInt(0))
        assertEquals(-250, spot.body.getJSONArray("points").getInt(1))
    }

    @Test
    fun dndTimesAreWrittenOnlyWhenTimeEntitiesAreAvailable() {
        val states = HaStates.parse(
            """[
              {"entity_id":"time.test_robot_dnd_start","state":"22:00:00","attributes":{}},
              {"entity_id":"time.test_robot_dnd_end","state":"07:00:00","attributes":{}}
            ]""",
        )
        val caps = RobotCapabilities.Demo.copy(demo = false, supportsDndTimes = true)
        val plan = HaCommandPlanner.plan(
            states, "vacuum.test_robot", caps,
            BackendCommand.SetDndTimes("22:30", "06:45"),
        )
        assertTrue(plan is HaPlan.Batch)
        val calls = (plan as HaPlan.Batch).calls
        assertEquals(2, calls.size)
        assertEquals("time", calls[0].domain)
        assertEquals("set_value", calls[0].service)
        assertEquals("time.test_robot_dnd_start", calls[0].body.getString("entity_id"))
        assertEquals("22:30:00", calls[0].body.getString("time"))
        assertEquals("06:45:00", calls[1].body.getString("time"))

        val unsupported = HaCommandPlanner.plan(
            states, "vacuum.test_robot", caps.copy(supportsDndTimes = false),
            BackendCommand.SetDndTimes("22:30", "06:45"),
        )
        assertTrue(unsupported is HaPlan.Unsupported)
        val badTime = HaCommandPlanner.plan(
            states, "vacuum.test_robot", caps,
            BackendCommand.SetDndTimes("25:00", "06:45"),
        )
        assertTrue(badTime is HaPlan.Unsupported)
    }

    @Test
    fun x50SupportsStationModeHotWaterIntensiveRouteAndEmptyWaterTank() {
        val edge = assertCall(
            HaCommandPlanner.plan(x50States, "vacuum.x50", x50Caps, BackendCommand.SetCleanOrder(CleanOrder.EdgeFirst)),
            "select",
            "select_option",
        )
        assertEquals("intensive", edge.body.getString("option"))

        val station = assertCall(
            HaCommandPlanner.plan(x50States, "vacuum.x50", x50Caps, BackendCommand.SetOption("stationMode", "Deep")),
            "select",
            "select_option",
        )
        assertEquals("select.x50_washing_mode", station.body.getString("entity_id"))
        assertEquals("deep", station.body.getString("option"))

        val hotWater = assertCall(
            HaCommandPlanner.plan(x50States, "vacuum.x50", x50Caps, BackendCommand.SetSwitch("hotWaterWash", true)),
            "select",
            "select_option",
        )
        assertEquals("select.x50_water_temperature", hotWater.body.getString("entity_id"))
        assertEquals("hot", hotWater.body.getString("option"))

        val emptyWater = assertCall(
            HaCommandPlanner.plan(x50States, "vacuum.x50", x50Caps, BackendCommand.StationAction(StationCommand.EmptyWater)),
            "button",
            "press",
        )
        assertEquals("button.x50_empty_water_tank", emptyWater.body.getString("entity_id"))

        val wheelReset = assertCall(
            HaCommandPlanner.plan(x50States, "vacuum.x50", x50Caps, BackendCommand.ResetConsumable(ConsumableKind.Wheel, 5)),
            "button",
            "press",
        )
        assertEquals("button.x50_reset_wheel", wheelReset.body.getString("entity_id"))
    }
    @Test
    fun mapEditsPlanDreameVacuumServicesWithConvertedMillimetres() {
        val geometry = MapGeometry(
            gridWidth = 10,
            gridHeight = 10,
            gridOriginX = -500f,
            gridOriginY = -500f,
            gridSizeMm = 100f,
            floorRuns = emptyMap(),
        )
        val restricted = assertCall(
            HaCommandPlanner.plan(
                l20States, "vacuum.test_robot", l20Caps,
                BackendCommand.SetRestrictedZones(
                    noGoZones = listOf(MapRect(0.1f, 0.2f, 0.3f, 0.4f)),
                    noMopZones = listOf(MapRect(0.5f, 0.5f, 0.6f, 0.6f)),
                    walls = listOf(WallSegment(1, MapPoint(0.1f, 0.1f), MapPoint(0.9f, 0.9f))),
                ),
                geometry,
            ),
            "dreame_vacuum",
            "vacuum_set_restricted_zone",
        )
        val noGo = restricted.body.getJSONArray("zones").getJSONArray(0)
        assertEquals(-400, noGo.getInt(0))
        assertEquals(100, noGo.getInt(1))
        assertEquals(-200, noGo.getInt(2))
        assertEquals(300, noGo.getInt(3))
        val wall = restricted.body.getJSONArray("walls").getJSONArray(0)
        assertEquals(-400, wall.getInt(0))
        assertEquals(400, wall.getInt(1))
        assertEquals(400, wall.getInt(2))
        assertEquals(-400, wall.getInt(3))

        val carpetPlan = assertCall(
            HaCommandPlanner.plan(
                l20States, "vacuum.test_robot", l20Caps,
                BackendCommand.SetCarpets(listOf(CarpetZone(1, MapRect(0.1f, 0.2f, 0.3f, 0.4f), "Carpet", haId = 7, carpetType = 6))),
                geometry,
                listOf(MapRect(0.2f, 0.2f, 0.4f, 0.4f)),
            ),
            "dreame_vacuum",
            "vacuum_set_carpet_area",
        )
        val carpet = carpetPlan.body.getJSONArray("carpets").getJSONArray(0)
        assertEquals(7, carpet.getInt(4))
        assertEquals(0, carpet.getInt(5))
        assertEquals(6, carpet.getInt(6))
        assertEquals(1, carpetPlan.body.getJSONArray("deleted_carpets").length())

        val rename = assertCall(
            HaCommandPlanner.plan(
                l20States, "vacuum.test_robot", l20Caps,
                BackendCommand.RenameRoom(3, "Playroom"),
            ),
            "dreame_vacuum",
            "vacuum_rename_segment",
        )
        assertEquals(3, rename.body.getInt("segment_id"))
        assertEquals("Playroom", rename.body.getString("segment_name"))
        assertTrue(
            HaCommandPlanner.plan(
                l20States, "vacuum.test_robot", l20Caps,
                BackendCommand.SetCarpets(emptyList()),
                geometry = null,
            ) is HaPlan.Unsupported,
        )
    }
}
