package com.example.freestride.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.freestride.FreeStrideApp
import com.example.freestride.R
import com.example.freestride.data.model.MapLayer
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.FinishCoral
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassBackdropCache
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalAccent
import com.example.freestride.ui.theme.LocalGlassRenderMode
import com.example.freestride.ui.theme.StartGreen
import com.example.freestride.util.LegKind
import com.example.freestride.util.RouteLeg
import com.example.freestride.util.RoutePlanning
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourcePolicy
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.util.PointReducer
import org.osmdroid.util.TileSystem
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.milestones.MilestoneManager
import org.osmdroid.views.overlay.milestones.MilestonePathDisplayer
import org.osmdroid.views.overlay.milestones.MilestonePixelDistanceLister

val MeaningfulTilePolicy = TileSourcePolicy(
    2,
    TileSourcePolicy.FLAG_NO_BULK or
        TileSourcePolicy.FLAG_NO_PREVENTIVE or
        TileSourcePolicy.FLAG_USER_AGENT_MEANINGFUL
)

// Working FreeStrideOSM source (no FLAG_USER_AGENT_NORMALIZED, meaningful UA, zero CARTO watermark)
val FreeStrideOsmTileSource = XYTileSource(
    "FreeStrideOSM",
    0,
    19,
    256,
    ".png",
    arrayOf("https://tile.openstreetmap.org/"),
    "© OpenStreetMap contributors",
    MeaningfulTilePolicy
)

val FreeStrideTopoTileSource = XYTileSource(
    "FreeStrideTopo",
    0,
    17,
    256,
    ".png",
    arrayOf(
        "https://a.tile.opentopomap.org/",
        "https://b.tile.opentopomap.org/",
        "https://c.tile.opentopomap.org/"
    ),
    "© OpenTopoMap (CC-BY-SA)",
    MeaningfulTilePolicy
)

const val ESRI_SATELLITE_BASE_URL =
    "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"

fun buildSatelliteTileUrl(zoom: Int, x: Int, y: Int): String =
    "$ESRI_SATELLITE_BASE_URL$zoom/$y/$x"

val FreeStrideSatelliteTileSource = object : OnlineTileSourceBase(
    "FreeStrideSatellite",
    0,
    18,
    256,
    "",
    arrayOf(ESRI_SATELLITE_BASE_URL),
    "Imagery © Esri",
    MeaningfulTilePolicy
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        return buildSatelliteTileUrl(
            zoom = MapTileIndex.getZoom(pMapTileIndex),
            x = MapTileIndex.getX(pMapTileIndex),
            y = MapTileIndex.getY(pMapTileIndex)
        )
    }
}

private fun tileSourceFor(layer: MapLayer): OnlineTileSourceBase = when (layer) {
    MapLayer.STANDARD -> FreeStrideOsmTileSource
    MapLayer.TERRAIN -> FreeStrideTopoTileSource
    MapLayer.SATELLITE -> FreeStrideSatelliteTileSource
}

/**
 * Hue-preserving dark-mode color matrix for FreeStrideOSM and OpenTopoMap:
 * - Inverts luminance while rotating hue 180° back so parks remain muted teal-green
 *   and water stays deep midnight blue.
 * - Tints urban blocks to rich dark slate-blue / charcoal with crisp road contrast
 *   that looks vibrant behind optical Liquid Glass.
 */
private fun createDarkModeFilter(): ColorMatrixColorFilter {
    val invert = ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    // Approximate 180-degree hue rotation matrix to restore greens/blues after invert
    val hueRotate180 = ColorMatrix(
        floatArrayOf(
            -0.574f, 1.430f, 0.144f, 0f, 0f,
            0.426f, 0.430f, 0.144f, 0f, 0f,
            0.426f, 1.430f, -0.856f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    val saturation = ColorMatrix().apply { setSaturation(0.76f) }
    val slateTealTint = ColorMatrix(
        floatArrayOf(
            0.76f, 0f, 0f, 0f, 12f,
            0f, 0.88f, 0f, 0f, 22f,
            0f, 0f, 1.02f, 0f, 34f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    val combined = ColorMatrix()
    combined.postConcat(invert)
    combined.postConcat(hueRotate180)
    combined.postConcat(saturation)
    combined.postConcat(slateTealTint)
    return ColorMatrixColorFilter(combined)
}

private fun createDotDrawable(
    context: android.content.Context,
    fillColor: Int,
    strokeColor: Int = android.graphics.Color.WHITE,
    sizeDp: Int = 18
): GradientDrawable {
    val density = context.resources.displayMetrics.density
    val sizePx = (sizeDp * density).toInt()
    val strokePx = (3f * density).toInt()
    return GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fillColor)
        setStroke(strokePx, strokeColor)
        setSize(sizePx, sizePx)
    }
}

private fun routeLine(mapView: MapView, color: Color, widthPx: Float) = Polyline(mapView).apply {
    outlinePaint.strokeCap = Paint.Cap.ROUND
    outlinePaint.strokeJoin = Paint.Join.ROUND
    outlinePaint.strokeWidth = widthPx
    outlinePaint.color = color.toArgb()
    outlinePaint.isAntiAlias = true
}

/** Arrow heads along a line that show which way it runs. */
private fun directionArrows(color: Color, sizePx: Float): MilestoneManager {
    val arrow = Path().apply {
        moveTo(sizePx, 0f)
        lineTo(-sizePx * 0.7f, -sizePx * 0.8f)
        lineTo(-sizePx * 0.7f, sizePx * 0.8f)
        close()
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() }
    return MilestoneManager(MilestonePixelDistanceLister(90.0, 260.0), MilestonePathDisplayer(0.0, true, arrow, paint))
}

/** One finger draws [line]; a second finger drops it and leaves the touch to the map. */
private class DrawingOverlay(
    private val line: Polyline,
    private val onDrawn: (List<Pair<Double, Double>>) -> Unit
) : Overlay() {
    private val points = ArrayList<GeoPoint>()
    private var isDrawing = false

    override fun onTouchEvent(event: MotionEvent, map: MapView): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                points.clear()
                isDrawing = true
                add(event, map)
            }
            MotionEvent.ACTION_MOVE -> if (isDrawing) add(event, map)
            MotionEvent.ACTION_UP -> if (isDrawing) {
                // Thinning measures from the line between both ends, which a closed loop does not have
                if (points.size > 2 && points.first() == points.last()) points.removeAt(points.lastIndex)
                // Drops points that are less than about 2 px off the line
                val tolerance = 2 * TileSystem.GroundResolution(map.mapCenter.latitude, map.zoomLevelDouble) / METERS_PER_DEGREE
                val thinned = if (points.size > 2) PointReducer.reduceWithTolerance(points, tolerance) else points
                val drawn = thinned.map { it.latitude to it.longitude }
                reset(map)
                if (drawn.distinct().size >= 2) onDrawn(drawn)
                return true
            }
            else -> reset(map)
        }
        return isDrawing
    }

    private fun add(event: MotionEvent, map: MapView) {
        val at = map.projection.fromPixels(event.x.toInt(), event.y.toInt())
        points.add(GeoPoint(at.latitude, at.longitude))
        line.setPoints(points)
        map.invalidate()
    }

    private fun reset(map: MapView) {
        isDrawing = false
        points.clear()
        line.setPoints(points)
        map.invalidate()
    }
}

private const val METERS_PER_DEGREE = 111_195.0

@Composable
fun OsmMapView(
    routePoints: List<Pair<Double, Double>>,
    modifier: Modifier = Modifier,
    mapLayer: MapLayer = MapLayer.STANDARD,
    targetRoute: List<RouteLeg> = emptyList(),
    liftSegments: List<List<Pair<Double, Double>>> = emptyList(),
    currentLocation: Pair<Double, Double>? = null,
    showStartFinishMarkers: Boolean = false,
    followUser: Boolean = false,
    fitRouteBounds: Boolean = false,
    recenterTrigger: Int = 0,
    claimTouches: Boolean = false,
    fitTargetTrigger: Int = 0,
    /** Pixels at the top and bottom that panels cover when the target route is fitted. */
    fitCovered: () -> Pair<Int, Int> = { 0 to 0 },
    waypoints: List<Pair<Double, Double>> = emptyList(),
    onMapTap: ((Double, Double) -> Unit)? = null,
    onWaypointMoved: (Int, Double, Double) -> Unit = { _, _, _ -> },
    onWaypointTap: (Int) -> Unit = {},
    selectedWaypoint: Int? = null,
    /** A place to show; the camera goes there each time it changes. */
    pin: Pair<Double, Double>? = null,
    /** A spot on the route that follows a finger, so it is read outside of composition. */
    cursor: () -> Pair<Double, Double>? = { null },
    /** While set, one finger draws a line and two fingers move the map. */
    onDrawn: ((List<Pair<Double, Double>>) -> Unit)? = null,
    onCameraMoved: (Double, Double) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val darkFilter = remember { createDarkModeFilter() }
    val latestTrigger by rememberUpdatedState(recenterTrigger)
    val latestOnMapTap by rememberUpdatedState(onMapTap)
    val latestOnWaypointMoved by rememberUpdatedState(onWaypointMoved)
    val latestOnWaypointTap by rememberUpdatedState(onWaypointTap)
    val latestOnDrawn by rememberUpdatedState(onDrawn)
    val latestOnCameraMoved by rememberUpdatedState(onCameraMoved)
    val latestCursor by rememberUpdatedState(cursor)
    val accent = LocalAccent.current

    // Keep map tiles and route geometry strictly LTR even in RTL locales
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val createMapView = { camera: DoubleArray ->
            Configuration.getInstance().userAgentValue = FreeStrideApp.OSM_USER_AGENT
            object : MapView(context) {
                // Inside a pager the first sideways move would otherwise be taken as a tab swipe
                override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                    if (claimTouches && event.actionMasked == MotionEvent.ACTION_DOWN) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    return super.dispatchTouchEvent(event)
                }
            }.apply {
                setTileSource(tileSourceFor(mapLayer))
                setMultiTouchControls(true)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                isTilesScaledToDpi = true
                minZoomLevel = 3.0
                maxZoomLevel = 19.0
                controller.setZoom(camera[2])
                controller.setCenter(GeoPoint(camera[0], camera[1]))
            }
        }
        // The camera outlives the view, so returning to a map or rotating keeps the user's position and zoom
        val mapView = rememberSaveable(
            context,
            saver = Saver<MapView, DoubleArray>(
                save = { doubleArrayOf(it.mapCenter.latitude, it.mapCenter.longitude, it.zoomLevelDouble) },
                restore = createMapView
            )
        ) { createMapView(doubleArrayOf(48.8566, 2.3522, 15.5)) }
        val hasCenteredOnce = rememberSaveable { booleanArrayOf(false) }

        // Recorded track: solid accent on a dark casing, so it stands out on street, dark and satellite maps
        val trackPolylines = remember(mapView, accent) {
            listOf(
                routeLine(mapView, BrandObsidian.copy(alpha = 0.72f), 17f),
                routeLine(mapView, accent.vivid, 10f)
            )
        }

        val targetGeoPoints = remember(targetRoute) { RoutePlanning.joinLegs(targetRoute).map { GeoPoint(it.first, it.second) } }
        val targetPaths = remember(targetRoute) { RoutePlanning.runs(targetRoute) { it == LegKind.SNAPPED || it == LegKind.FIXED } }
        // Nothing is drawn for gaps, nor for legs that still wait for their path
        val targetStraights = remember(targetRoute) { RoutePlanning.runs(targetRoute) { it.isStraight } }

        // Straight lines that follow no path: dots on a dark string, without arrows, never mistaken for the guide route
        val straightPolylines = remember(mapView, accent, targetStraights) {
            targetStraights.flatMap { line ->
                listOf(
                    routeLine(mapView, BrandObsidian.copy(alpha = 0.72f), 14f),
                    routeLine(mapView, accent.vivid, 9f).apply { outlinePaint.pathEffect = DashPathEffect(floatArrayOf(0.1f, 22f), 0f) }
                ).onEach { drawn -> drawn.setPoints(line.map { GeoPoint(it.first, it.second) }) }
            }
        }

        // Guide route: a pale ribbon with accent dashes, never mistaken for the recorded track
        val guidePolylines = remember(mapView, accent, targetPaths) {
            targetPaths.flatMap { path ->
                listOf(
                    routeLine(mapView, BrandObsidian.copy(alpha = 0.55f), 16f),
                    routeLine(mapView, Color.White.copy(alpha = 0.92f), 12f),
                    routeLine(mapView, accent.onLight, 6f).apply {
                        outlinePaint.pathEffect = DashPathEffect(floatArrayOf(16f, 16f), 0f)
                        // Mutable: the map empties this list when it closes
                        setMilestoneManagers(mutableListOf(directionArrows(Color.White, 17f), directionArrows(BrandObsidian, 12f)))
                    }
                ).onEach { drawn -> drawn.setPoints(path.map { GeoPoint(it.first, it.second) }) }
            }
        }

        val tapOverlay = remember(mapView) {
            MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                    val onTap = latestOnMapTap ?: return false
                    onTap(p.latitude, p.longitude)
                    return true
                }

                override fun longPressHelper(p: GeoPoint): Boolean = false
            })
        }

        // Kept across updates so a drag in progress survives a redraw
        val waypointMarkers = remember(mapView, waypoints, selectedWaypoint, accent) {
            // A loop or an out-and-back passes the same point twice, which needs only one marker
            waypoints.distinct().map { point ->
                val index = waypoints.indexOf(point)
                val color = when {
                    index == 0 -> StartGreen
                    index == waypoints.lastIndex -> FinishCoral
                    else -> accent.onLight
                }
                Marker(mapView).apply {
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    position = GeoPoint(point.first, point.second)
                    icon = createDotDrawable(context, color.toArgb(), sizeDp = if (index == selectedWaypoint) 32 else 22)
                    setInfoWindow(null)
                    setOnMarkerClickListener { _, _ ->
                        latestOnWaypointTap(index)
                        true
                    }
                    isDraggable = true
                    setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                        override fun onMarkerDragStart(marker: Marker) = Unit
                        override fun onMarkerDrag(marker: Marker) = Unit
                        override fun onMarkerDragEnd(marker: Marker) =
                            latestOnWaypointMoved(index, marker.position.latitude, marker.position.longitude)
                    })
                }
            }
        }

        val dot = { color: Color, sizeDp: Int ->
            Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createDotDrawable(context, color.toArgb(), sizeDp = sizeDp)
                setInfoWindow(null)
            }
        }
        val guideStartMarker = remember(mapView) { dot(StartGreen, 16) }
        val guideFinishMarker = remember(mapView) { dot(FinishCoral, 16) }
        val pinMarker = remember(mapView, accent) { dot(accent.vivid, 28) }
        val cursorMarker = remember(mapView, accent) { dot(BrandObsidian, 20).apply { isEnabled = false } }
        val drawingLine = remember(mapView, accent) { routeLine(mapView, accent.onLight, 10f) }
        val drawingOverlay = remember(mapView, drawingLine) { DrawingOverlay(drawingLine) { latestOnDrawn?.invoke(it) } }

        // Moved without a full update, which would rebuild every overlay on each step of the finger
        LaunchedEffect(mapView, cursorMarker) {
            snapshotFlow { latestCursor() }.collect { at ->
                cursorMarker.isEnabled = at != null
                if (at != null) cursorMarker.position = GeoPoint(at.first, at.second)
                mapView.invalidate()
            }
        }
        DisposableEffect(mapView) {
            val listener = object : MapListener {
                override fun onScroll(event: ScrollEvent?) = report()
                override fun onZoom(event: ZoomEvent?) = report()
                private fun report(): Boolean {
                    latestOnCameraMoved(mapView.mapCenter.latitude, mapView.mapCenter.longitude)
                    return false
                }
            }
            mapView.addMapListener(listener)
            onDispose { mapView.removeMapListener(listener) }
        }

        val startMarker = remember(mapView) {
            Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createDotDrawable(context, StartGreen.toArgb())
                title = "Start"
            }
        }

        val finishMarker = remember(mapView) {
            Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createDotDrawable(context, FinishCoral.toArgb())
                title = "Finish"
            }
        }

        val liveMarker = remember(mapView) {
            Marker(mapView).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createDotDrawable(
                    context = context,
                    fillColor = Color(0xFF3B9EFF).toArgb(),
                    strokeColor = android.graphics.Color.WHITE,
                    sizeDp = 20
                )
                title = "Current Location"
            }
        }

        val lastState = remember {
            object {
                var lastRecenterTrigger = recenterTrigger
                var lastRouteSize = -1
                var lastFitTargetTrigger = 0
                var lastPin = pin
                var lastLines: List<Any> = emptyList()
                var lastMapLayer: MapLayer? = mapLayer
            }
        }

        DisposableEffect(lifecycleOwner, mapView) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> mapView.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                mapView.onDetach()
            }
        }

        AndroidView(
            modifier = modifier,
            factory = { mapView },
            update = { map ->
                if (lastState.lastMapLayer != mapLayer) {
                    val prevCenter = map.mapCenter
                    val prevZoom = map.zoomLevelDouble
                    map.setTileSource(tileSourceFor(mapLayer))
                    map.controller.setZoom(prevZoom)
                    map.controller.setCenter(prevCenter)
                    lastState.lastMapLayer = mapLayer
                }

                // Rich dark slate-blue / teal-green filter on OSM & OpenTopo in Dark mode; Satellite stays natural
                val shouldApplyDarkFilter = isDark && mapLayer != MapLayer.SATELLITE
                map.overlayManager.tilesOverlay.setColorFilter(if (shouldApplyDarkFilter) darkFilter else null)

                map.overlays.clear()

                map.overlays.addAll(straightPolylines)
                map.overlays.addAll(guidePolylines)
                if (targetGeoPoints.size >= 2) {
                    // The planner's own points already mark the ends
                    if (waypoints.isEmpty()) {
                        guideStartMarker.position = targetGeoPoints.first()
                        guideFinishMarker.position = targetGeoPoints.last()
                        if (targetGeoPoints.first() != targetGeoPoints.last()) map.overlays.add(guideFinishMarker)
                        map.overlays.add(guideStartMarker)
                    }
                }

                // Dimmed dashed ski lift segments
                liftSegments.forEach { seg ->
                    if (seg.size >= 2) {
                        val liftPoly = Polyline(map).apply {
                            outlinePaint.strokeCap = Paint.Cap.ROUND
                            outlinePaint.strokeWidth = 6f
                            outlinePaint.color = android.graphics.Color.argb(140, 148, 163, 184)
                            outlinePaint.pathEffect = DashPathEffect(floatArrayOf(12f, 12f), 0f)
                            setPoints(seg.map { GeoPoint(it.first, it.second) })
                        }
                        map.overlays.add(liftPoly)
                    }
                }

                val geoPoints = routePoints.map { GeoPoint(it.first, it.second) }
                if (geoPoints.size >= 2) {
                    trackPolylines.forEach {
                        it.setPoints(geoPoints)
                        map.overlays.add(it)
                    }
                }

                if (showStartFinishMarkers && geoPoints.isNotEmpty()) {
                    startMarker.position = geoPoints.first()
                    map.overlays.add(startMarker)
                    if (geoPoints.size >= 2) {
                        finishMarker.position = geoPoints.last()
                        map.overlays.add(finishMarker)
                    }
                }

                if (currentLocation != null) {
                    liveMarker.position = GeoPoint(currentLocation.first, currentLocation.second)
                    map.overlays.add(liveMarker)
                }

                // Above the lines, which would otherwise swallow taps, and below the draggable waypoints
                if (onMapTap != null) map.overlays.add(tapOverlay)
                map.overlays.addAll(waypointMarkers)
                if (pin != null) {
                    pinMarker.position = GeoPoint(pin.first, pin.second)
                    map.overlays.add(pinMarker)
                }
                map.overlays.add(cursorMarker)
                if (onDrawn != null) {
                    map.overlays.add(drawingLine)
                    map.overlays.add(drawingOverlay)
                }

                if (pin != lastState.lastPin) {
                    lastState.lastPin = pin
                    if (pin != null) {
                        hasCenteredOnce[0] = true
                        map.controller.animateTo(GeoPoint(pin.first, pin.second), map.zoomLevelDouble.coerceAtLeast(15.0), null)
                    }
                }

                // Also the points that no path leads to
                val toFit = targetGeoPoints + waypoints.map { GeoPoint(it.first, it.second) }
                if (fitTargetTrigger != lastState.lastFitTargetTrigger && toFit.size >= 2) {
                    lastState.lastFitTargetTrigger = fitTargetTrigger
                    hasCenteredOnce[0] = true
                    val bounds = BoundingBox.fromGeoPointsSafe(toFit)
                    map.post { // after layout, when the panels have their size
                        val (top, bottom) = fitCovered()
                        val margin = 60
                        val zoom = MapView.getTileSystem()
                            .getBoundingBoxZoom(bounds, map.width - 2 * margin, (map.height - top - bottom - 2 * margin).coerceAtLeast(200))
                            .coerceIn(map.minZoomLevel, 17.0)
                        val center = bounds.centerWithDateLine
                        val degreesPerPixel = TileSystem.GroundResolution(center.latitude, zoom) / METERS_PER_DEGREE
                        val shifted = center.latitude - (bottom - top) / 2.0 * degreesPerPixel
                        map.controller.animateTo(GeoPoint(shifted.coerceIn(-85.0, 85.0), center.longitude), zoom, null)
                    }
                }

                val shouldRecenter = latestTrigger != lastState.lastRecenterTrigger
                if (shouldRecenter) {
                    lastState.lastRecenterTrigger = latestTrigger
                }

                if (fitRouteBounds && geoPoints.isNotEmpty() && (shouldRecenter || lastState.lastRouteSize != geoPoints.size)) {
                    lastState.lastRouteSize = geoPoints.size
                    if (geoPoints.size >= 2) {
                        val bbox = BoundingBox.fromGeoPointsSafe(geoPoints)
                        map.post {
                            runCatching { map.zoomToBoundingBox(bbox, true, 120) }
                        }
                    } else {
                        map.controller.animateTo(geoPoints.first())
                        map.controller.setZoom(16.0)
                    }
                } else if (currentLocation != null && (shouldRecenter || followUser || !hasCenteredOnce[0])) {
                    val target = GeoPoint(currentLocation.first, currentLocation.second)
                    if (!hasCenteredOnce[0]) {
                        map.controller.setZoom(16.5)
                        map.controller.setCenter(target)
                        hasCenteredOnce[0] = true
                    } else {
                        map.controller.animateTo(target)
                    }
                }

                val lines = listOf(routePoints, targetRoute, waypoints, accent, selectedWaypoint ?: -1, pin ?: 0)
                if (lines != lastState.lastLines) {
                    lastState.lastLines = lines
                    LiquidGlassBackdropCache.refreshBehind(map)
                }
                map.invalidate()
            }
        )
    }
}

@Composable
fun MapLayerSwitcherButton(
    selectedLayer: MapLayer,
    onLayerSelected: (MapLayer) -> Unit,
    modifier: Modifier = Modifier,
    onOpenOfflineMaps: (() -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val glassMode = LocalGlassRenderMode.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Box(modifier = modifier) {
        if (glassMode != GlassRenderMode.STANDARD_SOLID) {
            LiquidGlassSurface(
                modifier = Modifier
                    .size(44.dp)
                    .clickable { expanded = true },
                cornerRadius = 22.dp,
                blurRadius = 1.2.dp,
                refractionHeight = 14.dp,
                refractionStrength = 18.dp
            ) {
                Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = stringResource(R.string.map_layer_simple),
                        tint = if (isDark) Color.White else BrandObsidian,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else {
            SmallFloatingActionButton(
                onClick = { expanded = true },
                shape = CircleShape,
                containerColor = BrandObsidian.copy(alpha = 0.80f),
                contentColor = Color.White
            ) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = stringResource(R.string.map_layer_simple)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(20.dp)
        ) {
            MapLayer.entries.forEach { layer ->
                val isSelected = layer == selectedLayer
                val label = when (layer) {
                    MapLayer.STANDARD -> stringResource(R.string.map_layer_simple)
                    MapLayer.TERRAIN -> stringResource(R.string.map_layer_terrain)
                    MapLayer.SATELLITE -> stringResource(R.string.map_layer_satellite)
                }
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = when (layer) {
                                MapLayer.STANDARD -> Icons.Rounded.Map
                                MapLayer.TERRAIN -> Icons.Rounded.Terrain
                                MapLayer.SATELLITE -> Icons.Rounded.SatelliteAlt
                            },
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    text = {
                        Column {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = layer.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    trailingIcon = {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onLayerSelected(layer)
                    }
                )
            }
            if (onOpenOfflineMaps != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.action_offline_maps),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenOfflineMaps()
                    }
                )
            }
        }
    }
}

@Composable
fun MapAttributionBadge(
    mapLayer: MapLayer,
    modifier: Modifier = Modifier
) {
    val glassMode = LocalGlassRenderMode.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        if (glassMode != GlassRenderMode.STANDARD_SOLID) {
            LiquidGlassSurface(
                modifier = modifier,
                cornerRadius = 14.dp,
                blurRadius = 1.2.dp,
                refractionHeight = 10.dp,
                refractionStrength = 18.dp
            ) {
                Text(
                    text = mapLayer.attribution,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDark) Color.White.copy(alpha = 0.90f) else BrandObsidian.copy(alpha = 0.90f),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        } else {
            Surface(
                modifier = modifier,
                shape = RoundedCornerShape(percent = 50),
                color = BrandObsidian.copy(alpha = 0.72f),
                contentColor = Color.White.copy(alpha = 0.88f)
            ) {
                Text(
                    text = mapLayer.attribution,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}
