package com.example.freestride.ui.navigation

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import com.example.freestride.ui.theme.LocalAccent
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassBackdropCache
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalFloatingNavBottomPadding
import com.example.freestride.ui.theme.LocalGlassRenderMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

internal const val TAB_PILL_TAG = "tab_pill"
private const val PAGE_PARALLAX = 1f / 8f
private const val PILL_STRETCH = 0.4f // times at most 0.5, so the pill peaks at 1.2x mid-way
private const val SWIPE_THRESHOLD = 0.35f // the default half screen feels stiff when pages barely move
private const val ICON_BOUNCE_SCALE = 1.15f

// Ends within a pixel, so the glass and map go back to full refresh as soon as the page looks settled
private val TabTapSpring = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow, visibilityThreshold = 1f)

/** A tapped tab change under way: every page moves from its look at the tap straight to its look at [to]. */
internal class TabJump(
    val to: Int,
    val start: Float,
    val startAlphas: FloatArray,
    val startSlides: FloatArray,
    val startStretch: Float
) {
    fun progress(position: Float): Float =
        if (start == to.toFloat()) 1f else ((position - start) / (to - start)).coerceIn(0f, 1f)
}

/** Opacity of [page] while the pager is at [position] (1.5 is halfway between tabs 1 and 2). */
internal fun tabAlpha(page: Int, position: Float, jump: TabJump?): Float =
    if (jump == null) {
        (1f - abs(page - position)).coerceAtLeast(0f)
    } else {
        lerp(jump.startAlphas[page], if (page == jump.to) 1f else 0f, jump.progress(position))
    }

/** Parallax of [page]: 0 when centred, 1 fully towards the end side, -1 fully towards the start side. */
internal fun tabSlide(page: Int, position: Float, jump: TabJump?): Float =
    if (jump == null) {
        (page - position).coerceIn(-1f, 1f)
    } else {
        lerp(jump.startSlides[page], if (page == jump.to) 0f else -sign(jump.to - jump.start), jump.progress(position))
    }

/** 0 at rest, 0.5 halfway between two tabs. A tap that skips tabs still swells only once. */
internal fun tabStretch(position: Float, jump: TabJump?): Float {
    if (jump == null) return abs(position - position.roundToInt())
    val progress = jump.progress(position)
    return maxOf(minOf(progress, 1f - progress), jump.startStretch * (1f - progress))
}

/** The one source for page, pill and selected tab, so they cannot disagree. */
@Stable
internal class MainTabsState(val pagerState: PagerState) {
    private var jump by mutableStateOf<TabJump?>(null)

    val position: Float get() = pagerState.currentPage + pagerState.currentPageOffsetFraction
    val selectedTab: Int get() = jump?.to ?: pagerState.currentPage

    /** A tap that skips tabs shows two tabs that are not neighbours, which a finger could not continue. */
    val isSkipping: Boolean get() = jump?.let { abs(it.to - it.start) > 1f } ?: false

    fun alpha(page: Int): Float = tabAlpha(page, position, jump)
    fun slide(page: Int): Float = tabSlide(page, position, jump)
    val stretch: Float get() = tabStretch(position, jump)

    suspend fun select(tab: Int, animated: Boolean = true) {
        if (position == tab.toFloat() && !pagerState.isScrollInProgress) return
        if (!animated || !ValueAnimator.areAnimatorsEnabled()) {
            pagerState.scrollToPage(tab)
            return
        }
        val direction = sign(tab - position)
        val mine = TabJump(
            to = tab,
            start = position,
            startAlphas = FloatArray(pagerState.pageCount) { alpha(it) },
            startSlides = FloatArray(pagerState.pageCount) { if (it == tab && alpha(it) == 0f) direction else slide(it) },
            startStretch = stretch
        )
        jump = mine
        try {
            // animateScrollToPage teleports over 3 or more pages, which would break the pill's glide
            pagerState.scroll(MutatePriority.UserInput) {
                val distance = (tab - position) * pagerState.layoutInfo.run { pageSize + pageSpacing }
                var travelled = 0f
                animate(0f, distance, animationSpec = TabTapSpring) { value, _ ->
                    travelled += scrollBy(value - travelled)
                }
            }
            if (position != tab.toFloat()) pagerState.scrollToPage(tab)
        } finally {
            // A newer tap has already put its own jump here
            if (jump === mine) jump = null
        }
    }
}

@Composable
internal fun rememberMainTabsState(): MainTabsState {
    val pagerState = rememberPagerState { bottomNavItems.size }
    return remember(pagerState) { MainTabsState(pagerState) }
}

/** The four tabs in a swipeable pager, with the bar that suits the current appearance. */
@Composable
internal fun MainTabs(
    tabs: MainTabsState,
    onTabSelected: (Int) -> Unit,
    page: @Composable (Int) -> Unit
) {
    BackHandler(enabled = tabs.selectedTab != 0) { onTabSelected(0) }

    // Rotation or a detail screen can interrupt a swipe; never come back stuck between two tabs
    LaunchedEffect(tabs) {
        if (tabs.pagerState.currentPageOffsetFraction != 0f) tabs.pagerState.scrollToPage(tabs.pagerState.currentPage)
    }

    // Throttle software glass captures while pages move, for as long as the finger stays down
    LaunchedEffect(tabs) {
        snapshotFlow { tabs.pagerState.isScrollInProgress }.collectLatest { moving ->
            if (!moving) return@collectLatest
            var token = 0L
            try {
                while (true) {
                    token = LiquidGlassBackdropCache.notifyNavigationTransition(480L)
                    delay(400L)
                }
            } finally {
                LiquidGlassBackdropCache.onTransitionSettled(token)
            }
        }
    }

    if (LocalGlassRenderMode.current == GlassRenderMode.STANDARD_SOLID) {
        Scaffold(
            bottomBar = { StandardBottomBar(tabs, onTabSelected) },
            // Each tab handles the status bar itself, so Record's map can reach the top edge
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.statusBars)
        ) { innerPadding ->
            CompositionLocalProvider(LocalFloatingNavBottomPadding provides 0.dp) {
                TabPager(tabs, Modifier.padding(innerPadding), page)
            }
        }
    } else {
        // Real-time optical Liquid Glass capsule navigation floating over edge-to-edge content
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalFloatingNavBottomPadding provides 96.dp) {
                TabPager(tabs, Modifier, page)
            }
            FloatingLiquidGlassBottomBar(
                tabs = tabs,
                onTabSelected = onTabSelected,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            )
        }
    }
}

/** Stops a horizontal row that reached its end from handing the rest of the drag to the tab pager. */
private object KeepHorizontalScrollInPage : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = Offset(available.x, 0f)
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = Velocity(available.x, 0f)
}

@Composable
private fun TabPager(tabs: MainTabsState, modifier: Modifier, page: @Composable (Int) -> Unit) {
    // Building a tab takes long enough to freeze a swipe into it, so build them ahead, one at a time, while idle.
    // The wait lets the launch intro finish first; it dropped most of its frames otherwise
    var builtTabs by remember { mutableIntStateOf(0) }
    LaunchedEffect(tabs) {
        delay(4_000L)
        while (builtTabs < bottomNavItems.size) {
            snapshotFlow { tabs.pagerState.isScrollInProgress }.first { !it }
            builtTabs++
            delay(500L)
        }
    }

    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    HorizontalPager(
        state = tabs.pagerState,
        modifier = modifier.fillMaxSize(),
        // Every tab stays composed, so Record's map is never torn down by a tab switch
        beyondViewportPageCount = bottomNavItems.lastIndex,
        flingBehavior = PagerDefaults.flingBehavior(tabs.pagerState, snapPositionalThreshold = SWIPE_THRESHOLD),
        userScrollEnabled = !tabs.isSkipping,
        key = { bottomNavItems[it].screen.route }
    ) { index ->
        val visible by remember(tabs, index) { derivedStateOf { tabs.alpha(index) > 0f } }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent { if (visible) drawContent() }
                .graphicsLayer {
                    val pageAlpha = tabs.alpha(index)
                    alpha = pageAlpha
                    // Cancels the pager's full-width travel and keeps a small parallax. Hidden pages stay
                    // where the pager put them: off screen, out of reach of touches
                    if (pageAlpha > 0f) {
                        translationX = towardsEnd * size.width *
                            (tabs.slide(index) * PAGE_PARALLAX - (index - tabs.position))
                    }
                }
                .nestedScroll(KeepHorizontalScrollInPage)
        ) {
            var visited by remember { mutableStateOf(false) }
            if (visible) visited = true
            if (visited || index < builtTabs) TabPage(visible) { page(index) }
        }
    }
}

/** Keeps a hidden tab alive but idle: no state collection, map, preview GPS or glass captures. */
@Composable
private fun TabPage(visible: Boolean, content: @Composable () -> Unit) {
    val glassMode = LocalGlassRenderMode.current
    val focusManager = LocalFocusManager.current
    LaunchedEffect(visible) {
        // A focused field would keep the keyboard open over the next tab
        if (!visible) focusManager.clearFocus()
    }
    CompositionLocalProvider(
        LocalLifecycleOwner provides rememberLifecycleOwner(
            maxLifecycle = if (visible) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
        ),
        LocalGlassRenderMode provides if (visible || glassMode == GlassRenderMode.STANDARD_SOLID) {
            glassMode
        } else {
            GlassRenderMode.FROSTED_FALLBACK
        },
        content = content
    )
}

@Composable
private fun StandardBottomBar(tabs: MainTabsState, onTabSelected: (Int) -> Unit) {
    val selectedTab = tabs.selectedTab
    NavigationBar {
        bottomNavItems.forEachIndexed { index, item ->
            val selected = index == selectedTab
            NavigationBarItem(
                selected = selected,
                onClick = { onTabSelected(index) },
                icon = {
                    Icon(
                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                        contentDescription = null,
                        modifier = Modifier.bounceWhenSelected(selected)
                    )
                },
                label = { Text(stringResource(item.labelRes)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingLiquidGlassBottomBar(
    tabs: MainTabsState,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedTab = tabs.selectedTab
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptics = LocalHapticFeedback.current
    val capsuleShape = RoundedCornerShape(percent = 50)
    val indicatorColor = if (isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer
    val activeContentColor = if (isDark) LocalAccent.current.vivid else MaterialTheme.colorScheme.onPrimaryContainer
    val inactiveContentColor = if (isDark) Color.White.copy(alpha = 0.72f) else BrandObsidian.copy(alpha = 0.68f)
    val isMoving by remember(tabs) { derivedStateOf { tabs.stretch > 0.02f } }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
    ) {
        val tabWidth = (maxWidth - 10.dp).coerceAtLeast(1.dp) / bottomNavItems.size

        LiquidGlassSurface(
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 33.dp,
            blurRadius = 2.dp,
            refractionHeight = 22.dp,
            refractionStrength = 24.dp,
            depthEffect = false,
            isMoving = isMoving
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                // Follows the pager 1:1; the position is read only in layout and draw. offset {} mirrors in RTL
                Box(
                    modifier = Modifier
                        .offset { IntOffset((tabs.position * tabWidth.toPx()).roundToInt(), 0) }
                        .width(tabWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val stretch = if (ValueAnimator.areAnimatorsEnabled()) tabs.stretch else 0f
                            scaleX = 1f + stretch * PILL_STRETCH
                            scaleY = 1f - stretch * 0.08f
                        }
                        .clip(capsuleShape)
                        .background(indicatorColor)
                        .testTag(TAB_PILL_TAG)
                )

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    bottomNavItems.forEachIndexed { index, item ->
                        val selected = index == selectedTab
                        val tint by animateColorAsState(
                            targetValue = if (selected) activeContentColor else inactiveContentColor,
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "glass_tab_tint"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(capsuleShape)
                                .selectable(
                                    selected = selected,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = {
                                        if (!selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTabSelected(index)
                                    }
                                ),
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier
                                    .size(22.dp)
                                    .bounceWhenSelected(selected)
                            )
                            Text(
                                text = stringResource(item.labelRes),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                // Small accent text would vanish over a bright map; the icon carries the accent
                                color = if (selected && isDark) Color.White else tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One 1 → 1.15 → 1 bounce each time [selected] turns true; none on first show or with animations off. */
@Composable
private fun Modifier.bounceWhenSelected(selected: Boolean): Modifier {
    val scale = remember { Animatable(1f) }
    val wasSelected = remember { booleanArrayOf(selected) }
    LaunchedEffect(selected) {
        val bounce = selected && !wasSelected[0] && ValueAnimator.areAnimatorsEnabled()
        wasSelected[0] = selected
        if (bounce) scale.animateTo(ICON_BOUNCE_SCALE, tween(durationMillis = 110))
        scale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 500f))
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
