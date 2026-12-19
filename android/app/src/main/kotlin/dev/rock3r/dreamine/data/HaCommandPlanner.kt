package dev.rock3r.dreamine.data

import dev.rock3r.dreamine.model.CarpetZone
import dev.rock3r.dreamine.model.CleanScope
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.FurnitureItem
import dev.rock3r.dreamine.model.FurnitureKind
import dev.rock3r.dreamine.model.MapGeometry
import dev.rock3r.dreamine.model.MapRect
import dev.rock3r.dreamine.model.MopHumidity
import dev.rock3r.dreamine.model.RobotCapabilities
import dev.rock3r.dreamine.model.StationCommand
import dev.rock3r.dreamine.model.SuctionLevel
import dev.rock3r.dreamine.model.WallSegment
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
    data class Batch(val calls: List<HaServiceCall>) : HaPlan
    data class Unsupported(val reason: String) : HaPlan
    data object LocalOnly : HaPlan
}

internal object HaCommandPlanner {
    fun plan(
        states: HaStates,
        vacuum: String,
        caps: RobotCapabilities,
        command: BackendCommand,
        geometry: MapGeometry? = null,
        deletedCarpets: List<MapRect> = emptyList(),
    ): HaPlan {
        val s = haEntitySuffix(vacuum)
        return when (command) {
            is BackendCommand.StartCleaning -> planStartCleaning(states, vacuum, command, geometry)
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
            is BackendCommand.SetDndTimes -> planDndTimes(states, s, caps, command)
            is BackendCommand.SetSwitch -> planSetSwitch(states, s, caps, command)
            is BackendCommand.SetOption -> planSetOption(states, s, caps, command)
            is BackendCommand.SetNumber -> planSetNumber(states, s, caps, command)
            is BackendCommand.ResetConsumable -> {
                val spec = HA_CONSUMABLE_SPECS.firstOrNull { it.kind == command.kind }
                    ?: return HaPlan.Unsupported("Not supported by this robot: reset ${command.kind}")
                buttonCall(states, "button.${s}_${spec.resetButtonSuffix}", "reset ${spec.name.lowercase()}")
            }
            is BackendCommand.StationAction -> planStationAction(states, s, command.command)
            is BackendCommand.SetRestrictedZones -> planRestrictedZones(states, vacuum, geometry, command)
            is BackendCommand.SetCarpets -> planCarpets(states, vacuum, geometry, command.carpets, deletedCarpets)
            is BackendCommand.SetFurnitures -> planFurnitures(states, vacuum, geometry, command.furnitures)
            is BackendCommand.RenameRoom -> vacuumMapService(
                states, vacuum, "vacuum_rename_segment",
                JSONObject().put("segment_id", command.roomId).put("segment_name", command.name),
            )
            is BackendCommand.RenameMap -> vacuumMapService(
                states, vacuum, "vacuum_rename_map",
                JSONObject().put("map_id", command.mapId).put("map_name", command.name),
            )
            is BackendCommand.DeleteMap -> vacuumMapService(
                states, vacuum, "vacuum_delete_map", JSONObject().put("map_id", command.mapId),
            )
            is BackendCommand.BackupMap -> vacuumMapService(
                states, vacuum, "vacuum_backup_map", JSONObject().put("map_id", command.mapId),
            )
            is BackendCommand.SetRoomOrder -> {
                val sequence = JSONArray()
                command.roomIds.forEach { sequence.put(it) }
                vacuumMapService(
                    states, vacuum, "vacuum_set_cleaning_sequence",
                    JSONObject().put("cleaning_sequence", sequence),
                )
            }
        }
    }

    private fun vacuumMapService(states: HaStates, vacuum: String, service: String, data: JSONObject): HaPlan {
        if (!states.exists(vacuum)) {
            return HaPlan.Unsupported("Vacuum entity $vacuum not found in Home Assistant")
        }
        data.put("entity_id", vacuum)
        return HaPlan.Call(HaServiceCall("dreame_vacuum", service, data))
    }

    private fun planRestrictedZones(
        states: HaStates,
        vacuum: String,
        geometry: MapGeometry?,
        command: BackendCommand.SetRestrictedZones,
    ): HaPlan {
        if (geometry == null) {
            return HaPlan.Unsupported("Map geometry is not ready yet · wait for the live map to load")
        }
        val walls = JSONArray()
        command.walls.forEach { walls.put(geometry.wallArray(it)) }
        val zones = JSONArray()
        command.noGoZones.forEach { zones.put(geometry.rectArray(it)) }
        val noMops = JSONArray()
        command.noMopZones.forEach { noMops.put(geometry.rectArray(it)) }
        return vacuumMapService(
            states, vacuum, "vacuum_set_restricted_zone",
            JSONObject().put("walls", walls).put("zones", zones).put("no_mops", noMops),
        )
    }

    private fun planCarpets(
        states: HaStates,
        vacuum: String,
        geometry: MapGeometry?,
        carpets: List<CarpetZone>,
        deletedCarpets: List<MapRect>,
    ): HaPlan {
        if (geometry == null) {
            return HaPlan.Unsupported("Map geometry is not ready yet · wait for the live map to load")
        }
        val payload = JSONArray()
        carpets.forEach { carpet ->
            val rect = geometry.rectArray(carpet.rect)
            // All entries share the 7-field shape expected by vacuum_set_carpet_area.
            payload.put(
                JSONArray()
                    .put(rect.getInt(0)).put(rect.getInt(1))
                    .put(rect.getInt(2)).put(rect.getInt(3))
                    .put(carpet.haId ?: -1)
                    .put(0)
                    .put(carpet.carpetType),
            )
        }
        val deleted = JSONArray()
        deletedCarpets.forEach { deleted.put(geometry.rectArray(it)) }
        return vacuumMapService(
            states, vacuum, "vacuum_set_carpet_area",
            JSONObject().put("carpets", payload).put("deleted_carpets", deleted),
        )
    }

    private fun planFurnitures(
        states: HaStates,
        vacuum: String,
        geometry: MapGeometry?,
        furniture: List<FurnitureItem>,
    ): HaPlan {
        if (geometry == null) {
            return HaPlan.Unsupported("Map geometry is not ready yet · wait for the live map to load")
        }
        val payload = JSONArray()
        furniture.forEach { item ->
            val defaults = furnitureDefaults(item.kind)
            val x = item.rawXMm ?: geometry.worldX(item.point.x).roundToInt()
            val y = item.rawYMm ?: geometry.worldY(item.point.y).roundToInt()
            val isNew = item.rawFurnitureId == null
            payload.put(
                JSONArray()
                    .put(item.rawFurnitureId ?: -1)
                    .put(item.rawTypeCode ?: furnitureTypeCode(item.kind))
                    .put(item.roomId.takeIf { it > 0 } ?: (geometry.segmentAt(item.point.x, item.point.y) ?: 0))
                    .put(item.widthMm.takeIf { it > 0 } ?: defaults.first)
                    .put(item.heightMm.takeIf { it > 0 } ?: defaults.second)
                    .put(x)
                    .put(y)
                    .put(item.angleDeg.roundToInt())
                    .put(item.scale.takeIf { it > 0f } ?: 1f)
                    .put(if (isNew) 1 else item.editType)
                    .put(if (isNew) 1 else item.modified),
            )
        }
        return vacuumMapService(
            states, vacuum, "vacuum_set_furniture",
            JSONObject().put("furnitures", payload),
        )
    }

    private fun MapGeometry.worldX(xNorm: Float): Float =
        gridOriginX + xNorm * gridWidth * gridSizeMm

    private fun MapGeometry.worldY(yNorm: Float): Float =
        gridOriginY + (1f - yNorm) * gridHeight * gridSizeMm

    private fun MapGeometry.rectArray(rect: MapRect): JSONArray {
        val xA = worldX(rect.left)
        val xB = worldX(rect.right)
        val yA = worldY(rect.top)
        val yB = worldY(rect.bottom)
        return JSONArray()
            .put(minOf(xA, xB).roundToInt())
            .put(minOf(yA, yB).roundToInt())
            .put(maxOf(xA, xB).roundToInt())
            .put(maxOf(yA, yB).roundToInt())
    }

    private fun MapGeometry.wallArray(wall: WallSegment): JSONArray = JSONArray()
        .put(worldX(wall.start.x).roundToInt())
        .put(worldY(wall.start.y).roundToInt())
        .put(worldX(wall.end.x).roundToInt())
        .put(worldY(wall.end.y).roundToInt())

    private fun furnitureTypeCode(kind: FurnitureKind): Int = when (kind) {
        FurnitureKind.Sofa -> 4
        FurnitureKind.Table -> 6
        FurnitureKind.Bed -> 2
        FurnitureKind.Desk -> 26
        FurnitureKind.Chair -> 3
        FurnitureKind.Plant -> 22
        FurnitureKind.Cabinet -> 21
        FurnitureKind.Tv -> 18
    }

    private fun furnitureDefaults(kind: FurnitureKind): Pair<Int, Int> = when (kind) {
        FurnitureKind.Sofa -> 1600 to 800
        FurnitureKind.Table -> 1000 to 1000
        FurnitureKind.Bed -> 2000 to 1800
        FurnitureKind.Desk -> 1400 to 700
        FurnitureKind.Chair -> 600 to 600
        FurnitureKind.Plant -> 500 to 500
        FurnitureKind.Cabinet -> 1000 to 450
        FurnitureKind.Tv -> 1600 to 400
    }

    private fun planStartCleaning(
        states: HaStates,
        vacuum: String,
        command: BackendCommand.StartCleaning,
        geometry: MapGeometry?,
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
            CleanScope.Zone -> {
                val zone = command.zone ?: return HaPlan.Unsupported("Draw a zone on the map first")
                if (geometry == null) {
                    return HaPlan.Unsupported("Map geometry is not ready yet · wait for the live map to load")
                }
                HaPlan.Call(
                    HaServiceCall(
                        "dreame_vacuum",
                        "vacuum_clean_zone",
                        JSONObject()
                            .put("entity_id", vacuum)
                            .put("zone", geometry.rectArray(zone))
                            .put("repeats", command.passes.coerceIn(1, 3)),
                    ),
                )
            }
            CleanScope.Spot -> {
                val spot = command.spot ?: return HaPlan.Unsupported("Place a spot on the map first")
                if (geometry == null) {
                    return HaPlan.Unsupported("Map geometry is not ready yet · wait for the live map to load")
                }
                val point = JSONArray()
                    .put(geometry.worldX(spot.x).roundToInt())
                    .put(geometry.worldY(spot.y).roundToInt())
                HaPlan.Call(
                    HaServiceCall(
                        "dreame_vacuum",
                        "vacuum_clean_spot",
                        JSONObject()
                            .put("entity_id", vacuum)
                            .put("points", point)
                            .put("repeats", command.passes.coerceIn(1, 3)),
                    ),
                )
            }
        }
    }

    private fun planDndTimes(
        states: HaStates,
        s: String,
        caps: RobotCapabilities,
        command: BackendCommand.SetDndTimes,
    ): HaPlan {
        if (!caps.supportsDndTimes) {
            return HaPlan.Unsupported("DND hours are not writable on this robot through Home Assistant")
        }
        val startEntity = "time.${s}_dnd_start"
        val endEntity = "time.${s}_dnd_end"
        if (!states.isAvailable(startEntity) || !states.isAvailable(endEntity)) {
            return HaPlan.Unsupported("DND hours are unavailable in Home Assistant")
        }
        val start = normalizeHaTime(command.start)
            ?: return HaPlan.Unsupported("Use HH:MM for the DND start time")
        val end = normalizeHaTime(command.end)
            ?: return HaPlan.Unsupported("Use HH:MM for the DND end time")
        return HaPlan.Batch(
            listOf(
                HaServiceCall("time", "set_value", JSONObject().put("entity_id", startEntity).put("time", start)),
                HaServiceCall("time", "set_value", JSONObject().put("entity_id", endEntity).put("time", end)),
            ),
        )
    }

    private fun normalizeHaTime(raw: String): String? {
        val parts = raw.trim().split(":")
        if (parts.size !in 2..3) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        val second = parts.getOrNull(2)?.toIntOrNull() ?: 0
        if (parts.size == 3 && parts[2].toIntOrNull() == null) return null
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        return "%02d:%02d:%02d".format(hour, minute, second)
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
