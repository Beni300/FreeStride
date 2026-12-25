package com.example.freestride.ui.detail

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.R
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.model.AppearanceStyle
import com.example.freestride.data.model.SplitItem
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.components.ElevationProfileChart
import com.example.freestride.ui.components.MapAttributionBadge
import com.example.freestride.ui.components.MapLayerSwitcherButton
import com.example.freestride.ui.components.OsmMapView
import com.example.freestride.ui.components.SpeedProfileChart
import com.example.freestride.ui.components.TopStatusBannerHost
import com.example.freestride.ui.components.containerColor
import com.example.freestride.ui.components.icon
import com.example.freestride.ui.components.localizedName
import com.example.freestride.ui.components.onContainerColor
import com.example.freestride.ui.theme.accentChipColors
import com.example.freestride.ui.theme.LocalAccent
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.GlassSurface
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalAppearanceStyle
import com.example.freestride.ui.theme.LocalGlassRenderMode
import com.example.freestride.ui.theme.accentGlassTint
import com.example.freestride.ui.theme.glassTint
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.StoryCardRenderer
import com.example.freestride.widget.FreeStrideGlanceWidget
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActivityDetailScreen(
    viewModel: ActivityDetailViewModel,
    justSaved: Boolean,
    onBack: () -> Unit,
    onDoneToFeed: () -> Unit,
    onOpenFlyover: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        if (uri != null) {
            viewModel.exportGpx(context, uri)
        }
    }

    val pisteGeoJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importResortPisteData(context, uri)
        }
    }
    val appearanceStyle = LocalAppearanceStyle.current
    val glassMode = LocalGlassRenderMode.current
    val useGlass = glassMode != GlassRenderMode.STANDARD_SOLID
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val listState = rememberLazyListState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()

    val activity = uiState.activity

    fun shareActivitySummary(item: ActivityEntity) {
        val speedUnit = if (uiState.useMiles) "mph" else "km/h"
        val summary = buildString {
            append("${item.title} (${SportType.fromString(item.sportType).displayName})\n")
            append("Distance: ${FormatUtils.formatDistance(item.distanceMeters, uiState.useMiles)}\n")
            append("Moving Time: ${FormatUtils.formatDuration(uiState.movingDurationMillis)}\n")
            append("Total Time: ${FormatUtils.formatDuration(item.durationMillis)}\n")
            append("Avg Pace: ${FormatUtils.formatPace(item.avgPaceSecondsPerKm, uiState.useMiles)}\n")
            append("Max Speed: ${String.format(Locale.US, "%.1f %s", uiState.maxSpeedDisplay, speedUnit)}\n")
            append("Elevation Gain: ${FormatUtils.formatElevation(item.elevationGainMeters, uiState.useMiles)}\n")
            append("Tracked with FreeStride")
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            putExtra(Intent.EXTRA_TEXT, summary)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Workout"))
    }

    Scaffold(
        topBar = {
            if (!useGlass) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Text(
                            text = activity?.title ?: "Workout Detail",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    actions = {
                        if (activity != null) {
                            IconButton(onClick = { shareActivitySummary(activity) }) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share summary")
                            }
                            IconButton(onClick = { showDeleteDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete workout",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        if (activity == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Workout not found.")
            }
            return@Scaffold
        }

        val sport = SportType.fromString(activity.sportType)
        val speedUnit = if (uiState.useMiles) "mph" else "km/h"
        val routePoints = remember(uiState.trackPoints, activity.encodedPolyline) {
            if (uiState.trackPoints.isNotEmpty()) {
                uiState.trackPoints.map { it.latitude to it.longitude }
            } else {
                PolylineEncoder.decode(activity.encodedPolyline)
            }
        }
        val liftSegments = remember(uiState.trackPoints) {
            val segments = mutableListOf<List<Pair<Double, Double>>>()
            var current = mutableListOf<Pair<Double, Double>>()
            for (pt in uiState.trackPoints) {
                if (pt.isLiftSegment) {
                    current.add(pt.latitude to pt.longitude)
                } else if (current.size >= 2) {
                    segments.add(current)
                    current = mutableListOf()
                } else {
                    current.clear()
                }
            }
            if (current.size >= 2) segments.add(current)
            segments
        }

        val fastestSplitPace = remember(uiState.splits) {
            uiState.splits.filter { it.paceSecondsPerKm > 0.0 }.minOfOrNull { it.paceSecondsPerKm } ?: 0.0
        }
        val slowestSplitPace = remember(uiState.splits) {
            uiState.splits.filter { it.paceSecondsPerKm > 0.0 }.maxOfOrNull { it.paceSecondsPerKm } ?: 1.0
        }

        val safeTop = maxOf(statusTop, cutoutTop, innerPadding.calculateTopPadding())
        Box(modifier = Modifier.fillMaxSize()) {
            TopStatusBannerHost(
                message = message,
                onDismiss = { viewModel.clearMessage() },
                topExtraPadding = if (useGlass) 66.dp else 12.dp,
                modifier = Modifier.align(Alignment.TopCenter)
            )
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .then(if (useGlass) Modifier else Modifier.padding(innerPadding)),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (useGlass) safeTop + 84.dp else 12.dp,
                    bottom = if (useGlass) innerPadding.calculateBottomPadding() + 24.dp else 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            // Post-save celebration banner
            if (justSaved) {
                item {
                    Card(
                        shape = RoundedCornerShape(26.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = BrandObsidian
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = LocalAccent.current.vivid,
                                    modifier = Modifier.size(28.dp)
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.label_activity_saved),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black,
                                        color = androidx.compose.ui.graphics.Color.White
                                    )
                                    Text(
                                        text = stringResource(R.string.detail_saved_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.72f)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { shareActivitySummary(activity) },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = androidx.compose.ui.graphics.Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text(stringResource(R.string.action_share), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = {
                                        exportLauncher.launch("${FormatUtils.safeFileName(activity.title)}.gpx")
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = androidx.compose.ui.graphics.Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text("GPX", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = onDoneToFeed,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = LocalAccent.current.vivid,
                                        contentColor = LocalAccent.current.onVivid
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text(stringResource(R.string.action_done), fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = sport.containerColor(),
                        contentColor = sport.onContainerColor(),
                        shape = CircleShape
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(sport.icon(), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(sport.localizedName(), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Text(
                        text = FormatUtils.formatDateTime(activity.startTimeMillis),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Interactive OSM Map Card with optical Liquid Glass controls & Attribution
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(290.dp)
                        .clip(RoundedCornerShape(28.dp))
                ) {
                    OsmMapView(
                        routePoints = routePoints,
                        liftSegments = liftSegments,
                        mapLayer = uiState.mapLayer,
                        showStartFinishMarkers = true,
                        fitRouteBounds = true,
                        recenterTrigger = recenterTrigger,
                        modifier = Modifier.fillMaxSize()
                    )

                    MapAttributionBadge(
                        mapLayer = uiState.mapLayer,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    )

                    if (routePoints.size >= 2) {
                        val flyoverLabel = stringResource(R.string.action_3d_flyover)
                        if (useGlass) {
                            LiquidGlassSurface(
                                cornerRadius = 20.dp,
                                blurRadius = 1.4.dp,
                                refractionHeight = 12.dp,
                                refractionStrength = 16.dp,
                                surfaceTint = accentGlassTint(0.30f),
                                rimColor = LocalAccent.current.vivid,
                                rimWidth = 1.3.dp,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .height(38.dp)
                                    .clickable { onOpenFlyover(activity.id) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ViewInAr,
                                        contentDescription = null,
                                        tint = if (isDark) LocalAccent.current.vivid else BrandObsidian,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = flyoverLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color.White else BrandObsidian,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        } else {
                            Button(
                                onClick = { onOpenFlyover(activity.id) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LocalAccent.current.vivid,
                                    contentColor = LocalAccent.current.onVivid
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .height(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ViewInAr,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = flyoverLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        MapLayerSwitcherButton(
                            selectedLayer = uiState.mapLayer,
                            onLayerSelected = { viewModel.setMapLayer(it) }
                        )
                        if (routePoints.isNotEmpty()) {
                            if (useGlass) {
                                LiquidGlassSurface(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clickable { recenterTrigger++ },
                                    cornerRadius = 22.dp,
                                    blurRadius = 1.2.dp,
                                    refractionHeight = 14.dp,
                                    refractionStrength = 18.dp
                                ) {
                                    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.MyLocation,
                                            contentDescription = "Fit route",
                                            tint = if (isDark) Color.White else BrandObsidian,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            } else {
                                SmallFloatingActionButton(
                                    onClick = { recenterTrigger++ },
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                ) {
                                    Icon(Icons.Rounded.MyLocation, contentDescription = "Fit route")
                                }
                            }
                        }
                    }
                }
            }

            // Expanded Post-Run Metrics Grid
            item {
                GlassSurface(
                    shape = RoundedCornerShape(28.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            DetailHeroStat(
                                label = stringResource(R.string.label_distance),
                                value = FormatUtils.formatDistance(activity.distanceMeters, uiState.useMiles, false),
                                unit = FormatUtils.distanceUnit(uiState.useMiles),
                                modifier = Modifier.weight(1f)
                            )
                            DetailHeroStat(
                                label = stringResource(R.string.label_avg_pace),
                                value = FormatUtils.formatPace(activity.avgPaceSecondsPerKm, uiState.useMiles, false),
                                unit = FormatUtils.paceUnit(uiState.useMiles),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            DetailCompactStat(
                                label = stringResource(R.string.label_moving_time),
                                value = FormatUtils.formatDuration(uiState.movingDurationMillis),
                                modifier = Modifier.weight(1f)
                            )
                            DetailCompactStat(
                                label = stringResource(R.string.label_total_time),
                                value = FormatUtils.formatDuration(activity.durationMillis),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            DetailCompactStat(
                                label = stringResource(R.string.label_avg_speed),
                                value = FormatUtils.formatSpeed(uiState.avgSpeedDisplay, uiState.useMiles),
                                modifier = Modifier.weight(1f)
                            )
                            DetailCompactStat(
                                label = stringResource(R.string.label_max_speed),
                                value = FormatUtils.formatSpeed(uiState.maxSpeedDisplay, uiState.useMiles),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            DetailCompactStat(
                                label = stringResource(R.string.label_elev_gain),
                                value = "+${FormatUtils.formatElevation(activity.elevationGainMeters, uiState.useMiles)}",
                                modifier = Modifier.weight(1f)
                            )
                            DetailCompactStat(
                                label = stringResource(R.string.label_elev_loss),
                                value = "-${FormatUtils.formatElevation(uiState.elevationLossMeters, uiState.useMiles)}",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (uiState.elevationChart.hasData) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                DetailCompactStat(
                                    label = stringResource(R.string.label_min_elevation),
                                    value = FormatUtils.formatElevation(uiState.minElevationMeters, uiState.useMiles),
                                    modifier = Modifier.weight(1f)
                                )
                                DetailCompactStat(
                                    label = stringResource(R.string.label_max_elevation),
                                    value = FormatUtils.formatElevation(uiState.maxElevationMeters, uiState.useMiles),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        if (sport.isWinterSport) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                DetailCompactStat(
                                    label = stringResource(R.string.label_runs),
                                    value = "${activity.runsCount}",
                                    modifier = Modifier.weight(1f)
                                )
                                DetailCompactStat(
                                    label = stringResource(R.string.label_vertical_drop),
                                    value = FormatUtils.formatElevation(activity.verticalDropMeters, uiState.useMiles),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                DetailCompactStat(
                                    label = stringResource(R.string.label_downhill_dist),
                                    value = FormatUtils.formatDistance(activity.downhillDistanceMeters, uiState.useMiles),
                                    modifier = Modifier.weight(1f)
                                )
                                DetailCompactStat(
                                    label = stringResource(R.string.label_downhill_time),
                                    value = FormatUtils.formatDuration(activity.downhillDurationMillis),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (activity.maxDownhillSpeedMps > 0.0) {
                                val downFactor = if (uiState.useMiles) 2.236936 else 3.6
                                DetailCompactStat(
                                    label = stringResource(R.string.label_max_downhill_speed),
                                    value = FormatUtils.formatSpeed(activity.maxDownhillSpeedMps * downFactor, uiState.useMiles)
                                )
                            }
                        }
                    }
                }
            }

            // Ski Piste Auto-Naming Card
            if (sport.isWinterSport) {
                item {
                    GlassSurface(
                        shape = RoundedCornerShape(24.dp),
                        defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Terrain, contentDescription = null, tint = LocalAccent.current.vivid)
                                Text(
                                    text = activity.pisteSummary ?: stringResource(R.string.piste_empty_state),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.matchCachedPisteData(context) },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                ) {
                                    Text(stringResource(R.string.action_match_cache), maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = {
                                        pisteGeoJsonLauncher.launch(arrayOf("application/geo+json", "application/json", "*/*"))
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                ) {
                                    Text(stringResource(R.string.action_import_geojson), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            // Gear Assignment
            if (uiState.availableGear.isNotEmpty()) {
                item {
                    GlassSurface(
                        shape = RoundedCornerShape(24.dp),
                        defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.label_gear),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = activity.gearId == null,
                                        onClick = { viewModel.assignGear(null) },
                                        label = { Text(stringResource(R.string.label_none)) },
                                        colors = accentChipColors(),
                                        shape = CircleShape
                                    )
                                }
                                items(uiState.availableGear, key = { it.id }) { gear ->
                                    FilterChip(
                                        selected = activity.gearId == gear.id,
                                        onClick = { viewModel.assignGear(gear.id) },
                                        label = { Text(gear.name) },
                                        colors = accentChipColors(),
                                        shape = CircleShape
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Interactive Elevation Profile Graph
            item {
                ElevationProfileChart(
                    data = uiState.elevationChart,
                    useMiles = uiState.useMiles
                )
            }

            // Interactive Speed Profile Graph
            item {
                SpeedProfileChart(
                    data = uiState.speedChart,
                    useMiles = uiState.useMiles
                )
            }

            // Export GPX, Story Card & Health Connect actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                exportLauncher.launch("${FormatUtils.safeFileName(activity.title)}.gpx")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            shape = CircleShape
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_export_gpx),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (useGlass) {
                            LiquidGlassSurface(
                                cornerRadius = 25.dp,
                                blurRadius = 1.6.dp,
                                surfaceTint = accentGlassTint(0.22f),
                                rimColor = LocalAccent.current.vivid,
                                rimWidth = 1.4.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .clickable {
                                        coroutineScope.launch {
                                            StoryCardRenderer.renderAndShareStoryCard(
                                                context = context,
                                                activity = activity,
                                                rawCoords = routePoints,
                                                privacyZones = uiState.privacyZones,
                                                useMiles = uiState.useMiles,
                                                isLiquidGlass = true
                                            )
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_action_share_card),
                                        contentDescription = null,
                                        tint = if (isDark) LocalAccent.current.vivid else BrandObsidian,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.action_share_story_card),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color.White else BrandObsidian,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        } else {
                            Button(
                                onClick = {
                                    coroutineScope.launch {
                                        StoryCardRenderer.renderAndShareStoryCard(
                                            context = context,
                                            activity = activity,
                                            rawCoords = routePoints,
                                            privacyZones = uiState.privacyZones,
                                            useMiles = uiState.useMiles,
                                            isLiquidGlass = false
                                        )
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LocalAccent.current.vivid,
                                    contentColor = LocalAccent.current.onVivid
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp),
                                shape = CircleShape
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_action_share_card),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_share_story_card),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { viewModel.syncToHealthConnect(context) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = CircleShape
                    ) {
                        Icon(Icons.Rounded.FavoriteBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.label_health_connect),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Split Breakdown
            if (uiState.splits.isNotEmpty()) {
                item {
                    Text(
                        text = "${stringResource(R.string.label_splits)} (${FormatUtils.distanceUnit(uiState.useMiles)})",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                items(uiState.splits, key = { it.index }) { split ->
                    SplitRow(
                        split = split,
                        useMiles = uiState.useMiles,
                        fastestPace = fastestSplitPace,
                        slowestPace = slowestSplitPace
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }

        // Floating iOS 26 Liquid Glass top bar pills refracting scrolling content & charts
        if (useGlass) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(safeTop + 76.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.42f),
                                Color.Transparent
                            )
                        )
                    )
            )
            val isScrolling = listState.isScrollInProgress
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(start = 16.dp, end = 16.dp, top = safeTop + 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .size(46.dp)
                        .clickable { onBack() },
                    cornerRadius = 23.dp,
                    blurRadius = 1.6.dp,
                    refractionHeight = 14.dp,
                    refractionStrength = 20.dp,
                    isMoving = isScrolling,
                    surfaceTint = glassTint(clear = if (isDark) BrandObsidian.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.24f))
                ) {
                    Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = if (isDark) Color.White else BrandObsidian,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                LiquidGlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    cornerRadius = 23.dp,
                    blurRadius = 1.6.dp,
                    refractionHeight = 16.dp,
                    refractionStrength = 20.dp,
                    isMoving = isScrolling,
                    surfaceTint = glassTint(clear = if (isDark) BrandObsidian.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.24f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = activity.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color.White else BrandObsidian
                        )
                    }
                }

                LiquidGlassSurface(
                    modifier = Modifier.height(46.dp),
                    cornerRadius = 23.dp,
                    blurRadius = 1.6.dp,
                    refractionHeight = 14.dp,
                    refractionStrength = 20.dp,
                    isMoving = isScrolling,
                    surfaceTint = glassTint(clear = if (isDark) BrandObsidian.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.24f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { shareActivitySummary(activity) }, modifier = Modifier.size(38.dp)) {
                            Icon(
                                Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.action_share),
                                tint = if (isDark) Color.White else BrandObsidian,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(onClick = { showDeleteDialog = true }, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (showDeleteDialog && activity != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.action_delete_workout_title)) },
            text = { Text(stringResource(R.string.delete_workout_confirm_fmt, activity.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteActivity {
                            coroutineScope.launch { FreeStrideGlanceWidget.refreshAll(context) }
                            onBack()
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun DetailHeroStat(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun DetailCompactStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SplitRow(
    split: SplitItem,
    useMiles: Boolean,
    fastestPace: Double,
    slowestPace: Double
) {
    val speedRatio = if (slowestPace > fastestPace && split.paceSecondsPerKm > 0.0) {
        1f - ((split.paceSecondsPerKm - fastestPace) / (slowestPace - fastestPace)).toFloat().coerceIn(0f, 1f)
    } else {
        1f
    }
    val barFraction by animateFloatAsState(
        targetValue = (0.28f + 0.72f * speedRatio).coerceIn(0.28f, 1f),
        animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "split_bar"
    )
    val isFastest = fastestPace > 0.0 && kotlin.math.abs(split.paceSecondsPerKm - fastestPace) < 0.5

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${split.index}",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Black,
                    fontFeatureSettings = "tnum"
                ),
                color = if (isFastest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(28.dp)
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(barFraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            if (isFastest) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondary
                        )
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = FormatUtils.formatPace(split.paceSecondsPerKm, useMiles, false),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                val eleText = FormatUtils.formatElevation(split.elevationDeltaMeters, useMiles)
                Text(
                    text = if (split.elevationDeltaMeters >= 0) "+$eleText" else eleText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
