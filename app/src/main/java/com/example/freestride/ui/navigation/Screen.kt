package com.example.freestride.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.freestride.R

sealed class Screen(val route: String) {
    data object Onboarding : Screen("onboarding")

    /** The one destination that holds all four tabs; Feed to Profile are pages in it, not destinations. */
    data object Main : Screen("main")
    data object Feed : Screen("feed")
    data object Record : Screen("record")
    data object Stats : Screen("stats")
    data object Profile : Screen("profile")
    data object ActivityDetail : Screen("activity_detail/{activityId}?justSaved={justSaved}") {
        const val ARG_ACTIVITY_ID = "activityId"
        const val ARG_JUST_SAVED = "justSaved"
        fun createRoute(activityId: Long, justSaved: Boolean = false): String =
            "activity_detail/$activityId?justSaved=$justSaved"
    }
    data object RoutePlanner : Screen("route_planner")
    data object Flyover : Screen("flyover/{activityId}") {
        const val ARG_ACTIVITY_ID = "activityId"
        fun createRoute(activityId: Long): String = "flyover/$activityId"
    }
}

data class BottomNavItem(
    val screen: Screen,
    @param:StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

val bottomNavItems = listOf(
    BottomNavItem(
        screen = Screen.Feed,
        labelRes = R.string.nav_feed,
        selectedIcon = Icons.Rounded.DynamicFeed,
        unselectedIcon = Icons.Outlined.DynamicFeed
    ),
    BottomNavItem(
        screen = Screen.Record,
        labelRes = R.string.nav_record,
        selectedIcon = Icons.Rounded.RadioButtonChecked,
        unselectedIcon = Icons.Outlined.RadioButtonChecked
    ),
    BottomNavItem(
        screen = Screen.Stats,
        labelRes = R.string.nav_stats,
        selectedIcon = Icons.Rounded.BarChart,
        unselectedIcon = Icons.Outlined.BarChart
    ),
    BottomNavItem(
        screen = Screen.Profile,
        labelRes = R.string.nav_profile,
        selectedIcon = Icons.Rounded.Person,
        unselectedIcon = Icons.Outlined.Person
    )
)

fun tabIndexOf(screen: Screen): Int = bottomNavItems.indexOfFirst { it.screen == screen }
