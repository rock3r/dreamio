package dev.rock3r.dreamine.data

import dev.rock3r.dreamine.model.CleanScope
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.MopHumidity
import dev.rock3r.dreamine.model.RobotCapabilities
import dev.rock3r.dreamine.model.StationCommand
import dev.rock3r.dreamine.model.SuctionLevel
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

internal data class HaServiceCall(
    val domain: String,
    val service: String,
    val body: JSONObject,
)

internal sealed interface HaPlan {
    data class Call(val call: HaServiceCall) : HaPlan
    data class Unsupported(val reason: String) : HaPlan
    data object LocalOnly : HaPlan
}

internal object HaCommandPlanner {
    fun plan(
        states: HaStates,
        vacuum: String,
        caps: RobotCapabilities,
        command: BackendCommand,
    ): HaPlan {
        val s = haEntitySuffix(vacuum)
        return when (command) {
            is BackendCommand.StartCleaning -> planStartCleaning(states, vacuum, command)
            BackendCommand.Pause -> vacuumCall(states, vacuum, "pause")
            BackendCommand.Resume -> vacuumCall(states, vacuum, "start")
            BackendCommand.Dock -> vacuumCall(states, vacuum, "return_to_base")
            BackendCommand.Locate -> vacuumCall(states, vacuum, "locate")
            is BackendCommand.SetCleanType -> {
                val option = when (command.type) {
                    CleanType.Vacuum -> "sweeping"
                    CleanType.Mop -> "mopping"
                    CleanType.VacuumThenMop -> "sweeping_and_mopping"
                    CleanType.MopAfterSweep -> "mopping_after_sweeping"
                }
                selectCall(states, "select.${s}_cleaning_mode", option, caps.cleaningModeOptions, "cleaning mode")
            }
            is BackendCommand.SetSuction -> {
                val option = when (command.level) {
                    SuctionLevel.Quiet -> "quiet"
                    SuctionLevel.Standard -> "standard"
                    SuctionLevel.Strong -> "strong"
                    SuctionLevel.Max -> "turbo"
                }
                selectCall(states, "select.${s}_suction_level", option, caps.suctionOptions, "suction level")
            }
            is BackendCommand.SetHumidity -> {
                val option = when (command.level) {
                    MopHumidity.SlightlyDry -> "slightly_dry"
                    MopHumidity.Normal -> "moist"
                    MopHumidity.SlightlyWet -> "wet"
                }
                selectCall(states, "select.${s}_mop_pad_humidity", option, caps.humidityOptions, "mop humidity")
            }
            is BackendCommand.SetCleanGenius -> {
                val entity = "select.${s}_cleangenius"
                val option = if (command.enabled) "routine_cleaning" else "off"
                selectCall(states, entity, option, states.options(entity), "CleanGenius")
            }
            is BackendCommand.SetCarpetBoost ->
                switchCall(states, "switch.${s}_carpet_boost", command.enabled, "carpet boost")
            is BackendCommand.SetObstacleAvoidance ->
                switchCall(states, "switch.${s}_obstacle_avoidance", command.enabled, "obstacle avoidance")
            is BackendCommand.SetEdgeCoverage ->
                switchCall(states, "switch.${s}_floor_direction_cleaning", command.enabled, "edge coverage")
            is BackendCommand.SetCleanOrder -> {
                val entity = "select.${s}_cleaning_route"
                val option = caps.routeOption(command.order)
                if (!states.exists(entity) || option == null) {
                    HaPlan.Unsupported("Cleaning route not supported by this robot")
                } else {
                    HaPlan.Call(
                        HaServiceCall(
                            "select",
                            "select_option",
                            JSONObject().put("entity_id", entity).put("option", option),
                        ),
                    )
                }
            }
            is BackendCommand.SetSwitch -> planSetSwitch(states, s, caps, command)
            is BackendCommand.SetOption -> planSetOption(states, s, caps, command)
            is BackendCommand.SetNumber -> planSetNumber(states, s, caps, command)
            is BackendCommand.ResetConsumable -> {
                val spec = HA_CONSUMABLE_SPECS.firstOrNull { it.kind == command.kind }
                    ?: return HaPlan.Unsupported("Not supported by this robot: reset ${command.kind}")
                buttonCall(states, "button.${s}_${spec.resetButtonSuffix}", "reset ${spec.name.lowercase()}")
            }
            is BackendCommand.StationAction -> planStationAction(states, s, command.command)
        }
    }

    private fun planStartCleaning(
        states: HaStates,
        vacuum: String,
        command: BackendCommand.StartCleaning,
    ): HaPlan {
        if (!states.exists(vacuum)) {
            return HaPlan.Unsupported("Vacuum entity $vacuum not found in Home Assistant")
        }
        return when (command.scope) {
            CleanScope.WholeHome -> HaPlan.Call(
                HaServiceCall("vacuum", "start", JSONObject().put("entity_id", vacuum)),
            )
            CleanScope.Rooms -> {
                if (command.roomIds.isEmpty()) {
                    HaPlan.Unsupported("Select at least one room")
                } else {
                    HaPlan.Call(
                        HaServiceCall(
                            "dreame_vacuum",
                            "vacuum_clean_segment",
                            JSONObject()
                                .put("entity_id", vacuum)
                                .put("segments", JSONArray(command.roomIds))
                                .put("repeats", command.passes.coerceIn(1, 3)),
                        ),
                    )
                }
            }
            CleanScope.Zone, CleanScope.Spot -> HaPlan.Unsupported(
                "Zone and spot clean need local map coordinates; use Whole home or Rooms in Home Assistant mode",
            )
        }
    }

    private fun planSetSwitch(
        states: HaStates,
        s: String,
        caps: RobotCapabilities,
        command: BackendCommand.SetSwitch,
    ): HaPlan = when (command.key) {
        "autoDry" -> switchCall(states, "switch.${s}_auto_drying", command.enabled, "auto drying")
        "autoRefill" -> switchCall(states, "switch.${s}_auto_water_refilling", command.enabled, "auto water refilling")
        "autoWash" -> switchCall(states, "switch.${s}_self_clean", command.enabled, "auto mop wash")
        "dnd" -> switchCall(states, "switch.${s}_dnd", command.enabled, "Do Not Disturb")
        "childLock" -> switchCall(states, "switch.${s}_child_lock", command.enabled, "child lock")
        "voiceAssistant" -> switchCall(states, "switch.${s}_voice_assistant", command.enabled, "voice assistant")
        "resumeCleaning" -> switchCall(states, "switch.${s}_resume_cleaning", command.enabled, "auto-resume")
        "detergentAdded" -> if (!caps.supportsDetergentMix) {
            HaPlan.Unsupported("Not supported by this robot: detergent mix")
        } else {
            switchCall(states, "switch.${s}_mop_washing_with_detergent", command.enabled, "detergent mix")
        }
        "silentDry" -> if (!caps.supportsSilentDry) {
            HaPlan.Unsupported("Not supported by this robot: silent drying")
        } else {
            switchCall(states, "switch.${s}_silent_drying", command.enabled, "silent drying")
        }
        "hotWaterWash" -> {
            val entity = "select.${s}_water_temperature"
            if (!caps.supportsWaterTemperature || !states.exists(entity)) {
                HaPlan.Unsupported("Not supported by this robot: hot water wash")
            } else {
                val options = states.options(entity)
                val option = if (command.enabled) {
                    "hot".takeIf { it in options } ?: options.lastOrNull { it != "normal" }
                } else {
                    "normal".takeIf { it in options }
                }
                selectCall(states, entity, option, options, "hot water wash")
            }
        }
        "autoEmpty" -> {
            val entity = "select.${s}_auto_empty_mode"
            val options = caps.autoEmptyModeOptions
            val option = if (command.enabled) {
                "high_frequency".takeIf { it in options } ?: "standard".takeIf { it in options }
            } else {
                "off".takeIf { it in options }
            }
            selectCall(states, entity, option, options, "auto empty")
        }
        "dustBagDrying" -> HaPlan.Unsupported("Not supported by this robot: dust bag drying")
        else -> HaPlan.Unsupported("Unsupported switch ${command.key}")
    }

    private fun planSetOption(
        states: HaStates,
        s: String,
        caps: RobotCapabilities,
        command: BackendCommand.SetOption,
    ): HaPlan = when (command.key) {
        "emptyFrequency" -> selectCall(
            states,
            "select.${s}_auto_empty_mode",
            canonicalSnake(command.value),
            caps.autoEmptyModeOptions,
            "auto-empty frequency",
        )
        "mopWashFrequency" -> if (!caps.supportsMopWashFrequency) {
            HaPlan.Unsupported("Not supported by this robot: mop wash frequency")
        } else {
            val entity = "select.${s}_self_clean_frequency"
            selectCall(states, entity, canonicalSnake(command.value), states.options(entity), "mop wash frequency")
        }
        "stationMode" -> if (!caps.supportsStationMode) {
            HaPlan.Unsupported("Not supported by this robot: station washing mode")
        } else {
            val entity = "select.${s}_washing_mode"
            selectCall(states, entity, canonicalSnake(command.value), states.options(entity), "station washing mode")
        }
        "waterTemperature" -> if (!caps.supportsWaterTemperature) {
            HaPlan.Unsupported("Not supported by this robot: water temperature")
        } else {
            val entity = "select.${s}_water_temperature"
            selectCall(states, entity, canonicalSnake(command.value), states.options(entity), "water temperature")
        }
        "dryingTime" -> selectCall(
            states,
            "select.${s}_drying_time",
            command.value.trim().lowercase(),
            caps.dryingTimeOptions,
            "drying time",
        )
        "carpetPolicy" -> selectCall(
            states,
            "select.${s}_carpet_cleaning",
            canonicalSnake(command.value),
            caps.carpetCleaningOptions,
            "carpet policy",
        )
        "mopWashLevel" -> selectCall(
            states,
            "select.${s}_mop_wash_level",
            canonicalSnake(command.value),
            caps.mopWashLevelOptions,
            "mop wash level",
        )
        else -> HaPlan.Unsupported("Unsupported option ${command.key}")
    }

    private fun planSetNumber(
        states: HaStates,
        s: String,
        caps: RobotCapabilities,
        command: BackendCommand.SetNumber,
    ): HaPlan = when (command.key) {
        "volume" -> {
            val entity = "number.${s}_volume"
            if (!states.exists(entity)) {
                HaPlan.Unsupported("Not supported by this robot: volume")
            } else {
                val clamped = command.value.roundToInt().coerceIn(0, 100)
                HaPlan.Call(
                    HaServiceCall("number", "set_value", JSONObject().put("entity_id", entity).put("value", clamped)),
                )
            }
        }
        "wetness" -> {
            val entity = "number.${s}_wetness_level"
            if (!states.exists(entity)) {
                HaPlan.Unsupported("Not supported by this robot: wetness level")
            } else {
                val attrs = states.attrs(entity)
                val min = attrs?.optDouble("min", Double.NaN)?.takeIf { !it.isNaN() }?.toInt()
                val max = attrs?.optDouble("max", Double.NaN)?.takeIf { !it.isNaN() }?.toInt()
                val raw = command.value.roundToInt()
                val clamped = if (min != null && max != null && min <= max) raw.coerceIn(min, max) else raw
                HaPlan.Call(
                    HaServiceCall("number", "set_value", JSONObject().put("entity_id", entity).put("value", clamped)),
                )
            }
        }
        "selfCleanArea" -> {
            val entity = "number.${s}_self_clean_area"
            val range = caps.selfCleanAreaRange
            if (!states.exists(entity) || range == null) {
                HaPlan.Unsupported("Not supported by this robot: self-clean area")
            } else {
                val clamped = command.value.roundToInt().coerceIn(range)
                HaPlan.Call(
                    HaServiceCall("number", "set_value", JSONObject().put("entity_id", entity).put("value", clamped)),
                )
            }
        }
        else -> HaPlan.Unsupported("Unsupported number ${command.key}")
    }

    private fun planStationAction(states: HaStates, s: String, action: StationCommand): HaPlan {
        val entity = when (action) {
            StationCommand.WashMops -> "button.${s}_self_clean"
            StationCommand.EmptyDust -> "button.${s}_start_auto_empty"
            StationCommand.DryMops -> "button.${s}_manual_drying"
            StationCommand.SelfClean -> "button.${s}_base_station_cleaning"
            StationCommand.EmptyWater -> when {
                states.exists("button.${s}_empty_water_tank") -> "button.${s}_empty_water_tank"
                states.exists("button.${s}_water_tank_draining") -> "button.${s}_water_tank_draining"
                else -> return HaPlan.Unsupported("Not supported by this robot: empty water tank")
            }
        }
        return buttonCall(states, entity, action.name)
    }

    private fun vacuumCall(states: HaStates, vacuum: String, service: String): HaPlan {
        if (!states.exists(vacuum)) {
            return HaPlan.Unsupported("Vacuum entity $vacuum not found in Home Assistant")
        }
        return HaPlan.Call(
            HaServiceCall("vacuum", service, JSONObject().put("entity_id", vacuum)),
        )
    }

    private fun selectCall(
        states: HaStates,
        entity: String,
        option: String?,
        allowedOptions: List<String>,
        featureLabel: String,
    ): HaPlan {
        if (!states.exists(entity)) {
            return HaPlan.Unsupported("Not supported by this robot: $featureLabel")
        }
        if (!states.isAvailable(entity)) {
            val label = states.friendlyName(entity)
                ?: entity.substringAfter('.').replace('_', ' ').replaceFirstChar { it.uppercase() }
            return HaPlan.Unsupported("$label is unavailable in Home Assistant")
        }
        if (option.isNullOrBlank() || option !in allowedOptions) {
            return HaPlan.Unsupported("Option ${option ?: "unknown"} is not supported by this robot")
        }
        return HaPlan.Call(
            HaServiceCall(
                "select",
                "select_option",
                JSONObject().put("entity_id", entity).put("option", option),
            ),
        )
    }

    private fun switchCall(
        states: HaStates,
        entity: String,
        enabled: Boolean,
        featureLabel: String,
    ): HaPlan {
        if (!states.exists(entity)) {
            return HaPlan.Unsupported("Not supported by this robot: $featureLabel")
        }
        return HaPlan.Call(
            HaServiceCall(
                "switch",
                if (enabled) "turn_on" else "turn_off",
                JSONObject().put("entity_id", entity),
            ),
        )
    }

    private fun buttonCall(states: HaStates, entity: String, featureLabel: String): HaPlan {
        if (!states.exists(entity)) {
            return HaPlan.Unsupported("Not supported by this robot: $featureLabel")
        }
        return HaPlan.Call(
            HaServiceCall("button", "press", JSONObject().put("entity_id", entity)),
        )
    }

    private fun canonicalSnake(value: String): String =
        value.trim().lowercase().replace(Regex("[\\s-]+"), "_")
}
