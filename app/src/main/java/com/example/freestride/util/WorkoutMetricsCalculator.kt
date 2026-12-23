package com.example.freestride.util

import com.example.freestride.data.model.SportType
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class ElevationSummary(
    val gainMeters: Double = 0.0,
    val lossMeters: Double = 0.0,
    val minMeters: Double = 0.0,
    val maxMeters: Double = 0.0,
    val hasValidAltitude: Boolean = false
)

data class ChartPoint(
    val distance: Double,
    val value: Double
)

data class ElevationChartData(
    val points: List<ChartPoint> = emptyList(),
    val minValue: Double = 0.0,
    val maxValue: Double = 0.0,
    val gainValue: Double = 0.0,
    val hasData: Boolean = false
)

data class SpeedChartData(
    val points: List<ChartPoint> = emptyList(),
    val maxValue: Double = 0.0,
    val avgValue: Double = 0.0,
    val peakPoint: ChartPoint? = null,
    val hasData: Boolean = false
)

data class RawMetricPoint(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double,
    val timestampMillis: Long,
    val speedMps: Float
)

object WorkoutMetricsCalculator {
    const val DEFAULT_ELEVATION_HYSTERESIS_METERS = 2.0
    const val DEFAULT_MIN_MOVING_SPEED_MPS = 0.5
    const val MAX_MOVING_SEGMENT_GAP_MILLIS = 15_000L
    const val MAX_CHART_POINTS = 80
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun haversineMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(rLat1) * cos(rLat2) * sin(dLon / 2.0) * sin(dLon / 2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_METERS * c
    }

    fun maxPlausibleSpeedMps(sportType: SportType): Double = when (sportType) {
        SportType.WALK -> 5.0       // ~18 km/h
        SportType.HIKE -> 6.0       // ~21.6 km/h
        SportType.RUN -> 12.5       // ~45 km/h
        SportType.RIDE -> 28.0      // ~100.8 km/h
        SportType.SKI -> 38.0       // ~136.8 km/h
        SportType.SNOWBOARD -> 33.0 // ~118.8 km/h
    }

    /** Replaces unknown (non-finite) altitudes with the nearest earlier one, or the first known one. */
    fun fillUnknownAltitudes(altitudes: List<Double>): List<Double> {
        var last = altitudes.firstOrNull { it.isFinite() } ?: 0.0
        return altitudes.map { altitude ->
            if (altitude.isFinite()) last = altitude
            last
        }
    }

    fun calculateElevationSummary(
        altitudes: List<Double>,
        hysteresisMeters: Double = DEFAULT_ELEVATION_HYSTERESIS_METERS
    ): ElevationSummary {
        val finite = altitudes.filter { it.isFinite() }
        if (finite.isEmpty()) return ElevationSummary()

        // If every single value is 0.0 we treat it as missing altitude telemetry
        val hasVariationOrNonZero = finite.any { it != 0.0 }
        if (!hasVariationOrNonZero) return ElevationSummary()

        var gain = 0.0
        var loss = 0.0
        var anchor = finite.first()
        var minEle = finite.first()
        var maxEle = finite.first()

        for (i in 1 until finite.size) {
            val ele = finite[i]
            if (ele < minEle) minEle = ele
            if (ele > maxEle) maxEle = ele

            val diff = ele - anchor
            if (diff >= hysteresisMeters) {
                gain += diff
                anchor = ele
            } else if (diff <= -hysteresisMeters) {
                loss += -diff
                anchor = ele
            }
        }

        return ElevationSummary(
            gainMeters = gain,
            lossMeters = loss,
            minMeters = minEle,
            maxMeters = maxEle,
            hasValidAltitude = true
        )
    }

    fun calculateFilteredMaxSpeedMps(
        speedsMps: List<Double>,
        sportType: SportType
    ): Double {
        val cap = maxPlausibleSpeedMps(sportType)
        val plausible = speedsMps.filter { it.isFinite() && it >= 0.0 && it <= cap }
        if (plausible.isEmpty()) return 0.0
        if (plausible.size < 3) return plausible.maxOrNull() ?: 0.0

        var maxMedian = 0.0
        for (i in 1 until plausible.lastIndex) {
            val window = listOf(plausible[i - 1], plausible[i], plausible[i + 1]).sorted()
            val median = window[1]
            if (median > maxMedian) maxMedian = median
        }
        return maxMedian
    }

    fun calculateMovingTimeMillis(
        timestampsMillis: List<Long>,
        segmentDistancesMeters: List<Double>,
        minSpeedMps: Double = DEFAULT_MIN_MOVING_SPEED_MPS
    ): Long {
        if (timestampsMillis.size < 2 || segmentDistancesMeters.isEmpty()) return 0L
        val segments = minOf(timestampsMillis.lastIndex, segmentDistancesMeters.size)
        var movingMs = 0L
        for (i in 0 until segments) {
            val dt = timestampsMillis[i + 1] - timestampsMillis[i]
            if (dt <= 0L || dt > MAX_MOVING_SEGMENT_GAP_MILLIS) continue
            val speed = segmentDistancesMeters[i] / (dt / 1000.0)
            if (speed >= minSpeedMps) {
                movingMs += dt
            }
        }
        return movingMs
    }

    fun buildElevationChart(
        points: List<RawMetricPoint>,
        useMiles: Boolean,
        hysteresisMeters: Double = DEFAULT_ELEVATION_HYSTERESIS_METERS,
        maxPoints: Int = MAX_CHART_POINTS
    ): ElevationChartData {
        if (points.size < 2) return ElevationChartData()
        val summary = calculateElevationSummary(points.map { it.altitudeMeters }, hysteresisMeters)
        if (!summary.hasValidAltitude) return ElevationChartData()

        val distFactor = if (useMiles) FormatUtils.METERS_PER_MILE else FormatUtils.METERS_PER_KM
        val eleFactor = if (useMiles) FormatUtils.FEET_PER_METER else 1.0

        val rawSeries = buildCumulativeDistances(points).mapIndexed { idx, distMeters ->
            ChartPoint(
                distance = distMeters / distFactor,
                value = points[idx].altitudeMeters * eleFactor
            )
        }
        val smoothed = movingAverageSmooth(rawSeries, windowRadius = 2)
        val sampled = downsample(smoothed, maxPoints)
        val minVal = sampled.minOfOrNull { it.value } ?: (summary.minMeters * eleFactor)
        val maxVal = sampled.maxOfOrNull { it.value } ?: (summary.maxMeters * eleFactor)

        return ElevationChartData(
            points = sampled,
            minValue = minVal,
            maxValue = maxVal,
            gainValue = summary.gainMeters * eleFactor,
            hasData = sampled.size >= 2
        )
    }

    fun buildSpeedChart(
        points: List<RawMetricPoint>,
        sportType: SportType,
        useMiles: Boolean,
        fallbackAvgSpeedMps: Double = 0.0,
        maxPoints: Int = MAX_CHART_POINTS
    ): SpeedChartData {
        if (points.size < 2) return SpeedChartData()

        val distFactor = if (useMiles) FormatUtils.METERS_PER_MILE else FormatUtils.METERS_PER_KM
        val speedFactor = if (useMiles) 2.236936 else 3.6 // m/s -> mph or km/h
        val capMps = maxPlausibleSpeedMps(sportType)

        val cumDistMeters = buildCumulativeDistances(points)
        val rawSpeedsMps = ArrayList<Double>(points.size)
        rawSpeedsMps.add(
            if (points.first().speedMps > 0f && points.first().speedMps <= capMps) {
                points.first().speedMps.toDouble()
            } else {
                0.0
            }
        )

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val dtSec = (curr.timestampMillis - prev.timestampMillis) / 1000.0
            val segDist = cumDistMeters[i] - cumDistMeters[i - 1]
            val derived = when {
                curr.speedMps > 0f && curr.speedMps <= capMps -> curr.speedMps.toDouble()
                dtSec > 0.0 -> segDist / dtSec
                else -> 0.0
            }
            rawSpeedsMps.add(if (derived.isFinite() && derived in 0.0..capMps) derived else 0.0)
        }

        if (rawSpeedsMps.all { it <= 0.0 }) return SpeedChartData()

        val rawSeries = cumDistMeters.mapIndexed { idx, distMeters ->
            ChartPoint(
                distance = distMeters / distFactor,
                value = rawSpeedsMps[idx] * speedFactor
            )
        }
        val smoothed = movingAverageSmooth(rawSeries, windowRadius = 2)
        val sampled = downsample(smoothed, maxPoints)
        val peak = sampled.maxByOrNull { it.value }
        val filteredMaxMps = calculateFilteredMaxSpeedMps(rawSpeedsMps, sportType)
        val maxVal = maxOf(filteredMaxMps * speedFactor, peak?.value ?: 0.0)
        val avgMps = if (fallbackAvgSpeedMps > 0.0) {
            fallbackAvgSpeedMps.coerceAtMost(capMps)
        } else {
            rawSpeedsMps.filter { it >= DEFAULT_MIN_MOVING_SPEED_MPS }.average().takeIf { it.isFinite() } ?: 0.0
        }

        val avgVal = (avgMps * speedFactor).coerceAtMost(maxVal)

        return SpeedChartData(
            points = sampled,
            maxValue = maxVal,
            avgValue = avgVal,
            peakPoint = peak,
            hasData = sampled.size >= 2 && maxVal >= 0.5
        )
    }

    fun buildCumulativeDistances(points: List<RawMetricPoint>): List<Double> {
        if (points.isEmpty()) return emptyList()
        val result = ArrayList<Double>(points.size)
        var total = 0.0
        result.add(0.0)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            total += haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
            result.add(total)
        }
        return result
    }

    fun movingAverageSmooth(points: List<ChartPoint>, windowRadius: Int = 2): List<ChartPoint> {
        if (points.size <= 2 || windowRadius <= 0) return points
        return points.indices.map { i ->
            val start = (i - windowRadius).coerceAtLeast(0)
            val end = (i + windowRadius).coerceAtMost(points.lastIndex)
            var sum = 0.0
            for (j in start..end) sum += points[j].value
            ChartPoint(
                distance = points[i].distance,
                value = sum / (end - start + 1)
            )
        }
    }

    fun downsample(points: List<ChartPoint>, maxPoints: Int): List<ChartPoint> {
        if (points.size <= maxPoints || maxPoints < 2) return points
        val out = ArrayList<ChartPoint>(maxPoints)
        val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
        for (i in 0 until maxPoints - 1) {
            out.add(points[(i * step).toInt()])
        }
        out.add(points.last())
        return out
    }
}
