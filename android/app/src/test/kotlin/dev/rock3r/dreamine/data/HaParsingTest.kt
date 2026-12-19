package dev.rock3r.dreamine.data

import dev.rock3r.dreamine.model.CleanOrder
import dev.rock3r.dreamine.model.RobotCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HaParsingTest {
    private fun loadFixture(name: String): String {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream(name)) {
            "Missing test resource: $name"
        }
        return stream.bufferedReader().use { it.readText() }
    }

    @Test
    fun fixturesAreSanitizedAndL20ExcludesAbsentX50Entities() {
        val l20Raw = loadFixture("ha_l20_states.json")
        val x50Raw = loadFixture("ha_x50_states.json")
        for (raw in listOf(l20Raw, x50Raw)) {
            assertFalse(raw.contains("access_token", ignoreCase = true))
            assertFalse(raw.contains("token=", ignoreCase = true))
        }

        val states = HaStates.parse(l20Raw)
        val absentEntities = listOf(
            "button.test_robot_empty_water_tank",
            "button.test_robot_reset_scale_inhibitor",
            "button.test_robot_reset_wheel",
            "select.test_robot_self_clean_frequency",
            "select.test_robot_washing_mode",
            "select.test_robot_water_temperature",
            "sensor.test_robot_clean_water_tank_status",
            "sensor.test_robot_detergent_status",
            "sensor.test_robot_dirty_water_tank_status",
            "sensor.test_robot_dust_bag_status",
            "switch.test_robot_mop_washing_with_detergent",
            "switch.test_robot_silent_drying",
            "sensor.test_robot_wheel_dirty_left",
            "sensor.test_robot_wheel_dirty_time_left",
            "sensor.test_robot_scale_inhibitor_left",
            "sensor.test_robot_scale_inhibitor_time_left",
        )
        for (entity in absentEntities) {
            assertFalse("Expected $entity to be absent on L20", states.exists(entity))
        }
    }

    @Test
    fun haStatesDistinguishesExistenceFromAvailabilityAndFiltersInvalidOptions() {
        val l20States = HaStates.parse(loadFixture("ha_l20_states.json"))
        assertTrue(l20States.exists("button.test_robot_reset_filter"))
        assertNull(l20States.state("button.test_robot_reset_filter"))
        assertTrue(l20States.exists("button.test_robot_water_tank_draining"))
        assertNull(l20States.state("button.test_robot_water_tank_draining"))
        assertTrue(l20States.exists("button.test_robot_reset_main_brush"))
        assertNull(l20States.state("button.test_robot_reset_main_brush")) // "unknown" state -> null

        val customJson = """
            [
              {"entity_id": "select.bot_unavail", "state": "unavailable", "attributes": {"options": ["a", "b"]}},
              {"entity_id": "select.bot_placeholder", "state": "a", "attributes": {"options": ["unavailable"]}},
              {"entity_id": "select.bot_valid", "state": "a", "attributes": {"options": ["a", "b"]}}
            ]
        """.trimIndent()
        val custom = HaStates.parse(customJson)
        assertTrue(custom.exists("select.bot_unavail"))
        assertEquals(emptyList<String>(), custom.options("select.bot_unavail"))
        assertEquals(emptyList<String>(), custom.options("select.bot_placeholder"))
        assertEquals(listOf("a", "b"), custom.options("select.bot_valid"))
    }

    @Test
    fun l20CapabilitiesReflectMeasuredEntitiesAndOptions() {
        val states = HaStates.parse(loadFixture("ha_l20_states.json"))
        val caps = RobotProfileParser.capabilities(states, "vacuum.test_robot")

        assertEquals("Test Robot", caps.deviceName)
        assertEquals("1234", caps.firmwareLabel)
        assertFalse(caps.demo)

        assertFalse(caps.supportsWaterTemperature)
        assertFalse(caps.supportsSilentDry)
        assertFalse(caps.supportsDetergentMix)
        assertFalse(caps.supportsStationMode)
        assertFalse(caps.supportsMopWashFrequency)
        assertFalse(caps.supportsCleanWaterTankStatus)
        assertFalse(caps.supportsDirtyWaterTankStatus)
        assertFalse(caps.supportsDustBagStatus)
        assertFalse(caps.supportsDetergentStatus)
        assertTrue(caps.supportsWaterTankDrain)
        assertTrue(caps.hasCleaningHistory)

        assertEquals(listOf("quick", "standard"), caps.routeOptions)
        assertTrue(caps.supportsRoute(CleanOrder.ByRoom))
        assertTrue(caps.supportsRoute(CleanOrder.Efficient))
        assertFalse(caps.supportsRoute(CleanOrder.EdgeFirst))
        assertEquals("standard", caps.routeOption(CleanOrder.ByRoom))
        assertEquals("quick", caps.routeOption(CleanOrder.Efficient))
        assertNull(caps.routeOption(CleanOrder.EdgeFirst))

        assertEquals(
            listOf("avoidance", "adaptation", "remove_mop", "vacuum_and_mop", "ignore"),
            caps.carpetCleaningOptions,
        )
        assertEquals(listOf("deep", "daily", "water_saving"), caps.mopWashLevelOptions)
        assertEquals(listOf("quiet", "standard", "strong", "turbo"), caps.suctionOptions)
        assertEquals(
            listOf("sweeping", "mopping", "sweeping_and_mopping", "mopping_after_sweeping"),
            caps.cleaningModeOptions,
        )
        assertEquals(listOf("slightly_dry", "moist", "wet"), caps.humidityOptions)
        assertEquals(listOf("2h", "3h", "4h"), caps.dryingTimeOptions)
        assertEquals(listOf("off", "standard", "high_frequency", "low_frequency"), caps.autoEmptyModeOptions)
        assertEquals(10..35, caps.selfCleanAreaRange)
        assertEquals(
            setOf("main_brush", "side_brush", "filter", "sensor", "mop_pad", "silver_ion", "detergent"),
            caps.consumableKeys,
        )
    }

    @Test
    fun x50CapabilitiesEnableAllStationFeaturesAndIntensiveRoute() {
        val states = HaStates.parse(loadFixture("ha_x50_states.json"))
        val caps = RobotProfileParser.capabilities(states, "vacuum.x50")

        assertEquals("X50 Ultra Complete", caps.deviceName)
        assertEquals("4.3.9_2100", caps.firmwareLabel)

        assertTrue(caps.supportsWaterTemperature)
        assertTrue(caps.supportsSilentDry)
        assertTrue(caps.supportsDetergentMix)
        assertTrue(caps.supportsStationMode)
        assertTrue(caps.supportsMopWashFrequency)
        assertTrue(caps.supportsCleanWaterTankStatus)
        assertTrue(caps.supportsDirtyWaterTankStatus)
        assertTrue(caps.supportsDustBagStatus)
        assertTrue(caps.supportsDetergentStatus)
        assertTrue(caps.supportsWaterTankDrain)
        assertTrue(caps.hasCleaningHistory)
        assertNull(caps.selfCleanAreaRange)

        assertEquals(listOf("quick", "standard", "intensive"), caps.routeOptions)
        assertTrue(caps.supportsRoute(CleanOrder.EdgeFirst))
        assertEquals("intensive", caps.routeOption(CleanOrder.EdgeFirst))
        assertTrue("wheel" in caps.consumableKeys)
        assertTrue("scale_inhibitor" in caps.consumableKeys)
    }

    @Test
    fun partialSupplySensorsGateEachSupplyIndependently() {
        val json = """
            [
              {"entity_id": "vacuum.bot", "state": "docked", "attributes": {"friendly_name": "Bot"}},
              {"entity_id": "sensor.bot_clean_water_tank_status", "state": "installed", "attributes": {}},
              {"entity_id": "sensor.bot_dust_bag_status", "state": "full", "attributes": {}}
            ]
        """.trimIndent()
        val states = HaStates.parse(json)
        val caps = RobotProfileParser.capabilities(states, "vacuum.bot")

        assertTrue(caps.supportsCleanWaterTankStatus)
        assertFalse(caps.supportsDirtyWaterTankStatus)
        assertTrue(caps.supportsDustBagStatus)
        assertFalse(caps.supportsDetergentStatus)
    }

    @Test
    fun selectOptionsFallbackToNormalizedVacuumAttributeListWhenSelectOptionsOmitted() {
        val json = """
            [
              {
                "entity_id": "vacuum.bot",
                "state": "docked",
                "attributes": {
                  "friendly_name": "My Bot  My Bot",
                  "cleaning_route_list": ["Quick", "Standard", "Deep"],
                  "carpet_cleaning_list": ["Remove mop", "Vacuum and mop"]
                }
              },
              {"entity_id": "select.bot_cleaning_route", "state": "standard", "attributes": {}},
              {"entity_id": "select.bot_carpet_cleaning", "state": "vacuum_and_mop", "attributes": {}}
            ]
        """.trimIndent()
        val caps = RobotProfileParser.capabilities(HaStates.parse(json), "vacuum.bot")
        assertEquals("My Bot", caps.deviceName)
        assertEquals(listOf("quick", "standard", "deep"), caps.routeOptions)
        assertEquals("deep", caps.routeOption(CleanOrder.EdgeFirst))
        assertEquals(listOf("remove_mop", "vacuum_and_mop"), caps.carpetCleaningOptions)
    }

    @Test
    fun demoCapabilitiesExcludeDustBagAndMatchKnownConsumableSpecs() {
        val knownKeys = HA_CONSUMABLE_SPECS.map { it.key }.toSet()
        assertFalse("dust_bag" in RobotCapabilities.Demo.consumableKeys)
        assertTrue(knownKeys.containsAll(RobotCapabilities.Demo.consumableKeys))
    }
}
