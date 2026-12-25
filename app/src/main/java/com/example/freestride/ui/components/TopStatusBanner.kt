package com.example.freestride.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.freestride.R
import com.example.freestride.ui.theme.LocalAccent
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalGlassRenderMode
import kotlinx.coroutines.delay

private val BannerErrorRed = Color(0xFFFF5252)

private fun inferIsError(message: String): Boolean {
    val lower = message.lowercase()
    return listOf(
        "failed", "error", "denied", "cancelled", "canceled", "not configured",
        "cannot", "unavailable", "google cloud", "invalid", "couldn't", "could not",
        "isn't fully configured", "requires a web"
    ).any { lower.contains(it) }
}

/**
 * Top-anchored compact status / error pill that never hides behind the floating bottom nav bar.
 * Automatically adapts to both `LIQUID_GLASS` (refractive glass pill with colored rim) and
 * `STANDARD` (Material 3 Expressive pill with matching accent stroke).
 */
@Composable
fun TopStatusBannerHost(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean? = null,
    topExtraPadding: Dp = 12.dp,
    autoDismissMillis: Long = 3800L
) {
    var cachedMessage by remember { mutableStateOf(message) }

    LaunchedEffect(message) {
        if (message != null) {
            cachedMessage = message
            delay(autoDismissMillis)
            onDismiss()
        }
    }

    val displayed = cachedMessage
    val resolvedIsError = isError ?: (displayed?.let(::inferIsError) == true)
    val accent = if (resolvedIsError) BannerErrorRed else LocalAccent.current.vivid
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val useGlass = LocalGlassRenderMode.current != GlassRenderMode.STANDARD_SOLID

    AnimatedVisibility(
        visible = message != null && displayed != null,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f)
        ) { -it - 32 } + fadeIn(tween(220)),
        exit = slideOutVertically(tween(220)) { -it - 32 } + fadeOut(tween(180)),
        modifier = modifier
            .statusBarsPadding()
            .padding(top = topExtraPadding, start = 16.dp, end = 16.dp)
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .zIndex(50f)
    ) {
        val contentRow: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (resolvedIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = if (!isDark && !resolvedIsError) LocalAccent.current.onLight else accent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = displayed.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDark) Color.White else BrandObsidian,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_dismiss),
                    tint = (if (isDark) Color.White else BrandObsidian).copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (useGlass) {
            LiquidGlassSurface(
                cornerRadius = 24.dp,
                blurRadius = 1.8.dp,
                refractionHeight = 14.dp,
                refractionStrength = 18.dp,
                surfaceTint = if (isDark) BrandObsidian.copy(alpha = 0.68f) else Color.White.copy(alpha = 0.80f),
                rimColor = accent,
                rimWidth = 1.4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                contentRow()
            }
        } else {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = if (isDark) BrandObsidian else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.2.dp, accent),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                contentRow()
            }
        }
    }
}
