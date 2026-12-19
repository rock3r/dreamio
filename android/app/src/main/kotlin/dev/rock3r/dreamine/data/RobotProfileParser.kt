package dev.rock3r.dreamine.data

import dev.rock3r.dreamine.model.ConsumableKind
import dev.rock3r.dreamine.model.RobotCapabilities
import org.json.JSONObject

internal data class HaConsumableSpec(
    val key: String,
    val id: Int,
    val name: String,
    val kind: ConsumableKind,
    val leftSensorSuffix: String,
    val timeLeftSensorSuffix: String? = null,
    val resetButtonSuffix: String,
)

internal val HA_CONSUMABLE_SPECS: List<HaConsumableSpec> = listOf(
    HaConsumableSpec("main_brush", 1, "Main brush", ConsumableKind.MainBrush, "main_brush_left", "main_brush_time_left", "reset_main_brush"),
    HaConsumableSpec("side_brush", 2, "Side brush", ConsumableKind.SideBrush, "side_brush_left", "side_brush_time_left", "reset_side_brush"),
    HaConsumableSpec("filter", 3, "Filter", ConsumableKind.Filter, "filter_left", "filter_time_left", "reset_filter"),
    HaConsumableSpec("sensor", 4, "Sensors", ConsumableKind.Sensor, "sensor_dirty_left", "sensor_dirty_time_left", "reset_sensor"),
    HaConsumableSpec("wheel", 5, "Wheel", ConsumableKind.Wheel, "wheel_dirty_left", "wheel_dirty_time_left", "reset_wheel"),
    HaConsumableSpec("scale_inhibitor", 6, "Scale inhibitor", ConsumableKind.ScaleInhibitor, "scale_inhibitor_left", "scale_inhibitor_time_left", "reset_scale_inhibitor"),
    HaConsumableSpec("mop_pad", 7, "Mop pads", ConsumableKind.MopPad, "mop_pad_left", "mop_pad_time_left", "reset_mop_pad"),
    HaConsumableSpec("silver_ion", 8, "Silver ion", ConsumableKind.SilverIon, "silver_ion_left", "silver_ion_time_left", "reset_silver_ion"),
    HaConsumableSpec("detergent", 9, "Detergent", ConsumableKind.Detergent, "detergent_left", "detergent_time_left", "reset_detergent"),
)

internal object RobotProfileParser {
    fun capabilities(states: HaStates, vacuum: String): RobotCapabilities {
        val s = haEntitySuffix(vacuum)
        val vacAttrs = states.attrs(vacuum)
        val selfCleanEntity = "number.${s}_self_clean_area"
        val selfCleanAreaRange = if (states.exists(selfCleanEntity)) {
            val numAttrs = states.attrs(selfCleanEntity)
            val min = numAttrs?.optDouble("min", Double.NaN)?.takeIf { !it.isNaN() }?.toInt()
            val max = numAttrs?.optDouble("max", Double.NaN)?.takeIf { !it.isNaN() }?.toInt()
            if (min != null && max != null && min <= max) min..max else null
        } else {
            null
        }

        val consumableKeys = HA_CONSUMABLE_SPECS
            .filter { states.exists("sensor.${s}_${it.leftSensorSuffix}") }
            .mapTo(LinkedHashSet()) { it.key }

        return RobotCapabilities(
            deviceName = normalizeDeviceName(vacAttrs?.optString("friendly_name"), s, states.exists(vacuum)),
            firmwareLabel = states.state("sensor.${s}_firmware_version"),
            suctionOptions = selectOptions(states, "select.${s}_suction_level", vacAttrs, "suction_level_list"),
            cleaningModeOptions = selectOptions(states, "select.${s}_cleaning_mode", vacAttrs, "cleaning_mode_list"),
            humidityOptions = selectOptions(states, "select.${s}_mop_pad_humidity", vacAttrs, "mop_pad_humidity_list"),
            routeOptions = selectOptions(states, "select.${s}_cleaning_route", vacAttrs, "cleaning_route_list"),
            carpetCleaningOptions = selectOptions(states, "select.${s}_carpet_cleaning", vacAttrs, "carpet_cleaning_list"),
            dryingTimeOptions = selectOptions(states, "select.${s}_drying_time", vacAttrs, "drying_time_list"),
            autoEmptyModeOptions = selectOptions(states, "select.${s}_auto_empty_mode", vacAttrs, "auto_empty_mode_list"),
            mopWashLevelOptions = selectOptions(states, "select.${s}_mop_wash_level", vacAttrs, "mop_wash_level_list"),
            selfCleanAreaRange = selfCleanAreaRange,
            supportsWaterTemperature = states.exists("select.${s}_water_temperature"),
            supportsSilentDry = states.exists("switch.${s}_silent_drying"),
            supportsDetergentMix = states.exists("switch.${s}_mop_washing_with_detergent"),
            supportsStationMode = states.exists("select.${s}_washing_mode"),
            supportsMopWashFrequency = states.exists("select.${s}_self_clean_frequency"),
            supportsCleanWaterTankStatus = states.exists("sensor.${s}_clean_water_tank_status"),
            supportsDirtyWaterTankStatus = states.exists("sensor.${s}_dirty_water_tank_status"),
            supportsDustBagStatus = states.exists("sensor.${s}_dust_bag_status"),
            supportsDetergentStatus = states.exists("sensor.${s}_detergent_status"),
            supportsWaterTankDrain = states.exists("button.${s}_empty_water_tank") ||
                states.exists("button.${s}_water_tank_draining"),
            supportsDndTimes = states.isAvailable("time.${s}_dnd_start") &&
                states.isAvailable("time.${s}_dnd_end"),
            consumableKeys = consumableKeys,
            hasCleaningHistory = states.exists("sensor.${s}_cleaning_history"),
            demo = false,
        )
    }

    internal fun normalizeDeviceName(raw: String?, fallbackSuffix: String, vacuumExists: Boolean = true): String? {
        val collapsed = raw?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
        if (collapsed.isEmpty()) {
            return if (vacuumExists && fallbackSuffix.isNotBlank()) {
                fallbackSuffix.replace('_', ' ').replaceFirstChar { it.uppercase() }
            } else {
                null
            }
        }
        val words = collapsed.split(' ')
        if (words.size >= 2 && words.size % 2 == 0) {
            val half = words.size / 2
            val first = words.subList(0, half).joinToString(" ")
            val second = words.subList(half, words.size).joinToString(" ")
            if (first.equals(second, ignoreCase = true)) {
                return first
            }
        }
        return collapsed
    }

    private fun selectOptions(
        states: HaStates,
        selectEntity: String,
        vacuumAttrs: JSONObject?,
        fallbackAttrList: String? = null,
    ): List<String> {
        val direct = states.options(selectEntity)
        if (direct.isNotEmpty()) return direct
        if (states.state(selectEntity) == null || fallbackAttrList == null) return emptyList()
        val arr = vacuumAttrs?.optJSONArray(fallbackAttrList) ?: return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optString(i).trim()
                .lowercase()
                .replace(Regex("[\\s-]+"), "_")
            if (item.isNotEmpty() && item != "null" && item != "unavailable") {
                out += item
            }
        }
        return out
    }
}
