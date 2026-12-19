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

    @Test
    fun statesCacheReusesMatchingConfigAndInvalidatesOnConfigChange() = runTest {
        val otherRobotJson = l20Json.replace("test_robot", "second_robot")
        val firstTransport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/states" to { l20Json },
                "POST /api/services/select/select_option" to { "[]" },
            ),
            byteRoutes = mutableMapOf(
                "/api/camera_proxy/camera.test_robot_map" to { byteArrayOf(1, 2, 3) },
            ),
        )
        val secondTransport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/states" to { otherRobotJson },
                "POST /api/services/select/select_option" to { "[]" },
            ),
        )
        val backend = HomeAssistantBackend(
            transportFactory = { cfg ->
                if (cfg.vacuumEntity == "vacuum.second_robot" || cfg.baseUrl != l20Config.baseUrl) {
                    secondTransport
                } else {
                    firstTransport
                }
            },
            imageDecoder = { StubImageBitmap() },
        )

        // Populate cache via fetchSnapshot for l20Config
        backend.fetchSnapshot(l20Config)
        assertEquals(1, firstTransport.calls.count { it.method == "GET" && it.path == "/api/states" })

        // Matching key -> execute reuses cached states without another GET /api/states
        val cachedExec = backend.execute(l20Config, BackendCommand.SetOption("mopWashLevel", "deep"))
        assertTrue("Expected cached execute to succeed, got $cachedExec", cachedExec.isSuccess)
        assertEquals(
            "Cached states should be reused when config key matches",
            1,
            firstTransport.calls.count { it.method == "GET" && it.path == "/api/states" },
        )

        // Different vacuumEntity -> cache miss, fetches fresh states for vacuum.second_robot (not stale test_robot)
        val secondConfig = l20Config.copy(
            vacuumEntity = "vacuum.second_robot",
            cameraEntity = "camera.second_robot_map",
        )
        val switchedRobotExec = backend.execute(secondConfig, BackendCommand.SetOption("mopWashLevel", "daily"))
        assertTrue("Expected execute after entity switch to succeed, got $switchedRobotExec", switchedRobotExec.isSuccess)
        assertEquals(
            "Config change (different entity) must fetch fresh /api/states",
            1,
            secondTransport.calls.count { it.method == "GET" && it.path == "/api/states" },
        )
        val postBody = JSONObject(checkNotNull(secondTransport.calls.last { it.method == "POST" }.body))
        assertEquals("select.second_robot_mop_wash_level", postBody.getString("entity_id"))

        // Subsequent execute with secondConfig reuses the newly cached states
        val secondCachedExec = backend.execute(secondConfig, BackendCommand.SetOption("mopWashLevel", "deep"))
        assertTrue(secondCachedExec.isSuccess)
        assertEquals(1, secondTransport.calls.count { it.method == "GET" && it.path == "/api/states" })

        // Different baseUrl -> cache miss, fetches fresh /api/states again
        val differentHostConfig = secondConfig.copy(baseUrl = "https://other-ha.local:8123")
        val switchedHostExec = backend.execute(differentHostConfig, BackendCommand.SetOption("mopWashLevel", "daily"))
        assertTrue(switchedHostExec.isSuccess)
        assertEquals(
            "Config change (different baseUrl) must fetch fresh /api/states",
            2,
            secondTransport.calls.count { it.method == "GET" && it.path == "/api/states" },
        )
    }

    @Test
    fun httpTransportValidatesUrlSchemeRejectsMalformedUrlsWithoutLeakingTokenAndAllowsValidHttp() = runTest {
        val secretToken = "super-secret-ha-token-98765"
        val realBackend = HomeAssistantBackend(
            transportFactory = { HttpHaTransport(it) },
            imageDecoder = { StubImageBitmap() },
        )

        // 1. Non-HTTP(S) scheme -> BackendUnavailableException, not ClassCastException or auth error
        for (badSchemeUrl in listOf("ftp://ha.local:8123", "ws://ha.local:8123", "file:///tmp/ha")) {
            try {
                realBackend.testConnection(l20Config.copy(baseUrl = badSchemeUrl, token = secretToken))
                fail("Expected BackendUnavailableException for $badSchemeUrl")
            } catch (e: BackendUnavailableException) {
                assertTrue(
                    "Expected scheme message, got: ${e.message}",
                    e.message.orEmpty().contains("http://") && e.message.orEmpty().contains("https://"),
                )
                org.junit.Assert.assertFalse(
                    "Exception message must never leak token",
                    e.message.orEmpty().contains(secretToken),
                )
            }
        }

        // 2. Malformed URLs -> BackendUnavailableException, no token leak
        for (malformedUrl in listOf("not a url", "http://", "http://ha.local:99999", "http://bad host:8123")) {
            try {
                realBackend.testConnection(l20Config.copy(baseUrl = malformedUrl, token = secretToken))
                fail("Expected BackendUnavailableException for '$malformedUrl'")
            } catch (e: BackendUnavailableException) {
                assertTrue(e.message.orEmpty().isNotBlank())
                org.junit.Assert.assertFalse(
                    "Exception message must never leak token",
                    e.message.orEmpty().contains(secretToken),
                )
            }
        }

        // 3. Valid http:// URL succeeds against a local loopback server
        java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val port = server.localPort
            val serverThread = Thread {
                repeat(3) {
                    server.accept().use { client ->
                        val reader = client.getInputStream().bufferedReader()
                        val requestLine = reader.readLine().orEmpty()
                        while (true) {
                            val header = reader.readLine() ?: break
                            if (header.isEmpty()) break
                        }
                        val body = when {
                            " /api/states/vacuum.test_robot " in requestLine ->
                                """{"entity_id":"vacuum.test_robot","state":"docked"}"""
                            " /api/states/camera.test_robot_map " in requestLine ->
                                """{"entity_id":"camera.test_robot_map","state":"idle"}"""
                            else -> """{"message":"API running."}"""
                        }
                        val bytes = body.toByteArray(Charsets.UTF_8)
                        val response = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/json\r\n" +
                            "Content-Length: ${bytes.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        client.getOutputStream().apply {
                            write(response.toByteArray(Charsets.UTF_8))
                            write(bytes)
                            flush()
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            realBackend.testConnection(
                l20Config.copy(baseUrl = "http://127.0.0.1:$port", token = secretToken),
            )
            serverThread.join(3000)
        }
    }

    @Test
    fun rawVectorMapGzipSkipsCameraBitmapAndCachesByUpdatedAt() = runTest {
        val rawMapJson = JSONObject()
            .put("empty_map", false)
            .put(
                "size",
                org.json.JSONArray().put(0).put(0).put(0).put(0)
                    .put(60).put(40).put(100),
            )
            .put(
                "data",
                JSONObject()
                    .put("1", org.json.JSONArray().put(0).put(0).put(20))
                    .put("2", org.json.JSONArray().put(20).put(0).put(20))
                    .put("255", org.json.JSONArray().put(0).put(39).put(40)),
            )
            .put("robot_position", org.json.JSONArray().put(1000).put(1000).put(90))
            .put("charger_position", org.json.JSONArray().put(500).put(500).put(0))
            .toString()

        val gzipBytes = java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.GZIPOutputStream(out).use { gz ->
                gz.write(rawMapJson.toByteArray(Charsets.UTF_8))
            }
        }.toByteArray()

        var statesResponse = l20Json
        val transport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/states" to { statesResponse },
            ),
            byteRoutes = mutableMapOf(
                "/api/camera_map_data_proxy/camera.test_robot_map" to { gzipBytes },
                "/api/camera_proxy/camera.test_robot_map" to { byteArrayOf(1, 2, 3) },
            ),
        )
        val backend = HomeAssistantBackend({ transport }, { StubImageBitmap() })

        val first = backend.fetchSnapshot(l20Config)
        org.junit.Assert.assertNotNull("Expected vector geometry from GZIP raw map", first.map?.geometry)
        org.junit.Assert.assertNull("Camera bitmap must not be fetched when raw geometry exists", first.mapImage)
        assertEquals("Test Map", first.map?.name)
        assertEquals(7, first.map?.id)
        assertEquals(1, transport.calls.count { it.path == "/api/camera_map_data_proxy/camera.test_robot_map" })
        assertEquals(0, transport.calls.count { it.path == "/api/camera_proxy/camera.test_robot_map" })

        // Unchanged updated_at -> cached vector map, zero new byte requests
        statesResponse = l20Json.replace("2025-01-10T10:00:00.000000+00:00", "2025-01-10T10:00:02.000000+00:00")
        val second = backend.fetchSnapshot(l20Config)
        assertEquals(first.map?.geometry, second.map?.geometry)
        org.junit.Assert.assertNull(second.mapImage)
        assertEquals(1, transport.calls.count { it.path == "/api/camera_map_data_proxy/camera.test_robot_map" })
        assertEquals(0, transport.calls.count { it.path == "/api/camera_proxy/camera.test_robot_map" })
    }

    @Test
    fun executeRejectsUnavailableEntityWithoutPostingServiceCall() = runTest {
        val transport = FakeTransport(
            routes = mutableMapOf(
                "GET /api/states" to { l20Json },
                "POST /api/services/button/press" to { "[]" },
            ),
        )
        val backend = HomeAssistantBackend({ transport }, { StubImageBitmap() })

        // button.test_robot_reset_filter exists in ha_l20_states.json with state="unavailable"
        val unavailableButton = backend.execute(
            l20Config,
            BackendCommand.ResetConsumable(dev.rock3r.dreamine.model.ConsumableKind.Filter, 3),
        )
        assertTrue("Expected failure on unavailable button entity", unavailableButton.isFailure)
        assertTrue(unavailableButton.exceptionOrNull() is BackendUnavailableException)
        assertTrue(
            "Expected unavailable message, got: ${unavailableButton.exceptionOrNull()?.message}",
            unavailableButton.exceptionOrNull()?.message.orEmpty().contains("unavailable in Home Assistant"),
        )
        assertEquals("Must not send POST for unavailable entity", 0, transport.calls.count { it.method == "POST" })

        // button.test_robot_reset_main_brush has state="unknown" (normal idle HA button) -> succeeds and POSTs
        val availableButton = backend.execute(
            l20Config,
            BackendCommand.ResetConsumable(dev.rock3r.dreamine.model.ConsumableKind.MainBrush, 1),
        )
        assertTrue("Expected success on unknown-state button, got $availableButton", availableButton.isSuccess)
        assertEquals(1, transport.calls.count { it.method == "POST" })
    }
}
