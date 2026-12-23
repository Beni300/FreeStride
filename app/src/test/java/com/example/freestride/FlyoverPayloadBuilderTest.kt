package com.example.freestride

import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.ui.flyover.FlyoverPayloadBuilder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlyoverPayloadBuilderTest {

    @Test
    fun emptyRouteReturnsEmptyList() {
        val pts = FlyoverPayloadBuilder.buildPoints(emptyList(), "")
        assertTrue(pts.isEmpty())
    }

    @Test
    fun downsamplesLargeRouteWhilePreservingEndpointsAndDistance() {
        val raw = (0 until 1500).map { i ->
            TrackPointEntity(
                id = i.toLong(),
                activityId = 1L,
                latitude = 46.50 + i * 0.0001,
                longitude = 7.90 + i * 0.00005,
                altitude = 1800.0 - i * 0.2,
                timestampMillis = i * 1000L,
                speedMps = 8.0f,
                accuracyMeters = 5.0f
            )
        }
        val built = FlyoverPayloadBuilder.buildPoints(raw, "")
        assertEquals(FlyoverPayloadBuilder.MAX_POINTS, built.size)
        assertEquals(raw.first().latitude, built.first().lat, 1e-6)
        assertEquals(raw.last().latitude, built.last().lat, 1e-6)
        assertTrue(built.last().distM > 10_000.0)

        val json = FlyoverPayloadBuilder.buildJson(built, layer = "satellite", isDark = true)
        val obj = JSONObject(json)
        assertEquals("satellite", obj.getString("layer"))
        assertEquals(FlyoverPayloadBuilder.MAX_POINTS, obj.getJSONArray("points").length())
    }
}
