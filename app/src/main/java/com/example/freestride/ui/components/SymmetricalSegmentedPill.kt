package com.example.freestride.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Horizontally scrollable sport/option chip bar with a smooth spring-sliding active pill
 * behind the selected option and a subtle haptic tick on selection.
 */
@Composable
fun <T> ScrollableSymmetricalChipRow(
    options: List<SegmentedOption<T>>,
    selectedValue: T,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 0.dp),
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    selectedContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val pillShape = RoundedCornerShape(percent = 50)
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val layoutDir = LocalLayoutDirection.current
    val haptics = LocalHapticFeedback.current
    val chipBounds = remember(options.size) { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val selectedIdx = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val activeBounds = chipBounds[selectedIdx]

    val slideSpec = spring<Dp>(dampingRatio = 0.78f, stiffness = 420f)
    val targetLeftDp = with(density) { (activeBounds?.first ?: 0f).toDp() }
    val targetWidthDp = with(density) { (activeBounds?.second ?: 0f).toDp() }
    val animatedLeft by animateDpAsState(targetValue = targetLeftDp, animationSpec = slideSpec, label = "chip_slide_x")
    val animatedWidth by animateDpAsState(targetValue = targetWidthDp, animationSpec = slideSpec, label = "chip_slide_w")

    LaunchedEffect(selectedIdx, activeBounds) {
        if (activeBounds != null) {
            val (leftPx, widthPx) = activeBounds
            val centerScroll = (leftPx + widthPx * 0.5f - 280f).roundToInt().coerceAtLeast(0)
            scrollState.animateScrollTo(centerScroll.coerceAtMost(scrollState.maxValue))
        }
    }

    val startPad = contentPadding.calculateStartPadding(layoutDir)
    val endPad = contentPadding.calculateEndPadding(layoutDir)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(start = startPad, end = endPad)
    ) {
        // Spring-sliding active pill behind the chips
        if (activeBounds != null && activeBounds.second > 0f) {
            Box(
                modifier = Modifier
                    .absoluteOffset { IntOffset(animatedLeft.roundToPx(), 0) }
                    .width(animatedWidth)
                    .height(44.dp)
                    .clip(pillShape)
                    .background(selectedColor)
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = option.value == selectedValue
                val bgColor by animateColorAsState(
                    targetValue = when {
                        isSelected && activeBounds == null -> selectedColor
                        isSelected -> Color.Transparent
                        else -> trackColor
                    },
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
                    label = "chip_bg"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) selectedContentColor else unselectedContentColor,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
                    label = "chip_fg"
                )

                Surface(
                    shape = pillShape,
                    color = bgColor,
                    contentColor = fgColor,
                    modifier = Modifier
                        .height(44.dp)
                        .onGloballyPositioned { coords ->
                            chipBounds[index] = coords.positionInParent().x to coords.size.width.toFloat()
                        }
                        .clip(pillShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (option.value != selectedValue) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOptionSelected(option.value)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (option.icon != null) {
                            Icon(
                                imageVector = option.icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

data class SegmentedOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> SymmetricalSegmentedPill(
    options: List<SegmentedOption<T>>,
    selectedValue: T,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    selectedContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    height: Dp = 48.dp,
    shadowElevation: Dp = 0.dp
) {
    val pillShape = RoundedCornerShape(percent = 50)
    val motionSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val haptics = LocalHapticFeedback.current
    val selectedIdx = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        shape = pillShape,
        color = trackColor,
        shadowElevation = shadowElevation
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
        ) {
            val count = options.size.coerceAtLeast(1)
            val slotWidth = maxWidth / count
            // Modifier.offset(x) already mirrors Start→End in RTL layouts
            val targetOffset = slotWidth * selectedIdx
            val animatedOffset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                label = "segmented_slide_x"
            )

            // Smooth spring-sliding active pill inside the symmetrical track
            Box(
                modifier = Modifier
                    .offset(x = animatedOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .clip(pillShape)
                    .background(selectedColor)
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEach { option ->
                    val isSelected = option.value == selectedValue
                    val fgColor by animateColorAsState(
                        targetValue = if (isSelected) selectedContentColor else unselectedContentColor,
                        animationSpec = motionSpec,
                        label = "pill_fg"
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(pillShape)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = {
                                    if (option.value != selectedValue) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOptionSelected(option.value)
                                    }
                                }
                            )
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (option.icon != null) {
                                Icon(
                                    imageVector = option.icon,
                                    contentDescription = null,
                                    tint = fgColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = fgColor,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 10.sp,
                                    maxFontSize = MaterialTheme.typography.labelLarge.fontSize
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
