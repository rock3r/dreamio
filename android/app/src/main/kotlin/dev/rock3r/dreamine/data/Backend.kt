package dev.rock3r.dreamine.data

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import dev.rock3r.dreamine.model.BackendConfig
import dev.rock3r.dreamine.model.BackendMode
import dev.rock3r.dreamine.model.CleanOrder
import dev.rock3r.dreamine.model.CleanScope
import dev.rock3r.dreamine.model.CarpetZone
import dev.rock3r.dreamine.model.CleanType
import dev.rock3r.dreamine.model.CleaningHistoryEntry
import dev.rock3r.dreamine.model.FurnitureItem
import dev.rock3r.dreamine.model.WallSegment
import dev.rock3r.dreamine.model.Consumable
import dev.rock3r.dreamine.model.ConsumableKind
import dev.rock3r.dreamine.model.DeviceInfo
import dev.rock3r.dreamine.model.DockSettings
import dev.rock3r.dreamine.model.MapPoint
import dev.rock3r.dreamine.model.MapRect
import dev.rock3r.dreamine.model.MopHumidity
import dev.rock3r.dreamine.model.OtaState
import dev.rock3r.dreamine.model.RobotCapabilities
import dev.rock3r.dreamine.model.RobotStatus
import dev.rock3r.dreamine.model.SavedMap
import dev.rock3r.dreamine.model.ScheduleItem
import dev.rock3r.dreamine.model.StationCommand
import dev.rock3r.dreamine.model.SuctionLevel

/** Snapshot returned by a live backend. Null fields mean "not reported, keep current UI value". */
data class BackendSnapshot(
    val robot: RobotStatus? = null,
    val consumables: List<Consumable>? = null,
    val dock: DockSettings? = null,
    val cleanType: CleanType? = null,
    val cleanTypeEditable: Boolean? = null,
    val suction: SuctionLevel? = null,
    val mopHumidity: MopHumidity? = null,
    val passes: Int? = null,
    val cleanGenius: Boolean? = null,
    val edgeCoverage: Boolean? = null,
    val carpetBoost: Boolean? = null,
    val obstacleAvoidance: Boolean? = null,
    val cleanOrder: CleanOrder? = null,
    val dndEnabled: Boolean? = null,
    val dndStart: String? = null,
    val dndEnd: String? = null,
    val childLock: Boolean? = null,
    val voiceAssistant: Boolean? = null,
    val volume: Int? = null,
    val resumeCleaning: Boolean? = null,
    val carpetPolicy: String? = null,
    val schedules: List<ScheduleItem>? = null,
    val history: List<CleaningHistoryEntry>? = null,
    val ota: OtaState? = null,
    val deviceInfo: DeviceInfo? = null,
    val map: SavedMap? = null,
    val mapImage: ImageBitmap? = null,
    val capabilities: RobotCapabilities? = null,
)

interface DreamineBackend {
    suspend fun testConnection(config: BackendConfig)
    suspend fun fetchSnapshot(config: BackendConfig): BackendSnapshot
    suspend fun execute(config: BackendConfig, command: BackendCommand): Result<String?>
}

class BackendAuthException(message: String) : Exception(message)
class BackendUnavailableException(message: String) : Exception(message)

sealed interface BackendCommand {
    data class StartCleaning(
        val scope: CleanScope,
        val roomIds: List<Int>,
        val zone: MapRect?,
        val spot: MapPoint?,
        val cleanType: CleanType,
        val passes: Int,
    ) : BackendCommand
    data object Pause : BackendCommand
    data object Resume : BackendCommand
    data object Dock : BackendCommand
    data object Locate : BackendCommand
    data class SetCleanType(val type: CleanType) : BackendCommand
    data class SetSuction(val level: SuctionLevel) : BackendCommand
    data class SetHumidity(val level: MopHumidity) : BackendCommand
    data class SetCleanGenius(val enabled: Boolean) : BackendCommand
    data class SetEdgeCoverage(val enabled: Boolean) : BackendCommand
    data class SetCarpetBoost(val enabled: Boolean) : BackendCommand
    data class SetObstacleAvoidance(val enabled: Boolean) : BackendCommand
    data class SetCleanOrder(val order: CleanOrder) : BackendCommand
    data class SetDndTimes(val start: String, val end: String) : BackendCommand
    data class SetSwitch(val key: String, val enabled: Boolean) : BackendCommand
    data class SetOption(val key: String, val value: String) : BackendCommand
    data class SetNumber(val key: String, val value: Float) : BackendCommand
    data class ResetConsumable(val kind: ConsumableKind, val id: Int) : BackendCommand
    data class StationAction(val command: StationCommand) : BackendCommand

    // Map edits are sent as complete replacement lists, matching the dreame_vacuum HA services.
    data class SetRestrictedZones(
        val noGoZones: List<MapRect>,
        val noMopZones: List<MapRect>,
        val walls: List<WallSegment>,
    ) : BackendCommand
    data class SetCarpets(val carpets: List<CarpetZone>) : BackendCommand
    data class SetFurnitures(val furnitures: List<FurnitureItem>) : BackendCommand
    data class RenameRoom(val roomId: Int, val name: String) : BackendCommand
    data class RenameMap(val mapId: Int, val name: String) : BackendCommand
    data class DeleteMap(val mapId: Int) : BackendCommand
    data class BackupMap(val mapId: Int) : BackendCommand
    data class SetRoomOrder(val roomIds: List<Int>) : BackendCommand
}

interface ConnectionStore {
    fun load(): BackendConfig
    fun save(config: BackendConfig)
}

class InMemoryConnectionStore(private var config: BackendConfig = BackendConfig()) : ConnectionStore {
    override fun load(): BackendConfig = config
    override fun save(config: BackendConfig) { this.config = config }
}

class SharedPreferencesConnectionStore(context: Context) : ConnectionStore {
    private val prefs = context.getSharedPreferences("dreamine_connection", Context.MODE_PRIVATE)
    override fun load(): BackendConfig = BackendConfig(
        mode = runCatching { BackendMode.valueOf(prefs.getString("mode", BackendMode.Demo.name)!!) }.getOrDefault(BackendMode.Demo),
        baseUrl = prefs.getString("baseUrl", "http://homeassistant.local:8123") ?: "http://homeassistant.local:8123",
        token = prefs.getString("token", "") ?: "",
        vacuumEntity = prefs.getString("vacuumEntity", "vacuum.robot_vacuum") ?: "vacuum.robot_vacuum",
        cameraEntity = prefs.getString("cameraEntity", "camera.robot_map") ?: "camera.robot_map",
    )
    override fun save(config: BackendConfig) {
        prefs.edit()
            .putString("mode", config.mode.name)
            .putString("baseUrl", config.baseUrl.trim())
            .putString("token", config.token.trim())
            .putString("vacuumEntity", config.vacuumEntity.trim())
            .putString("cameraEntity", config.cameraEntity.trim())
            .apply()
    }
}
