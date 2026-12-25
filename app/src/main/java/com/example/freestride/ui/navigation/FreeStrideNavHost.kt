package com.example.freestride.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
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
import com.example.freestride.ui.planner.RoutePlannerScreen
import com.example.freestride.ui.planner.RoutePlannerViewModel
import com.example.freestride.ui.profile.ProfileScreen
import com.example.freestride.ui.profile.ProfileViewModel
import com.example.freestride.ui.record.RecordScreen
import com.example.freestride.ui.record.RecordViewModel
import com.example.freestride.ui.stats.StatsScreen
import com.example.freestride.ui.stats.StatsViewModel
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassBackdropCache
import com.example.freestride.ui.theme.LocalGlassRenderMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private inline fun <reified T : ViewModel> simpleFactory(
    crossinline creator: () -> T
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
}

@Composable
fun FreeStrideNavHost(
    appContainer: AppContainer,
    showOnboarding: Boolean,
    quickStartSport: SportType? = null,
    onQuickStartHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    val tabs = rememberMainTabsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(quickStartSport) {
        if (quickStartSport != null) {
            appContainer.trackingStateHolder.update { it.copy(sportType = quickStartSport) }
            val tabsShowing = navController.currentDestination?.route == Screen.Main.route
            if (!tabsShowing) {
                navController.navigate(Screen.Main.route) {
                    popUpTo(Screen.Main.route)
                    launchSingleTop = true
                }
            }
            scope.launch { tabs.select(tabIndexOf(Screen.Record), animated = tabsShowing) }
            onQuickStartHandled()
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        FreeStrideNavGraph(
            navController = navController,
            tabs = tabs,
            onTabSelected = { tab -> scope.launch { tabs.select(tab) } },
            onDoneToFeed = {
                scope.launch { tabs.select(tabIndexOf(Screen.Feed), animated = false) }
                navController.popBackStack(Screen.Main.route, inclusive = false)
            },
            appContainer = appContainer,
            startRoute = if (showOnboarding) Screen.Onboarding.route else Screen.Main.route
        )
    }
}

private val SmoothDecelEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

@Composable
private fun FreeStrideNavGraph(
    navController: NavHostController,
    tabs: MainTabsState,
    onTabSelected: (Int) -> Unit,
    onDoneToFeed: () -> Unit,
    appContainer: AppContainer,
    startRoute: String
) {
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route

    // Throttle software LiquidGlass backdrop captures while navigating so detail transitions run at 60/120fps
    LaunchedEffect(currentRoute) {
        if (currentRoute != null) {
            val token = LiquidGlassBackdropCache.notifyNavigationTransition(480L)
            delay(500L)
            LiquidGlassBackdropCache.onTransitionSettled(token)
        }
    }

    val contentStatusBarMod = if (LocalGlassRenderMode.current != GlassRenderMode.STANDARD_SOLID) {
        Modifier.windowInsetsPadding(WindowInsets.statusBars)
    } else {
        Modifier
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
                    navController.navigate(Screen.Main.route) {
                        popUpTo(Screen.Onboarding.route) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(
            route = Screen.Main.route,
            enterTransition = { fadeIn(animationSpec = tween(durationMillis = 160)) },
            exitTransition = {
                scaleOut(targetScale = 0.96f, animationSpec = tween(durationMillis = 200)) +
                    fadeOut(animationSpec = tween(durationMillis = 150))
            }
        ) {
            MainTabs(tabs = tabs, onTabSelected = onTabSelected) { index ->
                when (bottomNavItems[index].screen) {
                    Screen.Feed -> {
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
                            onStartRecordingClick = { onTabSelected(tabIndexOf(Screen.Record)) },
                            modifier = contentStatusBarMod
                        )
                    }
                    Screen.Record -> {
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
                            },
                            onPlanRoute = {
                                navController.navigate(Screen.RoutePlanner.route) { launchSingleTop = true }
                            }
                        )
                    }
                    Screen.Stats -> {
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
                    Screen.Profile -> {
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
                    else -> error("Not a tab: ${bottomNavItems[index].screen.route}")
                }
            }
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
                onDoneToFeed = onDoneToFeed,
                onOpenFlyover = { id ->
                    navController.navigate(Screen.Flyover.createRoute(id))
                }
            )
        }

        composable(
            route = Screen.RoutePlanner.route,
            enterTransition = detailEnter,
            exitTransition = detailExit,
            popEnterTransition = detailPopEnter,
            popExitTransition = detailPopExit
        ) {
            val vm: RoutePlannerViewModel = viewModel(
                factory = simpleFactory {
                    RoutePlannerViewModel(
                        routeDao = appContainer.database.plannedRouteDao(),
                        privacyZoneDao = appContainer.database.privacyZoneDao(),
                        services = appContainer.routeServices,
                        userPreferencesRepository = appContainer.userPreferencesRepository,
                        trackingStateHolder = appContainer.trackingStateHolder,
                        guideRoute = appContainer.targetBreadcrumbRoute
                    )
                }
            )
            RoutePlannerScreen(viewModel = vm, onBack = { navController.popBackStack(Screen.RoutePlanner.route, inclusive = true) })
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
