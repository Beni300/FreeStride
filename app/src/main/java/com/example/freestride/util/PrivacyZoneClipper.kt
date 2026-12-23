package com.example.freestride.util

import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.PrivacyZoneEntity
import com.example.freestride.data.local.TrackPointEntity

object PrivacyZoneClipper {

    fun isInsideAnyZone(
        latitude: Double,
        longitude: Double,
        zones: List<PrivacyZoneEntity>
    ): Boolean {
        return zones.any { zone ->
            WorkoutMetricsCalculator.haversineMeters(
                latitude, longitude,
                zone.latitude, zone.longitude
            ) <= zone.radiusMeters
        }
    }

    /**
     * Trims leading and trailing GPS trackpoints that fall inside any active privacy zone.
     * Raw local Room data is never mutated — call this only for export/sharing/story cards.
     */
    fun clipTrackPoints(
        points: List<TrackPointEntity>,
        zones: List<PrivacyZoneEntity>
    ): List<TrackPointEntity> {
        if (points.isEmpty() || zones.isEmpty()) return points

        var start = 0
        while (start < points.size && isInsideAnyZone(points[start].latitude, points[start].longitude, zones)) {
            start++
        }
        if (start >= points.size) return emptyList()

        var end = points.lastIndex
        while (end >= start && isInsideAnyZone(points[end].latitude, points[end].longitude, zones)) {
            end--
        }
        return if (end >= start) points.subList(start, end + 1) else emptyList()
    }

    /**
     * Every GPX export must go through this (backups keep full routes). Clips the stored route line as well,
     * because [GpxExporter] falls back to it when no track points are left.
     */
    fun clipForExport(
        activity: ActivityEntity,
        points: List<TrackPointEntity>,
        zones: List<PrivacyZoneEntity>
    ): Pair<ActivityEntity, List<TrackPointEntity>> {
        if (zones.isEmpty()) return activity to points
        val route = if (points.isEmpty()) {
            PolylineEncoder.encode(clipCoordinates(PolylineEncoder.decode(activity.encodedPolyline), zones))
        } else {
            ""
        }
        return activity.copy(encodedPolyline = route) to clipTrackPoints(points, zones)
    }

    fun clipCoordinates(
        coords: List<Pair<Double, Double>>,
        zones: List<PrivacyZoneEntity>
    ): List<Pair<Double, Double>> {
        if (coords.isEmpty() || zones.isEmpty()) return coords
        var start = 0
        while (start < coords.size && isInsideAnyZone(coords[start].first, coords[start].second, zones)) {
            start++
        }
        if (start >= coords.size) return emptyList()
        var end = coords.lastIndex
        while (end >= start && isInsideAnyZone(coords[end].first, coords[end].second, zones)) {
            end--
        }
        return if (end >= start) coords.subList(start, end + 1) else emptyList()
    }
}
