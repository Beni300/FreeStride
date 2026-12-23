package com.example.freestride.ui.flyover

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.R
import com.example.freestride.ui.components.AnimatedStickRunner
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.BrandVoltLime
import com.example.freestride.ui.theme.ExternalBackdropSource
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassBackdropCache
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalExternalBackdropSource
import com.example.freestride.ui.theme.LocalGlassRenderMode
import com.example.freestride.util.FormatUtils
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private val FlyoverSkySlate = Color(0xFF101720)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FlyoverScreen(
    viewModel: FlyoverViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val useGlass = LocalGlassRenderMode.current != GlassRenderMode.STANDARD_SOLID

    var cornerExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { cornerExpanded = true }
    val rootCorner by animateDpAsState(
        targetValue = if (cornerExpanded) 0.dp else 28.dp,
        animationSpec = tween(durationMillis = 450),
        label = "flyover_corner_morph"
    )

    val webViewHolder = remember { AtomicReference<WebView?>(null) }
    val flyoverBackdropSource = remember { ExternalBackdropSource() }
    val isDisposed = remember { AtomicBoolean(false) }
    val backdropExecutor = remember { Executors.newSingleThreadExecutor() }
    val backdropDecoding = remember { AtomicBoolean(false) }
    var pageLoaded by remember { mutableStateOf(false) }
    var isMapReady by remember { mutableStateOf(false) }
    var preparingPhase by remember { mutableIntStateOf(0) }
    var offlineError by remember { mutableStateOf(false) }

    var isPlaying by remember { mutableStateOf(false) }
    var wasPlayingBeforeScrub by remember { mutableStateOf(false) }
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

    // Staged preparation text while WebView warms up 3D terrain + camera path
    LaunchedEffect(isMapReady) {
        if (!isMapReady) {
            delay(1100L)
            preparingPhase = 1
        }
    }

    fun pushRouteToWebView(wv: WebView?) {
        if (wv == null || !pageLoaded || uiState.points.size < 2) return
        val json = FlyoverPayloadBuilder.buildJson(
            points = uiState.points,
            layer = if (isTerrainLayer) "terrain" else "satellite",
            isDark = true
        )
        val quoted = JSONObject.quote(json)
        wv.evaluateJavascript("window.flyoverApi && window.flyoverApi.loadRoute($quoted);", null)
    }

    LaunchedEffect(pageLoaded, uiState.points) {
        pushRouteToWebView(webViewHolder.get())
    }

    // Start playback cleanly right after the preparing overlay starts fading out
    LaunchedEffect(isMapReady) {
        if (isMapReady) {
            delay(180L)
            isPlaying = true
            webViewHolder.get()?.evaluateJavascript("window.flyoverApi && window.flyoverApi.startPlayback();", null)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed.set(true)
            webViewHolder.getAndSet(null)?.apply {
                stopLoading()
                removeJavascriptInterface("AndroidFlyover")
                removeJavascriptInterface("AndroidBridge")
                destroy()
            }
            backdropExecutor.shutdownNow()
            flyoverBackdropSource.clear()
            LiquidGlassBackdropCache.onTransitionSettled()
        }
    }

    CompositionLocalProvider(LocalExternalBackdropSource provides flyoverBackdropSource) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(rootCorner))
            .background(FlyoverSkySlate)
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
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)
                            setBackgroundColor(android.graphics.Color.parseColor("#101720"))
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
                            val bridge = object {
                                @JavascriptInterface
                                fun onMapReady() {
                                    post { isMapReady = true }
                                }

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

                                @JavascriptInterface
                                fun onBackdropFrame(base64Jpeg: String) {
                                    if (!isMapReady || isDisposed.get() || base64Jpeg.isBlank() || backdropExecutor.isShutdown) return
                                    if (!backdropDecoding.compareAndSet(false, true)) return
                                    runCatching {
                                        backdropExecutor.execute {
                                            var handedOffToMain = false
                                            try {
                                                if (isDisposed.get()) return@execute
                                                val bytes = Base64.decode(base64Jpeg, Base64.DEFAULT)
                                                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                                if (bmp != null) {
                                                    if (isDisposed.get()) {
                                                        bmp.recycle()
                                                        return@execute
                                                    }
                                                    handedOffToMain = true
                                                    val posted = post {
                                                        try {
                                                            if (isDisposed.get() || webViewHolder.get() !== this@apply || !isAttachedToWindow || width <= 0 || height <= 0) {
                                                                if (!bmp.isRecycled) bmp.recycle()
                                                                return@post
                                                            }
                                                            val loc = IntArray(2)
                                                            getLocationOnScreen(loc)
                                                            flyoverBackdropSource.update(bmp, loc[0], loc[1], width, height)
                                                        } finally {
                                                            backdropDecoding.set(false)
                                                        }
                                                    }
                                                    if (!posted) {
                                                        if (!bmp.isRecycled) bmp.recycle()
                                                        backdropDecoding.set(false)
                                                    }
                                                }
                                            } catch (_: Throwable) {
                                            } finally {
                                                if (!handedOffToMain) {
                                                    backdropDecoding.set(false)
                                                }
                                            }
                                        }
                                    }.onFailure {
                                        backdropDecoding.set(false)
                                    }
                                }
                            }
                            addJavascriptInterface(bridge, "AndroidFlyover")
                            addJavascriptInterface(bridge, "AndroidBridge")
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
                            webViewHolder.set(this)
                        }
                    }
                )
            }
        }

        // Top Bar: Row 1 (Back + Title), Row 2 (Satellite/Terrain, Follow/Orbit, 3D Buildings)
        if (uiState.points.size >= 2) {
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
                    FlyoverOverlayPill(
                        useGlass = useGlass,
                        cornerRadius = 23.dp,
                        modifier = Modifier.size(46.dp)
                    ) {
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
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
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
                                webViewHolder.get()?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setLayer('$layer');", null)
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
                        isActive = isOrbitMode,
                        modifier = Modifier
                            .height(40.dp)
                            .clickable {
                                isOrbitMode = !isOrbitMode
                                val mode = if (isOrbitMode) "orbit" else "follow"
                                webViewHolder.get()?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setCameraMode('$mode');", null)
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
                                tint = when {
                                    isOrbitMode && !useGlass -> BrandObsidian
                                    isOrbitMode -> BrandVoltLime
                                    else -> Color.White
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(if (isOrbitMode) R.string.flyover_orbit else R.string.flyover_follow),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    isOrbitMode && !useGlass -> BrandObsidian
                                    isOrbitMode -> BrandVoltLime
                                    else -> Color.White
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // 3D Buildings toggle
                    FlyoverOverlayPill(
                        useGlass = useGlass,
                        cornerRadius = 20.dp,
                        isActive = showBuildings,
                        modifier = Modifier
                            .height(40.dp)
                            .clickable {
                                showBuildings = !showBuildings
                                webViewHolder.get()?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setBuildingsVisible($showBuildings);", null)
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
                    color = FlyoverSkySlate.copy(alpha = 0.52f),
                    border = if (useGlass) BorderStroke(0.5.dp, Color.White.copy(alpha = 0.22f)) else null,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = stringResource(R.string.attribution_flyover),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.88f),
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
                        verticalArrangement = Arrangement.spacedBy(10.dp)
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

                        // Single custom scrubber: one track, one volt-lime fill, one circular thumb
                        FlyoverScrubber(
                            progress = progress,
                            onSeekStart = {
                                isScrubbing = true
                                wasPlayingBeforeScrub = isPlaying
                                if (isPlaying) {
                                    isPlaying = false
                                    webViewHolder.get()?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setPlaying(false);", null)
                                }
                            },
                            onSeek = { next ->
                                progress = next
                                webViewHolder.get()?.evaluateJavascript("window.flyoverApi && window.flyoverApi.seekTo($next);", null)
                            },
                            onSeekEnd = {
                                isScrubbing = false
                                if (wasPlayingBeforeScrub) {
                                    isPlaying = true
                                    webViewHolder.get()?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setPlaying(true);", null)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Play / Pause primary CTA
                            FlyoverOverlayPill(
                                useGlass = useGlass,
                                cornerRadius = 24.dp,
                                isActive = true,
                                modifier = Modifier
                                    .height(48.dp)
                                    .clickable {
                                        val next = !isPlaying
                                        isPlaying = next
                                        webViewHolder.get()?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setPlaying($next);", null)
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
                                        tint = if (useGlass) BrandVoltLime else BrandObsidian,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = stringResource(if (isPlaying) R.string.flyover_pause else R.string.flyover_play),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (useGlass) Color.White else BrandObsidian,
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
                                        isActive = selected,
                                        modifier = Modifier
                                            .height(40.dp)
                                            .clickable {
                                                speedMult = mult
                                                webViewHolder.get()?.evaluateJavascript("window.flyoverApi && window.flyoverApi.setSpeed($mult);", null)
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
                                                color = when {
                                                    selected && !useGlass -> BrandObsidian
                                                    selected -> BrandVoltLime
                                                    else -> Color.White
                                                }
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

        // Pre-loading / Preparation overlay — full-screen Obsidian with animated FreeStride runner
        AnimatedVisibility(
            visible = !isMapReady && uiState.points.size >= 2 && !offlineError,
            exit = fadeOut(animationSpec = tween(durationMillis = 320))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BrandObsidian),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AnimatedStickRunner(modifier = Modifier.size(160.dp))
                    Text(
                        text = uiState.title.ifBlank { stringResource(R.string.flyover_title) },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            if (preparingPhase == 0) R.string.flyover_preparing_terrain
                            else R.string.flyover_smoothing_camera
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.70f)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .clickable(onClick = onBack)
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Offline notice overlay
        if (offlineError) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = FlyoverSkySlate.copy(alpha = 0.92f),
                    border = BorderStroke(1.2.dp, Color(0xFFFF5252))
                ) {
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
                                isMapReady = false
                                preparingPhase = 0
                                pageLoaded = false
                                val html = runCatching {
                                    context.assets.open("flyover.html").bufferedReader().use { it.readText() }
                                }.getOrNull()
                                if (html != null) {
                                    webViewHolder.get()?.loadDataWithBaseURL(
                                        "https://freestride.local/",
                                        html,
                                        "text/html",
                                        "UTF-8",
                                        null
                                    )
                                } else {
                                    webViewHolder.get()?.loadUrl("file:///android_asset/flyover.html")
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
            }
        }
    }
    }
}

/**
 * Single custom timeline scrubber: one track, one #C6FF00 fill, one circular thumb.
 */
@Composable
private fun FlyoverScrubber(
    progress: Float,
    onSeekStart: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    val latestOnSeekStart by rememberUpdatedState(onSeekStart)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val latestOnSeekEnd by rememberUpdatedState(onSeekEnd)
    Box(
        modifier = modifier
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    latestOnSeekStart()
                    latestOnSeek((offset.x / w).coerceIn(0f, 1f))
                    latestOnSeekEnd()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        latestOnSeekStart()
                        latestOnSeek((offset.x / w).coerceIn(0f, 1f))
                    },
                    onDragEnd = { latestOnSeekEnd() },
                    onDragCancel = { latestOnSeekEnd() },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        latestOnSeek((change.position.x / w).coerceIn(0f, 1f))
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackH = 6.dp.toPx()
            val thumbR = 9.dp.toPx()
            val cy = size.height * 0.5f
            val usableW = (size.width - thumbR * 2f).coerceAtLeast(1f)
            val thumbX = thumbR + usableW * clamped

            // Single background track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset(thumbR, cy - trackH * 0.5f),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackH * 0.5f, trackH * 0.5f)
            )
            // Single volt-lime progress fill
            val fillW = (thumbX - thumbR).coerceAtLeast(0f)
            if (fillW > 0.5f) {
                drawRoundRect(
                    color = BrandVoltLime,
                    topLeft = Offset(thumbR, cy - trackH * 0.5f),
                    size = Size(fillW, trackH),
                    cornerRadius = CornerRadius(trackH * 0.5f, trackH * 0.5f)
                )
            }
            // Single circular thumb with crisp white outer ring
            drawCircle(
                color = BrandVoltLime,
                radius = thumbR,
                center = Offset(thumbX, cy)
            )
            drawCircle(
                color = Color.White,
                radius = thumbR,
                center = Offset(thumbX, cy),
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

private val FlyoverTextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.55f),
    offset = Offset(0f, 1f),
    blurRadius = 4f
)

@Composable
private fun FlyoverHudMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(shadow = FlyoverTextShadow),
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFeatureSettings = "tnum",
                shadow = FlyoverTextShadow
            ),
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            maxLines = 1
        )
    }
}

/**
 * Real refractive [LiquidGlassSurface] pill/card in `LIQUID_GLASS` mode (sampling the live 3D
 * WebGL canvas frame via `LiquidGlassBackdropCache.setExternalBackdrop`), or clean tonal M3
 * Expressive [Surface] in `STANDARD` mode.
 */
@Composable
private fun FlyoverOverlayPill(
    useGlass: Boolean,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    if (useGlass) {
        val isCard = cornerRadius >= 26.dp
        LiquidGlassSurface(
            modifier = modifier,
            cornerRadius = cornerRadius,
            blurRadius = if (isCard) 2.0.dp else 1.4.dp,
            refractionHeight = if (isCard) 22.dp else 16.dp,
            refractionStrength = if (isCard) 24.dp else 18.dp,
            surfaceTint = if (isActive) {
                BrandVoltLime.copy(alpha = 0.28f)
            } else {
                BrandObsidian.copy(alpha = 0.28f)
            },
            rimColor = if (isActive) BrandVoltLime else Color.White.copy(alpha = 0.34f),
            rimWidth = if (isActive) 1.3.dp else 1.dp,
            depthEffect = isCard,
            defaultColor = BrandObsidian.copy(alpha = 0.35f),
            contentColor = Color.White
        ) {
            content()
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = if (isActive) BrandVoltLime else BrandObsidian.copy(alpha = 0.88f),
            shadowElevation = 4.dp
        ) {
            content()
        }
    }
}
