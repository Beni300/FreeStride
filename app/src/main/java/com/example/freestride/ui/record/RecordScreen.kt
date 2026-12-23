package com.example.freestride.ui.record

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Emergency
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.FreeStrideApp
import com.example.freestride.R
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.location.MslAltitudeResolver
import com.example.freestride.ui.components.ExpressiveRecordControls
import com.example.freestride.ui.components.MapAttributionBadge
import com.example.freestride.ui.components.MapLayerSwitcherButton
import com.example.freestride.ui.components.OfflineMapsSheet
import com.example.freestride.ui.components.OsmMapView
import com.example.freestride.ui.components.ScrollableSymmetricalChipRow
import com.example.freestride.ui.components.SegmentedOption
import com.example.freestride.ui.components.SkiGloveControls
import com.example.freestride.ui.components.TopStatusBannerHost
import com.example.freestride.ui.components.icon
import com.example.freestride.ui.components.localizedName
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.BrandVoltLime
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.GpsGoodGreen
import com.example.freestride.ui.theme.GpsWarnAmber
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalFloatingNavBottomPadding
import com.example.freestride.ui.theme.LocalGlassRenderMode
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.GpxImporter
import com.example.freestride.util.SosHelper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecordScreen(
    viewModel: RecordViewModel,
    onWorkoutSaved: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = context.applicationContext as FreeStrideApp
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val trackingState by viewModel.trackingState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val showSaveSheet by viewModel.showSaveSheet.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val saveError by viewModel.saveError.collectAsStateWithLifecycle()
    val targetRoute by app.container.targetBreadcrumbRoute.collectAsStateWithLifecycle()
    val offlineRegions by app.container.database.offlineRegionDao().observeAllRegions()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var locationGranted by remember { mutableStateOf(hasLocationPermission(context)) }
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var showOfflineMaps by remember { mutableStateOf(false) }
    var showSosDialog by remember { mutableStateOf(false) }
    var metricsExpanded by remember { mutableStateOf(false) }
    var isCardMorphing by remember { mutableStateOf(false) }

    LaunchedEffect(metricsExpanded) {
        isCardMorphing = true
        delay(320L)
        isCardMorphing = false
    }

    val requiredPermissions = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        locationGranted = hasLocationPermission(context)
    }

    val breadcrumbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = GpxImporter.importFromUri(context, uri)
                res.onSuccess { list ->
                    val pts = list.firstOrNull()?.points?.map { it.latitude to it.longitude }.orEmpty()
                    app.container.targetBreadcrumbRoute.value = pts
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        locationGranted = hasLocationPermission(context)
    }

    val isIdle = trackingState.status == TrackingStatus.IDLE
    @SuppressLint("MissingPermission")
    DisposableEffect(locationGranted, isIdle) {
        if (!locationGranted || !isIdle) {
            onDispose { }
        } else {
            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
            fusedClient.lastLocation.addOnSuccessListener { location ->
                if (location != null) {
                    scope.launch {
                        val msl = MslAltitudeResolver.resolveMslAltitudeMeters(context, location)
                        viewModel.updatePreviewLocation(
                            latitude = location.latitude,
                            longitude = location.longitude,
                            accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
                            altitudeMeters = msl
                        )
                    }
                }
            }
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
                .setMinUpdateIntervalMillis(2000L)
                .build()
            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val loc = result.lastLocation ?: return
                    scope.launch {
                        val msl = MslAltitudeResolver.resolveMslAltitudeMeters(context, loc)
                        viewModel.updatePreviewLocation(
                            latitude = loc.latitude,
                            longitude = loc.longitude,
                            accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else null,
                            altitudeMeters = msl
                        )
                    }
                }
            }
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            onDispose { fusedClient.removeLocationUpdates(callback) }
        }
    }

    val routePoints = remember(trackingState.trackPoints) {
        trackingState.trackPoints.filter { !it.isLiftSegment }.map { it.latitude to it.longitude }
    }
    val liftSegments = remember(trackingState.trackPoints) {
        val segs = mutableListOf<List<Pair<Double, Double>>>()
        var current = mutableListOf<Pair<Double, Double>>()
        for (pt in trackingState.trackPoints) {
            if (pt.isLiftSegment) {
                current.add(pt.latitude to pt.longitude)
            } else if (current.isNotEmpty()) {
                if (current.size >= 2) segs.add(current)
                current = mutableListOf()
            }
        }
        if (current.size >= 2) segs.add(current)
        segs
    }
    val currentLoc = remember(trackingState.currentLatitude, trackingState.currentLongitude) {
        val lat = trackingState.currentLatitude
        val lon = trackingState.currentLongitude
        if (lat != null && lon != null) lat to lon else null
    }

    val glassMode = LocalGlassRenderMode.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val navBottomPad = LocalFloatingNavBottomPadding.current
    val useGlass = glassMode != GlassRenderMode.STANDARD_SOLID

    Box(modifier = modifier.fillMaxSize()) {
        OsmMapView(
            routePoints = routePoints,
            mapLayer = prefs.mapLayer,
            targetRoutePoints = targetRoute,
            liftSegments = liftSegments,
            currentLocation = currentLoc,
            followUser = trackingState.status == TrackingStatus.RECORDING,
            recenterTrigger = recenterTrigger,
            modifier = Modifier.fillMaxSize()
        )

        TopStatusBannerHost(
            message = saveError,
            onDismiss = { viewModel.clearSaveError() },
            isError = true,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Top floating overlay: GPS status, status badges, optical Liquid Glass map controls, 6-sport row
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .then(if (useGlass) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val acc = trackingState.lastAccuracyMeters
                val gpsGood = acc != null && acc <= 20f
                val statusLabel = when (trackingState.status) {
                    TrackingStatus.ON_LIFT -> stringResource(R.string.notif_status_on_lift)
                    TrackingStatus.AUTO_PAUSED -> stringResource(R.string.notif_status_auto_paused)
                    else -> when {
                        !locationGranted -> stringResource(R.string.permission_location_title)
                        acc == null -> "GPS..."
                        gpsGood -> "GPS ±${acc.toInt()}m"
                        else -> "±${acc.toInt()}m"
                    }
                }
                if (useGlass) {
                    LiquidGlassSurface(
                        modifier = Modifier
                            .height(36.dp)
                            .widthIn(min = 132.dp),
                        cornerRadius = 18.dp,
                        blurRadius = 1.2.dp,
                        refractionHeight = 12.dp,
                        refractionStrength = 18.dp,
                        surfaceTint = if (isDark) BrandObsidian.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.22f),
                        contentColor = if (isDark) Color.White else BrandObsidian
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (gpsGood) Icons.Rounded.GpsFixed else Icons.Rounded.GpsNotFixed,
                                contentDescription = null,
                                tint = if (gpsGood) GpsGoodGreen else GpsWarnAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = CircleShape,
                        color = BrandObsidian.copy(alpha = 0.80f),
                        contentColor = Color.White,
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (gpsGood) Icons.Rounded.GpsFixed else Icons.Rounded.GpsNotFixed,
                                contentDescription = null,
                                tint = if (gpsGood) GpsGoodGreen else GpsWarnAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (useGlass) {
                        LiquidGlassSurface(
                            modifier = Modifier
                                .size(44.dp)
                                .clickable { showSosDialog = true },
                            cornerRadius = 22.dp,
                            blurRadius = 1.2.dp,
                            refractionHeight = 14.dp,
                            refractionStrength = 18.dp,
                            surfaceTint = Color(0xFFB91C1C).copy(alpha = 0.36f),
                            rimColor = Color(0xFFEF4444),
                            rimWidth = 1.2.dp
                        ) {
                            Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Emergency, contentDescription = stringResource(R.string.action_sos), tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                        LiquidGlassSurface(
                            modifier = Modifier
                                .size(44.dp)
                                .clickable {
                                    if (targetRoute.isEmpty()) {
                                        breadcrumbLauncher.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*"))
                                    } else {
                                        app.container.targetBreadcrumbRoute.value = emptyList()
                                    }
                                },
                            cornerRadius = 22.dp,
                            blurRadius = 1.2.dp,
                            refractionHeight = 14.dp,
                            refractionStrength = 18.dp,
                            surfaceTint = if (targetRoute.isNotEmpty()) {
                                BrandVoltLime.copy(alpha = 0.32f)
                            } else if (isDark) {
                                BrandObsidian.copy(alpha = 0.14f)
                            } else {
                                Color.White.copy(alpha = 0.22f)
                            },
                            rimColor = if (targetRoute.isNotEmpty()) BrandVoltLime else null,
                            rimWidth = 1.4.dp
                        ) {
                            Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.AltRoute,
                                    contentDescription = "Target route",
                                    tint = if (targetRoute.isNotEmpty() && isDark) BrandVoltLime else if (isDark) Color.White else BrandObsidian,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        MapLayerSwitcherButton(
                            selectedLayer = prefs.mapLayer,
                            onLayerSelected = { viewModel.setMapLayer(it) },
                            onOpenOfflineMaps = { showOfflineMaps = true }
                        )
                        LiquidGlassSurface(
                            modifier = Modifier
                                .size(44.dp)
                                .clickable { recenterTrigger++ },
                            cornerRadius = 22.dp,
                            blurRadius = 1.2.dp,
                            refractionHeight = 14.dp,
                            refractionStrength = 18.dp,
                            surfaceTint = if (isDark) BrandObsidian.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.22f)
                        ) {
                            Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = if (isDark) Color.White else BrandObsidian, modifier = Modifier.size(20.dp))
                            }
                        }
                    } else {
                        SmallFloatingActionButton(
                            onClick = { showSosDialog = true },
                            shape = CircleShape,
                            containerColor = Color(0xFFB91C1C).copy(alpha = 0.90f),
                            contentColor = Color.White
                        ) {
                            Icon(Icons.Rounded.Emergency, contentDescription = stringResource(R.string.action_sos))
                        }
                        SmallFloatingActionButton(
                            onClick = {
                                if (targetRoute.isEmpty()) {
                                    breadcrumbLauncher.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*"))
                                } else {
                                    app.container.targetBreadcrumbRoute.value = emptyList()
                                }
                            },
                            shape = CircleShape,
                            containerColor = if (targetRoute.isNotEmpty()) BrandVoltLime else BrandObsidian.copy(alpha = 0.80f),
                            contentColor = if (targetRoute.isNotEmpty()) BrandObsidian else Color.White
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.AltRoute, contentDescription = "Target route")
                        }
                        MapLayerSwitcherButton(
                            selectedLayer = prefs.mapLayer,
                            onLayerSelected = { viewModel.setMapLayer(it) },
                            onOpenOfflineMaps = { showOfflineMaps = true }
                        )
                        SmallFloatingActionButton(
                            onClick = { recenterTrigger++ },
                            shape = CircleShape,
                            containerColor = BrandObsidian.copy(alpha = 0.80f),
                            contentColor = Color.White
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null)
                        }
                    }
                }
            }

            if (trackingState.isOffCourse) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFFD97706),
                    contentColor = Color.White
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = "${stringResource(R.string.label_off_course)} (${trackingState.offCourseMeters?.toInt() ?: 0} m)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (isIdle) {
                if (useGlass) {
                    val sportScrollState = rememberScrollState()
                    val glassChipLabelShadow = if (isDark) {
                        Shadow(color = Color.Black.copy(alpha = 0.55f), offset = Offset(0f, 1f), blurRadius = 5f)
                    } else null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(sportScrollState),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SportType.entries.forEach { sport ->
                            val selected = sport == trackingState.sportType
                            LiquidGlassSurface(
                                modifier = Modifier
                                    .height(42.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        if (!selected) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.selectSport(context, sport)
                                        }
                                    },
                                cornerRadius = 21.dp,
                                blurRadius = 1.2.dp,
                                refractionHeight = 12.dp,
                                refractionStrength = 16.dp,
                                surfaceTint = if (selected) {
                                    BrandVoltLime.copy(alpha = 0.32f)
                                } else if (isDark) {
                                    BrandObsidian.copy(alpha = 0.14f)
                                } else {
                                    Color.White.copy(alpha = 0.22f)
                                },
                                rimColor = if (selected) BrandVoltLime else null,
                                rimWidth = 1.5.dp,
                                contentColor = if (isDark) Color.White else BrandObsidian
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = sport.icon(),
                                        contentDescription = null,
                                        tint = when {
                                            selected && isDark -> BrandVoltLime
                                            isDark -> Color.White.copy(alpha = 0.90f)
                                            else -> BrandObsidian
                                        },
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = sport.localizedName(),
                                        style = MaterialTheme.typography.labelLarge.copy(shadow = glassChipLabelShadow),
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isDark) Color.White else BrandObsidian,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    val autoPauseGreen = Color(0xFF10B981)
                    val autoPauseRim = Color(0xFF34D399)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidGlassSurface(
                            modifier = Modifier
                                .height(36.dp)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setAutoPauseEnabled(!prefs.autoPauseEnabled)
                                },
                            cornerRadius = 18.dp,
                            blurRadius = 1.2.dp,
                            refractionHeight = 12.dp,
                            refractionStrength = 16.dp,
                            surfaceTint = if (prefs.autoPauseEnabled) {
                                autoPauseGreen.copy(alpha = 0.24f)
                            } else if (isDark) {
                                BrandObsidian.copy(alpha = 0.14f)
                            } else {
                                Color.White.copy(alpha = 0.22f)
                            },
                            rimColor = if (prefs.autoPauseEnabled) autoPauseRim else null,
                            rimWidth = 1.2.dp,
                            contentColor = if (isDark) Color.White else BrandObsidian
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.PauseCircleOutline,
                                    contentDescription = null,
                                    tint = when {
                                        prefs.autoPauseEnabled && isDark -> autoPauseRim
                                        isDark -> Color.White.copy(alpha = 0.85f)
                                        else -> BrandObsidian
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.label_auto_pause),
                                    style = MaterialTheme.typography.labelMedium.copy(shadow = glassChipLabelShadow),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDark) Color.White else BrandObsidian,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        LiquidGlassSurface(
                            modifier = Modifier
                                .height(36.dp)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setAudioCuesEnabled(!prefs.audioCuesEnabled)
                                },
                            cornerRadius = 18.dp,
                            blurRadius = 1.2.dp,
                            refractionHeight = 12.dp,
                            refractionStrength = 16.dp,
                            surfaceTint = if (prefs.audioCuesEnabled) {
                                BrandVoltLime.copy(alpha = 0.24f)
                            } else if (isDark) {
                                BrandObsidian.copy(alpha = 0.14f)
                            } else {
                                Color.White.copy(alpha = 0.22f)
                            },
                            rimColor = if (prefs.audioCuesEnabled) BrandVoltLime else null,
                            rimWidth = 1.2.dp,
                            contentColor = if (isDark) Color.White else BrandObsidian
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_action_audio_cues),
                                    contentDescription = null,
                                    tint = when {
                                        prefs.audioCuesEnabled && isDark -> BrandVoltLime
                                        isDark -> Color.White.copy(alpha = 0.85f)
                                        else -> BrandObsidian
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.label_audio_cues_short),
                                    style = MaterialTheme.typography.labelMedium.copy(shadow = glassChipLabelShadow),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDark) Color.White else BrandObsidian,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                } else {
                    ScrollableSymmetricalChipRow(
                        options = SportType.entries.map { sport ->
                            SegmentedOption(sport, sport.localizedName(), sport.icon())
                        },
                        selectedValue = trackingState.sportType,
                        onOptionSelected = { viewModel.selectSport(context, it) },
                        trackColor = BrandObsidian.copy(alpha = 0.78f),
                        unselectedContentColor = Color.White.copy(alpha = 0.85f)
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = prefs.autoPauseEnabled,
                            onClick = { viewModel.setAutoPauseEnabled(!prefs.autoPauseEnabled) },
                            leadingIcon = {
                                Icon(Icons.Rounded.PauseCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(stringResource(R.string.label_auto_pause)) },
                            shape = CircleShape
                        )
                        FilterChip(
                            selected = prefs.audioCuesEnabled,
                            onClick = { viewModel.setAudioCuesEnabled(!prefs.audioCuesEnabled) },
                            leadingIcon = {
                                Icon(painterResource(R.drawable.ic_action_audio_cues), contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(stringResource(R.string.label_audio_cues_short)) },
                            shape = CircleShape
                        )
                    }
                }
            }
        }

        // Bottom floating attribution + real-time optical Liquid Glass metric panel + controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp + navBottomPad),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MapAttributionBadge(
                mapLayer = prefs.mapLayer,
                modifier = Modifier.align(Alignment.End)
            )

            if (!locationGranted) {
                LiquidGlassSurface(
                    cornerRadius = 28.dp,
                    blurRadius = 2.dp,
                    refractionHeight = 22.dp,
                    refractionStrength = 22.dp,
                    depthEffect = true,
                    surfaceTint = if (isDark) BrandObsidian.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.24f),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Text(
                            text = stringResource(R.string.permission_location_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.permission_location_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { permissionLauncher.launch(requiredPermissions) },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Text(stringResource(R.string.permission_grant), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                val metricShadow = if (useGlass && isDark) {
                    Shadow(color = Color.Black.copy(alpha = 0.65f), offset = Offset(0f, 1.5f), blurRadius = 7f)
                } else null
                LiquidGlassSurface(
                    cornerRadius = 32.dp,
                    blurRadius = 2.dp,
                    refractionHeight = 24.dp,
                    refractionStrength = 26.dp,
                    depthEffect = true,
                    isMoving = isCardMorphing,
                    surfaceTint = if (isDark) BrandObsidian.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.24f),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.96f),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 380f)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                metricsExpanded = !metricsExpanded
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(bottom = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 32.dp, height = 4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                            )
                            Icon(
                                imageVector = if (metricsExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        Text(
                            text = "${stringResource(R.string.label_distance).uppercase()} (${FormatUtils.distanceUnit(prefs.useMiles).uppercase()})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        RollingMetricText(
                            value = FormatUtils.formatDistance(trackingState.distanceMeters, prefs.useMiles, includeUnit = false),
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontFeatureSettings = "tnum",
                                shadow = metricShadow
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            if (trackingState.sportType.isWinterSport) {
                                LiveSecondaryMetric(
                                    label = stringResource(R.string.label_runs).uppercase(),
                                    value = "${trackingState.runsCount}"
                                )
                                LiveSecondaryMetric(
                                    label = stringResource(R.string.label_vertical_drop).uppercase(),
                                    value = FormatUtils.formatElevation(trackingState.verticalDropMeters, prefs.useMiles)
                                )
                            } else {
                                LiveSecondaryMetric(
                                    label = stringResource(R.string.label_time).uppercase(),
                                    value = FormatUtils.formatDuration(trackingState.elapsedMillis)
                                )
                                LiveSecondaryMetric(
                                    label = "${stringResource(R.string.label_current_pace).uppercase()} (${FormatUtils.paceUnit(prefs.useMiles)})",
                                    value = FormatUtils.formatPace(trackingState.currentPaceSecondsPerKm, prefs.useMiles, false)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = metricsExpanded,
                            enter = fadeIn(tween(200)),
                            exit = fadeOut(tween(140))
                        ) {
                            val speedFactor = if (prefs.useMiles) 2.236936 else 3.6
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 14.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                LiveSecondaryMetric(
                                    label = stringResource(R.string.label_elevation).uppercase(),
                                    value = trackingState.currentAltitudeMeters?.let {
                                        FormatUtils.formatElevation(it, prefs.useMiles)
                                    } ?: "—"
                                )
                                LiveSecondaryMetric(
                                    label = stringResource(R.string.label_elev_gain).uppercase(),
                                    value = "+${FormatUtils.formatElevation(trackingState.elevationGainMeters, prefs.useMiles)}"
                                )
                                LiveSecondaryMetric(
                                    label = stringResource(R.string.label_max_speed).uppercase(),
                                    value = FormatUtils.formatSpeed(trackingState.maxSpeedMps * speedFactor, prefs.useMiles)
                                )
                            }
                        }
                    }
                }

                if (trackingState.sportType.isWinterSport && !isIdle) {
                    SkiGloveControls(
                        status = trackingState.status,
                        onPause = { viewModel.pauseRecording(context) },
                        onResume = { viewModel.resumeRecording(context) },
                        onFinish = { viewModel.finishAndOpenSheet(context) }
                    )
                } else {
                    ExpressiveRecordControls(
                        status = if (trackingState.status == TrackingStatus.ON_LIFT || trackingState.status == TrackingStatus.AUTO_PAUSED) {
                            TrackingStatus.RECORDING
                        } else trackingState.status,
                        sportType = trackingState.sportType,
                        onStart = {
                            if (hasLocationPermission(context)) {
                                viewModel.startRecording(context)
                            } else {
                                permissionLauncher.launch(requiredPermissions)
                            }
                        },
                        onPause = { viewModel.pauseRecording(context) },
                        onResume = { viewModel.resumeRecording(context) },
                        onFinish = { viewModel.finishAndOpenSheet(context) }
                    )
                }
            }
        }
    }

    if (showSaveSheet) {
        val activeGear by viewModel.activeGear.collectAsStateWithLifecycle()
        SaveWorkoutSheet(
            trackingState = trackingState,
            useMiles = prefs.useMiles,
            isSaving = isSaving,
            availableGear = activeGear,
            onSave = { title, sport, gearId ->
                viewModel.saveWorkout(context, title, sport, gearId, onSaved = onWorkoutSaved)
            },
            onDiscard = { viewModel.discardWorkout(context) },
            onDismiss = { viewModel.dismissSaveSheet() }
        )
    }

    if (showOfflineMaps) {
        OfflineMapsSheet(
            dao = app.container.database.offlineRegionDao(),
            regions = offlineRegions,
            centerLat = trackingState.currentLatitude ?: 48.8566,
            centerLon = trackingState.currentLongitude ?: 2.3522,
            onDismiss = { showOfflineMaps = false }
        )
    }

    if (showSosDialog) {
        val sosMessage = SosHelper.buildSosMessage(
            context = context,
            latitude = trackingState.currentLatitude,
            longitude = trackingState.currentLongitude,
            altitudeMeters = trackingState.currentAltitudeMeters
        )
        AlertDialog(
            onDismissRequest = { showSosDialog = false },
            title = { Text(stringResource(R.string.sos_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.sos_desc), style = MaterialTheme.typography.bodySmall)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = sosMessage,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        SosHelper.openSmsComposer(context, sosMessage)
                        showSosDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_sos))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        SosHelper.copyToClipboard(context, sosMessage)
                        showSosDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_copy))
                }
            }
        )
    }
}

@Composable
private fun RollingMetricText(
    value: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color
) {
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            (slideInVertically(animationSpec = tween(180)) { it / 3 } + fadeIn(tween(180))) togetherWith
                (slideOutVertically(animationSpec = tween(140)) { -it / 3 } + fadeOut(tween(140)))
        },
        label = "rolling_metric_value"
    ) { target ->
        Text(
            text = target,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun LiveSecondaryMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
        RollingMetricText(
            value = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
