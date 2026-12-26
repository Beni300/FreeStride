package com.example.freestride.util

import kotlin.math.roundToLong

object PolylineEncoder {

    /** [factor] is 1e5 everywhere in the app; the routing server uses 1e6. */
    fun encode(points: List<Pair<Double, Double>>, maxPoints: Int = 500, factor: Double = 1e5): String {
        if (points.isEmpty()) return ""
        val sampled = decimate(points, maxPoints)
        val result = StringBuilder()
        var prevLat = 0L
        var prevLng = 0L

        for ((lat, lng) in sampled) {
            val latE5 = (lat * factor).roundToLong()
            val lngE5 = (lng * factor).roundToLong()
            encodeValue(latE5 - prevLat, result)
            encodeValue(lngE5 - prevLng, result)
            prevLat = latE5
            prevLng = lngE5
        }
        return result.toString()
    }

    fun decode(encoded: String, factor: Double = 1e5): List<Pair<Double, Double>> {
        if (encoded.isEmpty()) return emptyList()
        val points = mutableListOf<Pair<Double, Double>>()
        var index = 0
        var lat = 0L
        var lng = 0L

        while (index < encoded.length) {
            val latResult = decodeValue(encoded, index) ?: break
            lat += latResult.first
            index = latResult.second

            val lngResult = decodeValue(encoded, index) ?: break
            lng += lngResult.first
            index = lngResult.second

            points.add(Pair(lat / factor, lng / factor))
        }
        return points
    }

    private fun decimate(
        points: List<Pair<Double, Double>>,
        maxPoints: Int
    ): List<Pair<Double, Double>> {
        if (points.size <= maxPoints || maxPoints < 2) return points
        val out = ArrayList<Pair<Double, Double>>(maxPoints)
        val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
        for (i in 0 until maxPoints - 1) {
            out.add(points[(i * step).toInt()])
        }
        out.add(points.last())
        return out
    }

    private fun encodeValue(delta: Long, out: StringBuilder) {
        var value = if (delta < 0) (delta shl 1).inv() else (delta shl 1)
        while (value >= 0x20) {
            out.append(((0x20L or (value and 0x1FL)) + 63L).toInt().toChar())
            value = value shr 5
        }
        out.append((value + 63L).toInt().toChar())
    }

    private fun decodeValue(encoded: String, startIndex: Int): Pair<Long, Int>? {
        var index = startIndex
        var shift = 0
        var result = 0L
        while (index < encoded.length) {
            val b = encoded[index++].code - 63
            result = result or ((b and 0x1F).toLong() shl shift)
            shift += 5
            if (b < 0x20) {
                val value = if ((result and 1L) != 0L) (result shr 1).inv() else (result shr 1)
                return Pair(value, index)
            }
        }
        return null
    }
}
