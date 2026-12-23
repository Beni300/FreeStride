package com.example.freestride.ui.flyover

import android.annotation.SuppressLint
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.R
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.BrandVoltLime
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalGlassRenderMode
import com.example.freestride.util.FormatUtils
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FlyoverScreen(
    viewModel: FlyoverViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val useGlass = LocalGlassRenderMode.current != GlassRenderMode.STANDARD_SOLID

    var cornerExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { cornerExpanded = true }
    val rootCorner by animateDpAsState(
        targetValue = if (cornerExpanded) 0.dp else 28.dp,
        animationSpec = tween(durationMillis = 450),
        label = "flyover_corner_morph"
    )

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageLoaded by remember { mutableStateOf(false) }
    var offlineError by remember { mutableStateOf(false) }

    var isPlaying by remember { mutableStateOf(true) }
    var speedMult by remember { mutableIntStateOf(1) }
    var isOrbitMode by remember { mutableStateOf(false) }
    var isTerrainLayer by remember { mutableStateOf(false) }
    var showBuildings by remember { mutableStateOf(true) }

    var progress by remember { mutableFloatStateOf(0f) }
    var liveDistM by remember { mutableDoubleStateOf(0.0) }
    var liveAltM by remember { mutableDoubleStateOf(0.0) }
    var liveSpeedMps by remember { mutableDoubleStateOf(0.0) }
    var isScrubbing by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.points) {
        if (uiState.points.isNotEmpty() && liveAltM == 0.0) {
            liveAltM = uiState.points.first().alt
        }
    }

    fun pushRouteToWebView(wv: WebView?) {
        if (wv == null || !pageLoaded || uiState.points.size < 2) return
        val json = FlyoverPayloadBuilder.buildJson(
            points = uiState.points,
            layer = if (isTerrainLayer) "terrain" else "satellite",
            isDark = isDark
        )
        val quoted = JSONObject.quote(json)
        wv.evaluateJavascript("window.flyoverApi && window.flyoverApi.loadRoute($quoted);", null)
    }

    LaunchedEffect(pageLoaded, uiState.points) {
        pushRouteToWebView(webViewRef)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("AndroidBridge")
                destroy()
            }
            webViewRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(rootCorner))
            .background(BrandObsidian)
    ) {
        when {
            uiState.isLoading -> {
                CircularProgressIndicator(
                    color = BrandVoltLime,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            uiState.points.size < 2 -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Route,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = stringResource(R.string.flyover_no_route),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Button(
                        onClick = onBack,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandVoltLime, contentColor = BrandObsidian),
                        shape = CircleShape
                    ) {
                        Text(stringResource(R.string.action_done), fontWeight = FontWeight.Bold)
                    }
                }
            }
            else -> {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#0E1013"))
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                cacheMode = WebSettings.LOAD_DEFAULT
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                                    Log.d(
                                        "FreeStrideFlyover",
                                        "${msg.messageLevel()}: ${msg.message()} (${msg.sourceId()}:${msg.lineNumber()})"
                                    )
                                    return true
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    pageLoaded = true
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        offlineError = true
                                    }
                                }
                            }
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onProgress(p: Double, distM: Double, altM: Double, spdMps: Double, playing: Boolean) {
                                        post {
                                            if (!isScrubbing) progress = p.toFloat().coerceIn(0f, 1f)
                                            liveDistM = distM
                                            liveAltM = altM
                                            liveSpeedMps = spdMps
                                            isPlaying = playing
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onOfflineError(reason: String) {
                                        post { offlineError = true }
                                    }
                                },
                                "AndroidBridge"
                            )
                            val html = runCatching {
                                ctx.assets.open("flyover.html").bufferedReader().use { it.readText() }
                            }.getOrNull()
                            if (html != null) {
                                loadDataWithBaseURL(
                                    "https://freestride.local/",
                                    html,
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                            } else {
                                loadUrl("file:///android_asset/flyover.html")
                            }
                            webViewRef = this
                        }
                    }
                )
            }
        }

        // Offline notice overlay
        if (offlineError) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            ) {
                val offlineCardContent: @Composable () -> Unit = {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = stringResource(R.string.flyover_offline_notice),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                        Button(
                            onClick = {
                                offlineError = false
                                pageLoaded = false
                                val html = runCatching {
                                    context.assets.open("flyover.html").bufferedReader().use { it.readText() }
                                }.getOrNull()
                                if (html != null) {
                                    webViewRef?.loadDataWithBaseURL(
                                        "https://freestride.local/",
                                        html,
                                        "text/html",
                                        "UTF-8",
                                        null
                                    )
                                } else {
                                    webViewRef?.loadUrl("file:///android_asset/flyover.html")
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandVoltLime, contentColor = BrandObsidian)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(stringResource(R.string.flyover_play), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (useGlass) {
                    LiquidGlassSurface(
                        cornerRadius = 26.dp,
                        blurRadius = 2.dp,
                        surfaceTint = BrandObsidian.copy(alpha = 0.28f),
                        rimColor = Color(0xFFFF5252),
                        rimWidth = 1.2.dp
                    ) { offlineCardContent() }
                } else {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = BrandObsidian.copy(alpha = 0.94f),
                        border = BorderStroke(1.2.dp, Color(0xFFFF5252))
                    ) { offlineCardContent() }
                }
            }
        }

        // Top Bar: Row 1 (Back + Title), Row 2 (Satellite/Terrain, Follow/Orbit, 3D Buildings)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlyoverOverlayPill(useGlass = useGlass, cornerRadius = 23.dp, modifier = Modifier.size(46.dp)) {
                    IconButton(onClick = onBack, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }
                }

                FlyoverOverlayPill(
                    useGlass = useGlass,
                    cornerRadius = 23.dp,
                    refractionStrength = 6.dp,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = uiState.title.ifBlank { stringResource(R.string.flyover_title) },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.flyover_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandVoltLime,
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Layer toggle (Satellite / Terrain)
                FlyoverOverlayPill(
                    useGlass = useGlass,
                    cornerRadius = 20.dp,
                    modifier = Modifier
                        .height(40.dp)
                        .clickable {
                            isTerrainLayer = !isTerrainLayer
                            val layer = if (isTerrainLayer) "terrain" else "satellite"
                            webViewRef?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setLayer('$layer');", null)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp).fillMaxHeight(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isTerrainLayer) Icons.Rounded.Layers else Icons.Rounded.Public,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(if (isTerrainLayer) R.string.flyover_terrain else R.string.flyover_satellite),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Camera mode toggle (Follow / Orbit)
                FlyoverOverlayPill(
                    useGlass = useGlass,
                    cornerRadius = 20.dp,
                    accentRim = if (isOrbitMode) BrandVoltLime else null,
                    modifier = Modifier
                        .height(40.dp)
                        .clickable {
                            isOrbitMode = !isOrbitMode
                            val mode = if (isOrbitMode) "orbit" else "follow"
                            webViewRef?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setCameraMode('$mode');", null)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp).fillMaxHeight(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ViewInAr,
                            contentDescription = null,
                            tint = if (isOrbitMode) BrandVoltLime else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(if (isOrbitMode) R.string.flyover_orbit else R.string.flyover_follow),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isOrbitMode) BrandVoltLime else Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // 3D Buildings toggle
                FlyoverOverlayPill(
                    useGlass = useGlass,
                    cornerRadius = 20.dp,
                    tintOverride = if (showBuildings && !useGlass) BrandVoltLime else null,
                    accentRim = if (showBuildings && useGlass) BrandVoltLime else null,
                    modifier = Modifier
                        .height(40.dp)
                        .clickable {
                            showBuildings = !showBuildings
                            webViewRef?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setBuildingsVisible($showBuildings);", null)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp).fillMaxHeight(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationCity,
                            contentDescription = null,
                            tint = when {
                                showBuildings && !useGlass -> BrandObsidian
                                showBuildings -> BrandVoltLime
                                else -> Color.White
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.flyover_buildings),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                showBuildings && !useGlass -> BrandObsidian
                                showBuildings -> BrandVoltLime
                                else -> Color.White
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Bottom Attribution + Live HUD & Playback Controls
        if (uiState.points.size >= 2) {
            val speedFactor = if (uiState.useMiles) 2.236936 else 3.6
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = BrandObsidian.copy(alpha = 0.62f),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = "© Esri • © OpenStreetMap • OpenFreeMap • Terrarium DEM",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                FlyoverOverlayPill(
                    useGlass = useGlass,
                    cornerRadius = 28.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            FlyoverHudMetric(
                                label = stringResource(R.string.label_distance),
                                value = FormatUtils.formatDistance(liveDistM, uiState.useMiles)
                            )
                            FlyoverHudMetric(
                                label = stringResource(R.string.label_elevation),
                                value = FormatUtils.formatElevation(liveAltM, uiState.useMiles)
                            )
                            FlyoverHudMetric(
                                label = stringResource(R.string.label_avg_speed),
                                value = FormatUtils.formatSpeed(liveSpeedMps * speedFactor, uiState.useMiles)
                            )
                        }

                        @Suppress("DEPRECATION")
                        Slider(
                            value = progress,
                            onValueChange = { next ->
                                isScrubbing = true
                                progress = next
                                webViewRef?.evaluateJavascript("window.flyoverApi && window.flyoverApi.seekTo($next);", null)
                            },
                            onValueChangeFinished = { isScrubbing = false },
                            colors = SliderDefaults.colors(
                                thumbColor = BrandVoltLime,
                                activeTrackColor = BrandVoltLime,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Play / Pause primary CTA
                            if (useGlass) {
                                LiquidGlassSurface(
                                    cornerRadius = 24.dp,
                                    blurRadius = 1.6.dp,
                                    surfaceTint = BrandVoltLime.copy(alpha = 0.34f),
                                    rimColor = BrandVoltLime,
                                    rimWidth = 1.5.dp,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clickable {
                                            val next = !isPlaying
                                            isPlaying = next
                                            webViewRef?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setPlaying($next);", null)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 20.dp).fillMaxHeight(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = BrandVoltLime,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Text(
                                            text = stringResource(if (isPlaying) R.string.flyover_pause else R.string.flyover_play),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1
                                        )
                                    }
                                }
                            } else {
                                Button(
                                    onClick = {
                                        val next = !isPlaying
                                        isPlaying = next
                                        webViewRef?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setPlaying($next);", null)
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = BrandVoltLime,
                                        contentColor = BrandObsidian
                                    ),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(
                                        text = stringResource(if (isPlaying) R.string.flyover_pause else R.string.flyover_play),
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1
                                    )
                                }
                            }

                            // Speed 1x / 2x / 4x selector
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1, 2, 4).forEach { mult ->
                                    val selected = speedMult == mult
                                    FlyoverOverlayPill(
                                        useGlass = useGlass,
                                        cornerRadius = 18.dp,
                                        tintOverride = if (selected) BrandVoltLime.copy(alpha = if (useGlass) 0.30f else 1f) else null,
                                        accentRim = if (selected && useGlass) BrandVoltLime else null,
                                        modifier = Modifier
                                            .height(40.dp)
                                            .clickable {
                                                speedMult = mult
                                                webViewRef?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setSpeed($mult);", null)
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 14.dp).fillMaxHeight(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${mult}x",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected && !useGlass) BrandObsidian else Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlyoverHudMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.65f),
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun FlyoverOverlayPill(
    useGlass: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    refractionStrength: androidx.compose.ui.unit.Dp = 16.dp,
    tintOverride: Color? = null,
    accentRim: Color? = null,
    content: @Composable () -> Unit
) {
    if (useGlass) {
        LiquidGlassSurface(
            modifier = modifier,
            cornerRadius = cornerRadius,
            blurRadius = 1.6.dp,
            refractionHeight = 14.dp,
            refractionStrength = refractionStrength,
            surfaceTint = tintOverride ?: BrandObsidian.copy(alpha = 0.14f),
            rimColor = accentRim,
            rimWidth = 1.3.dp
        ) {
            content()
        }
    } else {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(cornerRadius),
            color = tintOverride ?: BrandObsidian.copy(alpha = 0.86f),
            border = if (accentRim != null) BorderStroke(1.2.dp, accentRim) else null,
            shadowElevation = 4.dp
        ) {
            content()
        }
    }
}
