package com.example.freestride.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

private val liquidGlassMainHandler = Handler(Looper.getMainLooper())

/**
 * Defers Bitmap recycling so RenderThread and any queued UI posts finish reading before native
 * pixel memory is freed (eliminating `Canvas: trying to use a recycled bitmap` crashes).
 */
private fun deferRecycle(bmp: Bitmap?, delayMs: Long = 200L) {
    if (bmp == null || bmp.isRecycled) return
    liquidGlassMainHandler.postDelayed({
        if (!bmp.isRecycled) bmp.recycle()
    }, delayMs)
}

/**
 * Process-wide cached AGSL RuntimeShader on API 33+ so we compile once instead of per view.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object SharedLiquidGlassShader {
    val refractionShader: RuntimeShader? by lazy {
        runCatching { RuntimeShader(LIQUID_GLASS_REFRACTION_AGSL) }.getOrNull()
    }
}

/**
 * Pure-Kotlin sparse pixel-grid + optical-state hash used by Stage B (Dirty Hash Check)
 * to skip GPU blur & AGSL shader updates completely when the backdrop and sensors are static.
 */
object LiquidGlassDirtyHash {
    /** Reaches both edges, so a late map tile showing only along one of them is still noticed. */
    private fun gridPoint(index: Int, count: Int, size: Int): Int =
        index * (size - 1) / (count - 1).coerceAtLeast(1)

    fun compute(
        pixels: IntArray,
        width: Int,
        height: Int,
        cols: Int = 6,
        rows: Int = 5,
        stateBits: Long = 0L
    ): Long {
        if (width <= 0 || height <= 0 || pixels.isEmpty()) return stateBits
        var h = -0x340d631b7bdddcdbL // FNV-1a 64-bit offset basis
        val prime = 0x100000001b3L

        val safeCols = cols.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        for (ry in 0 until safeRows) {
            val y = gridPoint(ry, safeRows, height)
            val rowOffset = y * width
            for (cx in 0 until safeCols) {
                val x = gridPoint(cx, safeCols, width)
                val idx = rowOffset + x
                if (idx in pixels.indices) {
                    val argb = pixels[idx]
                    h = h xor (argb.toLong() and 0xFFFFFFFFL)
                    h *= prime
                }
            }
        }
        h = h xor stateBits
        h *= prime
        return h
    }

    /**
     * Samples ONLY the sparse `cols × rows` grid directly from [bitmap] without allocating or
     * copying a full-region `IntArray` via `getPixels()`.
     */
    fun computeFromBitmap(
        bitmap: Bitmap,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
        cols: Int = 6,
        rows: Int = 5,
        stateBits: Long = 0L
    ): Long {
        if (width <= 0 || height <= 0 || bitmap.isRecycled) return stateBits
        var h = -0x340d631b7bdddcdbL
        val prime = 0x100000001b3L
        val maxX = (bitmap.width - 1).coerceAtLeast(0)
        val maxY = (bitmap.height - 1).coerceAtLeast(0)
        val safeCols = cols.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        for (ry in 0 until safeRows) {
            val y = (top + gridPoint(ry, safeRows, height)).coerceIn(0, maxY)
            for (cx in 0 until safeCols) {
                val x = (left + gridPoint(cx, safeCols, width)).coerceIn(0, maxX)
                val argb = bitmap.getPixel(x, y)
                h = h xor (argb.toLong() and 0xFFFFFFFFL)
                h *= prime
            }
        }
        h = h xor stateBits
        h *= prime
        return h
    }

    fun packStateBits(
        tiltX: Float,
        tiltY: Float,
        motionAmount: Float,
        touchX: Float,
        touchY: Float,
        cornerRadiusPx: Float,
        tintColor: Int,
        isDarkMode: Boolean,
        depthEffect: Boolean,
        rimTintColor: Int = 0
    ): Long {
        val tx = (tiltX * 50f).toInt() and 0xFF
        val ty = (tiltY * 50f).toInt() and 0xFF
        val m = (motionAmount * 100f).toInt() and 0xFF
        val px = (touchX * 50f).toInt() and 0xFF
        val py = (touchY * 50f).toInt() and 0xFF
        val r = cornerRadiusPx.toInt() and 0x3FF
        var bits = tx.toLong()
        bits = (bits shl 8) or ty.toLong()
        bits = (bits shl 8) or m.toLong()
        bits = (bits shl 8) or px.toLong()
        bits = (bits shl 8) or py.toLong()
        bits = (bits shl 10) or r.toLong()
        bits = bits xor (tintColor.toLong() shl 2)
        bits = bits xor (rimTintColor.toLong() shl 11)
        if (isDarkMode) bits = bits or 1L
        if (depthEffect) bits = bits or 2L
        return bits
    }
}

/**
 * Ref-counted gravity/accelerometer tilt tracker providing low-pass filtered normalized tilt
 * `(tiltX, tiltY)` in `[-1f, 1f]` for sensor-driven specular highlights. Keyed by owner identity
 * so duplicate attaches never leak the sensor registration.
 */
object LiquidGlassSensorTracker : SensorEventListener {
    @Volatile
    var tiltX: Float = -0.35f
        private set

    @Volatile
    var tiltY: Float = -0.60f
        private set

    private var sensorManager: SensorManager? = null
    private var activeSensor: Sensor? = null
    private val owners = IdentityHashMap<Any, () -> Unit>()

    @Synchronized
    fun attach(context: Context, owner: Any, onChanged: () -> Unit) {
        val wasEmpty = owners.isEmpty()
        owners[owner] = onChanged
        if (wasEmpty) {
            runCatching {
                val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                sensorManager = sm
                activeSensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                    ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                activeSensor?.let { sensor ->
                    sm?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
                }
            }
        }
    }

    @Synchronized
    fun detach(owner: Any) {
        if (owners.remove(owner) != null && owners.isEmpty()) {
            runCatching { sensorManager?.unregisterListener(this) }
            sensorManager = null
            activeSensor = null
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val e = event ?: return
        val gx = (-e.values[0] / 9.81f).coerceIn(-1f, 1f)
        val gy = (e.values[1] / 9.81f).coerceIn(-1f, 1f)
        val alpha = 0.14f
        val newX = tiltX + (gx - tiltX) * alpha
        val newY = tiltY + (gy - tiltY) * alpha
        val changed = abs(newX - tiltX) > 0.015f || abs(newY - tiltY) > 0.015f
        tiltX = newX
        tiltY = newY
        if (changed) {
            val snapshot = synchronized(this) { owners.values.toList() }
            snapshot.forEach { it() }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/**
 * Single-pass AGSL optical Liquid Glass refraction shader (API 33+).
 *
 * Implements:
 * 1. SDF rounded-rect / pill geometry (`sdRoundRect`).
 * 2. Finite-difference surface normal (`gx`, `gy`).
 * 3. Inward lens refraction via `circleMap(x) = 1.0 - sqrt(max(0.0, 1.0 - x * x))`
 *    plus optional radial `depthEffect` for thick cards/sheets.
 * 4. Motion-only 7-band spectral chromatic dispersion weighted stronger at corners.
 * 5. Grazing-angle Fresnel rim + sensor/touch-driven specular highlight.
 */
private const val LIQUID_GLASS_REFRACTION_AGSL = """
uniform shader content;
uniform float2 uSize;
uniform float uCornerRadius;
uniform float uRefractionHeight;
uniform float uRefractionStrength;
uniform float uDepthEffect;
uniform float uDispersion;
uniform float2 uLightDir;
uniform half4 uTintColor;
uniform half4 uRimColor;
uniform float uIsDark;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float circleMap(float x) {
    float c = clamp(x, 0.0, 1.0);
    return 1.0 - sqrt(max(0.0, 1.0 - c * c));
}

half4 sampleClamped(float2 uv) {
    float2 clamped = clamp(uv, float2(1.0), max(uSize - float2(1.0), float2(1.0)));
    return content.eval(clamped);
}

half4 main(float2 fragCoord) {
    float2 halfSize = max(uSize * 0.5, float2(1.0));
    float maxR = min(halfSize.x, halfSize.y);
    float radius = clamp(uCornerRadius, 1.0, maxR);
    float2 p = fragCoord - halfSize;

    float d = sdRoundRect(p, halfSize, radius);
    if (d > 1.5) {
        return half4(0.0);
    }

    // Surface normal via finite differences of the rounded-rect SDF
    float eps = 1.5;
    float gx = sdRoundRect(p + float2(eps, 0.0), halfSize, radius) - sdRoundRect(p - float2(eps, 0.0), halfSize, radius);
    float gy = sdRoundRect(p + float2(0.0, eps), halfSize, radius) - sdRoundRect(p - float2(0.0, eps), halfSize, radius);
    float2 grad = float2(gx, gy);
    float gLen = length(grad);
    float2 normal = gLen > 0.0001 ? (grad / gLen) : float2(0.0, -1.0);

    // Distance inward from edge (0 at rim, grows inward)
    float distIn = max(-d, 0.0);
    float edgeT = clamp(1.0 - distIn / max(uRefractionHeight, 1.0), 0.0, 1.0);
    float lensCurve = circleMap(edgeT);

    // Optional radial depth bend for thick glass cards/sheets
    float2 radialDir = length(p) > 0.001 ? normalize(p) : float2(0.0);
    float depthBend = uDepthEffect * (1.0 - smoothstep(0.0, maxR * 0.9, distIn)) * 0.18;

    // Push sample coordinates inward along the normal near curved edges/corners
    float2 refractOffset = -normal * (lensCurve * uRefractionStrength) - radialDir * (depthBend * uRefractionStrength);
    float2 baseUv = fragCoord + refractOffset;

    half3 rgb;
    if (uDispersion > 0.001) {
        // Motion-only 7-band spectral chromatic dispersion, stronger at rounded corners
        float cornerWeight = clamp((abs(p.x) * abs(p.y)) / max(halfSize.x * halfSize.y, 1.0), 0.15, 1.0);
        float dispScale = uDispersion * lensCurve * cornerWeight * (uRefractionStrength * 0.28 + 2.5);
        float2 dispDir = normal * dispScale;

        // 7 spectral bands: Red, Orange, Yellow, Green, Cyan, Blue, Violet
        half3 c0 = sampleClamped(baseUv + dispDir * 1.00).rgb;
        half3 c1 = sampleClamped(baseUv + dispDir * 0.66).rgb;
        half3 c2 = sampleClamped(baseUv + dispDir * 0.33).rgb;
        half3 c3 = sampleClamped(baseUv).rgb;
        half3 c4 = sampleClamped(baseUv - dispDir * 0.33).rgb;
        half3 c5 = sampleClamped(baseUv - dispDir * 0.66).rgb;
        half3 c6 = sampleClamped(baseUv - dispDir * 1.00).rgb;

        half rCh = (c0.r * 0.45 + c1.r * 0.35 + c2.r * 0.20);
        half gCh = (c2.g * 0.25 + c3.g * 0.50 + c4.g * 0.25);
        half bCh = (c4.b * 0.20 + c5.b * 0.35 + c6.b * 0.45);
        rgb = half3(rCh, gCh, bCh);
    } else {
        rgb = sampleClamped(baseUv).rgb;
    }

    // Subtle vibrancy lift so map streets & routes glow richly through glass
    float luma = dot(float3(rgb), float3(0.2126, 0.7152, 0.0722));
    float3 boosted = mix(float3(luma), float3(rgb), 1.24);
    rgb = half3(clamp(boosted, float3(0.0), float3(1.0)));

    // Readable surface tint
    rgb = mix(rgb, uTintColor.rgb, uTintColor.a);

    // Tight grazing-angle Fresnel rim + sensor/touch-driven specular highlight (zero milky center wash)
    float2 lightDir = length(uLightDir) > 0.001 ? normalize(uLightDir) : normalize(float2(-0.5, -0.8));
    float ndl = max(dot(normal, lightDir), 0.0);
    float fresnel = pow(edgeT, 5.5);
    float spec = pow(ndl, 10.0) * smoothstep(0.68, 1.0, edgeT);
    float oppositeSpec = pow(max(dot(normal, -lightDir), 0.0), 12.0) * smoothstep(0.75, 1.0, edgeT);

    float rimGain = uIsDark > 0.5 ? 0.30 : 0.48;
    float specGain = uIsDark > 0.5 ? 0.52 : 0.72;
    half3 rimBase = uRimColor.a > 0.01 ? mix(half3(1.0), uRimColor.rgb, uRimColor.a) : half3(1.0);
    rgb += rimBase * half(fresnel * rimGain * 0.24 + spec * specGain * 0.62 + oppositeSpec * rimGain * 0.26);

    // Crisp 1.2px inner specular edge hairline
    float hairline = smoothstep(1.8, 0.35, distIn);
    float hairlineShade = 0.22 + 0.78 * ndl;
    rgb += rimBase * half(hairline * hairlineShade * (uIsDark > 0.5 ? 0.28 : 0.48));

    float coverage = 1.0 - smoothstep(-0.75, 0.75, d);
    return half4(clamp(rgb, half3(0.0), half3(1.0)) * half(coverage), half(coverage));
}
"""

/**
 * Single-pass shared backdrop capturer per `rootView`.
 *
 * Captures `rootView` into ONE downscaled software `Bitmap` per `onPreDraw` frame with a strict
 * recursion guard (`activeCaptureDepth > 0`), then dispatches that shared frame to EVERY attached
 * [LiquidGlassView]. This both eliminates the ~N× redundant software captures (major FPS win)
 * and prevents sibling `root.draw()` calls from clearing earlier glass views' pending `invalidate()`
 * state so every floating pill, button, card, and bottom bar renders its optical glass consistently.
 */
internal object LiquidGlassBackdropCache {
    private const val SHARED_CAPTURE_SCALE = 0.50f
    private const val MAX_DIM = 1280
    private const val TRANSITION_THROTTLE_MS = 180L
    private const val MIN_CAPTURE_INTERVAL_MS = 32L

    private var nextTransitionToken: Long = 1L

    fun notifyNavigationTransition(durationMs: Long = 460L): Long {
        val token = nextTransitionToken++
        val until = SystemClock.uptimeMillis() + durationMs
        entries.values.forEach { entry ->
            entry.transitionToken = token
            entry.transitionActiveUntilMs = until
        }
        return token
    }

    fun onTransitionSettled(token: Long = 0L) {
        entries.values.forEach { entry ->
            if (token == 0L || entry.transitionToken == token) {
                entry.transitionActiveUntilMs = 0L
                entry.lastTransitionCaptureMs = 0L
                entry.lastCaptureMs = 0L
                entry.views.forEach { it.requestBackdropRefresh() }
                entry.rootRef.get()?.postInvalidateOnAnimation()
            }
        }
    }

    /** For changes too thin for the sparse pixel check to notice, such as a route line leaving the map behind the glass. */
    fun refreshBehind(view: View) {
        entries[view.rootView]?.views?.forEach { it.requestBackdropRefresh() }
    }

    private class RootEntry(root: View) {
        val rootRef = WeakReference(root)
        val views: MutableSet<LiquidGlassView> = Collections.newSetFromMap(WeakHashMap())
        var sharedBitmap: Bitmap? = null
        var sharedCanvas: Canvas? = null
        var transitionToken: Long = 0L
        var transitionActiveUntilMs: Long = 0L
        var lastTransitionCaptureMs: Long = 0L
        var lastCaptureMs: Long = 0L
        val rootLoc = IntArray(2)
        var actualScaleX = SHARED_CAPTURE_SCALE
        var actualScaleY = SHARED_CAPTURE_SCALE

        val preDrawListener = ViewTreeObserver.OnPreDrawListener {
            captureAndDispatch(this)
            true
        }

        fun attachListener() {
            val root = rootRef.get() ?: return
            if (root.viewTreeObserver.isAlive) {
                root.viewTreeObserver.addOnPreDrawListener(preDrawListener)
            }
        }

        fun detachListener() {
            val root = rootRef.get()
            if (root != null) {
                runCatching {
                    if (root.viewTreeObserver.isAlive) {
                        root.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
                    }
                }
            }
            sharedCanvas = null
            val oldShared = sharedBitmap
            sharedBitmap = null
            deferRecycle(oldShared)
        }
    }

    private val entries = WeakHashMap<View, RootEntry>()

    @Volatile
    var activeCaptureDepth: Int = 0
        private set

    private fun releaseRoot(root: View?, entry: RootEntry) {
        entry.detachListener()
        if (root != null) {
            entries.remove(root)
        } else {
            entries.entries.removeAll { it.value === entry }
        }
    }

    fun register(view: LiquidGlassView) {
        val root = view.rootView ?: return
        val entry = entries.getOrPut(root) {
            RootEntry(root).also { it.attachListener() }
        }
        entry.views.add(view)
    }

    fun unregister(view: LiquidGlassView) {
        val root = view.rootView
        if (root != null) {
            val entry = entries[root]
            if (entry != null) {
                entry.views.remove(view)
                if (entry.views.isEmpty()) {
                    releaseRoot(root, entry)
                }
                return
            }
        }
        val snapshot = entries.entries.toList()
        for ((key, entry) in snapshot) {
            entry.views.remove(view)
            if (entry.views.isEmpty()) {
                releaseRoot(key, entry)
            }
        }
    }

    private fun captureAndDispatch(entry: RootEntry) {
        if (activeCaptureDepth > 0) return
        val now = SystemClock.uptimeMillis()
        if (now < entry.transitionActiveUntilMs && (now - entry.lastTransitionCaptureMs) < TRANSITION_THROTTLE_MS) {
            return
        }
        val root = entry.rootRef.get() ?: run {
            releaseRoot(null, entry)
            return
        }
        if (now - entry.lastCaptureMs < MIN_CAPTURE_INTERVAL_MS) {
            // Try again next frame, or the last map tiles to load would never reach the glass
            if (entry.views.any { it.shouldCaptureFromShared() }) root.postInvalidateOnAnimation()
            return
        }
        val rw = root.width
        val rh = root.height
        if (rw <= 0 || rh <= 0) return

        val eligible = entry.views.filter { it.shouldCaptureFromShared() }
        if (eligible.isEmpty()) return
        entry.lastCaptureMs = now
        if (now < entry.transitionActiveUntilMs) {
            entry.lastTransitionCaptureMs = now
        }

        val scale = minOf(
            SHARED_CAPTURE_SCALE,
            MAX_DIM.toFloat() / rw.toFloat(),
            MAX_DIM.toFloat() / rh.toFloat()
        ).coerceAtLeast(0.15f)
        val bw = (rw * scale).toInt().coerceAtLeast(32)
        val bh = (rh * scale).toInt().coerceAtLeast(32)
        entry.actualScaleX = bw.toFloat() / rw.toFloat()
        entry.actualScaleY = bh.toFloat() / rh.toFloat()

        var bmp = entry.sharedBitmap
        if (bmp == null || bmp.isRecycled || bmp.width != bw || bmp.height != bh) {
            val old = bmp
            bmp = runCatching { Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return
            entry.sharedBitmap = bmp
            entry.sharedCanvas = Canvas(bmp)
            deferRecycle(old)
        }
        val capCanvas = entry.sharedCanvas ?: return

        val clearDark = eligible.any { it.isDarkMode }
        root.getLocationOnScreen(entry.rootLoc)

        // Stage A — Single downscaled software capture of rootView with strict recursion guard
        activeCaptureDepth++
        try {
            capCanvas.drawColor(if (clearDark) 0xFF0E1013.toInt() else 0xFFF4F6FA.toInt())
            val saveCount = capCanvas.save()
            capCanvas.scale(entry.actualScaleX, entry.actualScaleY)
            runCatching { root.draw(capCanvas) }
            capCanvas.restoreToCount(saveCount)
        } finally {
            activeCaptureDepth--
        }

        // Dispatch shared backdrop slice to EVERY LiquidGlassView strictly AFTER capture completes
        for (glassView in eligible) {
            glassView.onSharedBackdropCaptured(
                sharedBitmap = bmp,
                scaleX = entry.actualScaleX,
                scaleY = entry.actualScaleY,
                rootScreenX = entry.rootLoc[0],
                rootScreenY = entry.rootLoc[1]
            )
        }
    }
}

/**
 * Screen-scoped external backdrop source (e.g. for WebGL `WebView` overlays on `FlyoverScreen`).
 * Never stored on any singleton or `DecorView` so textures can never leak across destinations.
 */
class ExternalBackdropSource {
    @Volatile
    var bitmap: Bitmap? = null
        private set

    private var sourceScreenX: Int = 0
    private var sourceScreenY: Int = 0
    private var sourceWidth: Int = 0
    private var sourceHeight: Int = 0
    private var generation: Long = 0L
    private val views = linkedSetOf<LiquidGlassView>()

    fun update(newBitmap: Bitmap, screenX: Int, screenY: Int, widthPx: Int, heightPx: Int) {
        val prev = bitmap
        bitmap = newBitmap
        generation++
        sourceScreenX = screenX
        sourceScreenY = screenY
        sourceWidth = widthPx
        sourceHeight = heightPx
        if (!newBitmap.isRecycled && widthPx > 0 && heightPx > 0) {
            val scaleX = newBitmap.width.toFloat() / widthPx.toFloat()
            val scaleY = newBitmap.height.toFloat() / heightPx.toFloat()
            for (view in views.toList()) {
                view.onExternalBackdropCaptured(newBitmap, scaleX, scaleY, screenX, screenY, generation)
            }
        }
        if (prev != null && prev !== newBitmap) {
            deferRecycle(prev)
        }
    }

    fun clear() {
        val prev = bitmap
        bitmap = null
        sourceWidth = 0
        sourceHeight = 0
        for (view in views.toList()) {
            view.clearExternalSlice()
        }
        views.clear()
        deferRecycle(prev)
    }

    internal fun attach(view: LiquidGlassView) {
        views.add(view)
        dispatchTo(view)
    }

    internal fun detach(view: LiquidGlassView) {
        views.remove(view)
    }

    internal fun dispatchTo(view: LiquidGlassView) {
        val bmp = bitmap ?: return
        if (bmp.isRecycled || sourceWidth <= 0 || sourceHeight <= 0) return
        val scaleX = bmp.width.toFloat() / sourceWidth.toFloat()
        val scaleY = bmp.height.toFloat() / sourceHeight.toFloat()
        view.onExternalBackdropCaptured(bmp, scaleX, scaleY, sourceScreenX, sourceScreenY, generation)
    }
}

/**
 * Custom Android [View] executing the exact 4-stage Liquid Glass optical pipeline:
 * - Stage A: Single-pass shared downscaled software `Canvas` capture of `rootView` via
 *   [LiquidGlassBackdropCache], with strict `activeCaptureDepth` recursion guard (zero hall-of-mirrors).
 * - Stage B: Sparse `6×5` pixel-grid + sensor/motion dirty hash check (short-circuits GPU work when static).
 * - Stage C: Gaussian GPU blur (`RenderEffect.createBlurEffect`) applied directly to the view (API 31+).
 * - Stage D: Single-pass AGSL `RuntimeShader` refraction + Fresnel + motion-only 7-band dispersion
 *   chained via `RenderEffect.createChainEffect(material, blurEffect)` via `setRenderEffect(...)` (API 33+).
 */
class LiquidGlassView(context: Context) : View(context) {

    var cornerRadiusPx: Float = 48f
        set(value) {
            if (field != value) {
                field = value
                markDirty()
            }
        }

    var blurRadiusPx: Float = 6f
        set(value) {
            if (field != value) {
                field = value
                markDirty()
            }
        }

    var refractionHeightPx: Float = 28f
        set(value) {
            if (field != value) {
                field = value
                markDirty()
            }
        }

    var refractionStrengthPx: Float = 22f
        set(value) {
            if (field != value) {
                field = value
                markDirty()
            }
        }

    var depthEffect: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                markDirty()
            }
        }

    var tintColor: Int = Color.argb(36, 14, 16, 19)
        set(value) {
            if (field != value) {
                field = value
                markDirty()
            }
        }

    var rimTintColor: Int = 0
        set(value) {
            if (field != value) {
                field = value
                markDirty()
            }
        }

    var isDarkMode: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                markDirty()
            }
        }

    var motionAmount: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (abs(field - clamped) > 0.005f) {
                field = clamped
                markDirty()
            }
        }

    var touchLightOffset: Pair<Float, Float>? = null
        set(value) {
            if (field != value) {
                field = value
                markDirty()
            }
        }

    var captureScale: Float = 0.30f
        set(value) {
            val clamped = value.coerceIn(0.25f, 0.5f)
            if (field != clamped) {
                field = clamped
                forceDirty = true
            }
        }

    var externalBackdropSource: ExternalBackdropSource? = null
        set(value) {
            if (field !== value) {
                val old = field
                field = value
                old?.detach(this)
                if (isAttachedToWindow) {
                    if (value != null) {
                        LiquidGlassBackdropCache.unregister(this)
                        value.attach(this)
                    } else {
                        clearExternalSlice()
                        LiquidGlassBackdropCache.register(this)
                    }
                }
                markDirty()
            }
        }

    var renderMode: GlassRenderMode = GlassRenderMode.FROSTED_FALLBACK
        set(value) {
            if (field != value) {
                field = value
                hasDrawnCurrentEffect = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (value == GlassRenderMode.FROSTED_FALLBACK || value == GlassRenderMode.STANDARD_SOLID)
                ) {
                    clearRenderEffect()
                }
                markDirty()
            }
        }

    private var localSliceBitmap: Bitmap? = null
    private var localSliceCanvas: Canvas? = null
    private val myLoc = IntArray(2)
    private val srcRect = Rect()
    private val sliceDstRect = Rect()
    private val clipPath = Path()
    private val drawRectF = RectF()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private val fallbackFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var lastHash: Long = 0L
    private var hasSlice: Boolean = false
    private var hasDrawnCurrentEffect: Boolean = false
    private var forceDirty: Boolean = true
    private var lastEffectKey: List<Any>? = null

    // API 33+ shared single-pass AGSL RuntimeShader (compiled once per process)
    private val refractionShader: RuntimeShader?
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            SharedLiquidGlassShader.refractionShader
        } else {
            null
        }

    private val sensorListener: () -> Unit = {
        if (renderMode == GlassRenderMode.FULL_AGSL_LENS && isAttachedToWindow) {
            invalidate()
        }
    }

    private val initialSettleRunnable = Runnable {
        if (isAttachedToWindow) {
            forceDirty = true
            hasDrawnCurrentEffect = false
            invalidateWithHost()
            rootView?.postInvalidateOnAnimation()
        }
    }

    private val externalRefreshRunnable = Runnable { externalBackdropSource?.dispatchTo(this) }

    private fun markDirty() {
        forceDirty = true
        invalidate()
        // No pre-draw capture runs for external sources, so a tint change while paused needs this
        if (externalBackdropSource != null) {
            removeCallbacks(externalRefreshRunnable)
            post(externalRefreshRunnable)
        }
    }

    private fun invalidateWithHost() {
        invalidate()
        (parent as? View)?.invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val ext = externalBackdropSource
        if (ext != null) {
            ext.attach(this)
        } else {
            LiquidGlassBackdropCache.register(this)
        }
        LiquidGlassSensorTracker.attach(context, this, sensorListener)
        post {
            if (isAttachedToWindow) {
                invalidateWithHost()
                if (externalBackdropSource == null) {
                    rootView?.postInvalidateOnAnimation()
                }
            }
        }
        postDelayed(initialSettleRunnable, 220L)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(initialSettleRunnable)
        removeCallbacks(externalRefreshRunnable)
        externalBackdropSource?.detach(this)
        LiquidGlassBackdropCache.unregister(this)
        LiquidGlassSensorTracker.detach(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            clearRenderEffect()
        }
        localSliceCanvas = null
        val oldSlice = localSliceBitmap
        localSliceBitmap = null
        deferRecycle(oldSlice)
        hasSlice = false
        hasDrawnCurrentEffect = false
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        forceDirty = true
        hasDrawnCurrentEffect = false
        if (w > 0 && h > 0) {
            removeCallbacks(initialSettleRunnable)
            val ext = externalBackdropSource
            if (ext != null) {
                ext.dispatchTo(this)
            } else {
                post {
                    if (isAttachedToWindow) {
                        invalidateWithHost()
                        rootView?.postInvalidateOnAnimation()
                    }
                }
            }
            postDelayed(initialSettleRunnable, 120L)
        }
    }

    internal fun requestBackdropRefresh() {
        forceDirty = true
        hasDrawnCurrentEffect = false
        invalidateWithHost()
    }

    internal fun clearExternalSlice() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            clearRenderEffect()
        }
        localSliceCanvas = null
        val oldSlice = localSliceBitmap
        localSliceBitmap = null
        deferRecycle(oldSlice)
        hasSlice = false
        forceDirty = true
        hasDrawnCurrentEffect = false
        invalidateWithHost()
    }

    internal fun shouldCaptureFromShared(): Boolean {
        return externalBackdropSource == null &&
            width > 0 &&
            height > 0 &&
            isShown &&
            isAttachedToWindow &&
            (renderMode == GlassRenderMode.BLUR_ONLY || renderMode == GlassRenderMode.FULL_AGSL_LENS)
    }

    internal fun shouldCaptureExternal(): Boolean {
        return externalBackdropSource != null &&
            width > 0 &&
            height > 0 &&
            isShown &&
            isAttachedToWindow &&
            (renderMode == GlassRenderMode.BLUR_ONLY || renderMode == GlassRenderMode.FULL_AGSL_LENS)
    }

    /**
     * Override `draw` to strictly short-circuit while [LiquidGlassBackdropCache] is capturing `rootView`,
     * preventing recursive hall-of-mirrors self-capture. Only the capture's software canvas is skipped: Compose may
     * record the real screen during a capture, and glass left out there stays invisible until something else redraws it.
     */
    override fun draw(canvas: Canvas) {
        if (LiquidGlassBackdropCache.activeCaptureDepth > 0 && !canvas.isHardwareAccelerated) return
        super.draw(canvas)
    }

    internal fun onSharedBackdropCaptured(
        sharedBitmap: Bitmap,
        scaleX: Float,
        scaleY: Float,
        rootScreenX: Int,
        rootScreenY: Int
    ) {
        if (!shouldCaptureFromShared()) return
        applyBackdropBitmap(sharedBitmap, scaleX, scaleY, rootScreenX, rootScreenY)
    }

    internal fun onExternalBackdropCaptured(
        externalBitmap: Bitmap,
        scaleX: Float,
        scaleY: Float,
        sourceScreenX: Int,
        sourceScreenY: Int,
        generation: Long
    ) {
        if (!shouldCaptureExternal()) return
        applyBackdropBitmap(externalBitmap, scaleX, scaleY, sourceScreenX, sourceScreenY, generation)
    }

    private fun applyBackdropBitmap(
        sourceBitmap: Bitmap,
        scaleX: Float,
        scaleY: Float,
        sourceScreenX: Int,
        sourceScreenY: Int,
        externalGeneration: Long? = null
    ) {
        getLocationOnScreen(myLoc)
        val dx = (myLoc[0] - sourceScreenX).toFloat()
        val dy = (myLoc[1] - sourceScreenY).toFloat()

        val bw = sourceBitmap.width
        val bh = sourceBitmap.height
        val left = floor(dx * scaleX).toInt().coerceIn(0, (bw - 1).coerceAtLeast(0))
        val top = floor(dy * scaleY).toInt().coerceIn(0, (bh - 1).coerceAtLeast(0))
        val right = ceil((dx + width) * scaleX).toInt().coerceIn(left + 1, bw)
        val bottom = ceil((dy + height) * scaleY).toInt().coerceIn(top + 1, bh)
        val sw = (right - left).coerceAtLeast(1)
        val sh = (bottom - top).coerceAtLeast(1)
        srcRect.set(left, top, left + sw, top + sh)

        // Stage B — Sparse 6×5 direct grid hash + optical state check (zero full-region getPixels copy)
        val touch = touchLightOffset
        val lightX = touch?.first ?: LiquidGlassSensorTracker.tiltX
        val lightY = touch?.second ?: LiquidGlassSensorTracker.tiltY
        val stateBits = LiquidGlassDirtyHash.packStateBits(
            tiltX = lightX,
            tiltY = lightY,
            motionAmount = motionAmount,
            touchX = touch?.first ?: 0f,
            touchY = touch?.second ?: 0f,
            cornerRadiusPx = cornerRadiusPx,
            tintColor = tintColor,
            isDarkMode = isDarkMode,
            depthEffect = depthEffect,
            rimTintColor = rimTintColor
        )
        // External frames carry a generation number, so their pixels never need sampling
        val newHash = if (externalGeneration != null) {
            stateBits * 1_000_003L + externalGeneration
        } else {
            LiquidGlassDirtyHash.computeFromBitmap(
                bitmap = sourceBitmap,
                left = left,
                top = top,
                width = sw,
                height = sh,
                cols = 6,
                rows = 5,
                stateBits = stateBits
            )
        }

        if (!forceDirty && hasSlice && newHash == lastHash) {
            // Backdrop and optical state are static: skip GPU blur & AGSL shader update completely
            if (!hasDrawnCurrentEffect) {
                invalidateWithHost()
            }
            return
        }

        // Copy slice into per-view Bitmap (defer recycle so RenderThread never reads a freed bitmap)
        var slice = localSliceBitmap
        if (slice == null || slice.isRecycled || slice.width != sw || slice.height != sh) {
            val old = slice
            slice = runCatching { Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return
            localSliceBitmap = slice
            localSliceCanvas = Canvas(slice)
            deferRecycle(old)
        }
        val sliceCanvas = localSliceCanvas ?: return
        sliceDstRect.set(0, 0, sw, sh)
        sliceCanvas.drawBitmap(sourceBitmap, srcRect, sliceDstRect, null)

        lastHash = newHash
        forceDirty = false
        hasSlice = true
        hasDrawnCurrentEffect = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            updateRenderEffect(lightX, lightY)
        }
        invalidateWithHost()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun clearRenderEffect() {
        lastEffectKey = null
        setRenderEffect(null)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun updateRenderEffect(lightX: Float, lightY: Float) {
        if (renderMode == GlassRenderMode.FROSTED_FALLBACK || renderMode == GlassRenderMode.STANDARD_SOLID) {
            clearRenderEffect()
            return
        }

        val key = listOf<Any>(
            renderMode, width, height, cornerRadiusPx, blurRadiusPx, refractionHeightPx, refractionStrengthPx,
            depthEffect, motionAmount, lightX, lightY, tintColor, rimTintColor, isDarkMode
        )
        if (key == lastEffectKey) return
        lastEffectKey = key

        // Stage C — GPU blur
        val blurEffect = RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)

        // Stage D — Single-pass AGSL RuntimeShader chained onto blur (API 33+)
        val shader = refractionShader
        if (renderMode == GlassRenderMode.FULL_AGSL_LENS &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            shader != null
        ) {
            val effectiveCorner = cornerRadiusPx.coerceIn(1f, minOf(width, height) * 0.5f)
            shader.setFloatUniform("uSize", width.toFloat(), height.toFloat())
            shader.setFloatUniform("uCornerRadius", effectiveCorner)
            shader.setFloatUniform("uRefractionHeight", refractionHeightPx.coerceAtLeast(1f))
            shader.setFloatUniform("uRefractionStrength", refractionStrengthPx.coerceAtLeast(0f))
            shader.setFloatUniform("uDepthEffect", if (depthEffect) 1.0f else 0.0f)
            // Motion-only chromatic dispersion (strictly 0.0 when static)
            shader.setFloatUniform("uDispersion", if (motionAmount > 0.02f) motionAmount else 0.0f)
            shader.setFloatUniform("uLightDir", lightX, lightY)
            shader.setFloatUniform(
                "uTintColor",
                Color.red(tintColor) / 255f,
                Color.green(tintColor) / 255f,
                Color.blue(tintColor) / 255f,
                Color.alpha(tintColor) / 255f
            )
            shader.setFloatUniform(
                "uRimColor",
                Color.red(rimTintColor) / 255f,
                Color.green(rimTintColor) / 255f,
                Color.blue(rimTintColor) / 255f,
                Color.alpha(rimTintColor) / 255f
            )
            shader.setFloatUniform("uIsDark", if (isDarkMode) 1.0f else 0.0f)

            val material = RenderEffect.createRuntimeShaderEffect(shader, "content")
            val finalEffect = RenderEffect.createChainEffect(material, blurEffect)
            setRenderEffect(finalEffect)
        } else {
            setRenderEffect(blurEffect)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val effectiveCorner = cornerRadiusPx.coerceIn(1f, minOf(width, height) * 0.5f)
        drawRectF.set(0f, 0f, width.toFloat(), height.toFloat())

        val slice = localSliceBitmap
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            canvas.isHardwareAccelerated &&
            hasSlice &&
            slice != null &&
            !slice.isRecycled &&
            (renderMode == GlassRenderMode.BLUR_ONLY || renderMode == GlassRenderMode.FULL_AGSL_LENS)
        ) {
            canvas.drawBitmap(slice, null, drawRectF, bitmapPaint)
        } else {
            // API < 31 / High Contrast / software canvas frosted fallback
            clipPath.reset()
            clipPath.addRoundRect(drawRectF, effectiveCorner, effectiveCorner, Path.Direction.CW)
            val fallbackAlpha = maxOf(Color.alpha(tintColor), 235)
            fallbackFillPaint.color = Color.argb(
                fallbackAlpha,
                Color.red(tintColor),
                Color.green(tintColor),
                Color.blue(tintColor)
            )
            canvas.drawPath(clipPath, fallbackFillPaint)
        }
        hasDrawnCurrentEffect = true
    }
}
