package dev.rock3r.dreamine.data

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.rock3r.dreamine.model.BackendConfig
import dev.rock3r.dreamine.model.MapGeometry
import dev.rock3r.dreamine.model.MapRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream

/**
 * Capability-driven Home Assistant REST backend. It talks to a Home Assistant
 * vacuum integration exposing vacuum state, capability-gated entities and map
 * metadata, so the robot can stay on the vendor cloud while Dreamine is tested.
 */
class HomeAssistantBackend internal constructor(
    private val transportFactory: (BackendConfig) -> HaTransport,
    private val imageDecoder: (ByteArray) -> ImageBitmap?,
) : DreamineBackend {
    constructor() : this(
        transportFactory = { HttpHaTransport(it) },
        imageDecoder = { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() },
    )

    private data class StatesCache(val key: String, val states: HaStates)

    @Volatile
    private var cachedMapCameraKey: String? = null
    @Volatile
    private var cachedMapStamp: String? = null
    @Volatile
    private var cachedMapBitmap: ImageBitmap? = null
    @Volatile
    private var cachedRawMapCameraKey: String? = null
    @Volatile
    private var cachedRawMapStamp: String? = null
    @Volatile
    private var cachedRawMap: ParsedRawMap? = null
    private val statesCache = AtomicReference<StatesCache?>(null)
    @Volatile
    private var lastGeometry: MapGeometry? = null
    @Volatile
    private var lastDeletedCarpets: List<MapRect> = emptyList()

    override suspend fun testConnection(config: BackendConfig) {
        withContext(Dispatchers.IO) {
            val vacuum = config.vacuumEntity.trim()
            val camera = config.cameraEntity.trim()
            if (vacuum.isBlank()) throw BackendUnavailableException("Set a vacuum entity first")
            if (camera.isBlank()) throw BackendUnavailableException("Set a map camera entity first")
            val transport = transportFactory(config)
            try {
                transport.request("GET", "/api/")
                try {
                    transport.request("GET", "/api/states/${encodeEntity(vacuum)}")
                } catch (e: HaHttpException) {
                    if (e.statusCode == 404) {
                        throw BackendUnavailableException("Entity $vacuum not found in Home Assistant")
                    }
                    throw BackendUnavailableException(e.message ?: "Home Assistant HTTP ${e.statusCode}")
                }
                try {
                    transport.request("GET", "/api/states/${encodeEntity(camera)}")
                } catch (e: HaHttpException) {
                    if (e.statusCode == 404) {
                        throw BackendUnavailableException("Map camera entity $camera not found in Home Assistant")
                    }
                    throw BackendUnavailableException(e.message ?: "Home Assistant HTTP ${e.statusCode}")
                }
            } catch (e: HaHttpException) {
                throw BackendUnavailableException(e.message ?: "Home Assistant HTTP ${e.statusCode}")
            } catch (e: IOException) {
                throw BackendUnavailableException(e.message ?: "Network error")
            }
        }
    }

    override suspend fun fetchSnapshot(config: BackendConfig): BackendSnapshot = withContext(Dispatchers.IO) {
        val transport = transportFactory(config)
        val statesJson = try {
            transport.request("GET", "/api/states")
        } catch (e: HaHttpException) {
            throw BackendUnavailableException(e.message ?: "Home Assistant HTTP ${e.statusCode}")
        } catch (e: IOException) {
            throw BackendUnavailableException(e.message ?: "Network error")
        }
        val states = HaStates.parse(statesJson)
        statesCache.set(StatesCache(statesKey(config), states))
        val camera = config.cameraEntity.trim()
        val rawMap = loadRawMap(config, states, camera)
        val snapshot = HaSnapshotParser.snapshot(
            states = states,
            vacuumEntity = config.vacuumEntity,
            cameraEntity = camera,
            rawMap = rawMap,
        )
        lastGeometry = snapshot.map?.geometry
        lastDeletedCarpets = rawMap?.deletedCarpets ?: emptyList()
        // Prefer our own vector map when raw geometry is available; only fetch the HA camera bitmap as a fallback.
        val image = if (snapshot.map?.geometry == null) loadMapImage(config, states, camera) else null
        snapshot.copy(mapImage = image)
    }

    @Synchronized
    private fun loadRawMap(config: BackendConfig, states: HaStates, cameraEntity: String): ParsedRawMap? {
        val cameraKey = cameraKey(config, cameraEntity)
        val previous = cachedRawMap.takeIf { cachedRawMapCameraKey == cameraKey }
        val camera = states.objectFor(cameraEntity) ?: return previous
        val attrs = camera.optJSONObject("attributes")
        val updatedMarker = attrs?.optString("updated_at")?.takeIf { it.isNotBlank() && it != "null" }
            ?: camera.optString("last_updated", camera.optString("state", ""))
        val stamp = listOf(
            cameraKey,
            attrs?.optString("frame_id", "") ?: "",
            attrs?.optString("map_id", "") ?: "",
            attrs?.optString("saved_map_id", "") ?: "",
            updatedMarker,
        ).joinToString("|")
        if (stamp == cachedRawMapStamp && cameraKey == cachedRawMapCameraKey) return cachedRawMap
        val path = "/api/camera_map_data_proxy/${encodeEntity(cameraEntity)}"
        return try {
            val bytes = transportFactory(config).requestBytes(path)
            val text = maybeGunzip(bytes).toString(Charsets.UTF_8)
            val parsed = RawMapParser.parse(JSONObject(text))
            cachedRawMapCameraKey = cameraKey
            cachedRawMapStamp = stamp
            cachedRawMap = parsed
            parsed
        } catch (e: BackendAuthException) {
            throw e
        } catch (e: HaHttpException) {
            if (e.statusCode == 404) {
                cachedRawMapCameraKey = cameraKey
                cachedRawMapStamp = stamp
                cachedRawMap = null
                return null
            }
            previous
        } catch (_: Exception) {
            previous
        }
    }

    private fun maybeGunzip(bytes: ByteArray): ByteArray {
        if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            return GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
        }
        return bytes
    }

    @Synchronized
    private fun loadMapImage(config: BackendConfig, states: HaStates, cameraEntity: String): ImageBitmap? {
        val cameraKey = cameraKey(config, cameraEntity)
        val previous = cachedMapBitmap.takeIf { cachedMapCameraKey == cameraKey }
        val camera = states.objectFor(cameraEntity) ?: return previous
        val attrs = camera.optJSONObject("attributes")
        val updatedMarker = attrs?.optString("updated_at")?.takeIf { it.isNotBlank() && it != "null" }
            ?: camera.optString("last_updated", camera.optString("state", ""))
        val picture = attrs?.optString("entity_picture").orEmpty()
        val stamp = "$cameraKey|$updatedMarker|$picture"
        if (stamp == cachedMapStamp && cameraKey == cachedMapCameraKey) return cachedMapBitmap
        val path = "/api/camera_proxy/${encodeEntity(cameraEntity)}"
        return try {
            val bytes = transportFactory(config).requestBytes(path)
            val bitmap = imageDecoder(bytes)
            if (bitmap != null) {
                cachedMapCameraKey = cameraKey
                cachedMapStamp = stamp
                cachedMapBitmap = bitmap
                return bitmap
            }
            previous
        } catch (e: BackendAuthException) {
            throw e
        } catch (_: Exception) {
            previous
        }
    }

    override suspend fun execute(config: BackendConfig, command: BackendCommand): Result<String?> = withContext(Dispatchers.IO) {
        try {
            val transport = transportFactory(config)
            val vacuum = config.vacuumEntity.trim()
            val key = statesKey(config)
            val states = statesCache.get()?.takeIf { it.key == key }?.states ?: run {
                val json = transport.request("GET", "/api/states")
                HaStates.parse(json).also {
                    statesCache.set(StatesCache(key, it))
                }
            }
            val caps = RobotProfileParser.capabilities(states, vacuum)
            when (val plan = HaCommandPlanner.plan(
                states = states,
                vacuum = vacuum,
                caps = caps,
                command = command,
                geometry = lastGeometry,
                deletedCarpets = lastDeletedCarpets,
            )) {
                is HaPlan.Call -> {
                    val entity = plan.call.body.optString("entity_id")
                    if (entity.isNotBlank() && !states.isAvailable(entity)) {
                        val label = states.friendlyName(entity)
                            ?: entity.substringAfter('.').replace('_', ' ').replaceFirstChar { it.uppercase() }
                        return@withContext Result.failure(
                            BackendUnavailableException("$label is unavailable in Home Assistant"),
                        )
                    }
                    transport.request(
                        "POST",
                        "/api/services/${plan.call.domain}/${plan.call.service}",
                        plan.call.body.toString().toByteArray(),
                    )
                    Result.success(null)
                }
                is HaPlan.Batch -> {
                    for (call in plan.calls) {
                        val entity = call.body.optString("entity_id")
                        if (entity.isNotBlank() && !states.isAvailable(entity)) {
                            val label = states.friendlyName(entity)
                                ?: entity.substringAfter('.').replace('_', ' ').replaceFirstChar { it.uppercase() }
                            return@withContext Result.failure(
                                BackendUnavailableException("$label is unavailable in Home Assistant"),
                            )
                        }
                        transport.request(
                            "POST",
                            "/api/services/${call.domain}/${call.service}",
                            call.body.toString().toByteArray(),
                        )
                    }
                    Result.success(null)
                }
                is HaPlan.Unsupported -> Result.failure(BackendUnavailableException(plan.reason))
                HaPlan.LocalOnly -> Result.success(null)
            }
        } catch (e: BackendAuthException) {
            Result.failure(e)
        } catch (e: BackendUnavailableException) {
            Result.failure(e)
        } catch (e: HaHttpException) {
            Result.failure(BackendUnavailableException(e.message ?: "Home Assistant HTTP ${e.statusCode}"))
        } catch (e: IOException) {
            Result.failure(BackendUnavailableException(e.message ?: "Network error"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun statesKey(config: BackendConfig): String =
        "${config.baseUrl.trim().trimEnd('/')}|${config.vacuumEntity.trim()}"

    private fun cameraKey(config: BackendConfig, cameraEntity: String): String =
        "${config.baseUrl.trim().trimEnd('/')}|$cameraEntity"

    private fun encodeEntity(entityId: String): String =
        URLEncoder.encode(entityId, Charsets.UTF_8.name()).replace("+", "%20")
}
