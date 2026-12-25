package com.example.freestride.ui.flyover

import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.WorkoutMetricsCalculator
import org.json.JSONArray
import org.json.JSONObject

data class FlyoverPoint(
    val lat: Double,
    val lng: Double,
    val alt: Double,
    val spd: Double,
    val distM: Double,
    val tMs: Long
)

object FlyoverPayloadBuilder {
    const val MAX_POINTS = 600

    fun buildPoints(
        trackPoints: List<TrackPointEntity>,
        encodedPolyline: String
    ): List<FlyoverPoint> {
        val raw = if (trackPoints.size >= 2) {
            trackPoints.map {
                FlyoverPoint(
                    lat = it.latitude,
                    lng = it.longitude,
                    alt = if (it.altitude.isFinite()) it.altitude else 0.0,
                    spd = if (it.speedMps.isFinite() && it.speedMps >= 0f) it.speedMps.toDouble() else 0.0,
                    distM = 0.0,
                    tMs = it.timestampMillis
                )
            }
        } else {
            val decoded = PolylineEncoder.decode(encodedPolyline)
            decoded.mapIndexed { idx, (lat, lng) ->
                FlyoverPoint(
                    lat = lat,
                    lng = lng,
                    alt = 0.0,
                    spd = 0.0,
                    distM = 0.0,
                    tMs = idx * 1000L
                )
            }
        }

        if (raw.size < 2) return emptyList()

        // Accumulate distance before downsampling so distance along route stays exact
        val withDist = ArrayList<FlyoverPoint>(raw.size)
        var cumulative = 0.0
        withDist.add(raw[0].copy(distM = 0.0))
        for (i in 1 until raw.size) {
            val prev = raw[i - 1]
            val cur = raw[i]
            cumulative += WorkoutMetricsCalculator.haversineMeters(prev.lat, prev.lng, cur.lat, cur.lng)
            withDist.add(cur.copy(distM = cumulative))
        }

        return downsample(withDist, MAX_POINTS)
    }

    private fun downsample(points: List<FlyoverPoint>, maxPoints: Int): List<FlyoverPoint> {
        if (points.size <= maxPoints) return points
        val result = ArrayList<FlyoverPoint>(maxPoints)
        val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
        for (i in 0 until maxPoints - 1) {
            result.add(points[(i * step).toInt().coerceIn(0, points.lastIndex)])
        }
        result.add(points.last())
        return result
    }

    fun buildJson(
        points: List<FlyoverPoint>,
        layer: String,
        isDark: Boolean,
        accentHex: String = "#C6FF00"
    ): String {
        val arr = JSONArray()
        for (pt in points) {
            arr.put(
                JSONObject()
                    .put("lat", pt.lat)
                    .put("lng", pt.lng)
                    .put("alt", pt.alt)
                    .put("spd", pt.spd)
                    .put("distM", pt.distM)
                    .put("tMs", pt.tMs)
            )
        }
        return JSONObject()
            .put("points", arr)
            .put("layer", layer)
            .put("isDark", isDark)
            .put("accent", accentHex)
            .toString()
    }
}
