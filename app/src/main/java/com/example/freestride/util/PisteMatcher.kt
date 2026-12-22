package com.example.freestride.util

import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class PisteRunFeature(
    val name: String,
    val difficulty: String, // "easy"/"blue", "intermediate"/"red", "advanced"/"black", "novice"/"green"
    val coordinates: List<Pair<Double, Double>>,
    val isAerialway: Boolean = false
)

data class MatchedPisteRun(
    val name: String,
    val difficulty: String,
    val distanceMeters: Double
)

object PisteMatcher {

    fun parseGeoJson(geoJson: String): List<PisteRunFeature> {
        return runCatching {
            val root = JSONObject(geoJson)
            val features = root.optJSONArray("features") ?: return emptyList()
            val out = mutableListOf<PisteRunFeature>()

            for (i in 0 until features.length()) {
                val feat = features.optJSONObject(i) ?: continue
                val props = feat.optJSONObject("properties") ?: continue
                val geom = feat.optJSONObject("geometry") ?: continue
                if (geom.optString("type") != "LineString") continue

                val coordsArr = geom.optJSONArray("coordinates") ?: continue
                val coords = mutableListOf<Pair<Double, Double>>()
                for (j in 0 until coordsArr.length()) {
                    val pt = coordsArr.optJSONArray(j) ?: continue
                    if (pt.length() >= 2) {
                        // GeoJSON order is [lon, lat]
                        coords.add(pt.getDouble(1) to pt.getDouble(0))
                    }
                }
                if (coords.size < 2) continue

                val aerialway = props.optString("aerialway", "")
                val name = props.optString("piste:name")
                    .ifBlank { props.optString("name") }
                    .ifBlank { if (aerialway.isNotBlank()) "Lift ($aerialway)" else continue }
                val difficulty = props.optString("piste:difficulty", "unknown").lowercase()

                out.add(
                    PisteRunFeature(
                        name = name,
                        difficulty = difficulty,
                        coordinates = coords,
                        isAerialway = aerialway.isNotBlank()
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun matchDownhillRun(
        segmentPoints: List<Pair<Double, Double>>,
        pistes: List<PisteRunFeature>,
        maxProximityMeters: Double = 60.0
    ): MatchedPisteRun? {
        if (segmentPoints.size < 2 || pistes.isEmpty()) return null
        val downhillPistes = pistes.filter { !it.isAerialway }
        if (downhillPistes.isEmpty()) return null

        val midPoint = segmentPoints[segmentPoints.size / 2]
        val segBearing = bearingDegrees(segmentPoints.first(), segmentPoints.last())

        var best: MatchedPisteRun? = null
        var bestScore = Double.MAX_VALUE

        for (piste in downhillPistes) {
            val proximity = RouteNavigator.minCrossTrackDistanceMeters(
                midPoint.first,
                midPoint.second,
                piste.coordinates
            )
            if (proximity > maxProximityMeters) continue

            val pisteBearing = bearingDegrees(piste.coordinates.first(), piste.coordinates.last())
            val angleDiff = minOf(
                circularDiff(segBearing, pisteBearing),
                circularDiff(segBearing, (pisteBearing + 180.0) % 360.0)
            )
            val score = proximity + angleDiff * 0.4
            if (score < bestScore) {
                bestScore = score
                best = MatchedPisteRun(
                    name = piste.name,
                    difficulty = piste.difficulty,
                    distanceMeters = proximity
                )
            }
        }
        return best
    }

    fun saveResortCache(filesDir: File, geoJson: String) {
        val dir = File(filesDir, "pistes").apply { mkdirs() }
        File(dir, "cached_resort.geojson").writeText(geoJson, Charsets.UTF_8)
    }

    fun loadResortCache(filesDir: File): List<PisteRunFeature> {
        val file = File(filesDir, "pistes/cached_resort.geojson")
        if (!file.exists()) return emptyList()
        return parseGeoJson(file.readText(Charsets.UTF_8))
    }

    private fun bearingDegrees(start: Pair<Double, Double>, end: Pair<Double, Double>): Double {
        val lat1 = Math.toRadians(start.first)
        val lat2 = Math.toRadians(end.first)
        val dLon = Math.toRadians(end.second - start.second)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    private fun circularDiff(a: Double, b: Double): Double {
        val diff = abs(a - b) % 360.0
        return if (diff > 180.0) 360.0 - diff else diff
    }
}
