package com.example.freestride.util

import android.graphics.BitmapFactory
import com.example.freestride.FreeStrideApp
import com.example.freestride.data.model.SportType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.tan

class HttpReply(val code: Int, val body: String)

/** Sends a GET, or a JSON POST when there is a body. */
typealias HttpFetch = suspend (url: String, body: String?) -> HttpReply

/** What the server's data can tell apart. Paved paths include pavements beside streets. */
enum class SurfaceType {
    PAVED_ROAD, PAVED_PATH, GRAVEL, TRAIL;

    companion object {
        private val PAVED = setOf("paved_smooth", "paved", "paved_rough")
        private val PATHS = setOf(
            "footway", "path", "cycleway", "pedestrian", "sidewalk", "steps", "pedestrian_crossing", "bridleway", "mountain_bike", "track"
        )
        private val NOT_GROUND = setOf("ferry", "rail-ferry")

        /** From the server's `edge.surface` and `edge.use`; null when they do not say. */
        fun of(surface: String, use: String): SurfaceType? = when {
            use in NOT_GROUND -> null
            surface in PAVED -> if (use in PATHS) PAVED_PATH else PAVED_ROAD
            surface == "compacted" || surface == "gravel" -> GRAVEL
            surface == "dirt" || surface == "path" -> TRAIL
            else -> null
        }
    }
}

/** [type] is what finished loops are measured for. */
enum class SurfacePreference(val type: SurfaceType? = null) {
    MIXED, PAVED_ROAD(SurfaceType.PAVED_ROAD), PAVED_PATH(SurfaceType.PAVED_PATH), UNPAVED, GRAVEL(SurfaceType.GRAVEL), TRAIL(SurfaceType.TRAIL)
}

data class RoutePreferences(
    val surface: SurfacePreference = SurfacePreference.MIXED,
    val avoidBusyRoads: Boolean = false
)

/** What the router is asked for. Two equal costings give the same paths. */
data class Costing(
    val name: String,
    val options: Map<String, Any>,
    /** The server cannot prefer unpaved ground, so its ways are measured and the most unpaved one is taken. */
    val prefersUnpaved: Boolean = false
)

data class SurfaceMix(val meters: Map<SurfaceType, Double> = emptyMap(), val busyMeters: Double = 0.0) {
    val unpavedMeters: Double get() = (meters[SurfaceType.GRAVEL] ?: 0.0) + (meters[SurfaceType.TRAIL] ?: 0.0)

    operator fun plus(other: SurfaceMix) = SurfaceMix(
        (meters.keys + other.meters.keys).associateWith { (meters[it] ?: 0.0) + (other.meters[it] ?: 0.0) },
        busyMeters + other.busyMeters
    )
}

/**
 * Keyless routing (Valhalla, run by FOSSGIS) and terrain heights (the same tiles as the 3D flyover).
 * Both fail soft: straight lines without a network, gaps without a path, no elevation profile, no path details.
 */
class RouteServices(
    private val minRoutingGapMillis: Long = 1_100L, // the server allows one request per second
    private val fetchTile: suspend (String) -> IntArray = ::httpGetPixels,
    private val fetch: HttpFetch = ::http
) {
    private val routingLock = Mutex()
    private var lastRoutingMillis = 0L
    private val legCache = lruCache<String, RouteLeg>(300)
    private val alternativesCache = lruCache<String, List<RouteLeg>>(50)
    private val mixCache = lruCache<List<LatLon>, SurfaceMix>(300)
    private val tileCache = lruCache<String, IntArray>(MAX_TERRAIN_TILES)

    /** One leg between each neighbouring pair of [stops]. */
    suspend fun route(costing: Costing, stops: List<LatLon>): List<RouteLeg> {
        if (stops.size < 2) return emptyList()
        // Neighbouring requests share a stop, so no leg is lost between them
        return stops.windowed(MAX_STOPS, step = MAX_STOPS - 1, partialWindows = true)
            .filter { it.size >= 2 }
            .flatMap { routeChunk(costing, it) }
    }

    /** The ways between two stops that came with their [route], best one first; empty when there is no choice. */
    fun alternatives(costing: Costing, from: LatLon, to: LatLon): List<RouteLeg> =
        synchronized(alternativesCache) { alternativesCache[legKey(costing, from, to)] }.orEmpty()

    private suspend fun routeChunk(costing: Costing, stops: List<LatLon>): List<RouteLeg> {
        val keys = stops.zipWithNext { a, b -> legKey(costing, a, b) }
        val cached = synchronized(legCache) { keys.map { legCache[it] } }
        if (cached.all { it != null }) return cached.filterNotNull()

        val reply = askRouter("route", routeRequest(costing, stops))
            ?: return stops.zipWithNext { a, b -> RouteLeg.straight(a, b, LegKind.OFFLINE) }
        val refusal = if (reply.code == 400) refusal(reply.body) else null
        // The server rejects the whole request when one stop has no path nearby, so look for that one
        if (refusal != null && stops.size > 2) {
            val mid = stops.size / 2
            return routeChunk(costing, stops.subList(0, mid + 1)) + routeChunk(costing, stops.subList(mid, stops.size))
        }
        var legs = when {
            refusal != null -> listOf(RouteLeg.straight(stops[0], stops[1], refusal))
            reply.code == 200 -> runCatching { parseLegs(JSONObject(reply.body).getJSONObject("trip"), stops) }.getOrNull()
            else -> null
        } ?: return stops.zipWithNext { a, b -> RouteLeg.straight(a, b, LegKind.UNAVAILABLE) }
        if (refusal == null && stops.size == 2) {
            val ways = ranked(costing, stops, parseWays(reply.body, stops))
            if (ways.size > 1) synchronized(alternativesCache) { alternativesCache[keys[0]] = ways }
            if (ways.isNotEmpty()) legs = ways.take(1)
        }
        synchronized(legCache) { keys.zip(legs).forEach { (key, leg) -> legCache[key] = leg } }
        return legs
    }

    /** In the order of the server, unless unpaved ground is wanted and the [ways] could be measured. */
    private suspend fun ranked(costing: Costing, stops: List<LatLon>, ways: List<RouteLeg>): List<RouteLeg> {
        if (!costing.prefersUnpaved || ways.isEmpty()) return ways
        fun RouteLeg.meters() = RoutePlanning.lengthMeters(listOf(this))
        val mixes = LinkedHashMap<RouteLeg, SurfaceMix>()
        for (way in ways) mixes[way] = surfaceMix(costing, way.points) ?: return ways
        // With and without hills the server offers different ways, and either can have the better ones
        if (HILLS in costing.options && mixes.none { (way, mix) -> mix.unpavedMeters >= GOOD_UNPAVED_SHARE * way.meters() }) {
            val reply = askRouter("route", routeRequest(costing.copy(options = costing.options - HILLS), stops))
            val others = if (reply?.code == 200) parseWays(reply.body, stops) else emptyList()
            for (way in others) if (way !in mixes) mixes[way] = surfaceMix(costing, way.points) ?: break
        }
        val all = mixes.keys.toList()
        return RoutePlanning.unpavedOrder(all.map { it.meters() }, mixes.values.map { it.unpavedMeters }, mixes.values.map { it.busyMeters })
            .map { all[it] }.take(MAX_WAYS)
    }

    /**
     * A loop of about [meters] towards [heading]: empty when there is none, null when the service did not answer.
     * Takes one request, and a second one when the first loop is too long or too short.
     */
    suspend fun loop(costing: Costing, start: LatLon, heading: Int, meters: Double): List<RouteLeg>? {
        fun List<RouteLeg>.length() = sumOf { RoutePlanning.cumulativeMeters(it.points).last() }
        val circle = meters / LoopPlanning.TYPICAL_DETOUR
        val first = askLoop(costing, LoopPlanning.circle(start, heading, circle)) ?: return null
        if (first.isEmpty() || abs(first.length() / meters - 1.0) <= GOOD_LOOP_DISTANCE) return first
        val second = askLoop(costing, LoopPlanning.circle(start, heading, circle * meters / first.length())).orEmpty()
        return if (second.isNotEmpty() && abs(second.length() - meters) < abs(first.length() - meters)) second else first
    }

    private suspend fun askLoop(costing: Costing, stops: List<LatLon>): List<RouteLeg>? {
        val reply = askRouter("route", routeRequest(costing, stops, isLoop = true))
        return when (reply?.code) {
            200 -> runCatching {
                val legs = parseLegs(JSONObject(reply.body).getJSONObject("trip"), stops)
                if (legs.any { it.kind.isGap }) return emptyList() // over a ferry
                LoopPlanning.trimSpurs(legs.filter { it.kind == LegKind.SNAPPED }).takeIf { it.size >= 2 }.orEmpty()
            }.getOrNull()
            400 -> emptyList()
            else -> null
        }
    }

    /** The surfaces and busy roads along a snapped [line], or null when unavailable. */
    suspend fun surfaceMix(costing: Costing, line: List<LatLon>): SurfaceMix? {
        synchronized(mixCache) { mixCache[line] }?.let { return it }
        val reply = askRouter("trace_attributes", traceRequest(costing, line))
        if (reply?.code != 200) return null
        return runCatching { parseMix(reply.body) }.getOrNull()
            ?.also { synchronized(mixCache) { mixCache[line] = it } }
    }

    /** Null without a network. When the server cannot be used although there is one, the code is not 200. */
    private suspend fun askRouter(action: String, body: JSONObject): HttpReply? = try {
        routingLock.withLock {
            delay(lastRoutingMillis + minRoutingGapMillis - System.currentTimeMillis())
            try {
                fetch("$ROUTER_URL/$action", body.toString())
            } finally {
                lastRoutingMillis = System.currentTimeMillis()
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // A refused, broken or slow connection says nothing about the network
        val hasNoNetwork = e is UnknownHostException || e is ConnectException && e.message?.contains("refused", ignoreCase = true) != true
        if (hasNoNetwork) null else HttpReply(0, "")
    }

    /** Evenly spaced heights along [route] in metres above sea level, or null when unavailable. */
    suspend fun elevationProfile(route: List<LatLon>): List<Double>? = profiles(listOf(route))?.single()

    /** How hilly the ground is under each of [lines], in metres of climb, or null when unavailable. */
    suspend fun climbForecast(lines: List<List<LatLon>>): List<Double>? = profiles(lines)?.map(RoutePlanning::elevationGainMeters)

    private suspend fun profiles(lines: List<List<LatLon>>): List<List<Double>>? = withContext(Dispatchers.Default) {
        val samples = lines.map(RoutePlanning::sampleEvenly)
        if (samples.any { it.size < 2 }) return@withContext null
        // Long routes use coarser tiles, so none needs more than a handful of downloads
        val zoom = (TERRAIN_ZOOM downTo 0).first { z ->
            samples.flatten().mapTo(HashSet()) { TilePixel.of(it, z).tile }.size <= MAX_TERRAIN_TILES
        }
        val pixels = samples.map { line -> line.map { TilePixel.of(it, zoom) } }
        try {
            val tiles = coroutineScope {
                pixels.flatten().map { it.tile }.distinct().map { tile -> async { tile to terrainTile(tile) } }.awaitAll().toMap()
            }
            lines.zip(pixels) { line, at ->
                val heights = at.map { p ->
                    val rgb = tiles.getValue(p.tile)[p.y * TILE_SIZE + p.x]
                    (rgb shr 16 and 0xFF) * 256.0 + (rgb shr 8 and 0xFF) + (rgb and 0xFF) / 256.0 - 32768.0
                }
                RoutePlanning.smoothTerrain(heights, RoutePlanning.cumulativeMeters(line).last())
            }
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
        private const val ROUTER_URL = "https://valhalla1.openstreetmap.de"
        private const val ROUTER_PRECISION = 1e6
        private const val MAX_STOPS = 10
        private const val SNAP_RADIUS_METERS = 150

        /** Nobody chose the points between start and finish of a loop, so any path around will do. */
        private const val LOOP_SNAP_RADIUS_METERS = 1_000

        /** Close enough to skip the second request. */
        private const val GOOD_LOOP_DISTANCE = 0.08

        /** Enough not to look for other ways. */
        private const val GOOD_UNPAVED_SHARE = 0.2
        private const val HILLS = "use_hills"
        private const val MAX_WAYS = 3
        private const val TERRAIN_ZOOM = 13 // about 10-20 m per pixel
        private const val MAX_TERRAIN_TILES = 12
        private const val TILE_SIZE = 256

        /** The server allows 100 km on foot and 150 km by bike, as the crow flies (December 2026). */
        private const val TOO_FAR_ERROR = 154

        /** Unconnected, no road near a stop, no path between stops. */
        private val NO_PATH_ERRORS = setOf(170, 171, 442)

        /** The server's numbers for getting on and off a ferry or a car train. */
        private val FERRY_MANEUVERS = setOf(28, 29)

        /**
         * No ferries, boats and car trains, whatever the sport. `exclude_ferries` forbids them all; the others only make
         * them unattractive, and still count should the server ever switch off its strict exclusions. Tried on Lake
         * Zurich, Foehr and the Loetschberg. There is no `use_rail`, which the server ignores without a word.
         */
        private val NO_FERRIES = mapOf(
            "exclude_ferries" to true, "use_ferry" to 0.0, "use_rail_ferry" to 0.0, "ferry_cost" to 43_200.0, "rail_ferry_cost" to 43_200.0
        )
        private val BUSY_ROADS = setOf("motorway", "trunk", "primary", "secondary")

        /**
         * On foot the server ignores the surface and only knows kinds of ways; for bikes it weighs gravel and trails
         * alike. Only choices that lead to other paths are offered. A loop can be picked by its measured surface.
         */
        fun surfaceChoices(sport: SportType, isLoop: Boolean): List<SurfacePreference> = when {
            isLoop -> SurfacePreference.entries - SurfacePreference.UNPAVED
            sport == SportType.RIDE ->
                listOf(SurfacePreference.MIXED, SurfacePreference.PAVED_ROAD, SurfacePreference.PAVED_PATH, SurfacePreference.UNPAVED)
            else -> listOf(SurfacePreference.MIXED, SurfacePreference.PAVED_ROAD, SurfacePreference.UNPAVED)
        }

        /** [preferences] with the closest surface choice that is offered. */
        fun offered(preferences: RoutePreferences, sport: SportType, isLoop: Boolean): RoutePreferences = when {
            preferences.surface in surfaceChoices(sport, isLoop) -> preferences
            else -> preferences.copy(surface = if (isLoop) SurfacePreference.GRAVEL else SurfacePreference.UNPAVED)
        }

        /**
         * Not with paved roads, which are the busy ones, nor with paved paths, which avoid them anyway.
         * On foot it changes nothing for the other surfaces.
         */
        fun canAvoidBusyRoads(sport: SportType, surface: SurfacePreference) =
            surface == SurfacePreference.MIXED ||
                sport == SportType.RIDE && surface != SurfacePreference.PAVED_ROAD && surface != SurfacePreference.PAVED_PATH

        /**
         * Each value was compared with the default on real routes in several cities (December 2026).
         * Left out because they changed nothing or made it worse: `use_roads` on a hybrid bike, and for unpaved rides
         * the bicycle type "Cross", `use_tracks`, `shortest` and `use_living_streets`.
         */
        fun costing(sport: SportType, preferences: RoutePreferences): Costing {
            val (name, options) = surfaceCosting(sport, preferences)
            return Costing(name, NO_FERRIES + options, prefersUnpaved = preferences.surface == SurfacePreference.UNPAVED)
        }

        private fun surfaceCosting(sport: SportType, preferences: RoutePreferences): Pair<String, Map<String, Any>> {
            val avoidBusy = preferences.avoidBusyRoads && canAvoidBusyRoads(sport, preferences.surface)
            if (sport == SportType.RIDE) {
                val surface = when (preferences.surface) {
                    // A mountain bike is the only type that reliably leaves busy roads
                    SurfacePreference.MIXED -> if (avoidBusy) mapOf("bicycle_type" to "Mountain") else emptyMap()
                    // Not 1.0 for bad surfaces, which finds no route at all in some places
                    SurfacePreference.PAVED_ROAD -> mapOf("bicycle_type" to "Road", "avoid_bad_surfaces" to 0.9, "use_roads" to 1.0)
                    SurfacePreference.PAVED_PATH -> mapOf("bicycle_type" to "Road", "avoid_bad_surfaces" to 0.9, "use_roads" to 0.0)
                    // Trails are where the hills are: together with the ranking, 13 to 29 % instead of 0 to 9 % unpaved around Zurich
                    SurfacePreference.UNPAVED ->
                        mapOf("bicycle_type" to "Mountain", "avoid_bad_surfaces" to 0.0, HILLS to 1.0, "use_roads" to 0.1)
                    SurfacePreference.GRAVEL, SurfacePreference.TRAIL -> mapOf("bicycle_type" to "Mountain", "avoid_bad_surfaces" to 0.0)
                }
                return Pair("bicycle", if (avoidBusy) surface + ("use_roads" to 0.0) else surface)
            }
            // Mountain trails (SAC scale T2, for hikes T3); the server's default finds no way up many mountains
            val trails = mapOf("max_hiking_difficulty" to if (sport == SportType.HIKE) 3 else 2)
            return Pair(
                "pedestrian",
                trails + when (preferences.surface) {
                    SurfacePreference.MIXED ->
                        if (avoidBusy) mapOf("walkway_factor" to 0.3, "use_living_streets" to 1.0) else emptyMap()
                    // More than 2.0 leads through parks instead, on ways the factor does not cover
                    SurfacePreference.PAVED_ROAD -> mapOf("use_tracks" to 0.0, "walkway_factor" to 2.0)
                    SurfacePreference.PAVED_PATH -> mapOf("use_tracks" to 0.0, "walkway_factor" to 0.3)
                    SurfacePreference.UNPAVED, SurfacePreference.GRAVEL, SurfacePreference.TRAIL ->
                        mapOf("use_tracks" to 1.0, "walkway_factor" to 0.3)
                }
            )
        }

        private fun legKey(costing: Costing, from: LatLon, to: LatLon) = "$costing|$from|$to"

        private fun Costing.asJson() = JSONObject()
            .put("costing", name)
            .put("costing_options", JSONObject().put(name, JSONObject(options)))

        internal fun routeRequest(costing: Costing, stops: List<LatLon>, isLoop: Boolean = false): JSONObject = costing.asJson()
            .put(
                "locations",
                JSONArray(stops.mapIndexed { i, stop ->
                    val isVia = isLoop && i != 0 && i != stops.lastIndex
                    JSONObject().put("lat", stop.first).put("lon", stop.second)
                        .put("search_cutoff", if (isVia) LOOP_SNAP_RADIUS_METERS else SNAP_RADIUS_METERS)
                        .put("search_filter", JSONObject().put("exclude_ferry", true)) // a stop on a lake must not snap to its ferry
                        .apply { if (isVia) put("type", "break_through") } // no turning back there
                })
            )
            .put("directions_type", "maneuvers") // tells about ferries
            .apply { if (stops.size == 2) put("alternates", 2) }

        private fun traceRequest(costing: Costing, points: List<LatLon>): JSONObject = costing.asJson()
            .put("encoded_polyline", PolylineEncoder.encode(points, Int.MAX_VALUE, ROUTER_PRECISION))
            .put("shape_match", "walk_or_snap")
            .put(
                "filters",
                JSONObject().put("action", "include").put(
                    "attributes",
                    JSONArray(listOf("edge.surface", "edge.use", "edge.road_class", "edge.begin_shape_index", "edge.end_shape_index", "shape"))
                )
            )

        /** Why there is no way, or null when the server means something else. */
        private fun refusal(body: String): LegKind? = when (runCatching { JSONObject(body).getInt("error_code") }.getOrNull()) {
            TOO_FAR_ERROR -> LegKind.TOO_FAR
            in NO_PATH_ERRORS -> LegKind.NO_PATH
            else -> null
        }

        /** The different ways between two stops, without those over a ferry. */
        private fun parseWays(body: String, stops: List<LatLon>): List<RouteLeg> = runCatching {
            val json = JSONObject(body)
            val others = json.optJSONArray("alternates") ?: JSONArray()
            (listOf(json) + List(others.length()) { others.getJSONObject(it) })
                .map { parseLegs(it.getJSONObject("trip"), stops).single() }
                .filter { it.kind == LegKind.SNAPPED }.distinct()
        }.getOrDefault(emptyList())

        /** `has_ferry` knows no car trains. */
        private fun usesFerry(leg: JSONObject): Boolean {
            val maneuvers = leg.optJSONArray("maneuvers") ?: JSONArray()
            return leg.optJSONObject("summary")?.optBoolean("has_ferry") == true ||
                (0 until maneuvers.length()).any { maneuvers.getJSONObject(it).optInt("type") in FERRY_MANEUVERS }
        }

        private fun parseLegs(trip: JSONObject, stops: List<LatLon>): List<RouteLeg> {
            val legs = trip.getJSONArray("legs")
            check(legs.length() == stops.size - 1)
            return List(legs.length()) { i ->
                val leg = legs.getJSONObject(i)
                if (usesFerry(leg)) return@List RouteLeg.straight(stops[i], stops[i + 1], LegKind.NO_PATH)
                val points = PolylineEncoder.decode(leg.getString("shape"), ROUTER_PRECISION).distinctNeighbours()
                if (points.size >= 2) RouteLeg(points, LegKind.SNAPPED)
                else RouteLeg.straight(stops[i], stops[i + 1], LegKind.STRAIGHT)
            }
        }

        private fun List<LatLon>.distinctNeighbours() = filterIndexed { i, point -> i == 0 || this[i - 1] != point }

        private fun parseMix(body: String): SurfaceMix {
            val json = JSONObject(body)
            val along = RoutePlanning.cumulativeMeters(PolylineEncoder.decode(json.getString("shape"), ROUTER_PRECISION))
            val edges = json.getJSONArray("edges")
            return List(edges.length()) { edges.getJSONObject(it) }.fold(SurfaceMix()) { sum, edge ->
                val meters = along[edge.getInt("end_shape_index")] - along[edge.getInt("begin_shape_index")]
                val type = SurfaceType.of(edge.optString("surface"), edge.optString("use"))
                sum + SurfaceMix(
                    meters = if (type == null) emptyMap() else mapOf(type to meters),
                    busyMeters = if (edge.optString("road_class") in BUSY_ROADS) meters else 0.0
                )
            }
        }

        internal suspend fun http(url: String, body: String?): HttpReply = request(url) { conn ->
            if (url.startsWith(ROUTER_URL)) conn.setRequestProperty("X-Client-Id", "FreeStride") // asked for by its operators
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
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
            // A blocking read does not notice cancellation, so closing the connection has to end it
            val closer = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    conn.disconnect()
                }
            }
            try {
                read(conn)
            } finally {
                closer.cancel()
            }
        }
    }
}

/** Keeps the [max] entries used last. Synchronize on it: even reading changes the order. */
internal fun <K, V> lruCache(max: Int) = object : LinkedHashMap<K, V>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<K, V>) = size > max
}
