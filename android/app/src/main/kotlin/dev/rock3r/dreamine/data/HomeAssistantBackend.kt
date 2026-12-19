package dev.rock3r.dreamine.data

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.rock3r.dreamine.model.BackendConfig
import dev.rock3r.dreamine.model.CarpetZone
import dev.rock3r.dreamine.model.CleanOrder
import dev.rock3r.dreamine.model.CleanScope
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.CleaningHistoryEntry
import dev.rock3r.dreamine.model.Consumable
import dev.rock3r.dreamine.model.ConsumableKind
import dev.rock3r.dreamine.model.DeviceInfo
import dev.rock3r.dreamine.model.DockSettings
import dev.rock3r.dreamine.model.FurnitureItem
import dev.rock3r.dreamine.model.FurnitureKind
import dev.rock3r.dreamine.model.MapGeometry
import dev.rock3r.dreamine.model.MapPoint
import dev.rock3r.dreamine.model.MapRect
import dev.rock3r.dreamine.model.MopHumidity
import dev.rock3r.dreamine.model.NoGoZone
import dev.rock3r.dreamine.model.NoMopZone
import dev.rock3r.dreamine.model.OtaState
import dev.rock3r.dreamine.model.RobotActivity
import dev.rock3r.dreamine.model.RobotStatus
import dev.rock3r.dreamine.model.Room
import dev.rock3r.dreamine.model.RoomKind
import dev.rock3r.dreamine.model.SavedMap
import dev.rock3r.dreamine.model.ScheduleItem
import dev.rock3r.dreamine.model.StationCommand
import dev.rock3r.dreamine.model.SuctionLevel
import dev.rock3r.dreamine.model.WallSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.util.zip.GZIPInputStream
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

/**
 * Minimal Home Assistant REST backend. It talks to a Home Assistant vacuum
 * integration exposing vacuum state and map metadata, so the robot can stay on
 * the vendor cloud while Dreamine is tested. Commands use standard HA services.
 */
class HomeAssistantBackend : DreamineBackend {
    private var cachedMapStamp: String? = null
    private var cachedMapBitmap: ImageBitmap? = null
    private var cachedRawMapStamp: String? = null
    private var cachedRawMap: ParsedRawMap? = null
    @Volatile private var lastStates: HaStates? = null
    @Volatile private var lastGeometry: MapGeometry? = null
    @Volatile private var lastDeletedCarpets: List<MapRect> = emptyList()

    override suspend fun testConnection(config: BackendConfig) {
        withContext(Dispatchers.IO) { request(config, "GET", "/api/") }
    }

    override suspend fun fetchSnapshot(config: BackendConfig): BackendSnapshot = withContext(Dispatchers.IO) {
        val statesJson = request(config, "GET", "/api/states")
        val states = parseStates(statesJson)
        lastStates = states
        val vacuum = config.vacuumEntity
        val attrs = states.attrs(vacuum)
        val cameraAttrs = states.attrs(config.cameraEntity)
        val rawMap = loadRawMap(config, states, config.cameraEntity)
        val map = buildMap(cameraAttrs, rawMap)
        lastGeometry = map?.geometry
        if (rawMap != null) lastDeletedCarpets = rawMap.deletedCarpets
        // Prefer our own vector map when raw geometry is available; only fetch the HA camera bitmap as a fallback.
        val image = if (rawMap == null) loadMapImage(config, states, config.cameraEntity) else null

        val firmwareRaw = states.state("sensor.${suffix(vacuum)}_firmware_version")
        val firmware = firmwareRaw ?: "Unknown"
        val friendly = "X50 Ultra Complete"
        val history = buildHistory(cameraAttrs)

        BackendSnapshot(
            robot = buildRobot(states, vacuum, attrs, map),
            consumables = buildConsumables(states, vacuum),
            dock = buildDock(states, vacuum),
            cleanType = buildCleanType(states, vacuum, attrs),
            cleanTypeEditable = states.isAvailable("select.${suffix(vacuum)}_cleaning_mode"),
            suction = buildSuction(states, vacuum, attrs),
            mopHumidity = when (states.state("select.${suffix(vacuum)}_mop_pad_humidity")) {
                "slightly_dry" -> MopHumidity.SlightlyDry
                "moist" -> MopHumidity.Normal
                "wet" -> MopHumidity.SlightlyWet
                else -> null
            },
            cleanGenius = states.state("select.${suffix(vacuum)}_cleangenius")?.let { it != "off" },
            edgeCoverage = null,
            carpetBoost = states.state("switch.${suffix(vacuum)}_carpet_boost")?.let { it == "on" },
            obstacleAvoidance = states.state("switch.${suffix(vacuum)}_obstacle_avoidance")?.let { it == "on" },
            cleanOrder = when (states.state("select.${suffix(vacuum)}_cleaning_route")) {
                "quick" -> CleanOrder.Efficient
                "standard" -> CleanOrder.ByRoom
                "intensive", "deep" -> CleanOrder.EdgeFirst
                else -> null
            },
            dndEnabled = states.state("switch.${suffix(vacuum)}_dnd")?.let { it == "on" },
            dndStart = states.state("time.${suffix(vacuum)}_dnd_start")?.takeIf { it.count { c -> c == ':' } >= 1 }?.take(5),
            dndEnd = states.state("time.${suffix(vacuum)}_dnd_end")?.takeIf { it.count { c -> c == ':' } >= 1 }?.take(5),
            childLock = states.state("switch.${suffix(vacuum)}_child_lock")?.let { it == "on" },
            voiceAssistant = states.state("switch.${suffix(vacuum)}_voice_assistant")?.let { it == "on" },
            volume = states.state("number.${suffix(vacuum)}_volume")?.toIntOrNull(),
            resumeCleaning = states.state("switch.${suffix(vacuum)}_resume_cleaning")?.let { it == "on" },
            carpetPolicy = carpetPolicyLabel(states.state("select.${suffix(vacuum)}_carpet_cleaning")),
            schedules = buildSchedules(attrs),
            history = history,
            ota = OtaState(
                currentVersion = firmware,
                latestVersion = firmware,
                hasUpdate = false,
                lastCheckedLabel = "Live from Home Assistant",
                sidecarStatus = "Home Assistant live · OTA sidecar unchanged",
                note = "Firmware read live from Home Assistant. OTA cloud metadata still comes from the local sidecar.",
            ),
            deviceInfo = DeviceInfo(
                name = friendly,
                model = "dreame.vacuum.r2538z",
                firmware = firmware,
                hardware = "Linux · ARM64",
                did = "Not exposed by Home Assistant",
                serialMasked = "Not exposed by Home Assistant",
                mac = "Not exposed by Home Assistant",
                ip = "Managed by Home Assistant",
                connectionLabel = "Home Assistant live · ${vacuum}",
            ),
            map = map,
            mapImage = image,
        )
    }

    private fun buildRobot(states: HaStates, vacuum: String, attrs: JSONObject?, map: SavedMap?): RobotStatus {
        val rawState = states.state(vacuum) ?: "docked"
        val error = attrs?.optString("error")?.takeIf { it.isNotBlank() && !it.equals("No error", ignoreCase = true) }
        val problem = states.state("binary_sensor.${suffix(vacuum)}_problem") == "on"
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
        val battery = states.state("sensor.${suffix(vacuum)}_battery_level")?.toIntOrNull()
            ?: attrs?.optInt("battery_level", 0)?.takeIf { it > 0 } ?: 100
        val charging = states.state("binary_sensor.${suffix(vacuum)}_charging_state") == "on" ||
            rawState == "docked" || rawState == "charging"
        val progressRaw = states.state("sensor.${suffix(vacuum)}_cleaning_progress") ?: attrs?.optString("cleaning_progress")
        val progress = progressRaw?.toFloatOrNull()?.let { if (it > 1f) it / 100f else it } ?: 0f
        val area = (states.state("sensor.${suffix(vacuum)}_cleaned_area") ?: attrs?.optString("cleaned_area"))?.toFloatOrNull() ?: 0f
        val minutes = (states.state("sensor.${suffix(vacuum)}_cleaning_time") ?: attrs?.optString("cleaning_time"))?.toFloatOrNull()?.toInt() ?: 0
        val currentRoom = states.state("sensor.${suffix(vacuum)}_current_room")
            ?: map?.rooms?.firstOrNull()?.name ?: "Living Room"
        val faultMessage = error ?: if (problem) "Robot reports a problem — open Home Assistant for details" else null
        val autoEmpty = states.state("sensor.${suffix(vacuum)}_auto_empty_status")
        val selfWash = states.state("sensor.${suffix(vacuum)}_self_wash_base_status") ?: states.state("sensor.${suffix(vacuum)}_station_drainage_status")
        val stationLabel = when {
            autoEmpty != null && autoEmpty != "idle" -> "Emptying dust · $autoEmpty"
            selfWash != null && selfWash != "idle" -> "Station active · $selfWash"
            else -> null
        }
        val lastHistory = states.state("sensor.${suffix(vacuum)}_cleaning_history")
        val historyTime = lastHistory?.replace("T", " ")?.take(16)
        val historyLabel = if (historyTime != null) "Last clean $historyTime" else "No completed clean yet"
        val totalArea = states.state("sensor.${suffix(vacuum)}_total_cleaned_area")?.toFloatOrNull()
        val lastLabel = if (totalArea != null) "$historyLabel · total ${totalArea.toInt()} m²" else historyLabel
        return RobotStatus(
            name = "X50 Ultra Complete",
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

    private fun buildConsumables(states: HaStates, vacuum: String): List<Consumable> {
        val suffix = suffix(vacuum)
        data class Def(val id: Int, val name: String, val kind: ConsumableKind, val left: String, val time: String? = null)
        val defs = listOf(
            Def(1, "Main brush", ConsumableKind.MainBrush, "main_brush_left", "main_brush_time_left"),
            Def(2, "Side brush", ConsumableKind.SideBrush, "side_brush_left", "side_brush_time_left"),
            Def(3, "Filter", ConsumableKind.Filter, "filter_left", "filter_time_left"),
            Def(4, "Sensors", ConsumableKind.Sensor, "sensor_dirty_left", "sensor_dirty_time_left"),
            Def(5, "Wheel", ConsumableKind.Wheel, "wheel_dirty_left", "wheel_dirty_time_left"),
            Def(6, "Scale inhibitor", ConsumableKind.ScaleInhibitor, "scale_inhibitor_left", "scale_inhibitor_time_left"),
        )
        return defs.mapNotNull { d ->
            val left = states.state("sensor.${suffix}_${d.left}")?.toIntOrNull() ?: return@mapNotNull null
            val time = d.time?.let { states.state("sensor.${suffix}_$it") }?.toFloatOrNull()
            val detail = if (time != null) "~ ${time.toInt()} h left" else "Live from robot"
            Consumable(d.id, d.name, left.coerceIn(0, 100), detail, d.kind)
        }
    }

    private fun buildDock(states: HaStates, vacuum: String): DockSettings {
        val s = suffix(vacuum)
        val empty = states.state("select.${s}_auto_empty_mode")
        val waterTemp = states.state("select.${s}_water_temperature")
        val drying = states.state("select.${s}_drying_time")
        val washMode = states.state("select.${s}_washing_mode")
        val selfCleanFreq = states.state("select.${s}_self_clean_frequency")
        return DockSettings(
            autoEmpty = empty != null && empty != "off",
            autoWash = states.state("switch.${s}_self_clean")?.let { it == "on" } ?: true,
            autoDry = states.state("switch.${s}_auto_drying")?.let { it == "on" } ?: true,
            dustBagDrying = true,
            autoRefill = states.state("switch.${s}_auto_water_refilling")?.let { it == "on" } ?: false,
            detergentAdded = states.state("switch.${s}_mop_washing_with_detergent")?.let { it == "on" } ?: true,
            hotWaterWash = waterTemp != null && waterTemp != "normal",
            waterTemperatureC = when (waterTemp) { "mild" -> 50; "warm" -> 60; "hot" -> 70; else -> 40 },
            dryMinutes = when (drying) { "2h" -> 120; "3h" -> 180; "4h" -> 240; else -> 180 },
            emptyFrequency = when (empty) { "off" -> "Off"; "standard" -> "Standard"; "high_frequency" -> "High frequency"; "low_frequency" -> "Low frequency"; else -> "High frequency" },
            mopWashFrequency = when (selfCleanFreq) { "by_time" -> "By time"; "by_room" -> "By room"; else -> "By area" },
            stationMode = when (washMode) { "light" -> "Light"; "deep" -> "Deep"; else -> "Standard" },
            silentDry = states.state("switch.${s}_silent_drying")?.let { it == "on" } ?: false,
            cleanWaterTank = states.state("sensor.${s}_clean_water_tank_status")?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Installed",
            dirtyWaterTank = states.state("sensor.${s}_dirty_water_tank_status")?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Installed",
            dustBag = states.state("sensor.${s}_dust_bag_status")?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Installed",
            detergent = states.state("sensor.${s}_detergent_status")?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Installed",
        )
    }

    private fun buildCleanType(states: HaStates, vacuum: String, attrs: JSONObject?): CleanType? {
        val s = suffix(vacuum)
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

    private fun buildSuction(states: HaStates, vacuum: String, attrs: JSONObject?): SuctionLevel? {
        val s = suffix(vacuum)
        val value = states.state("select.${s}_suction_level") ?: when (attrs?.optString("suction_level")) {
            "Quiet" -> "quiet"; "Standard" -> "standard"; "Strong" -> "strong"; "Turbo" -> "turbo"; else -> null
        }
        return when (value) {
            "quiet" -> SuctionLevel.Quiet
            "standard" -> SuctionLevel.Standard
            "strong" -> SuctionLevel.Strong
            "turbo" -> SuctionLevel.Max
            else -> null
        }
    }

    private fun carpetPolicyLabel(value: String?): String? = when (value) {
        "avoidance" -> "Avoidance"
        "adaptation" -> "Adaptation"
        "remove_mop" -> "Remove mop"
        "ignore" -> "Ignore"
        "cross" -> "Cross"
        else -> null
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

    private fun buildHistory(cameraAttrs: JSONObject?): List<CleaningHistoryEntry>? {
        val obj = cameraAttrs?.optJSONObject("cleaning_history_picture") ?: return null
        val out = mutableListOf<CleaningHistoryEntry>()
        val keys = obj.keys()
        var id = 1
        while (keys.hasNext()) {
            val key = keys.next()
            val text = key.substringAfter(": ", key)
            val parts = text.split(" - ", limit = 2)
            val date = parts.firstOrNull()?.trim().orEmpty()
            val rawMode = parts.getOrNull(1)?.trim() ?: "Cleaning"
            val status = rawMode.substringAfter("(", "Completed").substringBefore(")").ifBlank { "Completed" }
            val mode = rawMode.substringBefore(" (").trim().ifBlank { "Cleaning" }
            out += CleaningHistoryEntry(id = id++, dateLabel = date, areaSqM = 0f, durationMinutes = 0, mode = mode, status = status)
        }
        return out.take(12)
    }

    private fun buildMap(cameraAttrs: JSONObject?, rawMap: ParsedRawMap?): SavedMap? {
        if (rawMap != null) buildGeometryMap(cameraAttrs, rawMap)?.let { return it }
        return buildBitmapMap(cameraAttrs)
    }

    private fun buildGeometryMap(cameraAttrs: JSONObject?, rawMap: ParsedRawMap): SavedMap? {
        val grid = rawMap.geometry
        val spanX = grid.gridWidth * grid.gridSizeMm
        val spanY = grid.gridHeight * grid.gridSizeMm
        fun nx(x: Float) = ((x - grid.gridOriginX) / spanX).coerceIn(0f, 1f)
        fun ny(y: Float) = (1f - (y - grid.gridOriginY) / spanY).coerceIn(0f, 1f)
        fun point(x: Float, y: Float) = MapPoint(nx(x), ny(y))
        fun rect(x0: Float, y0: Float, x1: Float, y1: Float): MapRect {
            val a = point(x0, y0)
            val b = point(x1, y1)
            return MapRect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))
        }

        data class RoomMeta(val name: String, val order: Int, val floor: String, val visible: Boolean)
        val meta = mutableMapOf<Int, RoomMeta>()
        cameraAttrs?.optJSONObject("rooms")?.let { roomsObj ->
            val keys = roomsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val o = roomsObj.optJSONObject(key) ?: continue
                val id = o.optInt("room_id", key.toIntOrNull() ?: continue)
                meta[id] = RoomMeta(
                    name = o.optString("name", "Room $id"),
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
                kind = kindFor(name),
                polygon = listOf(
                    MapPoint(bounds.left, bounds.top), MapPoint(bounds.right, bounds.top),
                    MapPoint(bounds.right, bounds.bottom), MapPoint(bounds.left, bounds.bottom),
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
                    o.optDouble("x0", 0.0).toFloat(), o.optDouble("y0", 0.0).toFloat(),
                    o.optDouble("x1", 0.0).toFloat(), o.optDouble("y1", 0.0).toFloat(),
                )
                NoGoZone(i + 1, r, "No-go area ${i + 1}")
            }
        } ?: emptyList()
        val noMop = cameraAttrs?.optJSONArray("no_mopping_areas")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val r = rect(
                    o.optDouble("x0", 0.0).toFloat(), o.optDouble("y0", 0.0).toFloat(),
                    o.optDouble("x1", 0.0).toFloat(), o.optDouble("y1", 0.0).toFloat(),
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
                    val xs = listOf("x0", "x1", "x2", "x3").map { o.optDouble(it, Double.NaN).toFloat() }.filter { !it.isNaN() }
                    val ys = listOf("y0", "y1", "y2", "y3").map { o.optDouble(it, Double.NaN).toFloat() }.filter { !it.isNaN() }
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
        val mapId = cameraAttrs?.optInt("map_id", 1) ?: 1
        return SavedMap(
            id = mapId,
            name = cameraAttrs?.optString("map_name", "").orEmpty().ifBlank { "Current map" },
            floorName = "Live map #$mapId",
            rooms = rooms,
            noGoZones = noGo,
            walls = walls,
            carpets = carpets,
            noMopZones = noMop,
            furniture = furniture,
            robotPosition = robotPos,
            robotHeadingDeg = rawMap.robotHeadingDeg,
            path = emptyList(),
            dockPosition = dockPos,
            updatedLabel = "Live from robot",
            geometry = grid,
        )
    }

    private fun buildBitmapMap(cameraAttrs: JSONObject?): SavedMap? {
        val roomsObj = cameraAttrs?.optJSONObject("rooms") ?: return null
        data class RawRoom(val id: Int, val name: String, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val order: Int, val floor: String)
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
            val l = nx(minOf(x0, x1)); val r = nx(maxOf(x0, x1))
            val t = ny(maxOf(y0, y1)); val b = ny(minOf(y0, y1))
            return MapRect(l, t, r, b)
        }
        val rooms = raw.sortedBy { it.order }.map { rr ->
            val r = rect(rr.x0, rr.y0, rr.x1, rr.y1)
            Room(
                id = rr.id,
                name = rr.name,
                kind = kindFor(rr.name),
                polygon = listOf(
                    MapPoint(r.left, r.top), MapPoint(r.right, r.top),
                    MapPoint(r.right, r.bottom), MapPoint(r.left, r.bottom),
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
                val r = rect(o.optDouble("x0", 0.0).toFloat(), o.optDouble("y0", 0.0).toFloat(), o.optDouble("x1", 0.0).toFloat(), o.optDouble("y1", 0.0).toFloat())
                noGo += NoGoZone(i + 1, r, "No-go area ${i + 1}")
            }
        }
        val noMop = mutableListOf<NoMopZone>()
        cameraAttrs.optJSONArray("no_mopping_areas")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val r = rect(o.optDouble("x0", 0.0).toFloat(), o.optDouble("y0", 0.0).toFloat(), o.optDouble("x1", 0.0).toFloat(), o.optDouble("y1", 0.0).toFloat())
                noMop += NoMopZone(i + 1, r, "No-mop area ${i + 1}")
            }
        }
        val carpets = mutableListOf<CarpetZone>()
        cameraAttrs.optJSONArray("carpets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val xs = listOf("x0", "x1", "x2", "x3").map { o.optDouble(it, Double.NaN).toFloat() }.filter { !it.isNaN() }
                val ys = listOf("y0", "y1", "y2", "y3").map { o.optDouble(it, Double.NaN).toFloat() }.filter { !it.isNaN() }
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
        val robotPos = if (vac != null) MapPoint(nx(vac.optDouble("x", 0.0).toFloat()), ny(vac.optDouble("y", 0.0).toFloat())) else MapPoint(0.5f, 0.5f)
        val dockPos = if (charger != null) MapPoint(nx(charger.optDouble("x", 0.0).toFloat()), ny(charger.optDouble("y", 0.0).toFloat())) else MapPoint(0.5f, 0.9f)
        val heading = vac?.optDouble("a", 0.0)?.toFloat() ?: 0f
        val mapId = cameraAttrs.optInt("map_id", 1)
        val mapName = cameraAttrs.optString("map_name", "").ifBlank { "Current map" }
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

    private fun kindFor(name: String): RoomKind {
        val n = name.lowercase()
        return when {
            "kitchen" in n -> RoomKind.Kitchen
            "bath" in n || "wc" in n -> RoomKind.Bathroom
            "bed" in n -> RoomKind.Bedroom
            "living" in n || "lounge" in n || "salon" in n -> RoomKind.LivingRoom
            "dining" in n -> RoomKind.Dining
            "office" in n || "study" in n -> RoomKind.Office
            "hall" in n || "corridor" in n -> RoomKind.Hallway
            "balcon" in n -> RoomKind.Balcony
            "loft" in n -> RoomKind.Loft
            "studio" in n -> RoomKind.Studio
            else -> RoomKind.LivingRoom
        }
    }

    private fun furnitureKind(type: String): FurnitureKind {
        val n = type.lowercase()
        return when {
            "desk" in n -> FurnitureKind.Desk
            "bed" in n -> FurnitureKind.Bed
            "sofa" in n || "couch" in n || "chair" in n -> if ("chair" in n) FurnitureKind.Chair else FurnitureKind.Sofa
            "table" in n || "island" in n -> FurnitureKind.Table
            "plant" in n || "flower" in n -> FurnitureKind.Plant
            "cabinet" in n || "wardrobe" in n || "shelf" in n || "dresser" in n -> FurnitureKind.Cabinet
            "tv" in n || "television" in n -> FurnitureKind.Tv
            else -> FurnitureKind.Table
        }
    }

    @Synchronized
    private fun loadRawMap(config: BackendConfig, states: HaStates, cameraEntity: String): ParsedRawMap? {
        val camera = states.objectFor(cameraEntity) ?: return cachedRawMap
        val attrs = camera.optJSONObject("attributes")
        val stamp = listOf(
            cameraEntity,
            attrs?.optString("frame_id", "") ?: "",
            attrs?.optString("map_id", "") ?: "",
            camera.optString("last_updated", ""),
        ).joinToString("|")
        if (stamp == cachedRawMapStamp) return cachedRawMap
        val path = "/api/camera_map_data_proxy/${URLEncoder.encode(cameraEntity, Charsets.UTF_8.name()).replace("+", "%20")}"
        return try {
            val bytes = requestBytes(config, path)
            val text = maybeGunzip(bytes).toString(Charsets.UTF_8)
            val parsed = RawMapParser.parse(JSONObject(text))
            cachedRawMapStamp = stamp
            cachedRawMap = parsed
            parsed
        } catch (e: BackendAuthException) {
            throw e
        } catch (e: BackendUnavailableException) {
            if (e.message?.contains("HTTP 404") == true) {
                cachedRawMapStamp = stamp
                cachedRawMap = null
            }
            cachedRawMap
        } catch (_: Exception) {
            cachedRawMap
        }
    }

    private fun maybeGunzip(bytes: ByteArray): ByteArray {
        if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            return GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
        }
        return bytes
    }

    private fun loadMapImage(config: BackendConfig, states: HaStates, cameraEntity: String): ImageBitmap? {
        val camera = states.objectFor(cameraEntity) ?: return cachedMapBitmap
        val stamp = camera.optString("last_updated", camera.optString("state", "")) + "|" +
            (camera.optJSONObject("attributes")?.optString("entity_picture") ?: "")
        if (stamp == cachedMapStamp) return cachedMapBitmap
        val path = "/api/camera_proxy/${URLEncoder.encode(cameraEntity, Charsets.UTF_8.name()).replace("+", "%20")}"
        return try {
            val bytes = requestBytes(config, path)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            if (bitmap != null) {
                cachedMapStamp = stamp
                cachedMapBitmap = bitmap
            }
            cachedMapBitmap
        } catch (_: Exception) {
            cachedMapBitmap
        }
    }

    override suspend fun execute(config: BackendConfig, command: BackendCommand): Result<String?> = withContext(Dispatchers.IO) {
        try {
            val vacuum = config.vacuumEntity
            val s = suffix(vacuum)
            when (command) {
                is BackendCommand.StartCleaning -> when (command.scope) {
                    CleanScope.WholeHome -> postService(config, "vacuum", "start", JSONObject().put("entity_id", vacuum))
                    CleanScope.Rooms -> {
                        if (command.roomIds.isEmpty()) return@withContext Result.failure(BackendUnavailableException("Select at least one room"))
                        postService(config, "dreame_vacuum", "vacuum_clean_segment", JSONObject()
                            .put("entity_id", vacuum)
                            .put("segments", JSONArray(command.roomIds))
                            .put("repeats", command.passes))
                    }
                    CleanScope.Zone, CleanScope.Spot -> return@withContext Result.failure(
                        BackendUnavailableException("Zone and spot clean need local map coordinates; use Whole home or Rooms in Home Assistant mode"),
                    )
                }
                BackendCommand.Pause -> postService(config, "vacuum", "pause", JSONObject().put("entity_id", vacuum))
                BackendCommand.Resume -> postService(config, "vacuum", "start", JSONObject().put("entity_id", vacuum))
                BackendCommand.Dock -> postService(config, "vacuum", "return_to_base", JSONObject().put("entity_id", vacuum))
                BackendCommand.Locate -> postService(config, "vacuum", "locate", JSONObject().put("entity_id", vacuum))
                is BackendCommand.SetCleanType -> postService(config, "select", "select_option", JSONObject()
                    .put("entity_id", "select.${s}_cleaning_mode")
                    .put("option", when (command.type) {
                        CleanType.Vacuum -> "sweeping"
                        CleanType.Mop -> "mopping"
                        CleanType.VacuumThenMop -> "sweeping_and_mopping"
                        CleanType.MopAfterSweep -> "mopping_after_sweeping"
                    }))
                is BackendCommand.SetSuction -> postService(config, "select", "select_option", JSONObject()
                    .put("entity_id", "select.${s}_suction_level")
                    .put("option", when (command.level) {
                        SuctionLevel.Quiet -> "quiet"
                        SuctionLevel.Standard -> "standard"
                        SuctionLevel.Strong -> "strong"
                        SuctionLevel.Max -> "turbo"
                    }))
                is BackendCommand.SetHumidity -> postService(config, "select", "select_option", JSONObject()
                    .put("entity_id", "select.${s}_mop_pad_humidity")
                    .put("option", when (command.level) {
                        MopHumidity.SlightlyDry -> "slightly_dry"
                        MopHumidity.Normal -> "moist"
                        MopHumidity.SlightlyWet -> "wet"
                    }))
                is BackendCommand.SetPasses -> postService(config, "dreame_vacuum", "vacuum_clean_segment", JSONObject()
                    .put("entity_id", vacuum).put("segments", JSONArray()).put("repeats", command.passes))
                is BackendCommand.SetCleanGenius -> postService(config, "select", "select_option", JSONObject()
                    .put("entity_id", "select.${s}_cleangenius")
                    .put("option", if (command.enabled) "routine_cleaning" else "off"))
                is BackendCommand.SetCarpetBoost -> postService(config, "switch", if (command.enabled) "turn_on" else "turn_off", JSONObject().put("entity_id", "switch.${s}_carpet_boost"))
                is BackendCommand.SetObstacleAvoidance -> postService(config, "switch", if (command.enabled) "turn_on" else "turn_off", JSONObject().put("entity_id", "switch.${s}_obstacle_avoidance"))
                is BackendCommand.SetEdgeCoverage -> postService(config, "switch", if (command.enabled) "turn_on" else "turn_off", JSONObject().put("entity_id", "switch.${s}_floor_direction_cleaning"))
                is BackendCommand.SetCleanOrder -> postService(config, "select", "select_option", JSONObject()
                    .put("entity_id", "select.${s}_cleaning_route")
                    .put("option", when (command.order) {
                        CleanOrder.ByRoom -> "standard"
                        CleanOrder.EdgeFirst -> "intensive"
                        CleanOrder.Efficient -> "quick"
                    }))
                is BackendCommand.SetSwitch -> {
                    val (domain, service, entity) = when (command.key) {
                        "autoDry" -> Triple("switch", if (command.enabled) "turn_on" else "turn_off", "switch.${s}_auto_drying")
                        "autoRefill" -> Triple("switch", if (command.enabled) "turn_on" else "turn_off", "switch.${s}_auto_water_refilling")
                        "detergentAdded" -> Triple("switch", if (command.enabled) "turn_on" else "turn_off", "switch.${s}_mop_washing_with_detergent")
                        "silentDry" -> Triple("switch", if (command.enabled) "turn_on" else "turn_off", "switch.${s}_silent_drying")
                        "autoWash" -> Triple("switch", if (command.enabled) "turn_on" else "turn_off", "switch.${s}_self_clean")
                        "autoEmpty" -> Triple("select", "select_option", "select.${s}_auto_empty_mode")
                        "hotWaterWash" -> Triple("select", "select_option", "select.${s}_water_temperature")
                        "dustBagDrying" -> return@withContext Result.success(null)
                        "dnd" -> Triple("switch", if (command.enabled) "turn_on" else "turn_off", "switch.${s}_dnd")
                        "childLock" -> Triple("switch", if (command.enabled) "turn_on" else "turn_off", "switch.${s}_child_lock")
                        "voiceAssistant" -> Triple("switch", if (command.enabled) "turn_on" else "turn_off", "switch.${s}_voice_assistant")
                        "resumeCleaning" -> Triple("switch", if (command.enabled) "turn_on" else "turn_off", "switch.${s}_resume_cleaning")
                        else -> return@withContext Result.failure(BackendUnavailableException("Unsupported switch ${command.key}"))
                    }
                    val body = JSONObject().put("entity_id", entity)
                    if (domain == "select") {
                        val option = when (command.key) {
                            "autoEmpty" -> if (command.enabled) "high_frequency" else "off"
                            "hotWaterWash" -> if (command.enabled) "hot" else "normal"
                            else -> ""
                        }
                        body.put("option", option)
                    }
                    postService(config, domain, service, body)
                }
                is BackendCommand.SetOption -> {
                    val (entity, option) = when (command.key) {
                        "emptyFrequency" -> "select.${s}_auto_empty_mode" to when (command.value) {
                            "Off" -> "off"; "Standard" -> "standard"; "Low frequency" -> "low_frequency"; else -> "high_frequency"
                        }
                        "mopWashFrequency" -> "select.${s}_self_clean_frequency" to when (command.value) {
                            "By time" -> "by_time"; "By room" -> "by_room"; else -> "by_area"
                        }
                        "stationMode" -> "select.${s}_washing_mode" to when (command.value) {
                            "Light" -> "light"; "Deep" -> "deep"; else -> "standard"
                        }
                        "waterTemperature" -> "select.${s}_water_temperature" to when (command.value) {
                            "Normal" -> "normal"; "Mild" -> "mild"; "Warm" -> "warm"; else -> "hot"
                        }
                        "dryingTime" -> "select.${s}_drying_time" to when (command.value) {
                            "2h" -> "2h"; "4h" -> "4h"; else -> "3h"
                        }
                        "carpetPolicy" -> "select.${s}_carpet_cleaning" to when (command.value) {
                            "Avoidance" -> "avoidance"; "Adaptation" -> "adaptation"; "Ignore" -> "ignore"; "Cross" -> "cross"; else -> "remove_mop"
                        }
                        else -> return@withContext Result.failure(BackendUnavailableException("Unsupported option ${command.key}"))
                    }
                    postService(config, "select", "select_option", JSONObject().put("entity_id", entity).put("option", option))
                }
                is BackendCommand.SetNumber -> {
                    val entity = when (command.key) {
                        "volume" -> "number.${s}_volume"
                        "wetness" -> "number.${s}_wetness_level"
                        else -> return@withContext Result.failure(BackendUnavailableException("Unsupported number ${command.key}"))
                    }
                    postService(config, "number", "set_value", JSONObject().put("entity_id", entity).put("value", command.value))
                }
                is BackendCommand.ResetConsumable -> {
                    val entity = when (command.kind) {
                        ConsumableKind.MainBrush -> "button.${s}_reset_main_brush"
                        ConsumableKind.SideBrush -> "button.${s}_reset_side_brush"
                        ConsumableKind.Filter -> "button.${s}_reset_filter"
                        ConsumableKind.Sensor -> "button.${s}_reset_sensor"
                        ConsumableKind.ScaleInhibitor -> "button.${s}_reset_scale_inhibitor"
                        ConsumableKind.Wheel -> "button.${s}_reset_wheel"
                        else -> return@withContext Result.failure(BackendUnavailableException("No live reset button for this part"))
                    }
                    postService(config, "button", "press", JSONObject().put("entity_id", entity))
                }
                is BackendCommand.StationAction -> {
                    val entity = when (command.command) {
                        StationCommand.WashMops -> "button.${s}_self_clean"
                        StationCommand.EmptyDust -> "button.${s}_start_auto_empty"
                        StationCommand.DryMops -> "button.${s}_manual_drying"
                        StationCommand.SelfClean -> "button.${s}_base_station_cleaning"
                        StationCommand.EmptyWater -> "button.${s}_empty_water_tank"
                    }
                    postService(config, "button", "press", JSONObject().put("entity_id", entity))
                }
                is BackendCommand.SetRestrictedZones -> {
                    val g = lastGeometry ?: return@withContext Result.failure(
                        BackendUnavailableException("Map geometry is not ready yet · wait for the live map to load"),
                    )
                    val walls = JSONArray()
                    command.walls.forEach { walls.put(g.wallArray(it)) }
                    val zones = JSONArray()
                    command.noGoZones.forEach { zones.put(g.rectArray(it)) }
                    val noMops = JSONArray()
                    command.noMopZones.forEach { noMops.put(g.rectArray(it)) }
                    postService(
                        config, "dreame_vacuum", "vacuum_set_restricted_zone",
                        JSONObject()
                            .put("entity_id", vacuum)
                            .put("walls", walls)
                            .put("zones", zones)
                            .put("no_mops", noMops),
                    )
                }
                is BackendCommand.SetCarpets -> {
                    val g = lastGeometry ?: return@withContext Result.failure(
                        BackendUnavailableException("Map geometry is not ready yet · wait for the live map to load"),
                    )
                    val carpets = JSONArray()
                    command.carpets.forEach { carpet ->
                        val rect = g.rectArray(carpet.rect)
                        // All carpet entries share the 7-field shape: x0,y0,x1,y1,id,ellipse,type.
                        carpets.put(
                            JSONArray()
                                .put(rect.getInt(0)).put(rect.getInt(1))
                                .put(rect.getInt(2)).put(rect.getInt(3))
                                .put(carpet.haId ?: -1)
                                .put(0)
                                .put(carpet.carpetType),
                        )
                    }
                    val deleted = JSONArray()
                    lastDeletedCarpets.forEach { deleted.put(g.rectArray(it)) }
                    postService(
                        config, "dreame_vacuum", "vacuum_set_carpet_area",
                        JSONObject()
                            .put("entity_id", vacuum)
                            .put("carpets", carpets)
                            .put("deleted_carpets", deleted),
                    )
                }
                is BackendCommand.SetFurnitures -> {
                    val g = lastGeometry ?: return@withContext Result.failure(
                        BackendUnavailableException("Map geometry is not ready yet · wait for the live map to load"),
                    )
                    val furnitures = JSONArray()
                    command.furnitures.forEach { item ->
                        val defaults = furnitureDefaults(item.kind)
                        val x = item.rawXMm ?: g.worldX(item.point.x).roundToInt()
                        val y = item.rawYMm ?: g.worldY(item.point.y).roundToInt()
                        val isNew = item.rawFurnitureId == null
                        furnitures.put(
                            JSONArray()
                                .put(item.rawFurnitureId ?: -1)
                                .put(item.rawTypeCode ?: furnitureTypeCode(item.kind))
                                .put(item.roomId.takeIf { it > 0 } ?: (g.segmentAt(item.point.x, item.point.y) ?: 0))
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
                    postService(
                        config, "dreame_vacuum", "vacuum_set_furniture",
                        JSONObject().put("entity_id", vacuum).put("furnitures", furnitures),
                    )
                }
                is BackendCommand.RenameRoom -> postService(
                    config, "dreame_vacuum", "vacuum_rename_segment",
                    JSONObject()
                        .put("entity_id", vacuum)
                        .put("segment_id", command.roomId)
                        .put("segment_name", command.name),
                )
                is BackendCommand.RenameMap -> postService(
                    config, "dreame_vacuum", "vacuum_rename_map",
                    JSONObject()
                        .put("entity_id", vacuum)
                        .put("map_id", command.mapId)
                        .put("map_name", command.name),
                )
                is BackendCommand.DeleteMap -> postService(
                    config, "dreame_vacuum", "vacuum_delete_map",
                    JSONObject().put("entity_id", vacuum).put("map_id", command.mapId),
                )
                is BackendCommand.BackupMap -> postService(
                    config, "dreame_vacuum", "vacuum_backup_map",
                    JSONObject().put("entity_id", vacuum).put("map_id", command.mapId),
                )
                is BackendCommand.SetRoomOrder -> {
                    val sequence = JSONArray()
                    command.roomIds.forEach { sequence.put(it) }
                    postService(
                        config, "dreame_vacuum", "vacuum_set_cleaning_sequence",
                        JSONObject().put("entity_id", vacuum).put("cleaning_sequence", sequence),
                    )
                }
            }
            Result.success(null)
        } catch (e: BackendAuthException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(BackendUnavailableException(e.message ?: "Network error"))
        } catch (e: Exception) {
            Result.failure(e)
        }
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

    private fun suffix(entityId: String): String = entityId.substringAfter('.', entityId)

    private fun parseStates(json: String): HaStates {
        val map = HashMap<String, JSONObject>()
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("entity_id")
            if (id.isNotEmpty()) map[id] = o
        }
        return HaStates(map)
    }

    private class HaStates(private val map: Map<String, JSONObject>) {
        fun objectFor(id: String): JSONObject? = map[id]
        fun state(id: String): String? {
            val raw = map[id]?.optString("state") ?: return null
            return raw.takeIf { it.isNotBlank() && it != "null" && it != "unavailable" && it != "unknown" }
        }
        fun attrs(id: String): JSONObject? = map[id]?.optJSONObject("attributes")
        fun isAvailable(id: String): Boolean {
            val raw = map[id]?.optString("state") ?: return false
            return raw.isNotBlank() && raw != "unavailable"
        }
        fun friendlyName(id: String): String? =
            map[id]?.optJSONObject("attributes")?.optString("friendly_name")?.takeIf { it.isNotBlank() }
    }

    private fun postService(config: BackendConfig, domain: String, service: String, body: JSONObject) {
        val entity = body.optString("entity_id")
        if (entity.isNotBlank()) {
            val states = lastStates
            if (states != null && !states.isAvailable(entity)) {
                val label = states.friendlyName(entity)
                    ?: entity.substringAfter('.').replace('_', ' ').replaceFirstChar { it.uppercase() }
                throw BackendUnavailableException("$label is unavailable in Home Assistant")
            }
        }
        request(config, "POST", "/api/services/$domain/$service", body.toString().toByteArray())
    }

    private fun request(config: BackendConfig, method: String, path: String, body: ByteArray? = null): String {
        val conn = open(config, path, method, body)
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code == 401 || code == 403) throw BackendAuthException("Home Assistant rejected the token")
            if (code !in 200..299) throw BackendUnavailableException("Home Assistant HTTP $code: ${text.take(160)}")
            return text
        } finally {
            conn.disconnect()
        }
    }

    private fun requestBytes(config: BackendConfig, path: String): ByteArray {
        val conn = open(config, path, "GET", null)
        try {
            val code = conn.responseCode
            if (code == 401 || code == 403) throw BackendAuthException("Home Assistant rejected the token")
            if (code !in 200..299) throw BackendUnavailableException("Home Assistant HTTP $code")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    private fun open(config: BackendConfig, path: String, method: String, body: ByteArray?): HttpURLConnection {
        val base = config.baseUrl.trim().trimEnd('/')
        if (base.isBlank()) throw BackendUnavailableException("Set a Home Assistant URL first")
        if (config.token.isBlank()) throw BackendAuthException("Paste a Home Assistant long-lived token")
        val conn = URL(base + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 5000
        conn.readTimeout = 8000
        conn.setRequestProperty("Authorization", "Bearer ${config.token.trim()}")
        conn.setRequestProperty("Accept", "application/json")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body) }
        }
        return conn
    }
}
