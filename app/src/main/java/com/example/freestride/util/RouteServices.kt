package com.example.freestride.util

import android.graphics.BitmapFactory
import com.example.freestride.FreeStrideApp
import com.example.freestride.data.model.SportType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.tan

class HttpReply(val code: Int, val body: String)

/**
 * Keyless routing (FOSSGIS OSRM) and terrain heights (the same tiles as the 3D flyover). Both fail soft: straight lines and no elevation profile.
 */
class RouteServices(
    private val minRoutingGapMillis: Long = 1_100L, // the server allows one request per second
    private val fetchTile: suspend (String) -> IntArray = ::httpGetPixels,
    private val fetch: suspend (String) -> HttpReply = ::httpGet
) {
    private val routingLock = Mutex()
    private var lastRoutingMillis = 0L
    private val legCache = object : LinkedHashMap<String, RouteLeg>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, RouteLeg>) = size > 300
    }
    private val tileCache = object : LinkedHashMap<String, IntArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, IntArray>) = size > MAX_TERRAIN_TILES
    }

    /** One leg between each neighbouring pair of [stops]. */
    suspend fun route(sport: SportType, stops: List<LatLon>): List<RouteLeg> {
        if (stops.size < 2) return emptyList()
        val profile = if (sport == SportType.RIDE) "routed-bike" else "routed-foot"
        // Neighbouring requests share a stop, so no leg is lost between them
        return stops.windowed(MAX_STOPS, step = MAX_STOPS - 1, partialWindows = true)
            .filter { it.size >= 2 }
            .flatMap { routeChunk(profile, it) }
    }

    private suspend fun routeChunk(profile: String, stops: List<LatLon>): List<RouteLeg> {
        val keys = stops.zipWithNext { a, b -> "$profile|$a|$b" }
        val cached = synchronized(legCache) { keys.map { legCache[it] } }
        if (cached.all { it != null }) return cached.filterNotNull()

        val reply = try {
            routingLock.withLock {
                delay(lastRoutingMillis + minRoutingGapMillis - System.currentTimeMillis())
                try {
                    fetch(routingUrl(profile, stops))
                } finally {
                    lastRoutingMillis = System.currentTimeMillis()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val legs = when {
            reply?.code == 200 -> runCatching { parseLegs(reply.body, stops) }.getOrNull()
            // The server rejects the whole request when one stop has no path nearby, so look for that one
            reply?.code == 400 && stops.size > 2 -> {
                val mid = stops.size / 2
                return routeChunk(profile, stops.subList(0, mid + 1)) + routeChunk(profile, stops.subList(mid, stops.size))
            }
            reply?.code == 400 -> listOf(RouteLeg.straight(stops[0], stops[1], LegKind.STRAIGHT))
            else -> null
        } ?: return stops.zipWithNext { a, b -> RouteLeg.straight(a, b, LegKind.OFFLINE) }
        synchronized(legCache) { keys.zip(legs).forEach { (key, leg) -> legCache[key] = leg } }
        return legs
    }

    /** Evenly spaced heights along [route] in metres above sea level, or null when unavailable. */
    suspend fun elevationProfile(route: List<LatLon>): List<Double>? {
        val samples = RoutePlanning.sampleEvenly(route)
        if (samples.size < 2) return null
        // Long routes use coarser tiles, so none needs more than a handful of downloads
        val zoom = (TERRAIN_ZOOM downTo 0).first { z -> samples.distinctBy { TilePixel.of(it, z).tile }.size <= MAX_TERRAIN_TILES }
        val pixels = samples.map { TilePixel.of(it, zoom) }
        return try {
            val tiles = coroutineScope {
                pixels.map { it.tile }.distinct().map { tile -> async { tile to terrainTile(tile) } }.awaitAll().toMap()
            }
            val heights = pixels.map { p ->
                val rgb = tiles.getValue(p.tile)[p.y * TILE_SIZE + p.x]
                (rgb shr 16 and 0xFF) * 256.0 + (rgb shr 8 and 0xFF) + (rgb and 0xFF) / 256.0 - 32768.0
            }
            RoutePlanning.smoothTerrain(heights, RoutePlanning.cumulativeMeters(route).last())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun terrainTile(tile: String): IntArray =
        synchronized(tileCache) { tileCache[tile] }
            ?: fetchTile("https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$tile.png")
                .also { synchronized(tileCache) { tileCache[tile] = it } }

    /** Position in a web-map tile; [tile] is "zoom/x/y". */
    internal data class TilePixel(val tile: String, val x: Int, val y: Int) {
        companion object {
            fun of(point: LatLon, zoom: Int): TilePixel {
                val side = (1 shl zoom) * TILE_SIZE
                val lat = Math.toRadians(point.first.coerceIn(-85.0, 85.0))
                val x = ((point.second + 180.0) / 360.0 * side).toInt().coerceIn(0, side - 1)
                val y = ((1.0 - ln(tan(lat) + 1.0 / cos(lat)) / PI) / 2.0 * side).toInt().coerceIn(0, side - 1)
                return TilePixel("$zoom/${x / TILE_SIZE}/${y / TILE_SIZE}", x % TILE_SIZE, y % TILE_SIZE)
            }
        }
    }

    companion object {
        private const val MAX_STOPS = 25
        private const val SNAP_RADIUS_METERS = 150
        private const val TERRAIN_ZOOM = 13 // about 10-20 m per pixel
        private const val MAX_TERRAIN_TILES = 12
        private const val TILE_SIZE = 256

        /** Always Latin digits and a dot, whatever the app language. */
        private fun coordinate(value: Double) = String.format(Locale.US, "%.5f", value)

        internal fun routingUrl(profile: String, stops: List<LatLon>): String {
            val path = stops.joinToString(";") { "${coordinate(it.second)},${coordinate(it.first)}" }
            val radiuses = stops.joinToString(";") { "$SNAP_RADIUS_METERS" }
            return "https://routing.openstreetmap.de/$profile/route/v1/driving/$path" +
                "?steps=true&overview=false&geometries=polyline&continue_straight=false&radiuses=$radiuses"
        }

        internal fun parseLegs(body: String, stops: List<LatLon>): List<RouteLeg> {
            val legs = JSONObject(body).getJSONArray("routes").getJSONObject(0).getJSONArray("legs")
            check(legs.length() == stops.size - 1)
            return List(legs.length()) { i ->
                val steps = legs.getJSONObject(i).getJSONArray("steps")
                val points = RoutePlanning.joinLegs(
                    List(steps.length()) {
                        RouteLeg(PolylineEncoder.decode(steps.getJSONObject(it).getString("geometry")), LegKind.SNAPPED)
                    }
                )
                if (points.size >= 2) RouteLeg(points, LegKind.SNAPPED)
                else RouteLeg.straight(stops[i], stops[i + 1], LegKind.STRAIGHT)
            }
        }

        private suspend fun httpGet(url: String): HttpReply = request(url) { conn ->
            val code = conn.responseCode
            val stream = if (code < 400) conn.inputStream else conn.errorStream
            HttpReply(code, stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
        }

        private suspend fun httpGetPixels(url: String): IntArray = request(url) { conn ->
            val bitmap = conn.inputStream.use { BitmapFactory.decodeStream(it) }
            check(bitmap != null && bitmap.width == TILE_SIZE && bitmap.height == TILE_SIZE) { "Unexpected terrain tile" }
            IntArray(TILE_SIZE * TILE_SIZE).also { bitmap.getPixels(it, 0, TILE_SIZE, 0, 0, TILE_SIZE, TILE_SIZE) }
        }

        private suspend fun <T> request(url: String, read: (HttpURLConnection) -> T): T = withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", FreeStrideApp.OSM_USER_AGENT)
            }
            try {
                read(conn)
            } finally {
                conn.disconnect()
            }
        }
    }
}
