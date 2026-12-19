package dev.rock3r.dreamine.data

import dev.rock3r.dreamine.model.CarpetZone
import dev.rock3r.dreamine.model.CleanOrder
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.CleaningHistoryEntry
import dev.rock3r.dreamine.model.Consumable
import dev.rock3r.dreamine.model.DeviceInfo
import dev.rock3r.dreamine.model.DockSettings
import dev.rock3r.dreamine.model.FurnitureItem
import dev.rock3r.dreamine.model.FurnitureKind
import dev.rock3r.dreamine.model.MapPoint
import dev.rock3r.dreamine.model.MapRect
import dev.rock3r.dreamine.model.MopHumidity
import dev.rock3r.dreamine.model.NoGoZone
import dev.rock3r.dreamine.model.NoMopZone
import dev.rock3r.dreamine.model.OtaState
import dev.rock3r.dreamine.model.RobotActivity
import dev.rock3r.dreamine.model.RobotCapabilities
import dev.rock3r.dreamine.model.RobotStatus
import dev.rock3r.dreamine.model.Room
import dev.rock3r.dreamine.model.RoomKind
import dev.rock3r.dreamine.model.SavedMap
import dev.rock3r.dreamine.model.ScheduleItem
import dev.rock3r.dreamine.model.SuctionLevel
import dev.rock3r.dreamine.model.WallSegment
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal object HaSnapshotParser {
    private val HISTORY_DATE_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd MMM, HH:mm", Locale.ENGLISH)
    private val LAST_CLEAN_DATE_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ENGLISH)
    private val INT_REGEX = Regex("(\\d+)")
    private val DECIMAL_REGEX = Regex("(\\d+(?:[.,]\\d+)?)")

    fun snapshot(
        states: HaStates,
        vacuumEntity: String,
        cameraEntity: String,
        historyZone: ZoneId = ZoneId.systemDefault(),
        rawMap: ParsedRawMap? = null,
    ): BackendSnapshot {
        val vacuum = vacuumEntity.trim()
        val camera = cameraEntity.trim()
        val s = haEntitySuffix(vacuum)
        val caps = RobotProfileParser.capabilities(states, vacuum)
        val attrs = states.attrs(vacuum)
        val cameraAttrs = states.attrs(camera)
        val map = buildMap(cameraAttrs, attrs, rawMap)
        val firmware = caps.firmwareLabel ?: "Unknown"
        val friendly = caps.deviceName ?: "Dreame robot vacuum"
        val history = if (caps.hasCleaningHistory) buildHistory(states, s, historyZone) else null

        return BackendSnapshot(
            robot = buildRobot(states, vacuum, s, caps, attrs, map, historyZone),
            consumables = buildConsumables(states, s, caps),
            dock = buildDock(states, s),
            cleanType = buildCleanType(states, s, attrs),
            cleanTypeEditable = states.isAvailable("select.${s}_cleaning_mode") && caps.cleaningModeOptions.isNotEmpty(),
            suction = buildSuction(states, s, attrs),
            mopHumidity = when (states.state("select.${s}_mop_pad_humidity")) {
                "slightly_dry" -> MopHumidity.SlightlyDry
                "moist" -> MopHumidity.Normal
                "wet" -> MopHumidity.SlightlyWet
                else -> null
            },
            cleanGenius = states.state("select.${s}_cleangenius")?.let { it != "off" },
            edgeCoverage = states.state("switch.${s}_floor_direction_cleaning")?.let { it == "on" },
            carpetBoost = states.state("switch.${s}_carpet_boost")?.let { it == "on" },
            obstacleAvoidance = states.state("switch.${s}_obstacle_avoidance")?.let { it == "on" },
            cleanOrder = when (states.state("select.${s}_cleaning_route")) {
                "quick" -> CleanOrder.Efficient
                "standard" -> CleanOrder.ByRoom
                "intensive", "deep" -> CleanOrder.EdgeFirst
                else -> null
            },
            dndEnabled = states.state("switch.${s}_dnd")?.let { it == "on" },
            dndStart = states.state("time.${s}_dnd_start")?.takeIf { it.count { c -> c == ':' } >= 1 }?.take(5),
            dndEnd = states.state("time.${s}_dnd_end")?.takeIf { it.count { c -> c == ':' } >= 1 }?.take(5),
            childLock = states.state("switch.${s}_child_lock")?.let { it == "on" },
            voiceAssistant = states.state("switch.${s}_voice_assistant")?.let { it == "on" },
            volume = states.state("number.${s}_volume")?.toFloatOrNull()?.roundToInt(),
            resumeCleaning = states.state("switch.${s}_resume_cleaning")?.let { it == "on" },
            carpetPolicy = states.state("select.${s}_carpet_cleaning")?.let { RobotCapabilities.carpetPolicyLabel(it) },
            schedules = buildSchedules(attrs),
            history = history,
            ota = OtaState(
                currentVersion = firmware,
                latestVersion = firmware,
                hasUpdate = false,
                hasChecked = false,
                lastCheckedLabel = "Live from Home Assistant",
                sidecarStatus = "Home Assistant live · OTA sidecar unchanged",
                note = "Firmware read live from Home Assistant. OTA cloud metadata still comes from the local sidecar.",
            ),
            deviceInfo = DeviceInfo(
                name = friendly,
                model = "Not exposed by Home Assistant REST",
                firmware = firmware,
                hardware = "Not exposed by Home Assistant",
                did = "Not exposed by Home Assistant",
                serialMasked = "Not exposed by Home Assistant",
                mac = "Not exposed by Home Assistant",
                ip = "Managed by Home Assistant",
                connectionLabel = "Home Assistant live · $vacuum",
            ),
            map = map,
            capabilities = caps,
        )
    }

    private fun buildRobot(
        states: HaStates,
        vacuum: String,
        s: String,
        caps: RobotCapabilities,
        attrs: JSONObject?,
        map: SavedMap?,
        historyZone: ZoneId,
    ): RobotStatus {
        val rawState = states.state(vacuum) ?: "docked"
        val sensorErrorState = states.state("sensor.${s}_error")
            ?.takeIf { !it.equals("no_error", ignoreCase = true) && !it.equals("No error", ignoreCase = true) }
        val sensorErrorDesc = if (sensorErrorState != null) {
            states.attrs("sensor.${s}_error")?.optString("description")?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val attrError = attrs?.optString("error")
            ?.takeIf {
                it.isNotBlank() &&
                    !it.equals("No error", ignoreCase = true) &&
                    !it.equals("no_error", ignoreCase = true)
            }
        val error = sensorErrorDesc
            ?: sensorErrorState?.replace('_', ' ')?.replaceFirstChar { it.uppercase() }
            ?: attrError
        val problem = states.state("binary_sensor.${s}_problem") == "on"
        val paused = attrs?.optBoolean("cleaning_paused", false) == true || rawState == "paused"
        val activity = when {
            error != null || problem -> RobotActivity.Error
            rawState == "cleaning" -> if (paused) RobotActivity.Paused else RobotActivity.Cleaning
            rawState == "paused" -> RobotActivity.Paused
            rawState == "returning" -> RobotActivity.Returning
            rawState == "error" -> RobotActivity.Error
            rawState == "docked" || rawState == "charging" || rawState == "idle" -> RobotActivity.Docked
            else -> RobotActivity.Docked
        }
        val battery = states.state("sensor.${s}_battery_level")?.toFloatOrNull()?.roundToInt()
            ?: parseBatteryAttr(attrs, "battery")
            ?: parseBatteryAttr(attrs, "battery_level")
            ?: 100
        val chargingStatus = states.state("sensor.${s}_charging_status")
        val charging = if (chargingStatus != null) {
            chargingStatus.equals("charging", ignoreCase = true)
        } else {
            states.state("binary_sensor.${s}_charging_state")?.equals("on", ignoreCase = true) == true ||
                rawState.equals("charging", ignoreCase = true)
        }
        val progressRaw = states.state("sensor.${s}_cleaning_progress") ?: attrs?.optString("cleaning_progress")
        val progress = progressRaw?.toFloatOrNull()?.let { if (it > 1f) it / 100f else it } ?: 0f
        val area = (states.state("sensor.${s}_cleaned_area") ?: attrs?.optString("cleaned_area"))?.toFloatOrNull() ?: 0f
        val minutes = (states.state("sensor.${s}_cleaning_time") ?: attrs?.optString("cleaning_time"))
            ?.toFloatOrNull()?.toInt() ?: 0
        val currentRoom = states.state("sensor.${s}_current_room")
            ?: map?.rooms?.firstOrNull()?.name
            ?: "Living Room"
        val faultMessage = error ?: if (problem) "Robot reports a problem — open Home Assistant for details" else null
        val autoEmpty = states.state("sensor.${s}_auto_empty_status")?.takeIf { it != "idle" && it.isNotBlank() }
        val selfWash = states.state("sensor.${s}_self_wash_base_status")?.takeIf { it != "idle" && it.isNotBlank() }
            ?: states.state("sensor.${s}_station_drainage_status")?.takeIf { it != "idle" && it.isNotBlank() }
            ?: states.state("sensor.${s}_drainage_status")?.takeIf { it != "idle" && it.isNotBlank() }
        val stateCycle = stationCycleFromRobotState(
            states.state("sensor.${s}_state") ?: states.state("sensor.${s}_status"),
        )
        val stationLabel = when {
            autoEmpty != null -> "Emptying dust · ${autoEmpty.replace('_', ' ')}"
            selfWash != null -> "Station active · ${selfWash.replace('_', ' ')}"
            stateCycle != null -> stateCycle
            else -> null
        }
        val lastHistory = states.state("sensor.${s}_cleaning_history")
        val historyTime = lastHistory?.let { formatLastCleanTimestamp(it, historyZone) }
        val historyLabel = if (historyTime != null) "Last clean $historyTime" else "No completed clean yet"
        val totalArea = states.state("sensor.${s}_total_cleaned_area")?.toFloatOrNull()
        val lastLabel = if (totalArea != null) "$historyLabel · total ${totalArea.toInt()} m²" else historyLabel
        return RobotStatus(
            name = caps.deviceName ?: "Robot vacuum",
            activity = activity,
            batteryPercent = battery.coerceIn(0, 100),
            isCharging = charging,
            progress = progress.coerceIn(0f, 1f),
            areaCleanedSqM = area,
            areaTotalSqM = area.coerceAtLeast(if (progress > 0f) area / progress else 86f),
            elapsedMinutes = minutes,
            currentRoom = currentRoom,
            stationBusyLabel = stationLabel,
            stationProgress = if (stationLabel != null) 0.5f else 0f,
            lastCleanLabel = lastLabel,
            nextScheduleLabel = if (attrs?.optBoolean("scheduled_clean", false) == true) "Schedule active" else "No schedule configured",
            faultMessage = faultMessage,
        )
    }

    private fun parseBatteryAttr(attrs: JSONObject?, key: String): Int? {
        if (attrs == null || !attrs.has(key) || attrs.isNull(key)) return null
        val raw: Any? = attrs.opt(key)
        return when (raw) {
            is Number -> raw.toDouble().takeIf { !it.isNaN() && !it.isInfinite() }?.roundToInt()
            is String -> raw.trim().toFloatOrNull()?.roundToInt()
            else -> null
        }
    }

    private fun formatLastCleanTimestamp(raw: String, zone: ZoneId): String =
        runCatching {
            ZonedDateTime.parse(raw.trim()).withZoneSameInstant(zone).format(LAST_CLEAN_DATE_FORMAT)
        }.getOrElse {
            raw.replace("T", " ").take(16)
        }

    private fun stationCycleFromRobotState(raw: String?): String? = when (raw?.trim()?.lowercase()) {
        "mop_drying", "drying" -> "Mop drying"
        "mop_washing", "washing" -> "Mop washing"
        "returning_to_wash", "returning_wash" -> "Returning to wash"
        "auto_emptying", "emptying" -> "Auto-emptying"
        "cleaning_the_washboard_base", "washboard_cleaning" -> "Cleaning washboard base"
        "dust_bag_drying" -> "Dust bag drying"
        else -> null
    }

    private fun buildConsumables(states: HaStates, s: String, caps: RobotCapabilities): List<Consumable> {
        return HA_CONSUMABLE_SPECS.mapNotNull { spec ->
            if (spec.key !in caps.consumableKeys) return@mapNotNull null
            val leftEntity = "sensor.${s}_${spec.leftSensorSuffix}"
            val left = states.state(leftEntity)?.toFloatOrNull()?.roundToInt() ?: return@mapNotNull null
            val timeEntity = spec.timeLeftSensorSuffix?.let { "sensor.${s}_$it" }
            val time = timeEntity?.let { states.state(it) }?.toFloatOrNull()
            val unit = timeEntity?.let { states.attrs(it)?.optString("unit_of_measurement") }
                ?.takeIf { it.isNotBlank() } ?: "h"
            val detail = if (time != null) "~ ${time.toInt()} $unit left" else "Live from robot"
            Consumable(spec.id, spec.name, left.coerceIn(0, 100), detail, spec.kind)
        }
    }

    private fun buildDock(states: HaStates, s: String): DockSettings {
        val empty = states.state("select.${s}_auto_empty_mode")
        val waterTempEntity = "select.${s}_water_temperature"
        val waterTempExists = states.exists(waterTempEntity)
        val waterTemp = states.state(waterTempEntity)
        val drying = states.state("select.${s}_drying_time")
        val washMode = states.state("select.${s}_washing_mode")
        val selfCleanFreq = states.state("select.${s}_self_clean_frequency")
        return DockSettings(
            autoEmpty = empty != null && empty != "off",
            autoWash = states.state("switch.${s}_self_clean") == "on",
            autoDry = states.state("switch.${s}_auto_drying") == "on",
            dustBagDrying = false,
            autoRefill = states.state("switch.${s}_auto_water_refilling") == "on",
            detergentAdded = states.exists("switch.${s}_mop_washing_with_detergent") &&
                states.state("switch.${s}_mop_washing_with_detergent") == "on",
            hotWaterWash = waterTempExists && waterTemp != null && waterTemp != "normal",
            waterTemperatureC = if (waterTempExists) {
                when (waterTemp) {
                    "mild" -> 50
                    "warm" -> 60
                    "hot" -> 70
                    else -> 40
                }
            } else {
                40
            },
            dryMinutes = when (drying) {
                "2h" -> 120
                "3h" -> 180
                "4h" -> 240
                else -> 180
            },
            emptyFrequency = when (empty) {
                "off" -> "Off"
                "standard" -> "Standard"
                "high_frequency" -> "High frequency"
                "low_frequency" -> "Low frequency"
                else -> "Off"
            },
            mopWashFrequency = when (selfCleanFreq) {
                "by_time" -> "By time"
                "by_room" -> "By room"
                else -> "By area"
            },
            stationMode = when (washMode) {
                "light" -> "Light"
                "deep" -> "Deep"
                else -> "Standard"
            },
            silentDry = states.exists("switch.${s}_silent_drying") &&
                states.state("switch.${s}_silent_drying") == "on",
            cleanWaterTank = formatSupplyStatus(states.state("sensor.${s}_clean_water_tank_status")),
            dirtyWaterTank = formatSupplyStatus(states.state("sensor.${s}_dirty_water_tank_status")),
            dustBag = formatSupplyStatus(states.state("sensor.${s}_dust_bag_status")),
            detergent = formatSupplyStatus(states.state("sensor.${s}_detergent_status")),
            mopWashLevel = states.state("select.${s}_mop_wash_level"),
            selfCleanAreaSqm = states.state("number.${s}_self_clean_area")?.toFloatOrNull()?.roundToInt(),
        )
    }

    private fun formatSupplyStatus(raw: String?): String =
        raw?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Not reported"

    private fun buildCleanType(states: HaStates, s: String, attrs: JSONObject?): CleanType? {
        val value = states.state("select.${s}_cleaning_mode") ?: when (attrs?.optString("cleaning_mode")) {
            "Sweeping" -> "sweeping"
            "Mopping" -> "mopping"
            "Sweeping and mopping" -> "sweeping_and_mopping"
            "Mopping after sweeping" -> "mopping_after_sweeping"
            else -> null
        }
        return when (value) {
            "sweeping" -> CleanType.Vacuum
            "mopping" -> CleanType.Mop
            "sweeping_and_mopping" -> CleanType.VacuumThenMop
            "mopping_after_sweeping" -> CleanType.MopAfterSweep
            else -> null
        }
    }

    private fun buildSuction(states: HaStates, s: String, attrs: JSONObject?): SuctionLevel? {
        val value = states.state("select.${s}_suction_level") ?: when (attrs?.optString("suction_level")) {
            "Quiet" -> "quiet"
            "Standard" -> "standard"
            "Strong" -> "strong"
            "Turbo" -> "turbo"
            else -> null
        }
        return when (value) {
            "quiet" -> SuctionLevel.Quiet
            "standard" -> SuctionLevel.Standard
            "strong" -> SuctionLevel.Strong
            "turbo" -> SuctionLevel.Max
            else -> null
        }
    }

    private fun buildSchedules(attrs: JSONObject?): List<ScheduleItem>? {
        val array = attrs?.optJSONArray("schedule") ?: return null
        if (array.length() == 0) return null
        val out = mutableListOf<ScheduleItem>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val time = item.optString("time", item.optString("start_time", "")).takeIf { it.isNotBlank() } ?: continue
            out += ScheduleItem(
                id = item.optInt("id", i + 1),
                time = time,
                days = item.optString("days", item.optString("repeat", "Custom")),
                summary = item.optString("summary", item.optString("name", "Scheduled clean")),
                enabled = item.optBoolean("enabled", true),
            )
        }
        return out
    }

    private fun buildHistory(states: HaStates, s: String, historyZone: ZoneId): List<CleaningHistoryEntry>? {
        val attrs = states.attrs("sensor.${s}_cleaning_history") ?: return null
        data class RawHistory(
            val epochMillis: Long,
            val fallbackKey: String,
            val areaSqM: Float,
            val durationMinutes: Int,
            val mode: String,
            val status: String,
        )
        val raw = mutableListOf<RawHistory>()
        val keys = attrs.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = attrs.optJSONObject(key) ?: continue
            if (!obj.has("timestamp") && !obj.has("cleaning_time") && !obj.has("cleaned_area")) continue
            val tsNum = obj.optDouble("timestamp", 0.0)
            val epochMillis = when {
                tsNum.isNaN() || tsNum <= 0.0 -> 0L
                tsNum > 10_000_000_000.0 -> tsNum.toLong()
                else -> (tsNum * 1000.0).toLong()
            }
            val durationStr = obj.opt("cleaning_time")?.toString().orEmpty()
            val duration = INT_REGEX.find(durationStr)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val areaStr = obj.opt("cleaned_area")?.toString().orEmpty()
            val area = DECIMAL_REGEX.find(areaStr)?.groupValues?.get(1)
                ?.replace(',', '.')
                ?.toFloatOrNull() ?: 0f
            val mode = obj.optString("status", "").ifBlank { "Cleaning" }
            val completed = obj.optBoolean("completed", true)
            val interruptReason = obj.optString("interrupt_reason", "")
                .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) && !it.equals("none", ignoreCase = true) }
            val status = if (completed) "Completed" else (interruptReason ?: "Interrupted")
            raw += RawHistory(
                epochMillis = epochMillis,
                fallbackKey = key,
                areaSqM = area,
                durationMinutes = duration,
                mode = mode,
                status = status,
            )
        }
        if (raw.isEmpty()) return null
        return raw
            .sortedByDescending { it.epochMillis }
            .take(12)
            .mapIndexed { idx, item ->
                val dateLabel = if (item.epochMillis > 0L) {
                    runCatching {
                        Instant.ofEpochMilli(item.epochMillis).atZone(historyZone).format(HISTORY_DATE_FORMAT)
                    }.getOrDefault(item.fallbackKey)
                } else {
                    item.fallbackKey
                }
                CleaningHistoryEntry(
                    id = idx + 1,
                    dateLabel = dateLabel,
                    areaSqM = item.areaSqM,
                    durationMinutes = item.durationMinutes,
                    mode = item.mode,
                    status = item.status,
                )
            }
    }

    private fun buildMap(cameraAttrs: JSONObject?, vacuumAttrs: JSONObject?, rawMap: ParsedRawMap? = null): SavedMap? {
        if (rawMap != null) buildGeometryMap(cameraAttrs, vacuumAttrs, rawMap)?.let { return it }
        return buildBitmapMap(cameraAttrs, vacuumAttrs)
    }

    private fun buildGeometryMap(
        cameraAttrs: JSONObject?,
        vacuumAttrs: JSONObject?,
        rawMap: ParsedRawMap,
    ): SavedMap? {
        val grid = rawMap.geometry
        val spanX = (grid.gridWidth * grid.gridSizeMm).coerceAtLeast(1f)
        val spanY = (grid.gridHeight * grid.gridSizeMm).coerceAtLeast(1f)
        fun nx(x: Float) = ((x - grid.gridOriginX) / spanX).coerceIn(0f, 1f)
        fun ny(y: Float) = (1f - (y - grid.gridOriginY) / spanY).coerceIn(0f, 1f)
        fun point(x: Float, y: Float) = MapPoint(nx(x), ny(y))
        fun rect(x0: Float, y0: Float, x1: Float, y1: Float): MapRect {
            val a = point(x0, y0)
            val b = point(x1, y1)
            return MapRect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))
        }

        data class RoomMeta(
            val name: String,
            val icon: String,
            val order: Int,
            val floor: String,
            val visible: Boolean,
        )
        val meta = mutableMapOf<Int, RoomMeta>()
        cameraAttrs?.optJSONObject("rooms")?.let { roomsObj ->
            val keys = roomsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val o = roomsObj.optJSONObject(key) ?: continue
                val id = o.optInt("room_id", key.toIntOrNull() ?: continue)
                meta[id] = RoomMeta(
                    name = o.optString("name", "Room $id"),
                    icon = o.optString("icon", ""),
                    order = o.optInt("order", id),
                    floor = o.optString("floor_material", "Wood"),
                    visible = !o.optString("visibility", "Visible").equals("Hidden", ignoreCase = true),
                )
            }
        }
        val roomIds = linkedSetOf<Int>()
        roomIds += meta.filterValues { it.visible }.keys
        roomIds += rawMap.roomBounds.keys
        roomIds += rawMap.geometry.floorRuns.keys
        if (roomIds.isEmpty()) return null
        val sortedIds = roomIds.sortedWith(compareBy({ meta[it]?.order ?: rawMap.segmentOrder[it] ?: it }, { it }))
        val rooms = mutableListOf<Room>()
        sortedIds.forEach { id ->
            val m = meta[id]
            if (m != null && !m.visible) return@forEach
            val bounds = rawMap.roomBounds[id] ?: grid.roomCentroids[id]?.let { c ->
                MapRect(
                    (c.x - 0.06f).coerceAtLeast(0f),
                    (c.y - 0.06f).coerceAtLeast(0f),
                    (c.x + 0.06f).coerceAtMost(1f),
                    (c.y + 0.06f).coerceAtMost(1f),
                )
            } ?: return@forEach
            val name = m?.name ?: "Room $id"
            val boundsArea = (bounds.width * spanX / 1000f) * (bounds.height * spanY / 1000f)
            rooms += Room(
                id = id,
                name = name,
                kind = roomKind(name, m?.icon),
                polygon = listOf(
                    MapPoint(bounds.left, bounds.top),
                    MapPoint(bounds.right, bounds.top),
                    MapPoint(bounds.right, bounds.bottom),
                    MapPoint(bounds.left, bounds.bottom),
                ),
                areaSqM = (rawMap.roomAreasSqM[id] ?: boundsArea).coerceAtLeast(1f),
                floorMaterial = m?.floor ?: "Wood",
                cleanOrder = m?.order ?: rawMap.segmentOrder[id] ?: id,
                labelPosition = grid.roomCentroids[id] ?: bounds.center,
            )
        }
        if (rooms.isEmpty()) return null

        val noGo = cameraAttrs?.optJSONArray("no_go_areas")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val r = rect(
                    o.optDouble("x0", 0.0).toFloat(),
                    o.optDouble("y0", 0.0).toFloat(),
                    o.optDouble("x1", 0.0).toFloat(),
                    o.optDouble("y1", 0.0).toFloat(),
                )
                NoGoZone(i + 1, r, "No-go area ${i + 1}")
            }
        } ?: emptyList()
        val noMop = cameraAttrs?.optJSONArray("no_mopping_areas")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val r = rect(
                    o.optDouble("x0", 0.0).toFloat(),
                    o.optDouble("y0", 0.0).toFloat(),
                    o.optDouble("x1", 0.0).toFloat(),
                    o.optDouble("y1", 0.0).toFloat(),
                )
                NoMopZone(i + 1, r, "No-mop area ${i + 1}")
            }
        } ?: emptyList()
        val carpets = if (rawMap.carpets.isNotEmpty()) {
            rawMap.carpets.mapIndexed { i, c -> CarpetZone(i + 1, c.rect, "Carpet ${i + 1}", c.haId, c.carpetType) }
        } else {
            cameraAttrs?.optJSONArray("carpets")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val xs = listOf("x0", "x1", "x2", "x3")
                        .map { o.optDouble(it, Double.NaN).toFloat() }
                        .filter { !it.isNaN() }
                    val ys = listOf("y0", "y1", "y2", "y3")
                        .map { o.optDouble(it, Double.NaN).toFloat() }
                        .filter { !it.isNaN() }
                    if (xs.isEmpty() || ys.isEmpty()) return@mapNotNull null
                    CarpetZone(i + 1, rect(xs.min(), ys.min(), xs.max(), ys.max()), "Carpet ${i + 1}")
                }
            } ?: emptyList()
        }
        val walls = cameraAttrs?.optJSONArray("virtual_walls")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                WallSegment(
                    i + 1,
                    point(o.optDouble("x0", 0.0).toFloat(), o.optDouble("y0", 0.0).toFloat()),
                    point(o.optDouble("x1", 0.0).toFloat(), o.optDouble("y1", 0.0).toFloat()),
                )
            }
        } ?: emptyList()
        val furnitureLabels = mutableMapOf<String, String>()
        cameraAttrs?.optJSONArray("furnitures")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val x = o.optDouble("x", 0.0).roundToInt()
                val y = o.optDouble("y", 0.0).roundToInt()
                furnitureLabels["$x,$y"] = o.optString("type", "Furniture")
            }
        }
        val furniture = if (rawMap.furnitures.isNotEmpty()) {
            rawMap.furnitures.mapIndexed { i, f ->
                val type = furnitureLabels["${f.xMm},${f.yMm}"] ?: "Furniture"
                FurnitureItem(
                    id = i + 1,
                    point = point(f.xMm.toFloat(), f.yMm.toFloat()),
                    kind = furnitureKind(type),
                    label = type,
                    rawFurnitureId = f.furnitureId,
                    rawTypeCode = f.typeCode,
                    widthMm = f.widthMm,
                    heightMm = f.heightMm,
                    angleDeg = f.angleDeg,
                    scale = f.scale,
                    roomId = f.segmentId,
                    editType = f.editType,
                    modified = 0,
                    rawXMm = f.xMm,
                    rawYMm = f.yMm,
                )
            }
        } else {
            cameraAttrs?.optJSONArray("furnitures")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val type = o.optString("type", "Furniture")
                    FurnitureItem(
                        id = i + 1,
                        point = point(o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat()),
                        kind = furnitureKind(type),
                        label = type,
                    )
                }
            } ?: emptyList()
        }
        val cameraVacuum = cameraAttrs?.optJSONObject("vacuum_position")
        val cameraCharger = cameraAttrs?.optJSONObject("charger_position")
        val robotPos = rawMap.robotPosition ?: cameraVacuum?.let {
            point(it.optDouble("x", 0.0).toFloat(), it.optDouble("y", 0.0).toFloat())
        } ?: MapPoint(0.5f, 0.5f)
        val dockPos = rawMap.dockPosition ?: cameraCharger?.let {
            point(it.optDouble("x", 0.0).toFloat(), it.optDouble("y", 0.0).toFloat())
        } ?: MapPoint(0.5f, 0.9f)
        val heading = if (rawMap.robotPosition != null) {
            rawMap.robotHeadingDeg
        } else {
            cameraVacuum?.optDouble("a", 0.0)?.toFloat() ?: 0f
        }
        val mapId = cameraAttrs?.optInt("saved_map_id", -1)?.takeIf { it > 0 }
            ?: cameraAttrs?.optInt("map_id", 1)
            ?: 1
        val mapName = if (cameraAttrs != null) resolveMapName(cameraAttrs, vacuumAttrs) else "Current map"
        return SavedMap(
            id = mapId,
            name = mapName,
            floorName = "Live map #$mapId",
            rooms = rooms,
            noGoZones = noGo,
            walls = walls,
            carpets = carpets,
            noMopZones = noMop,
            furniture = furniture,
            robotPosition = robotPos,
            robotHeadingDeg = heading,
            path = emptyList(),
            dockPosition = dockPos,
            updatedLabel = "Live from robot",
            geometry = grid,
        )
    }

    private fun buildBitmapMap(cameraAttrs: JSONObject?, vacuumAttrs: JSONObject?): SavedMap? {
        val roomsObj = cameraAttrs?.optJSONObject("rooms") ?: return null
        data class RawRoom(
            val id: Int,
            val name: String,
            val icon: String,
            val x0: Float,
            val y0: Float,
            val x1: Float,
            val y1: Float,
            val order: Int,
            val floor: String,
        )
        val raw = mutableListOf<RawRoom>()
        val keys = roomsObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val o = roomsObj.optJSONObject(key) ?: continue
            if (o.optString("visibility", "Visible").equals("Hidden", ignoreCase = true)) continue
            val id = o.optInt("room_id", key.toIntOrNull() ?: continue)
            raw += RawRoom(
                id = id,
                name = o.optString("name", "Room $id"),
                icon = o.optString("icon", ""),
                x0 = o.optDouble("x0", 0.0).toFloat(),
                y0 = o.optDouble("y0", 0.0).toFloat(),
                x1 = o.optDouble("x1", 0.0).toFloat(),
                y1 = o.optDouble("y1", 0.0).toFloat(),
                order = o.optInt("order", id),
                floor = o.optString("floor_material", "Wood"),
            )
        }
        if (raw.isEmpty()) return null
        val minX = raw.minOf { it.x0 }
        val maxX = raw.maxOf { it.x1 }
        val minY = raw.minOf { it.y0 }
        val maxY = raw.maxOf { it.y1 }
        val w = (maxX - minX).coerceAtLeast(1f)
        val h = (maxY - minY).coerceAtLeast(1f)
        fun nx(x: Float) = ((x - minX) / w).coerceIn(0f, 1f)
        fun ny(y: Float) = (1f - (y - minY) / h).coerceIn(0f, 1f)
        fun rect(x0: Float, y0: Float, x1: Float, y1: Float): MapRect {
            val l = nx(minOf(x0, x1))
            val r = nx(maxOf(x0, x1))
            val t = ny(maxOf(y0, y1))
            val b = ny(minOf(y0, y1))
            return MapRect(l, t, r, b)
        }
        val rooms = raw.sortedWith(compareBy<RawRoom> { it.order }.thenBy { it.id }).map { rr ->
            val r = rect(rr.x0, rr.y0, rr.x1, rr.y1)
            Room(
                id = rr.id,
                name = rr.name,
                kind = roomKind(rr.name, rr.icon),
                polygon = listOf(
                    MapPoint(r.left, r.top),
                    MapPoint(r.right, r.top),
                    MapPoint(r.right, r.bottom),
                    MapPoint(r.left, r.bottom),
                ),
                areaSqM = ((rr.x1 - rr.x0) * (rr.y1 - rr.y0) / 1_000_000f).coerceAtLeast(1f),
                floorMaterial = rr.floor,
                cleanOrder = rr.order,
            )
        }
        val noGo = mutableListOf<NoGoZone>()
        cameraAttrs.optJSONArray("no_go_areas")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val r = rect(
                    o.optDouble("x0", 0.0).toFloat(),
                    o.optDouble("y0", 0.0).toFloat(),
                    o.optDouble("x1", 0.0).toFloat(),
                    o.optDouble("y1", 0.0).toFloat(),
                )
                noGo += NoGoZone(i + 1, r, "No-go area ${i + 1}")
            }
        }
        val noMop = mutableListOf<NoMopZone>()
        cameraAttrs.optJSONArray("no_mopping_areas")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val r = rect(
                    o.optDouble("x0", 0.0).toFloat(),
                    o.optDouble("y0", 0.0).toFloat(),
                    o.optDouble("x1", 0.0).toFloat(),
                    o.optDouble("y1", 0.0).toFloat(),
                )
                noMop += NoMopZone(i + 1, r, "No-mop area ${i + 1}")
            }
        }
        val carpets = mutableListOf<CarpetZone>()
        cameraAttrs.optJSONArray("carpets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val xs = listOf("x0", "x1", "x2", "x3")
                    .map { o.optDouble(it, Double.NaN).toFloat() }
                    .filter { !it.isNaN() }
                val ys = listOf("y0", "y1", "y2", "y3")
                    .map { o.optDouble(it, Double.NaN).toFloat() }
                    .filter { !it.isNaN() }
                if (xs.isEmpty() || ys.isEmpty()) continue
                val r = rect(xs.min(), ys.min(), xs.max(), ys.max())
                carpets += CarpetZone(i + 1, r, "Carpet ${i + 1}")
            }
        }
        val walls = mutableListOf<WallSegment>()
        cameraAttrs.optJSONArray("virtual_walls")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                walls += WallSegment(
                    i + 1,
                    MapPoint(nx(o.optDouble("x0", 0.0).toFloat()), ny(o.optDouble("y0", 0.0).toFloat())),
                    MapPoint(nx(o.optDouble("x1", 0.0).toFloat()), ny(o.optDouble("y1", 0.0).toFloat())),
                )
            }
        }
        val furniture = mutableListOf<FurnitureItem>()
        cameraAttrs.optJSONArray("furnitures")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val type = o.optString("type", "Furniture")
                furniture += FurnitureItem(
                    id = i + 1,
                    point = MapPoint(nx(o.optDouble("x", 0.0).toFloat()), ny(o.optDouble("y", 0.0).toFloat())),
                    kind = furnitureKind(type),
                    label = type,
                )
            }
        }
        val vac = cameraAttrs.optJSONObject("vacuum_position")
        val charger = cameraAttrs.optJSONObject("charger_position")
        val robotPos = if (vac != null) {
            MapPoint(nx(vac.optDouble("x", 0.0).toFloat()), ny(vac.optDouble("y", 0.0).toFloat()))
        } else {
            MapPoint(0.5f, 0.5f)
        }
        val dockPos = if (charger != null) {
            MapPoint(nx(charger.optDouble("x", 0.0).toFloat()), ny(charger.optDouble("y", 0.0).toFloat()))
        } else {
            MapPoint(0.5f, 0.9f)
        }
        val heading = vac?.optDouble("a", 0.0)?.toFloat() ?: 0f
        val mapId = cameraAttrs.optInt("saved_map_id", -1).takeIf { it > 0 }
            ?: cameraAttrs.optInt("map_id", 1)
        val mapName = resolveMapName(cameraAttrs, vacuumAttrs)
        return SavedMap(
            id = mapId,
            name = mapName,
            floorName = "Live map #$mapId",
            rooms = rooms,
            noGoZones = noGo,
            walls = walls,
            carpets = carpets,
            noMopZones = noMop,
            furniture = furniture,
            robotPosition = robotPos,
            robotHeadingDeg = heading,
            path = emptyList(),
            dockPosition = dockPos,
            updatedLabel = "Live from robot",
        )
    }

    private fun resolveMapName(cameraAttrs: JSONObject, vacuumAttrs: JSONObject?): String {
        val mapsArr = vacuumAttrs?.optJSONArray("maps")
        if (mapsArr != null && mapsArr.length() > 0) {
            val candidates = listOf(
                cameraAttrs.optInt("saved_map_id", -1),
                cameraAttrs.optInt("map_id", -1),
                cameraAttrs.optInt("frame_id", -1),
            ).filter { it > 0 }
            for (candidate in candidates) {
                for (i in 0 until mapsArr.length()) {
                    val m = mapsArr.optJSONObject(i) ?: continue
                    if (m.optInt("id", -1) == candidate) {
                        val name = m.optString("name", "").trim()
                        if (name.isNotEmpty()) return name
                    }
                }
            }
        }
        return cameraAttrs.optString("map_name", "").trim().ifEmpty { "Current map" }
    }

    internal fun roomKind(name: String, icon: String? = null): RoomKind {
        val ic = icon?.trim()?.lowercase().orEmpty()
        val fromIcon = when (ic) {
            "mdi:chef-hat", "mdi:stove", "mdi:fridge", "mdi:silverware" -> RoomKind.Kitchen
            "mdi:toilet", "mdi:shower", "mdi:bathtub", "mdi:bath" -> RoomKind.Bathroom
            "mdi:bed", "mdi:bed-empty", "mdi:bed-double", "mdi:bed-king", "mdi:bed-single", "mdi:bookshelf" -> RoomKind.Bedroom
            "mdi:sofa", "mdi:sofa-outline", "mdi:television" -> RoomKind.LivingRoom
            "mdi:table-chair", "mdi:silverware-fork-knife" -> RoomKind.Dining
            "mdi:desk", "mdi:laptop" -> RoomKind.Office
            "mdi:foot-print", "mdi:coat-rack", "mdi:door-open" -> RoomKind.Hallway
            "mdi:flower", "mdi:flower-outline", "mdi:balcony" -> RoomKind.Balcony
            else -> null
        }
        if (fromIcon != null) return fromIcon

        val n = name.trim().lowercase()
        return when {
            "cabina" in n || "armadio" in n || "ripostiglio" in n || "closet" in n || "storage" in n -> RoomKind.Other
            "kitchen" in n || "cucina" in n -> RoomKind.Kitchen
            "bath" in n || "bagno" in n || "wc" in n || "toilet" in n -> RoomKind.Bathroom
            "bed" in n || "camera" in n || "letto" in n -> RoomKind.Bedroom
            "dining" in n || "pranzo" in n -> RoomKind.Dining
            "living" in n || "lounge" in n || "salon" in n || "soggiorno" in n || "salotto" in n -> RoomKind.LivingRoom
            "office" in n || "study" in n || "ufficio" in n || "studio" in n -> RoomKind.Office
            "hall" in n || "corridor" in n || "corridoio" in n || "ingresso" in n -> RoomKind.Hallway
            "balcon" in n || "terrazz" in n || "terrace" in n -> RoomKind.Balcony
            "loft" in n || "mansarda" in n -> RoomKind.Loft
            else -> RoomKind.Other
        }
    }

    internal fun furnitureKind(type: String): FurnitureKind {
        val n = type.trim().lowercase()
        return when {
            "desk" in n || "scrivania" in n -> FurnitureKind.Desk
            "nightstand" in n || "comodino" in n || "cabinet" in n || "wardrobe" in n ||
                "shelf" in n || "dresser" in n || "armadio" in n || "libreria" in n || "credenza" in n -> FurnitureKind.Cabinet
            "bed" in n || "letto" in n -> FurnitureKind.Bed
            "armchair" in n || "chair" in n || "poltrona" in n || "sedia" in n -> FurnitureKind.Chair
            "sofa" in n || "couch" in n || "divano" in n -> FurnitureKind.Sofa
            "table" in n || "island" in n || "tavolo" in n || "tavolino" in n || "consolle" in n -> FurnitureKind.Table
            "plant" in n || "flower" in n || "greenery" in n || "pianta" in n || "piante" in n -> FurnitureKind.Plant
            "tv" in n || "television" in n || "televisore" in n -> FurnitureKind.Tv
            else -> FurnitureKind.Table
        }
    }
}
