package com.example.freestride.util

import android.content.Context
import android.net.Uri
import com.example.freestride.FreeStrideApp
import com.example.freestride.data.local.OfflineRegionDao
import com.example.freestride.data.local.OfflineRegionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

data class OfflineTileEstimate(
    val tileCount: Int,
    val estimatedBytes: Long,
    val exceedsPolicyCap: Boolean
)

/**
 * Compliant offline map region manager:
 * - Never bulk-downloads from tile.openstreetmap.org.
 * - Supports local .zip / .mbtiles archive import via SAF.
 * - Allows bounded rate-limited caching (<= 200 tiles, 200ms delay) on CartoDB / OpenTopoMap.
 */
object OfflineMapsManager {
    const val MAX_REGION_TILES = 200
    const val RATE_LIMIT_DELAY_MS = 200L
    private const val AVG_TILE_BYTES = 22_000L

    fun estimateTiles(
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        minZoom: Int,
        maxZoom: Int
    ): OfflineTileEstimate {
        var total = 0
        for (z in minZoom..maxZoom) {
            val (x1, y1) = latLonToTile(maxLat, minLon, z)
            val (x2, y2) = latLonToTile(minLat, maxLon, z)
            val width = (x2 - x1 + 1).coerceAtLeast(1)
            val height = (y2 - y1 + 1).coerceAtLeast(1)
            total += width * height
        }
        return OfflineTileEstimate(
            tileCount = total,
            estimatedBytes = total * AVG_TILE_BYTES,
            exceedsPolicyCap = total > MAX_REGION_TILES
        )
    }

    suspend fun downloadCompliantRegion(
        context: Context,
        dao: OfflineRegionDao,
        name: String,
        provider: String, // "OPEN_TOPO"
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        minZoom: Int,
        maxZoom: Int,
        onProgress: (downloaded: Int, total: Int) -> Unit
    ): Result<OfflineRegionEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val estimate = estimateTiles(minLat, maxLat, minLon, maxLon, minZoom, maxZoom)
            require(!estimate.exceedsPolicyCap) {
                "Region too large (${estimate.tileCount} tiles). Keep under $MAX_REGION_TILES tiles to respect provider terms."
            }

            val regionDir = File(context.filesDir, "offline_regions/${System.currentTimeMillis()}").apply { mkdirs() }
            var downloaded = 0
            var totalBytes = 0L

            for (z in minZoom..maxZoom) {
                val (x1, y1) = latLonToTile(maxLat, minLon, z)
                val (x2, y2) = latLonToTile(minLat, maxLon, z)
                for (x in x1..x2) {
                    for (y in y1..y2) {
                        val urlStr = "https://a.tile.opentopomap.org/$z/$x/$y.png"
                        val outFile = File(regionDir, "$z/$x/$y.png")
                        outFile.parentFile?.mkdirs()

                        runCatching {
                            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                                connectTimeout = 6000
                                readTimeout = 6000
                                setRequestProperty("User-Agent", FreeStrideApp.OSM_USER_AGENT)
                            }
                            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                                conn.inputStream.use { input ->
                                    FileOutputStream(outFile).use { output ->
                                        totalBytes += input.copyTo(output)
                                    }
                                }
                            }
                            conn.disconnect()
                        }

                        downloaded++
                        onProgress(downloaded, estimate.tileCount)
                        delay(RATE_LIMIT_DELAY_MS)
                    }
                }
            }

            val entity = OfflineRegionEntity(
                name = name.trim().ifBlank { "Offline Region" },
                provider = provider,
                minLat = minLat,
                maxLat = maxLat,
                minLon = minLon,
                maxLon = maxLon,
                minZoom = minZoom,
                maxZoom = maxZoom,
                tileCount = downloaded,
                sizeBytes = totalBytes,
                archivePath = regionDir.absolutePath
            )
            val id = dao.insertRegion(entity)
            entity.copy(id = id)
        }
    }

    suspend fun importLocalArchive(
        context: Context,
        dao: OfflineRegionDao,
        uri: Uri,
        displayName: String
    ): Result<OfflineRegionEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "offline_archives").apply { mkdirs() }
            val safeName = FormatUtils.safeFileName(displayName.substringBeforeLast('.'))
            val ext = displayName.substringAfterLast('.', "mbtiles")
            val dest = File(dir, "${safeName}_${System.currentTimeMillis()}.$ext")
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Could not open selected map archive.")
            var bytes = 0L
            input.use { inp ->
                FileOutputStream(dest).use { out ->
                    bytes = inp.copyTo(out)
                }
            }
            val entity = OfflineRegionEntity(
                name = displayName.substringBeforeLast('.').ifBlank { "Local Archive" },
                provider = "LOCAL_ARCHIVE",
                minLat = 0.0,
                maxLat = 0.0,
                minLon = 0.0,
                maxLon = 0.0,
                minZoom = 0,
                maxZoom = 18,
                tileCount = 0,
                sizeBytes = bytes,
                archivePath = dest.absolutePath
            )
            val id = dao.insertRegion(entity)
            entity.copy(id = id)
        }
    }

    private fun latLonToTile(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
        val n = 1 shl zoom
        val clampedLat = lat.coerceIn(-85.0511, 85.0511)
        val x = floor((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
        val latRad = Math.toRadians(clampedLat)
        val y = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt().coerceIn(0, n - 1)
        return x to y
    }
}
