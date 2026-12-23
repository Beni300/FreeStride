package com.example.freestride.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.freestride.AppContainer
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.detail.ActivityDetailScreen
import com.example.freestride.ui.detail.ActivityDetailViewModel
import com.example.freestride.ui.feed.FeedScreen
import com.example.freestride.ui.feed.FeedViewModel
import com.example.freestride.ui.flyover.FlyoverScreen
import com.example.freestride.ui.flyover.FlyoverViewModel
import com.example.freestride.ui.onboarding.OnboardingScreen
import com.example.freestride.ui.onboarding.OnboardingViewModel
import com.example.freestride.ui.profile.ProfileScreen
import com.example.freestride.ui.profile.ProfileViewModel
import com.example.freestride.ui.record.RecordScreen
import com.example.freestride.ui.record.RecordViewModel
import com.example.freestride.ui.stats.StatsScreen
import com.example.freestride.ui.stats.StatsViewModel
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.BrandVoltLime
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassBackdropCache
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalFloatingNavBottomPadding
import com.example.freestride.ui.theme.LocalGlassRenderMode
import kotlinx.coroutines.delay

private inline fun <reified T : ViewModel> simpleFactory(
    crossinline creator: () -> T
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FreeStrideNavHost(
    appContainer: AppContainer,
    showOnboarding: Boolean,
    quickStartSport: SportType? = null,
    onQuickStartHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showBottomBar = bottomNavItems.any { item ->
        currentDestination?.hierarchy?.any { it.route == item.screen.route } == true
    }

    val startRoute = if (showOnboarding) Screen.Onboarding.route else Screen.Feed.route

    LaunchedEffect(quickStartSport) {
        if (quickStartSport != null) {
            appContainer.trackingStateHolder.update { it.copy(sportType = quickStartSport) }
            navController.navigate(Screen.Record.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
            onQuickStartHandled()
        }
    }

    val glassMode = LocalGlassRenderMode.current
    val selectedIndex = bottomNavItems.indexOfFirst { item ->
        currentDestination?.hierarchy?.any { it.route == item.screen.route } == true
    }.coerceAtLeast(0)

    if (glassMode == GlassRenderMode.STANDARD_SOLID) {
        Scaffold(
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar {
                        bottomNavItems.forEach { item ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == item.screen.route
                            } == true
                            val label = stringResource(item.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(item.screen.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            CompositionLocalProvider(LocalFloatingNavBottomPadding provides 0.dp) {
                FreeStrideNavGraph(
                    navController = navController,
                    appContainer = appContainer,
                    startRoute = startRoute,
                    isFloatingGlassMode = false,
                    modifier = if (showBottomBar) Modifier.padding(innerPadding) else Modifier
                )
            }
        }
    } else {
        // Real-time optical Liquid Glass capsule navigation floating over edge-to-edge content
        Box(modifier = Modifier.fillMaxSize()) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxSize()
            ) {
                CompositionLocalProvider(
                    LocalFloatingNavBottomPadding provides if (showBottomBar) 96.dp else 0.dp
                ) {
                    FreeStrideNavGraph(
                        navController = navController,
                        appContainer = appContainer,
                        startRoute = startRoute,
                        isFloatingGlassMode = true,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (showBottomBar) {
                FloatingLiquidGlassBottomBar(
                    selectedIndex = selectedIndex,
                    onTabSelected = { index ->
                        val item = bottomNavItems[index]
                        navController.navigate(item.screen.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingLiquidGlassBottomBar(
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptics = LocalHapticFeedback.current
    val capsuleShape = RoundedCornerShape(percent = 50)
    val surfaceTint = if (isDark) BrandObsidian.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.22f)
    val indicatorColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
    val activeContentColor = if (isDark) BrandVoltLime else MaterialTheme.colorScheme.primary
    val inactiveContentColor = if (isDark) Color.White.copy(alpha = 0.72f) else BrandObsidian.copy(alpha = 0.68f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
    ) {
        val tabCount = bottomNavItems.size
        val innerMaxWidth = (maxWidth - 10.dp).coerceAtLeast(1.dp)
        val tabWidth = innerMaxWidth / tabCount
        // Modifier.offset(x) already mirrors Start→End in RTL layouts
        val targetOffset = tabWidth * selectedIndex
        val animatedOffset by animateDpAsState(
            targetValue = targetOffset,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 350f),
            label = "glass_tab_indicator"
        )
        val glideProgress = (abs(animatedOffset.value - targetOffset.value) / tabWidth.value.coerceAtLeast(1f))
            .coerceIn(0f, 1f)

        LiquidGlassSurface(
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 33.dp,
            blurRadius = 2.dp,
            refractionHeight = 22.dp,
            refractionStrength = 24.dp,
            depthEffect = false,
            isMoving = glideProgress > 0.02f,
            surfaceTint = surfaceTint
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                // Smooth gliding capsule highlight with subtle mid-flight horizontal stretch
                Box(
                    modifier = Modifier
                        .offset(x = animatedOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = 1f + glideProgress * 0.14f
                            scaleY = 1f - glideProgress * 0.04f
                        }
                        .clip(capsuleShape)
                        .background(indicatorColor)
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    bottomNavItems.forEachIndexed { index, item ->
                        val selected = index == selectedIndex
                        val label = stringResource(item.labelRes)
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
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = {
                                        if (index != selectedIndex) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onTabSelected(index)
                                        }
                                    }
                                ),
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = label,
                                tint = tint,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = tint,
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

private val SmoothDecelEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

private fun tabIndexForRoute(route: String?): Int =
    bottomNavItems.indexOfFirst { it.screen.route == route }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FreeStrideNavGraph(
    navController: NavHostController,
    appContainer: AppContainer,
    startRoute: String,
    isFloatingGlassMode: Boolean,
    modifier: Modifier = Modifier
) {
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dirSign = if (isLtr) 1 else -1
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route

    // Throttle software LiquidGlass backdrop captures while navigating so slide/fade runs at 60/120fps
    LaunchedEffect(currentRoute) {
        if (currentRoute != null) {
            val token = LiquidGlassBackdropCache.notifyNavigationTransition(480L)
            delay(500L)
            LiquidGlassBackdropCache.onTransitionSettled(token)
        }
    }

    val contentStatusBarMod = if (isFloatingGlassMode) {
        Modifier.windowInsetsPadding(WindowInsets.statusBars)
    } else {
        Modifier
    }

    val tabEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> androidx.compose.animation.EnterTransition = {
        val fromIdx = tabIndexForRoute(initialState.destination.route)
        val toIdx = tabIndexForRoute(targetState.destination.route)
        if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
            val slideDir = if (toIdx > fromIdx) dirSign else -dirSign
            slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 280f)
            ) { fullWidth ->
                (fullWidth * 0.14f).toInt() * slideDir
            } + slideInVertically(
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 280f)
            ) { 42 } + scaleIn(
                initialScale = 0.95f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 280f)
            ) + fadeIn(animationSpec = tween(durationMillis = 160))
        } else {
            fadeIn(animationSpec = tween(durationMillis = 160))
        }
    }

    val tabExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> androidx.compose.animation.ExitTransition = {
        val fromIdx = tabIndexForRoute(initialState.destination.route)
        val toIdx = tabIndexForRoute(targetState.destination.route)
        if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
            val slideDir = if (toIdx > fromIdx) dirSign else -dirSign
            slideOutHorizontally(
                animationSpec = tween(durationMillis = 240)
            ) { fullWidth ->
                -(fullWidth * 0.06f).toInt() * slideDir
            } + scaleOut(
                targetScale = 0.96f,
                animationSpec = tween(durationMillis = 240)
            ) + fadeOut(animationSpec = tween(durationMillis = 150))
        } else {
            scaleOut(
                targetScale = 0.96f,
                animationSpec = tween(durationMillis = 200)
            ) + fadeOut(animationSpec = tween(durationMillis = 150))
        }
    }

    val detailEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> androidx.compose.animation.EnterTransition = {
        slideInVertically(
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 300f)
        ) { fullHeight -> (fullHeight * 0.18f).toInt() } +
            fadeIn(animationSpec = tween(durationMillis = 180))
    }

    val detailExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> androidx.compose.animation.ExitTransition = {
        scaleOut(
            targetScale = 0.94f,
            animationSpec = tween(durationMillis = 320, easing = SmoothDecelEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 200))
    }

    val detailPopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> androidx.compose.animation.EnterTransition = {
        scaleIn(
            initialScale = 0.94f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 320f)
        ) + fadeIn(animationSpec = tween(durationMillis = 180))
    }

    val detailPopExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> androidx.compose.animation.ExitTransition = {
        slideOutVertically(
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 320f)
        ) { fullHeight -> (fullHeight * 0.20f).toInt() } +
            fadeOut(animationSpec = tween(durationMillis = 180))
    }

    NavHost(
        navController = navController,
        startDestination = startRoute,
        modifier = modifier,
        enterTransition = { fadeIn(animationSpec = tween(360, easing = SmoothDecelEasing)) },
        exitTransition = { fadeOut(animationSpec = tween(300, easing = SmoothDecelEasing)) }
    ) {
        composable(Screen.Onboarding.route) {
            val vm: OnboardingViewModel = viewModel(
                factory = simpleFactory {
                    OnboardingViewModel(
                        userPreferencesRepository = appContainer.userPreferencesRepository,
                        trackingStateHolder = appContainer.trackingStateHolder
                    )
                }
            )
            OnboardingScreen(
                viewModel = vm,
                onFinished = {
                    navController.navigate(Screen.Feed.route) {
                        popUpTo(Screen.Onboarding.route) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(
            route = Screen.Feed.route,
            enterTransition = tabEnter,
            exitTransition = tabExit,
            popEnterTransition = tabEnter,
            popExitTransition = tabExit
        ) {
            val vm: FeedViewModel = viewModel(
                factory = simpleFactory {
                    FeedViewModel(
                        activityRepository = appContainer.activityRepository,
                        userPreferencesRepository = appContainer.userPreferencesRepository
                    )
                }
            )
            FeedScreen(
                viewModel = vm,
                onActivityClick = { id ->
                    navController.navigate(Screen.ActivityDetail.createRoute(id, justSaved = false))
                },
                onStartRecordingClick = {
                    navController.navigate(Screen.Record.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                modifier = contentStatusBarMod
            )
        }

        composable(
            route = Screen.Record.route,
            enterTransition = tabEnter,
            exitTransition = tabExit,
            popEnterTransition = tabEnter,
            popExitTransition = tabExit
        ) {
            val vm: RecordViewModel = viewModel(
                factory = simpleFactory {
                    RecordViewModel(
                        activityRepository = appContainer.activityRepository,
                        userPreferencesRepository = appContainer.userPreferencesRepository,
                        trackingStateHolder = appContainer.trackingStateHolder,
                        gearDao = appContainer.database.gearDao()
                    )
                }
            )
            RecordScreen(
                viewModel = vm,
                onWorkoutSaved = { savedId ->
                    navController.navigate(Screen.ActivityDetail.createRoute(savedId, justSaved = true))
                }
            )
        }

        composable(
            route = Screen.Stats.route,
            enterTransition = tabEnter,
            exitTransition = tabExit,
            popEnterTransition = tabEnter,
            popExitTransition = tabExit
        ) {
            val vm: StatsViewModel = viewModel(
                factory = simpleFactory {
                    StatsViewModel(
                        activityRepository = appContainer.activityRepository,
                        userPreferencesRepository = appContainer.userPreferencesRepository
                    )
                }
            )
            StatsScreen(
                viewModel = vm,
                modifier = contentStatusBarMod
            )
        }

        composable(
            route = Screen.Profile.route,
            enterTransition = tabEnter,
            exitTransition = tabExit,
            popEnterTransition = tabEnter,
            popExitTransition = tabExit
        ) {
            val vm: ProfileViewModel = viewModel(
                factory = simpleFactory {
                    ProfileViewModel(
                        activityRepository = appContainer.activityRepository,
                        userPreferencesRepository = appContainer.userPreferencesRepository,
                        database = appContainer.database
                    )
                }
            )
            ProfileScreen(
                viewModel = vm,
                modifier = contentStatusBarMod
            )
        }

        composable(
            route = Screen.ActivityDetail.route,
            arguments = listOf(
                navArgument(Screen.ActivityDetail.ARG_ACTIVITY_ID) {
                    type = NavType.LongType
                },
                navArgument(Screen.ActivityDetail.ARG_JUST_SAVED) {
                    type = NavType.BoolType
                    defaultValue = false
                }
            ),
            enterTransition = detailEnter,
            exitTransition = detailExit,
            popEnterTransition = detailPopEnter,
            popExitTransition = detailPopExit
        ) { entry ->
            val activityId = entry.arguments?.getLong(Screen.ActivityDetail.ARG_ACTIVITY_ID) ?: 0L
            val justSaved = entry.arguments?.getBoolean(Screen.ActivityDetail.ARG_JUST_SAVED) ?: false
            val vm: ActivityDetailViewModel = viewModel(
                factory = simpleFactory {
                    ActivityDetailViewModel(
                        activityId = activityId,
                        activityRepository = appContainer.activityRepository,
                        userPreferencesRepository = appContainer.userPreferencesRepository,
                        gearDao = appContainer.database.gearDao(),
                        privacyZoneDao = appContainer.database.privacyZoneDao()
                    )
                }
            )
            ActivityDetailScreen(
                viewModel = vm,
                justSaved = justSaved,
                onBack = { navController.popBackStack() },
                onDoneToFeed = {
                    navController.navigate(Screen.Feed.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
                onOpenFlyover = { id ->
                    navController.navigate(Screen.Flyover.createRoute(id))
                }
            )
        }

        composable(
            route = Screen.Flyover.route,
            arguments = listOf(
                navArgument(Screen.Flyover.ARG_ACTIVITY_ID) {
                    type = NavType.LongType
                }
            ),
            enterTransition = detailEnter,
            exitTransition = detailExit,
            popEnterTransition = detailPopEnter,
            popExitTransition = detailPopExit
        ) { entry ->
            val activityId = entry.arguments?.getLong(Screen.Flyover.ARG_ACTIVITY_ID) ?: 0L
            val vm: FlyoverViewModel = viewModel(
                factory = simpleFactory {
                    FlyoverViewModel(
                        activityId = activityId,
                        activityRepository = appContainer.activityRepository,
                        userPreferencesRepository = appContainer.userPreferencesRepository
                    )
                }
            )
            FlyoverScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
