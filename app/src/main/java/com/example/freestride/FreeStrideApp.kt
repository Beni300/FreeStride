package com.example.freestride

import android.app.Application
import com.example.freestride.data.ActivityRepository
import com.example.freestride.data.local.FreeStrideDatabase
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.location.TrackingStateHolder
import com.example.freestride.util.PlaceSearch
import com.example.freestride.util.RouteLeg
import com.example.freestride.util.RouteServices
import kotlinx.coroutines.flow.MutableStateFlow
import org.osmdroid.config.Configuration
import java.io.File

class AppContainer(application: Application) {
    val database: FreeStrideDatabase = FreeStrideDatabase.getInstance(application)
    val activityRepository: ActivityRepository = ActivityRepository(
        dao = database.activityDao(),
        privacyZoneDao = database.privacyZoneDao()
    )
    val userPreferencesRepository: UserPreferencesRepository = UserPreferencesRepository(application)
    val trackingStateHolder: TrackingStateHolder = TrackingStateHolder()
    val routeServices: RouteServices = RouteServices()
    val placeSearch: PlaceSearch = PlaceSearch()
    val targetBreadcrumbRoute: MutableStateFlow<List<RouteLeg>> = MutableStateFlow(emptyList())
}

class FreeStrideApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        configureOsmdroid()
        container = AppContainer(this)
    }

    private fun configureOsmdroid() {
        val osmdroidBase = File(cacheDir, "osmdroid").apply { mkdirs() }
        val osmdroidTiles = File(osmdroidBase, "tiles_v2").apply { mkdirs() }
        val prefs = getSharedPreferences("osmdroid_prefs", MODE_PRIVATE)
        // One-time cleanup of previously cached CartoDB "API KEY REQUIRED" tiles
        if (!prefs.getBoolean("cleared_carto_cache_v1", false)) {
            runCatching {
                File(osmdroidTiles, "cache.db").delete()
                File(osmdroidTiles, "cache.db-journal").delete()
                File(osmdroidTiles, "cache.db-shm").delete()
                File(osmdroidTiles, "cache.db-wal").delete()
                osmdroidTiles.listFiles()?.forEach { child ->
                    if (child.name.contains("Carto", ignoreCase = true)) {
                        child.deleteRecursively()
                    }
                }
            }
            prefs.edit().putBoolean("cleared_carto_cache_v1", true).apply()
        }
        val config = Configuration.getInstance()
        config.load(this, prefs)
        config.userAgentValue = OSM_USER_AGENT
        config.osmdroidBasePath = osmdroidBase
        config.osmdroidTileCache = osmdroidTiles
        config.tileFileSystemCacheMaxBytes = 100L * 1024L * 1024L
        config.tileFileSystemCacheTrimBytes = 80L * 1024L * 1024L
    }

    companion object {
        const val OSM_USER_AGENT = "FreeStride/1.0 (Android; local-first GPS fitness tracker)"
    }
}
