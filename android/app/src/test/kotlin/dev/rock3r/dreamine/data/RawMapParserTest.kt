package dev.rock3r.dreamine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RawMapParserTest {
    @Test
    fun parsesGridRunsRoomStatsRobotAndWalls() {
        val json = JSONObject()
            .put("empty_map", false)
            .put(
                "size",
                JSONArray().put(-500).put(-500).put(-500).put(-500)
                    .put(10).put(10).put(100).put(0)
                    .put(JSONArray()).put(JSONObject.NULL),
            )
            .put("segments", JSONArray().put(segment(1, order = 2)).put(segment(2, order = 1)))
            .put(
                "data",
                JSONObject()
                    .put("1", runs(0, 0, 10, 0, 1, 10, 0, 2, 5))
                    .put("2", runs(5, 2, 5, 0, 5, 10))
                    .put("255", runs(9, 9, 1))
                    .put("512", runs(1, 1, 1)),
            )
            .put(
                "walls",
                JSONObject().put(
                    "1",
                    JSONArray()
                        .put(wall(-500f, -500f, -500f, 500f))
                        .put(wall(-500f, -500f, 0f, -500f))
                        .put(wall(-500f, -500f, 0f, -500f).also { it.put(1).put(0f).put(0f) })
                        .put(wall(0f, 0f, 0f, 0f)),
                ),
            )
            .put(
                "carpets",
                JSONArray().put(
                    JSONArray().put(-400).put(-300).put(100).put(-300).put(100).put(200).put(-400).put(200)
                        .put(7).put(false).put(-1).put(-1).put(6).put(false).put(JSONArray()),
                ),
            )
            .put("deleted_carpets", JSONArray().put(JSONArray().put(-200).put(-200).put(0).put(0)))
            .put(
                "furnitures",
                JSONArray().put(
                    JSONArray().put(0).put(250).put(600).put(400).put(2).put(1).put(90.0).put(1.0).put(1).put(4),
                ),
            )
            .put("robot_position", JSONArray().put(0).put(0).put(90))
            .put("charger_position", JSONArray().put(-500).put(500).put(0))

        val parsed = RawMapParser.parse(json)
        assertNotNull(parsed)
        parsed!!

        val geometry = parsed.geometry
        assertEquals(10, geometry.gridWidth)
        assertEquals(10, geometry.gridHeight)
        assertEquals(2, geometry.floorRuns.size)
        assertEquals(listOf(0, 0, 10, 0, 1, 10, 0, 2, 5), geometry.floorRuns[1]!!.flatMap { listOf(it.x, it.y, it.count) })
        assertEquals(1, geometry.wallRuns.size)
        assertEquals(1, geometry.carpetRuns.size)

        assertEquals(0.25f, parsed.roomAreasSqM[1]!!, 0.0001f)
        assertEquals(0.15f, parsed.roomAreasSqM[2]!!, 0.0001f)
        val room1 = parsed.roomBounds[1]!!
        assertEquals(0f, room1.left, 0.0001f)
        assertEquals(0.7f, room1.top, 0.0001f)
        assertEquals(1f, room1.right, 0.0001f)
        assertEquals(1f, room1.bottom, 0.0001f)
        val room2 = parsed.roomBounds[2]!!
        assertEquals(0f, room2.left, 0.0001f)
        assertEquals(0.4f, room2.top, 0.0001f)
        assertEquals(1f, room2.right, 0.0001f)
        assertEquals(0.8f, room2.bottom, 0.0001f)

        val robot = parsed.robotPosition
        assertNotNull(robot)
        assertEquals(0.5f, robot!!.x, 0.0001f)
        assertEquals(0.5f, robot.y, 0.0001f)
        assertEquals(90f, parsed.robotHeadingDeg, 0.001f)
        val dock = parsed.dockPosition
        assertNotNull(dock)
        assertEquals(0f, dock!!.x, 0.0001f)
        assertEquals(0f, dock.y, 0.0001f)
        assertEquals(2, geometry.walls.size)
        assertEquals(2, parsed.segmentOrder[1])
        assertEquals(1, parsed.segmentOrder[2])
        assertEquals(1, parsed.carpets.size)
        assertEquals(7, parsed.carpets[0].haId)
        assertEquals(6, parsed.carpets[0].carpetType)
        assertEquals(0.1f, parsed.carpets[0].rect.left, 0.0001f)
        assertEquals(0.3f, parsed.carpets[0].rect.top, 0.0001f)
        assertEquals(0.6f, parsed.carpets[0].rect.right, 0.0001f)
        assertEquals(0.8f, parsed.carpets[0].rect.bottom, 0.0001f)
        assertEquals(1, parsed.deletedCarpets.size)
        assertEquals(1, parsed.furnitures.size)
        val furniture = parsed.furnitures[0]
        assertEquals(0, furniture.xMm)
        assertEquals(250, furniture.yMm)
        assertEquals(600, furniture.widthMm)
        assertEquals(400, furniture.heightMm)
        assertEquals(2, furniture.typeCode)
        assertEquals(1, furniture.editType)
        assertEquals(90f, furniture.angleDeg, 0.001f)
        assertEquals(1, furniture.segmentId)
        assertEquals(4, furniture.furnitureId)

        assertEquals(1, geometry.segmentAt(0.25f, 0.9f))
        assertEquals(2, geometry.segmentAt(0.7f, 0.75f))
        assertNull(geometry.segmentAt(0.7f, 0.3f))
        assertTrue(geometry.walls.any {
            kotlin.math.abs(it.start.x - 0f) < 0.001f && kotlin.math.abs(it.start.y - 1f) < 0.001f
        })
    }

    @Test
    fun rejectsEmptyOrInvalidPayload() {
        assertNull(RawMapParser.parse(JSONObject().put("empty_map", true)))
        assertNull(RawMapParser.parse(JSONObject()))
        assertNull(
            RawMapParser.parse(
                JSONObject()
                    .put("size", JSONArray().put(-500).put(-500).put(-500).put(-500).put(0).put(10).put(100))
                    .put("data", JSONObject().put("1", runs(0, 0, 1))),
            ),
        )
        assertNull(
            RawMapParser.parse(
                JSONObject()
                    .put("size", JSONArray().put(-500).put(-500).put(-500).put(-500).put(10).put(10).put(100))
                    .put("data", JSONObject()),
            ),
        )
    }

    private fun segment(id: Int, order: Int): JSONArray {
        val arr = JSONArray()
        arr.put(id)
        repeat(11) { arr.put(JSONObject.NULL) }
        arr.put(order)
        repeat(7) { arr.put(JSONObject.NULL) }
        arr.put(
            JSONArray().put(0).put(0).put(100).put(100),
        )
        return arr
    }

    private fun runs(vararg values: Int): JSONArray {
        val arr = JSONArray()
        values.forEach { arr.put(it) }
        return arr
    }

    private fun wall(x0: Float, y0: Float, x1: Float, y1: Float): JSONArray =
        JSONArray().put(x0).put(y0).put(x1).put(y1)
}
