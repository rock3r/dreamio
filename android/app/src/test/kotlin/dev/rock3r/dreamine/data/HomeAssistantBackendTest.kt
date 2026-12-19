package dev.rock3r.dreamine.data

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import dev.rock3r.dreamine.model.BackendConfig
import dev.rock3r.dreamine.model.BackendMode
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class HomeAssistantBackendTest {
    private val l20Json = checkNotNull(javaClass.classLoader?.getResourceAsStream("ha_l20_states.json"))
        .bufferedReader().use { it.readText() }

    private val l20Config = BackendConfig(
        mode = BackendMode.HomeAssistant,
        baseUrl = "http://ha.local:8123",
        token = "fake-test-token",
        vacuumEntity = "vacuum.test_robot",
        cameraEntity = "camera.test_robot_map",
    )

    private data class RecordedCall(val method: String, val path: String, val body: String?)

    private class FakeTransport(
        private val routes: MutableMap<String, () -> String> = mutableMapOf(),
        private val byteRoutes: MutableMap<String, () -> ByteArray> = mutableMapOf(),
    ) : HaTransport {
        val calls = mutableListOf<RecordedCall>()
        var byteRequestCount = 0

        override fun request(method: String, path: String, body: ByteArray?): String {
            val bodyStr = body?.toString(Charsets.UTF_8)
            calls += RecordedCall(method, path, bodyStr)
            val handler = routes["$method $path"]
                ?: throw HaHttpException(404, "Not found: $method $path")
            return handler()
        }

        override fun requestBytes(path: String): ByteArray {
            byteRequestCount++
            calls += RecordedCall("GET_BYTES", path, null)
            val handler = byteRoutes[path]
                ?: throw HaHttpException(404, "Not found bytes: $path")
            return handler()
        }
    }

    private class StubImageBitmap : ImageBitmap {
        override val width: Int = 64
        override val height: Int = 64
        override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha: Boolean = true
        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) = Unit
        override fun prepareToDraw() = Unit
    }

    @Test
    fun unsupportedCommandFailsWithoutPostingServiceCall() = runTest {
        val transport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/states" to { l20Json },
            ),
            byteRoutes = mutableMapOf(
                "/api/camera_proxy/camera.test_robot_map" to { byteArrayOf(1, 2, 3) },
            ),
        )
        val backend = HomeAssistantBackend({ transport }, { StubImageBitmap() })
        backend.fetchSnapshot(l20Config)
        val callsBefore = transport.calls.size

        val result = backend.execute(l20Config, BackendCommand.SetSwitch("hotWaterWash", true))
        assertTrue("Expected failure on unsupported hotWaterWash", result.isFailure)
        assertTrue(result.exceptionOrNull() is BackendUnavailableException)
        assertEquals("No HTTP call should be issued for unsupported commands", callsBefore, transport.calls.size)
    }

    @Test
    fun supportedCommandPostsExpectedServiceBodyEvenWithoutPriorSnapshot() = runTest {
        val transport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/states" to { l20Json },
                "POST /api/services/select/select_option" to { "[]" },
            ),
        )
        val backend = HomeAssistantBackend({ transport }, { StubImageBitmap() })

        val result = backend.execute(l20Config, BackendCommand.SetOption("mopWashLevel", "deep"))
        assertTrue("Expected success, got $result", result.isSuccess)
        val postCall = transport.calls.single { it.method == "POST" }
        assertEquals("/api/services/select/select_option", postCall.path)
        val json = JSONObject(checkNotNull(postCall.body))
        assertEquals("select.test_robot_mop_wash_level", json.getString("entity_id"))
        assertEquals("deep", json.getString("option"))
    }

    @Test
    fun testConnectionValidatesVacuumAndCameraEntitiesAndPreservesAuthErrors() = runTest {
        val validTransport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/" to { """{"message":"API running."}""" },
                "GET /api/states/vacuum.test_robot" to { """{"entity_id":"vacuum.test_robot","state":"docked"}""" },
                "GET /api/states/camera.test_robot_map" to { """{"entity_id":"camera.test_robot_map","state":"idle"}""" },
            ),
        )
        val validBackend = HomeAssistantBackend({ validTransport }, { StubImageBitmap() })
        validBackend.testConnection(l20Config)

        // Missing vacuum entity -> explicit BackendUnavailableException
        val missingVacTransport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/" to { """{"message":"API running."}""" },
            ),
        )
        val missingVacBackend = HomeAssistantBackend({ missingVacTransport }, { StubImageBitmap() })
        try {
            missingVacBackend.testConnection(l20Config.copy(vacuumEntity = "vacuum.missing"))
            fail("Expected BackendUnavailableException for missing vacuum entity")
        } catch (e: BackendUnavailableException) {
            assertTrue(e.message.orEmpty().contains("vacuum.missing"))
        }

        // Missing camera entity -> explicit BackendUnavailableException
        val missingCamTransport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/" to { """{"message":"API running."}""" },
                "GET /api/states/vacuum.test_robot" to { """{"entity_id":"vacuum.test_robot","state":"docked"}""" },
            ),
        )
        val missingCamBackend = HomeAssistantBackend({ missingCamTransport }, { StubImageBitmap() })
        try {
            missingCamBackend.testConnection(l20Config.copy(cameraEntity = "camera.missing_map"))
            fail("Expected BackendUnavailableException for missing camera entity")
        } catch (e: BackendUnavailableException) {
            assertTrue(e.message.orEmpty().contains("camera.missing_map"))
        }

        // 401 -> BackendAuthException
        val unauthTransport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/" to { throw BackendAuthException("Home Assistant rejected the token") },
            ),
        )
        val unauthBackend = HomeAssistantBackend({ unauthTransport }, { StubImageBitmap() })
        try {
            unauthBackend.testConnection(l20Config)
            fail("Expected BackendAuthException")
        } catch (_: BackendAuthException) {
            // expected
        }
    }

    @Test
    fun mapImageCacheUsesCameraUpdatedAtAndEntityPictureAndAvoidsRedownloadPerPoll() = runTest {
        var statesResponse = l20Json
        val transport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/states" to { statesResponse },
            ),
            byteRoutes = mutableMapOf(
                "/api/camera_proxy/camera.test_robot_map" to { byteArrayOf(9, 8, 7) },
            ),
        )
        val backend = HomeAssistantBackend({ transport }, { StubImageBitmap() })

        val first = backend.fetchSnapshot(l20Config)
        assertEquals(1, transport.calls.count { it.path == "/api/camera_map_data_proxy/camera.test_robot_map" })
        assertEquals(1, transport.calls.count { it.path == "/api/camera_proxy/camera.test_robot_map" })
        assertTrue(first.mapImage != null)
        assertEquals("Test Robot", first.robot?.name)
        assertEquals("Not exposed by Home Assistant REST", first.deviceInfo?.model)

        // Simulate next poll: last_updated changes, but camera updated_at and entity_picture stay the same
        val nextPollResponse = l20Json.replace("2025-01-10T10:00:00.000000+00:00", "2025-01-10T10:00:02.000000+00:00")
        assertNotEquals(l20Json, nextPollResponse)
        statesResponse = nextPollResponse
        val second = backend.fetchSnapshot(l20Config)
        assertEquals(
            "Raw map 404 should remain cached when updated_at is unchanged",
            1,
            transport.calls.count { it.path == "/api/camera_map_data_proxy/camera.test_robot_map" },
        )
        assertEquals(
            "Image should be served from cache when updated_at and entity_picture are unchanged",
            1,
            transport.calls.count { it.path == "/api/camera_proxy/camera.test_robot_map" },
        )
        assertEquals(first.mapImage, second.mapImage)

        // Simulate actual map update: camera updated_at changes
        val mapUpdatedResponse = l20Json.replace("2025-01-08T12:00:00.000000", "2025-01-10T10:05:00.000000")
        assertNotEquals(l20Json, mapUpdatedResponse)
        statesResponse = mapUpdatedResponse
        backend.fetchSnapshot(l20Config)
        assertEquals(
            "Raw map endpoint should be re-probed when camera updated_at changes",
            2,
            transport.calls.count { it.path == "/api/camera_map_data_proxy/camera.test_robot_map" },
        )
        assertEquals(
            "Image should be re-fetched when camera updated_at changes",
            2,
            transport.calls.count { it.path == "/api/camera_proxy/camera.test_robot_map" },
        )
    }
}
