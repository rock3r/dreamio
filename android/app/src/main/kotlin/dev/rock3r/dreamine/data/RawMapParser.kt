package dev.rock3r.dreamine.data

import dev.rock3r.dreamine.model.MapGeometry
import dev.rock3r.dreamine.model.MapPoint
import dev.rock3r.dreamine.model.MapRect
import dev.rock3r.dreamine.model.MapRun
import dev.rock3r.dreamine.model.WallSegment
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class RawCarpet(val rect: MapRect, val haId: Int? = null, val carpetType: Int = 7)

data class RawFurniture(
    val xMm: Int,
    val yMm: Int,
    val widthMm: Int,
    val heightMm: Int,
    val typeCode: Int,
    val editType: Int,
    val angleDeg: Float,
    val scale: Float,
    val segmentId: Int,
    val furnitureId: Int,
)

/** Raw map inside the robot's grid frame, parsed from Home Assistant's camera_map_data_proxy payload. */
data class ParsedRawMap(
    val geometry: MapGeometry,
    val robotPosition: MapPoint?,
    val dockPosition: MapPoint?,
    val robotHeadingDeg: Float,
    val dockHeadingDeg: Float,
    val roomAreasSqM: Map<Int, Float>,
    val roomBounds: Map<Int, MapRect>,
    val segmentOrder: Map<Int, Int>,
    val carpets: List<RawCarpet> = emptyList(),
    val deletedCarpets: List<MapRect> = emptyList(),
    val furnitures: List<RawFurniture> = emptyList(),
)

/**
 * Parses the raw Dreame map payload into normalised geometry. This keeps map rendering in Dreamine's
 * own Compose canvas instead of depending on a camera bitmap rendered by Home Assistant.
 */
object RawMapParser {
    private data class CellStats(
        var cells: Int = 0,
        var sumX: Float = 0f,
        var sumY: Float = 0f,
        var minX: Int = Int.MAX_VALUE,
        var maxX: Int = Int.MIN_VALUE,
        var minY: Int = Int.MAX_VALUE,
        var maxY: Int = Int.MIN_VALUE,
    )

    fun parse(json: JSONObject): ParsedRawMap? {
        if (json.optBoolean("empty_map", false)) return null
        val size = json.optJSONArray("size") ?: return null
        if (size.length() < 6) return null
        val left = size.optDouble(0, Double.NaN).toFloat()
        val top = size.optDouble(1, Double.NaN).toFloat()
        val gridWidth = size.optInt(4, 0)
        val gridHeight = size.optInt(5, 0)
        val gridSize = size.optDouble(6, 50.0).toFloat()
        if (!left.isFinite() || !top.isFinite() || !gridSize.isFinite() || gridSize <= 0f) return null
        if (gridWidth !in 1..2048 || gridHeight !in 1..2048) return null

        val spanX = gridWidth * gridSize
        val spanY = gridHeight * gridSize
        fun nx(x: Float): Float = ((x - left) / spanX).coerceIn(0f, 1f)
        fun ny(y: Float): Float = (1f - (y - top) / spanY).coerceIn(0f, 1f)
        fun point(x: Float, y: Float): MapPoint = MapPoint(nx(x), ny(y))
        fun rect(x0: Float, y0: Float, x1: Float, y1: Float): MapRect {
            val a = point(x0, y0)
            val b = point(x1, y1)
            return MapRect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
        }

        val segmentIds = mutableSetOf<Int>()
        val segmentOrder = mutableMapOf<Int, Int>()
        val segmentBounds = mutableMapOf<Int, MapRect>()
        json.optJSONArray("segments")?.let { arr ->
            for (i in 0 until arr.length()) {
                val s = arr.optJSONArray(i) ?: continue
                val id = s.optInt(0, -1)
                if (id <= 0) continue
                segmentIds += id
                segmentOrder[id] = s.optInt(12, id)
                val bounds = s.optJSONArray(20)
                if (bounds != null && bounds.length() >= 4) {
                    val r = rect(
                        bounds.optDouble(0, 0.0).toFloat(),
                        bounds.optDouble(1, 0.0).toFloat(),
                        bounds.optDouble(2, 0.0).toFloat(),
                        bounds.optDouble(3, 0.0).toFloat(),
                    )
                    if (r.width > 0f && r.height > 0f) segmentBounds[id] = r
                }
            }
        }

        fun segmentIdForKey(key: Int): Int? {
            if (key in segmentIds) return key
            if (key in 101..199 && (key - 100) in segmentIds) return key - 100
            if (key in 201..231 && (key - 200) in segmentIds) return key - 200
            if (key in 1..99) return key
            return null
        }

        val floorRuns = mutableMapOf<Int, MutableList<MapRun>>()
        val wallRuns = mutableListOf<MapRun>()
        val carpetRuns = mutableListOf<MapRun>()
        val stats = mutableMapOf<Int, CellStats>()
        json.optJSONObject("data")?.let { data ->
            val keys = data.keys()
            while (keys.hasNext()) {
                val keyText = keys.next()
                val key = keyText.toIntOrNull() ?: continue
                val arr = data.optJSONArray(keyText) ?: continue
                val runs = mutableListOf<MapRun>()
                var i = 0
                while (i + 2 < arr.length()) {
                    val x = arr.optInt(i, 0)
                    val y = arr.optInt(i + 1, 0)
                    val count = arr.optInt(i + 2, 0)
                    i += 3
                    if (x < 0 || x >= gridWidth || y < 0 || y >= gridHeight || count <= 0) continue
                    runs += MapRun(x, y, min(count, gridWidth - x))
                }
                if (runs.isEmpty()) continue
                when {
                    key == 512 -> carpetRuns += runs
                    key == 255 || key == 251 -> wallRuns += runs
                    else -> {
                        val segmentId = segmentIdForKey(key) ?: continue
                        floorRuns.getOrPut(segmentId) { mutableListOf() } += runs
                        val st = stats.getOrPut(segmentId) { CellStats() }
                        runs.forEach { run ->
                            st.cells += run.count
                            st.sumX += (run.x + run.count / 2f) * run.count
                            st.sumY += (run.y + 0.5f) * run.count
                            st.minX = min(st.minX, run.x)
                            st.maxX = max(st.maxX, run.x + run.count - 1)
                            st.minY = min(st.minY, run.y)
                            st.maxY = max(st.maxY, run.y)
                        }
                    }
                }
            }
        }
        if (floorRuns.isEmpty() && wallRuns.isEmpty()) return null

        val centroids = mutableMapOf<Int, MapPoint>()
        val roomBounds = segmentBounds.toMutableMap()
        val roomAreas = mutableMapOf<Int, Float>()
        stats.forEach { (id, st) ->
            if (st.cells <= 0) return@forEach
            centroids[id] = MapPoint(
                (st.sumX / st.cells / gridWidth).coerceIn(0f, 1f),
                (1f - st.sumY / st.cells / gridHeight).coerceIn(0f, 1f),
            )
            val bounds = MapRect(
                (st.minX.toFloat() / gridWidth).coerceIn(0f, 1f),
                (1f - (st.maxY + 1).toFloat() / gridHeight).coerceIn(0f, 1f),
                ((st.maxX + 1).toFloat() / gridWidth).coerceIn(0f, 1f),
                (1f - st.minY.toFloat() / gridHeight).coerceIn(0f, 1f),
            )
            if (bounds.width > 0f && bounds.height > 0f) roomBounds[id] = bounds
            roomAreas[id] = st.cells * gridSize * gridSize / 1_000_000f
        }
        segmentBounds.forEach { (id, b) ->
            if (id !in roomAreas && b.width > 0f && b.height > 0f) {
                roomAreas[id] = b.width * spanX * b.height * spanY / 1_000_000f
            }
        }

        val walls = mutableListOf<WallSegment>()
        val seenWalls = mutableSetOf<String>()
        var wallId = 1
        fun addWall(x0: Float, y0: Float, x1: Float, y1: Float) {
            val dx = x1 - x0
            val dy = y1 - y0
            if (dx * dx + dy * dy < 1f) return
            val a = point(x0, y0)
            val b = point(x1, y1)
            val first = "${(a.x * 10_000).toInt()},${(a.y * 10_000).toInt()}"
            val second = "${(b.x * 10_000).toInt()},${(b.y * 10_000).toInt()}"
            val key = if (first <= second) "$first|$second" else "$second|$first"
            if (!seenWalls.add(key)) return
            walls += WallSegment(wallId++, a, b)
        }
        json.optJSONObject("walls")?.let { wallObjects ->
            val keys = wallObjects.keys()
            while (keys.hasNext()) {
                val arr = wallObjects.optJSONArray(keys.next()) ?: continue
                for (i in 0 until arr.length()) {
                    val w = arr.optJSONArray(i) ?: continue
                    if (w.length() < 4) continue
                    addWall(
                        w.optDouble(0, 0.0).toFloat(),
                        w.optDouble(1, 0.0).toFloat(),
                        w.optDouble(2, 0.0).toFloat(),
                        w.optDouble(3, 0.0).toFloat(),
                    )
                }
            }
        }

        fun parsePose(arr: JSONArray?): Pair<MapPoint, Float>? {
            if (arr == null || arr.length() < 2) return null
            val x = arr.optDouble(0, Double.NaN).toFloat()
            val y = arr.optDouble(1, Double.NaN).toFloat()
            if (!x.isFinite() || !y.isFinite()) return null
            val heading = if (arr.length() > 2) arr.optDouble(2, 0.0).toFloat().takeIf { it.isFinite() } ?: 0f else 0f
            return point(x, y) to heading
        }
        fun polygonBounds(arr: JSONArray): MapRect? {
            val xs = mutableListOf<Float>()
            val ys = mutableListOf<Float>()
            var i = 0
            while (i + 1 < arr.length() && xs.size < 4) {
                val x = arr.optDouble(i, Double.NaN).toFloat()
                val y = arr.optDouble(i + 1, Double.NaN).toFloat()
                if (x.isFinite() && y.isFinite()) {
                    xs += x
                    ys += y
                }
                i += 2
            }
            if (xs.isEmpty() || ys.isEmpty()) return null
            return rect(xs.min(), ys.min(), xs.max(), ys.max())
        }
        val parsedCarpets = mutableListOf<RawCarpet>()
        json.optJSONArray("carpets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONArray(i) ?: continue
                val r = polygonBounds(item) ?: continue
                val haId = item.optInt(8, -1).takeIf { it >= 0 }
                val type = item.optInt(12, 7)
                parsedCarpets += RawCarpet(r, haId, type)
            }
        }
        val parsedDeletedCarpets = mutableListOf<MapRect>()
        json.optJSONArray("deleted_carpets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONArray(i) ?: continue
                polygonBounds(item)?.let { parsedDeletedCarpets += it }
            }
        }
        val parsedFurnitures = mutableListOf<RawFurniture>()
        json.optJSONArray("furnitures")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONArray(i) ?: continue
                if (item.length() < 10) continue
                val x = item.optDouble(0, Double.NaN).toFloat()
                val y = item.optDouble(1, Double.NaN).toFloat()
                if (!x.isFinite() || !y.isFinite()) continue
                val width = item.optInt(2, 0)
                val height = item.optInt(3, 0)
                if (width <= 0 || height <= 0) continue
                parsedFurnitures += RawFurniture(
                    xMm = x.roundToInt(),
                    yMm = y.roundToInt(),
                    widthMm = width,
                    heightMm = height,
                    typeCode = item.optInt(4, 0),
                    editType = item.optInt(5, 0),
                    angleDeg = item.optDouble(6, 0.0).toFloat().takeIf { it.isFinite() } ?: 0f,
                    scale = item.optDouble(7, 1.0).toFloat().takeIf { it.isFinite() } ?: 1f,
                    segmentId = item.optInt(8, 0),
                    furnitureId = item.optInt(9, 0),
                )
            }
        }

        val robotPose = parsePose(json.optJSONArray("robot_position"))
        val dockPose = parsePose(json.optJSONArray("charger_position"))

        val geometry = MapGeometry(
            gridWidth = gridWidth,
            gridHeight = gridHeight,
            gridOriginX = left,
            gridOriginY = top,
            gridSizeMm = gridSize,
            floorRuns = floorRuns.mapValues { it.value.toList() },
            wallRuns = wallRuns,
            carpetRuns = carpetRuns,
            walls = walls,
            roomCentroids = centroids,
        )
        return ParsedRawMap(
            geometry = geometry,
            robotPosition = robotPose?.first,
            dockPosition = dockPose?.first,
            robotHeadingDeg = robotPose?.second ?: 0f,
            dockHeadingDeg = dockPose?.second ?: 0f,
            roomAreasSqM = roomAreas,
            roomBounds = roomBounds,
            segmentOrder = segmentOrder,
            carpets = parsedCarpets,
            deletedCarpets = parsedDeletedCarpets,
            furnitures = parsedFurnitures,
        )
    }
}
