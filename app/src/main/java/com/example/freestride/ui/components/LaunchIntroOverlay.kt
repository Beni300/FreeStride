package com.example.freestride.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.freestride.R
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.BrandVoltLime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class StickPose(
    val head: Offset,
    val neck: Offset,
    val hip: Offset,
    val lElbow: Offset,
    val lHand: Offset,
    val rElbow: Offset,
    val rHand: Offset,
    val lKnee: Offset,
    val lFoot: Offset,
    val rKnee: Offset,
    val rFoot: Offset
)

private fun lerpOff(a: Offset, b: Offset, t: Float): Offset =
    Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

private fun lerpPose(a: StickPose, b: StickPose, t: Float): StickPose = StickPose(
    head = lerpOff(a.head, b.head, t),
    neck = lerpOff(a.neck, b.neck, t),
    hip = lerpOff(a.hip, b.hip, t),
    lElbow = lerpOff(a.lElbow, b.lElbow, t),
    lHand = lerpOff(a.lHand, b.lHand, t),
    rElbow = lerpOff(a.rElbow, b.rElbow, t),
    rHand = lerpOff(a.rHand, b.rHand, t),
    lKnee = lerpOff(a.lKnee, b.lKnee, t),
    lFoot = lerpOff(a.lFoot, b.lFoot, t),
    rKnee = lerpOff(a.rKnee, b.rKnee, t),
    rFoot = lerpOff(a.rFoot, b.rFoot, t)
)

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun runningPose(phase: Float): StickPose {
    val s = sin(phase)
    val c = cos(phase)
    val bob = -absf(s) * 0.04f
    val neck = Offset(0.08f, -0.22f + bob)
    val hip = Offset(-0.08f, 0.14f + bob)
    return StickPose(
        head = Offset(0.16f, -0.40f + bob),
        neck = neck,
        hip = hip,
        lElbow = Offset(neck.x + s * 0.22f, neck.y + 0.16f),
        lHand = Offset(neck.x + s * 0.36f + 0.06f, neck.y + 0.06f - s * 0.04f),
        rElbow = Offset(neck.x - s * 0.22f, neck.y + 0.16f),
        rHand = Offset(neck.x - s * 0.36f + 0.06f, neck.y + 0.06f + s * 0.04f),
        lKnee = Offset(hip.x + s * 0.24f + 0.04f, hip.y + 0.26f - c * 0.06f),
        lFoot = Offset(hip.x + s * 0.30f - 0.06f, hip.y + 0.50f - maxf(0f, s) * 0.10f),
        rKnee = Offset(hip.x - s * 0.24f + 0.04f, hip.y + 0.26f + c * 0.06f),
        rFoot = Offset(hip.x - s * 0.30f - 0.06f, hip.y + 0.50f - maxf(0f, -s) * 0.10f)
    )
}

private fun cyclingPose(phase: Float): StickPose {
    val neck = Offset(0.18f, -0.18f)
    val hip = Offset(-0.18f, 0.06f)
    val crank = Offset(0.02f, 0.32f)
    val r = 0.15f
    val lPedal = Offset(crank.x + cos(phase) * r, crank.y + sin(phase) * r)
    val rPedal = Offset(crank.x - cos(phase) * r, crank.y - sin(phase) * r)
    val lKnee = Offset((hip.x + lPedal.x) * 0.5f + 0.12f, (hip.y + lPedal.y) * 0.5f - 0.06f)
    val rKnee = Offset((hip.x + rPedal.x) * 0.5f + 0.12f, (hip.y + rPedal.y) * 0.5f - 0.06f)
    return StickPose(
        head = Offset(0.30f, -0.34f),
        neck = neck,
        hip = hip,
        lElbow = Offset(0.28f, -0.02f),
        lHand = Offset(0.40f, 0.02f),
        rElbow = Offset(0.25f, -0.04f),
        rHand = Offset(0.38f, 0.00f),
        lKnee = lKnee,
        lFoot = lPedal,
        rKnee = rKnee,
        rFoot = rPedal
    )
}

private fun swimmingPose(phase: Float): StickPose {
    val bob = sin(phase) * 0.03f
    val neck = Offset(0.22f, 0.02f + bob)
    val hip = Offset(-0.26f, 0.04f - bob)
    val lArmAngle = phase
    val rArmAngle = phase + PI.toFloat()
    val lReachX = neck.x + cos(lArmAngle) * 0.36f
    val lReachY = neck.y + sin(lArmAngle) * 0.18f
    val rReachX = neck.x + cos(rArmAngle) * 0.36f
    val rReachY = neck.y + sin(rArmAngle) * 0.18f
    val kick = sin(phase * 2.2f) * 0.08f
    return StickPose(
        head = Offset(0.40f, -0.04f + bob),
        neck = neck,
        hip = hip,
        lElbow = Offset((neck.x + lReachX) * 0.5f, (neck.y + lReachY) * 0.5f - 0.06f),
        lHand = Offset(lReachX, lReachY),
        rElbow = Offset((neck.x + rReachX) * 0.5f, (neck.y + rReachY) * 0.5f - 0.06f),
        rHand = Offset(rReachX, rReachY),
        lKnee = Offset(-0.46f, 0.06f + kick * 0.5f),
        lFoot = Offset(-0.66f, 0.08f + kick),
        rKnee = Offset(-0.46f, 0.04f - kick * 0.5f),
        rFoot = Offset(-0.66f, 0.04f - kick)
    )
}

private fun skiingPose(phase: Float): StickPose {
    val sway = sin(phase) * 0.06f
    val neck = Offset(0.14f + sway * 0.4f, -0.14f)
    val hip = Offset(-0.14f + sway * 0.2f, 0.12f)
    return StickPose(
        head = Offset(0.24f + sway * 0.5f, -0.32f),
        neck = neck,
        hip = hip,
        lElbow = Offset(0.26f, 0.02f),
        lHand = Offset(0.36f, 0.10f),
        rElbow = Offset(0.20f, 0.04f),
        rHand = Offset(0.28f, 0.14f),
        lKnee = Offset(0.08f + sway * 0.3f, 0.30f),
        lFoot = Offset(-0.04f + sway * 0.2f, 0.50f),
        rKnee = Offset(0.16f + sway * 0.3f, 0.28f),
        rFoot = Offset(0.06f + sway * 0.2f, 0.48f)
    )
}

private fun absf(x: Float): Float = if (x < 0f) -x else x
private fun maxf(a: Float, b: Float): Float = if (a > b) a else b

/**
 * Pure Compose Canvas 60fps cold-start launch intro cycling a crisp stick-figure athlete
 * through Running -> Cycling -> Swimming -> Skiing before settling into `ic_freestride_logo`.
 * Respects reduced motion (`ANIMATOR_DURATION_SCALE == 0`) and supports tap-to-skip.
 */
@Composable
fun LaunchIntroOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val animatorScale = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
    }
    val reducedMotion = animatorScale == 0f
    val elapsed = remember { Animatable(0f) }
    val finishedOnce = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val finishOnce: () -> Unit = remember(onFinished) {
        {
            if (finishedOnce.compareAndSet(false, true)) {
                onFinished()
            }
        }
    }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            elapsed.snapTo(2.40f)
            elapsed.animateTo(2.75f, animationSpec = tween(durationMillis = 180, easing = LinearEasing))
        } else {
            elapsed.animateTo(
                targetValue = 2.75f,
                animationSpec = tween(durationMillis = 2750, easing = LinearEasing)
            )
        }
        finishOnce()
    }

    val t = elapsed.value
    // Exit fade/scale during the final 0.35s
    val exitP = smoothstep(2.40f, 2.75f, t)
    val overlayAlpha = 1f - exitP
    val logoAppear = smoothstep(2.08f, 2.38f, t)
    val figureAlpha = 1f - smoothstep(2.05f, 2.26f, t)

    val phase = t * 11.5f
    val run = runningPose(phase)
    val bike = cyclingPose(phase * 0.95f)
    val swim = swimmingPose(phase * 0.9f)
    val ski = skiingPose(phase * 0.65f)

    val morphPose = when {
        t < 0.45f -> run
        t < 0.58f -> lerpPose(run, bike, smoothstep(0.45f, 0.58f, t))
        t < 1.00f -> bike
        t < 1.13f -> lerpPose(bike, swim, smoothstep(1.00f, 1.13f, t))
        t < 1.55f -> swim
        t < 1.68f -> lerpPose(swim, ski, smoothstep(1.55f, 1.68f, t))
        else -> ski
    }

    val runAccent = 1f - smoothstep(0.42f, 0.56f, t)
    val bikeAccent = smoothstep(0.48f, 0.60f, t) * (1f - smoothstep(0.98f, 1.10f, t))
    val swimAccent = smoothstep(1.02f, 1.14f, t) * (1f - smoothstep(1.52f, 1.65f, t))
    val skiAccent = smoothstep(1.58f, 1.70f, t) * figureAlpha

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(100f)
            .graphicsLayer { alpha = overlayAlpha }
            .background(BrandObsidian)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = finishOnce
            ),
        contentAlignment = Alignment.Center
    ) {
        // Stick-figure Canvas morph
        if (figureAlpha > 0.01f) {
            Canvas(
                modifier = Modifier
                    .size(240.dp)
                    .graphicsLayer {
                        alpha = figureAlpha
                        val s = 1f - smoothstep(2.05f, 2.26f, t) * 0.25f
                        scaleX = s
                        scaleY = s
                    }
            ) {
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val unit = size.minDimension * 0.42f
                val strokeWidth = size.minDimension * 0.055f

                fun pt(o: Offset): Offset = Offset(center.x + o.x * unit, center.y + o.y * unit)

                // Sport-specific subtle props / kinetic lines
                if (runAccent > 0.02f) {
                    val dashX = ((t * 4f) % 1f) * 0.14f
                    drawLine(
                        color = BrandVoltLime.copy(alpha = runAccent * 0.72f),
                        start = pt(Offset(-0.88f - dashX, -0.06f)),
                        end = pt(Offset(-0.56f - dashX, -0.06f)),
                        strokeWidth = strokeWidth * 0.5f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = runAccent * 0.40f),
                        start = pt(Offset(-0.78f - dashX * 0.7f, 0.18f)),
                        end = pt(Offset(-0.52f - dashX * 0.7f, 0.18f)),
                        strokeWidth = strokeWidth * 0.4f,
                        cap = StrokeCap.Round
                    )
                }

                if (bikeAccent > 0.02f) {
                    val rearWheel = pt(Offset(-0.42f, 0.36f))
                    val frontWheel = pt(Offset(0.46f, 0.36f))
                    val crank = pt(Offset(0.02f, 0.32f))
                    val wheelR = unit * 0.25f
                    drawCircle(
                        color = BrandVoltLime.copy(alpha = bikeAccent * 0.85f),
                        radius = wheelR,
                        center = rearWheel,
                        style = Stroke(width = strokeWidth * 0.52f)
                    )
                    drawCircle(
                        color = BrandVoltLime.copy(alpha = bikeAccent * 0.85f),
                        radius = wheelR,
                        center = frontWheel,
                        style = Stroke(width = strokeWidth * 0.52f)
                    )
                    drawLine(
                        color = Color.White.copy(alpha = bikeAccent * 0.55f),
                        start = rearWheel,
                        end = crank,
                        strokeWidth = strokeWidth * 0.42f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = bikeAccent * 0.55f),
                        start = crank,
                        end = pt(Offset(0.36f, 0.02f)),
                        strokeWidth = strokeWidth * 0.42f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = bikeAccent * 0.55f),
                        start = pt(Offset(0.36f, 0.02f)),
                        end = frontWheel,
                        strokeWidth = strokeWidth * 0.42f,
                        cap = StrokeCap.Round
                    )
                }

                if (swimAccent > 0.02f) {
                    val wavePath = Path()
                    val steps = 24
                    for (i in 0..steps) {
                        val frac = i.toFloat() / steps
                        val x = -0.82f + frac * 1.64f
                        val y = 0.24f + sin(frac * 10f - phase * 1.6f) * 0.055f
                        val p = pt(Offset(x, y))
                        if (i == 0) wavePath.moveTo(p.x, p.y) else wavePath.lineTo(p.x, p.y)
                    }
                    drawPath(
                        path = wavePath,
                        color = BrandVoltLime.copy(alpha = swimAccent * 0.85f),
                        style = Stroke(width = strokeWidth * 0.48f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                if (skiAccent > 0.02f) {
                    // Parallel downhill skis
                    drawLine(
                        color = BrandVoltLime.copy(alpha = skiAccent * 0.92f),
                        start = pt(Offset(-0.46f, 0.36f)),
                        end = pt(Offset(0.44f, 0.64f)),
                        strokeWidth = strokeWidth * 0.56f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = skiAccent * 0.72f),
                        start = pt(Offset(-0.36f, 0.32f)),
                        end = pt(Offset(0.54f, 0.60f)),
                        strokeWidth = strokeWidth * 0.48f,
                        cap = StrokeCap.Round
                    )
                    // Ski pole
                    drawLine(
                        color = Color.White.copy(alpha = skiAccent * 0.65f),
                        start = pt(morphPose.lHand),
                        end = pt(Offset(-0.18f, 0.26f)),
                        strokeWidth = strokeWidth * 0.35f,
                        cap = StrokeCap.Round
                    )
                }

                drawStickFigure(morphPose, strokeWidth, ::pt)
            }
        }

        // Settled Kinetic F-Wing logo + wordmark reveal
        if (logoAppear > 0.01f) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = logoAppear
                    val s = 0.86f + logoAppear * 0.14f + exitP * 0.06f
                    scaleX = s
                    scaleY = s
                }
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_freestride_logo),
                    contentDescription = "FreeStride logo",
                    modifier = Modifier.size(92.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "FreeStride",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Black,
                        fontStyle = FontStyle.Italic
                    ),
                    color = Color.White
                )
            }
        }

        Text(
            text = stringResource(R.string.intro_tap_to_skip),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.42f * (1f - logoAppear)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
        )
    }
}

/**
 * Reusable looping animated stick-figure runner matching [LaunchIntroOverlay],
 * used on the 3D Flyover preparing screen so loading feels unmistakably FreeStride.
 */
@Composable
fun AnimatedStickRunner(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
    val phaseValue = if (reducedMotion) {
        0.9f
    } else {
        val transition = rememberInfiniteTransition(label = "stick_runner")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI.toFloat()),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 540, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "stick_runner_phase"
        ).value
    }
    Canvas(modifier = modifier) {
        val phase = phaseValue
        val pose = runningPose(phase)
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val unit = size.minDimension * 0.42f
        val strokeWidth = size.minDimension * 0.055f

        fun pt(o: Offset): Offset = Offset(center.x + o.x * unit, center.y + o.y * unit)

        val dashFrac = (phase / (2f * PI.toFloat()))
        val dashX = dashFrac * 0.14f
        drawLine(
            color = BrandVoltLime.copy(alpha = 0.72f),
            start = pt(Offset(-0.88f - dashX, -0.06f)),
            end = pt(Offset(-0.56f - dashX, -0.06f)),
            strokeWidth = strokeWidth * 0.5f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = 0.40f),
            start = pt(Offset(-0.78f - dashX * 0.7f, 0.18f)),
            end = pt(Offset(-0.52f - dashX * 0.7f, 0.18f)),
            strokeWidth = strokeWidth * 0.4f,
            cap = StrokeCap.Round
        )

        drawStickFigure(pose, strokeWidth, ::pt)
    }
}

private fun DrawScope.drawStickFigure(
    pose: StickPose,
    strokeWidth: Float,
    pt: (Offset) -> Offset
) {
    // Torso
    drawLine(Color.White, pt(pose.neck), pt(pose.hip), strokeWidth = strokeWidth, cap = StrokeCap.Round)
    // Back arm & leg
    drawLine(Color.White.copy(alpha = 0.72f), pt(pose.neck), pt(pose.rElbow), strokeWidth = strokeWidth * 0.82f, cap = StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.72f), pt(pose.rElbow), pt(pose.rHand), strokeWidth = strokeWidth * 0.76f, cap = StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.72f), pt(pose.hip), pt(pose.rKnee), strokeWidth = strokeWidth * 0.86f, cap = StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.72f), pt(pose.rKnee), pt(pose.rFoot), strokeWidth = strokeWidth * 0.80f, cap = StrokeCap.Round)
    // Front arm & leg
    drawLine(Color.White, pt(pose.neck), pt(pose.lElbow), strokeWidth = strokeWidth * 0.88f, cap = StrokeCap.Round)
    drawLine(Color.White, pt(pose.lElbow), pt(pose.lHand), strokeWidth = strokeWidth * 0.82f, cap = StrokeCap.Round)
    drawLine(Color.White, pt(pose.hip), pt(pose.lKnee), strokeWidth = strokeWidth * 0.92f, cap = StrokeCap.Round)
    drawLine(Color.White, pt(pose.lKnee), pt(pose.lFoot), strokeWidth = strokeWidth * 0.86f, cap = StrokeCap.Round)
    // Volt-lime kinetic head dot (ties straight into the Kinetic F-Wing logo GPS dot)
    drawCircle(
        color = BrandVoltLime,
        radius = strokeWidth * 1.45f,
        center = pt(pose.head)
    )
}
