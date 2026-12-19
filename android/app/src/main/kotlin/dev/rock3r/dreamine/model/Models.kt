package dev.rock3r.dreamine.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap

/** Normalized 0..1 point on the floor plan. */
@Immutable
data class MapPoint(val x: Float, val y: Float)

@Immutable
data class MapRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val center: MapPoint get() = MapPoint((left + right) / 2f, (top + bottom) / 2f)
}

enum class RoomKind(val label: String) {
    LivingRoom("Living room"),
    Kitchen("Kitchen"),
    Dining("Dining"),
    Bedroom("Bedroom"),
    Bathroom("Bathroom"),
    Office("Office"),
    Hallway("Hallway"),
    Balcony("Balcony"),
    Loft("Loft"),
    Studio("Studio"),
    Other("Room"),
}

@Immutable
data class Room(
    val id: Int,
    val name: String,
    val kind: RoomKind,
    val polygon: List<MapPoint>,
    val areaSqM: Float,
    val floorMaterial: String = "Wood",
    val cleanOrder: Int = 0,
    /** Optional visual centre derived from the real room floor cells instead of its bounding box. */
    val labelPosition: MapPoint? = null,
)
@Immutable
data class NoGoZone(val id: Int, val rect: MapRect, val label: String = "No-go zone")

@Immutable
data class WallSegment(val id: Int, val start: MapPoint, val end: MapPoint)

@Immutable
data class CarpetZone(
    val id: Int,
    val rect: MapRect,
    val label: String = "Carpet",
    /** Existing Home Assistant carpet id, preserved when writing the carpet list back. */
    val haId: Int? = null,
    val carpetType: Int = 7,
)

@Immutable
data class NoMopZone(val id: Int, val rect: MapRect, val label: String = "No-mop zone")

enum class FurnitureKind(val label: String) {
    Sofa("Sofa"), Table("Table"), Bed("Bed"), Desk("Desk"), Chair("Chair"), Plant("Plant"), Cabinet("Cabinet"), Tv("TV"),
}

@Immutable
data class FurnitureItem(
    val id: Int,
    val point: MapPoint,
    val kind: FurnitureKind,
    val label: String,
    // Raw Home Assistant / robot furniture metadata, used to write complete edits back.
    val rawFurnitureId: Int? = null,
    val rawTypeCode: Int? = null,
    val widthMm: Int = 0,
    val heightMm: Int = 0,
    val angleDeg: Float = 0f,
    val scale: Float = 1f,
    val roomId: Int = 0,
    val editType: Int = 0,
    val modified: Int = 0,
    val rawXMm: Int? = null,
    val rawYMm: Int? = null,
)

/** A horizontal run of grid cells (x from [x], length [count]) at row [y], rows counted from the map bottom. */
@Immutable
data class MapRun(val x: Int, val y: Int, val count: Int)

/**
 * Raw robot map geometry in the robot's 50 mm grid, normalised for on-device rendering.
 * Pixel runs are kept in grid coordinates so the UI can draw our own vector floor plan instead
 * of relying on a Home Assistant rendered camera bitmap.
 */
@Immutable
data class MapGeometry(
    val gridWidth: Int,
    val gridHeight: Int,
    val gridOriginX: Float,
    val gridOriginY: Float,
    val gridSizeMm: Float,
    val floorRuns: Map<Int, List<MapRun>>,
    val wallRuns: List<MapRun> = emptyList(),
    val carpetRuns: List<MapRun> = emptyList(),
    val walls: List<WallSegment> = emptyList(),
    val roomCentroids: Map<Int, MapPoint> = emptyMap(),
) {
    /** Converts robot-local millimetres to normalised map coordinates (0,0 top-left, 1,1 bottom-right). */
    fun worldToNormalized(xMm: Float, yMm: Float): MapPoint {
        val spanX = (gridWidth * gridSizeMm).coerceAtLeast(1f)
        val spanY = (gridHeight * gridSizeMm).coerceAtLeast(1f)
        return MapPoint(
            ((xMm - gridOriginX) / spanX).coerceIn(0f, 1f),
            (1f - (yMm - gridOriginY) / spanY).coerceIn(0f, 1f),
        )
    }

    /** Exact segment hit test against the floor-cell grid. Returns null outside rooms. */
    fun segmentAt(xNorm: Float, yNorm: Float): Int? {
        val col = (xNorm * gridWidth).toInt().coerceIn(0, gridWidth - 1)
        val row = ((1f - yNorm) * gridHeight).toInt().coerceIn(0, gridHeight - 1)
        floorRuns.forEach { (id, runs) ->
            for (run in runs) {
                if (run.y == row && col >= run.x && col < run.x + run.count) return id
            }
        }
        return null
    }
}

@Immutable
data class SavedMap(
    val id: Int,
    val name: String,
    val floorName: String,
    val rooms: List<Room>,
    val noGoZones: List<NoGoZone> = emptyList(),
    val walls: List<WallSegment> = emptyList(),
    val carpets: List<CarpetZone> = emptyList(),
    val noMopZones: List<NoMopZone> = emptyList(),
    val furniture: List<FurnitureItem> = emptyList(),
    val robotPosition: MapPoint = MapPoint(0.5f, 0.5f),
    val robotHeadingDeg: Float = 0f,
    val path: List<MapPoint> = emptyList(),
    val dockPosition: MapPoint = MapPoint(0.5f, 0.9f),
    val updatedLabel: String = "Today",
    val geometry: MapGeometry? = null,
)

enum class CleanType(val label: String, val description: String) {
    Vacuum("Vacuum", "Dry pick-up only"),
    Mop("Mop", "Wet mopping only"),
    VacuumThenMop("Vacuum & mop", "Vacuum and mop together"),
    MopAfterSweep("Vacuum, then mop", "Vacuum first, then mop"),
}

enum class CleanScope(val label: String, val description: String) {
    WholeHome("Entire floor", "All rooms on this floor"),
    Rooms("Rooms", "Choose rooms to clean"),
    Zone("Zone", "Draw a custom rectangle on the map"),
    Spot("Spot", "Clean around a selected point"),
}

enum class SuctionLevel(val label: String) { Quiet("Quiet"), Standard("Standard"), Strong("Strong"), Max("Max") }
enum class WaterLevel(val label: String) { Low("Low"), Medium("Medium"), High("High") }
enum class MopHumidity(val label: String) { SlightlyDry("Slightly dry"), Normal("Normal"), SlightlyWet("Slightly wet") }
enum class CleanOrder(val label: String) { ByRoom("Room by room"), EdgeFirst("Edges first"), Efficient("Efficient") }

enum class RobotActivity(val label: String) {
    Docked("Ready on dock"),
    Cleaning("Cleaning"),
    Returning("Returning to dock"),
    Paused("Paused"),
    Charging("Charging"),
    Error("Needs attention"),
}

@Immutable
data class RobotStatus(
    val name: String = "X50 Ultra Complete",
    val activity: RobotActivity = RobotActivity.Docked,
    val batteryPercent: Int = 86,
    val isCharging: Boolean = true,
    val progress: Float = 0f,
    val areaCleanedSqM: Float = 0f,
    val areaTotalSqM: Float = 86f,
    val elapsedMinutes: Int = 0,
    val currentRoom: String = "Living Room",
    val stationBusyLabel: String? = "Washing mops · 12 min left",
    val stationProgress: Float = 0.55f,
    val lastCleanLabel: String = "Today, 09:12 · 78 m² · 41 min",
    val nextScheduleLabel: String = "Tomorrow, 08:30 · Whole home",
    val faultMessage: String? = null,
) {
    val dockCycleActive: Boolean
        get() = stationBusyLabel != null && (activity == RobotActivity.Docked || activity == RobotActivity.Charging)
}

@Immutable
data class DockSettings(
    val autoEmpty: Boolean = true,
    val autoWash: Boolean = true,
    val autoDry: Boolean = true,
    val dustBagDrying: Boolean = true,
    val autoRefill: Boolean = true,
    val detergentAdded: Boolean = true,
    val hotWaterWash: Boolean = true,
    val waterTemperatureC: Int = 60,
    val dryMinutes: Int = 120,
    val emptyFrequency: String = "High frequency",
    val mopWashFrequency: String = "By area",
    val stationMode: String = "Standard",
    val silentDry: Boolean = false,
    val cleanWaterTank: String = "Installed",
    val dirtyWaterTank: String = "Installed",
    val dustBag: String = "Installed",
    val detergent: String = "Installed",
    val mopWashLevel: String? = null,
    val selfCleanAreaSqm: Int? = null,
)

@Immutable
data class CleaningHistoryEntry(
    val id: Int,
    val dateLabel: String,
    val areaSqM: Float,
    val durationMinutes: Int,
    val mode: String,
    val status: String = "Completed",
)

@Immutable
data class Consumable(
    val id: Int,
    val name: String,
    val remainingPercent: Int,
    val detail: String,
    val kind: ConsumableKind,
) {
    val isLow: Boolean get() = remainingPercent <= 35
}

enum class ConsumableKind { MainBrush, SideBrush, Filter, Sensor, Wheel, ScaleInhibitor, MopPad, DustBag, DirtyWaterTank, CleanWaterTank, Detergent, SilverIon, DustBagDrying }

@Immutable
data class OtaState(
    val currentVersion: String = "1.0.0",
    val latestVersion: String = "1.0.0",
    val hasUpdate: Boolean = false,
    val hasChecked: Boolean = false,
    val checking: Boolean = false,
    val lastCheckedLabel: String = "Never",
    val changelog: String = "Run a check to load release notes",
    val firmwareType: String = "PLATFORM",
    val cachedImageVersion: String? = null,
    val sidecarStatus: String = "Watcher ready · no newer firmware cached",
    val note: String = "Metadata checked through the local OTA sidecar. Image downloads stay local once a new release appears.",
)

@Immutable
data class WifiNetwork(
    val ssid: String,
    val rssiDbm: Int,
    val band: String,
    val channel: String = "36",
    val connected: Boolean = false,
    val secured: Boolean = true,
)

@Immutable
data class WifiSample(val x: Float, val y: Float, val strength: Float)

@Immutable
data class WifiInfo(
    val connectedSsid: String = "Home Wi-Fi",
    val rssiDbm: Int = -48,
    val ipAddress: String = "192.0.2.10",
    val mac: String = "02:00:00:00:00:01",
    val band: String = "5 GHz · ch 36",
    val channel: String = "36",
    val linkQualityPercent: Int = 92,
    val savedNetworks: List<WifiNetwork> = emptyList(),
    val signalSamples: List<WifiSample> = emptyList(),
    val recommendation: String = "Signal is strong. The dock is close to the access point.",
)

@Immutable
data class MatterState(
    val available: Boolean = true,
    val paired: Boolean = true,
    val bridgeName: String = "Home Assistant · Dreamine bridge",
    val pairingCode: String = "2847-193-6205",
    val version: String = "Matter 1.4 · Bridge",
    val note: String = "Robot actions are exposed through the local Matter bridge. Regenerate the pairing code to add another controller.",
)

@Immutable
data class DeviceInfo(
    val name: String = "X50 Ultra Complete",
    val model: String = "dreame.vacuum.r2538z",
    val firmware: String = "1.0.0",
    val hardware: String = "Linux · ARM64",
    val did: String = "Demo device",
    val serialMasked: String = "Demo serial",
    val mac: String = "02:00:00:00:00:01",
    val ip: String = "192.0.2.10",
    val localBrokerHost: String = "mova.local",
    val localBrokerPort: Int = 13267,
    val mqttPort: Int = 19973,
    val connectionLabel: String = "Demo data · no live connection",
    val region: String = "—",
)

@Immutable
data class ScheduleItem(val id: Int, val time: String, val days: String, val summary: String, val enabled: Boolean)

@Immutable
data class MapBackup(val id: Int, val mapName: String, val savedLabel: String, val snapshot: SavedMap)

enum class MapEditTool(val label: String) {
    None("View"),
    NoGoZone("No-go"),
    Wall("Wall"),
    Carpet("Carpet"),
    NoMopZone("No-mop"),
    Furniture("Furniture"),
    Zone("Zone clean"),
    Spot("Spot clean"),
}

enum class BackendMode(val label: String) { Demo("Demo"), HomeAssistant("Home Assistant") }

@Immutable
data class BackendConfig(
    val mode: BackendMode = BackendMode.Demo,
    val baseUrl: String = "http://homeassistant.local:8123",
    val token: String = "",
    val vacuumEntity: String = "vacuum.robot_vacuum",
    val cameraEntity: String = "camera.robot_map",
)

sealed interface ConnectionState {
    data object Demo : ConnectionState
    data object Connecting : ConnectionState
    data object Connected : ConnectionState
    data object Reconnecting : ConnectionState
    data object AuthFailed : ConnectionState
    data class Error(val message: String) : ConnectionState
}

enum class StationCommand { WashMops, EmptyDust, DryMops, SelfClean, EmptyWater }


@Immutable
data class DreamineUiState(
    val robot: RobotStatus = RobotStatus(),
    val maps: List<SavedMap> = emptyList(),
    val currentMapId: Int = 1,
    val selectedRoomIds: Set<Int> = emptySet(),
    val cleanType: CleanType = CleanType.VacuumThenMop,
    /** False when Home Assistant exposes the robot's cleaning mode as a read-only attribute. */
    val cleanTypeEditable: Boolean = true,
    val cleanScope: CleanScope = CleanScope.WholeHome,
    val suction: SuctionLevel = SuctionLevel.Strong,
    val waterLevel: WaterLevel = WaterLevel.Medium,
    val mopHumidity: MopHumidity = MopHumidity.Normal,
    val passes: Int = 1,
    val cleanGenius: Boolean = true,
    val edgeCoverage: Boolean = true,
    val carpetBoost: Boolean = true,
    val obstacleAvoidance: Boolean = true,
    val cleanOrder: CleanOrder = CleanOrder.ByRoom,
    val dndEnabled: Boolean = false,
    val dndStart: String = "22:00",
    val dndEnd: String = "07:00",
    val childLock: Boolean = false,
    val voiceAssistant: Boolean = false,
    val volume: Int = 90,
    val resumeCleaning: Boolean = true,
    val carpetPolicy: String = "Remove mop",
    val selectedFurnitureKind: FurnitureKind = FurnitureKind.Sofa,
    val dock: DockSettings = DockSettings(),
    val consumables: List<Consumable> = emptyList(),
    val ota: OtaState = OtaState(),
    val wifi: WifiInfo = WifiInfo(),
    val matter: MatterState = MatterState(),
    val deviceInfo: DeviceInfo = DeviceInfo(),
    val schedules: List<ScheduleItem> = emptyList(),
    val history: List<CleaningHistoryEntry> = emptyList(),
    val findRobotActive: Boolean = false,
    val mapEditTool: MapEditTool = MapEditTool.None,
    val backups: List<MapBackup> = emptyList(),
    val cleanZone: MapRect? = null,
    val cleanSpot: MapPoint? = null,
    val canUndoMapEdit: Boolean = false,
    val demoMode: Boolean = true,
    val capabilities: RobotCapabilities = RobotCapabilities.Demo,
    val connection: ConnectionState = ConnectionState.Demo,
    val backendConfig: BackendConfig = BackendConfig(),
    val mapImage: ImageBitmap? = null,
    val snackbarMessage: String? = null,
    val notification: AppNotification? = null,
) {
    val currentMap: SavedMap get() = maps.firstOrNull { it.id == currentMapId } ?: maps.firstOrNull() ?: DemoData.groundFloor
    val selectedRooms: List<Room> get() = currentMap.rooms.filter { it.id in selectedRoomIds }
    val isLive: Boolean get() = !demoMode

    /** Action label always names the target so the user can predict what will launch. */
    val cleanActionLabel: String
        get() = when (cleanScope) {
            CleanScope.WholeHome -> "Clean entire floor"
            CleanScope.Rooms -> when {
                selectedRoomIds.isEmpty() -> "Choose rooms"
                selectedRoomIds.size == 1 -> "Clean 1 room"
                else -> "Clean ${selectedRoomIds.size} rooms"
            }
            CleanScope.Zone -> "Clean zone"
            CleanScope.Spot -> "Clean spot"
        }

    /** True when the active scope has a concrete target, so Start can run immediately. */
    val cleanTargetReady: Boolean
        get() = when (cleanScope) {
            CleanScope.WholeHome -> true
            CleanScope.Rooms -> selectedRoomIds.isNotEmpty()
            CleanScope.Zone -> cleanZone != null
            CleanScope.Spot -> cleanSpot != null
        }

    /** One-line summary of the selected cleaning target for hero/summary cards. */
    val cleanTargetSummary: String
        get() = when (cleanScope) {
            CleanScope.WholeHome -> "${currentMap.name} · ${currentMap.rooms.size} rooms"
            CleanScope.Rooms -> if (selectedRoomIds.isEmpty()) "No rooms selected" else selectedRooms.joinToString(", ", limit = 2) { it.name }
            CleanScope.Zone -> if (cleanZone == null) "No zone drawn" else "Zone selected"
            CleanScope.Spot -> if (cleanSpot == null) "No spot placed" else "Spot selected"
        }

    /** Label for the primary action: starts cleaning when ready, otherwise sends the user to draw/choose the target. */
    val cleanTargetActionLabel: String
        get() = when {
            cleanTargetReady -> cleanActionLabel
            cleanScope == CleanScope.Rooms -> "Choose rooms"
            cleanScope == CleanScope.Zone -> "Draw zone"
            cleanScope == CleanScope.Spot -> "Place spot"
            else -> cleanActionLabel
        }
}

@Immutable
data class AppNotification(val id: Long, val message: String)
