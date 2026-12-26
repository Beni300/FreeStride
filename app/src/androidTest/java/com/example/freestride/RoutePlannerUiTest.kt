package com.example.freestride

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.freestride.data.local.FreeStrideDatabase
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.location.TrackingStateHolder
import com.example.freestride.ui.planner.RoutePlannerScreen
import com.example.freestride.ui.planner.RoutePlannerViewModel
import com.example.freestride.util.HttpReply
import com.example.freestride.util.LegKind
import com.example.freestride.util.LoopPlanning
import com.example.freestride.util.PlaceSearch
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.RouteServices
import com.example.freestride.util.SurfacePreference
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.UnknownHostException

/** The planner as a user touches it. Routing is unreachable here, so every routed leg stays a straight line. */
@RunWith(AndroidJUnit4::class)
class RoutePlannerUiTest {
    @get:Rule
    val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder(context, FreeStrideDatabase::class.java).build()
    private val place = """{"features":[{"geometry":{"coordinates":[2.37,48.84]},"properties":{"name":"Gare de Lyon","country":"France"}}]}"""
    private var isOnline = false
    private val viewModel = RoutePlannerViewModel(
        database.plannedRouteDao(),
        database.privacyZoneDao(),
        RouteServices(0L, { throw UnknownHostException("offline") }) { url, body -> if (isOnline) straightRoute(url, body!!) else throw UnknownHostException("offline") },
        PlaceSearch { _, _ -> HttpReply(200, place) },
        UserPreferencesRepository(context),
        TrackingStateHolder(),
        MutableStateFlow(emptyList())
    )
    private var isOpen by mutableStateOf(true)
    private val waypoints get() = viewModel.state.value.draft.waypoints

    private fun text(@StringRes id: Int) = compose.onNodeWithText(context.getString(id))
    private fun icon(@StringRes id: Int) = compose.onNodeWithContentDescription(context.getString(id))

    /** Straight lines from stop to stop, as if there were paths everywhere. */
    private fun straightRoute(url: String, body: String): HttpReply {
        if (!url.endsWith("/route")) return HttpReply(503, "")
        val stops = JSONObject(body).getJSONArray("locations").let { all ->
            List(all.length()) { all.getJSONObject(it).getDouble("lat") to all.getJSONObject(it).getDouble("lon") }
        }
        val legs = stops.zipWithNext { p, q -> JSONObject().put("shape", PolylineEncoder.encode(listOf(p, q), factor = 1e6)) }
        return HttpReply(200, JSONObject().put("trip", JSONObject().put("legs", JSONArray(legs))).toString())
    }

    @Before
    fun show() = compose.setContent { if (isOpen) RoutePlannerScreen(viewModel, onBack = {}) }

    @After
    fun close() = database.close()

    @Test
    fun backClosesTheOptionsAfterAChoiceChangedTheirHeight() {
        icon(R.string.label_route_options).performClick()
        text(R.string.label_avoid_busy_roads).assertIsDisplayed()
        text(R.string.surface_paths_trails).performClick()
        text(R.string.label_avoid_busy_roads).assertDoesNotExist()
        Espresso.pressBack()
        compose.waitUntil(3_000) { runCatching { text(R.string.label_snap_to_paths).assertDoesNotExist() }.isSuccess }
    }

    @Test
    fun aFoundPlaceBecomesTheStart() {
        icon(R.string.route_search_hint).performClick()
        icon(R.string.route_search_hint).performTextInput("gare")
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithText("Gare de Lyon").assertExists() }.isSuccess }
        compose.onNodeWithText("Gare de Lyon").performClick()
        text(R.string.action_set_start).performClick()
        compose.runOnIdle { assertEquals(listOf(48.84 to 2.37), waypoints) }
    }

    @Test
    fun oneFingerDrawsAndAClosedLoopKeepsItsShape() {
        icon(R.string.action_draw_route).performClick()
        compose.onRoot().performTouchInput {
            down(Offset(centerX - 200f, centerY))
            moveTo(Offset(centerX, centerY - 200f))
            moveTo(Offset(centerX + 200f, centerY))
            moveTo(Offset(centerX, centerY + 100f))
            moveTo(Offset(centerX - 200f, centerY))
            up()
        }
        compose.runOnIdle {
            val leg = viewModel.state.value.draft.legs.single()
            assertEquals(LegKind.FIXED, leg.kind)
            assertTrue("all corners stay: ${leg.points.size}", leg.points.size >= 4)
        }
        icon(R.string.action_undo).performClick()
        compose.runOnIdle { assertTrue(waypoints.isEmpty()) }
    }

    @Test
    fun aLoopIsCreatedFromATappedStart() {
        isOnline = true
        text(R.string.action_create_loop).performClick()
        compose.onRoot().performTouchInput { click(Offset(centerX, height * 0.3f)) }
        compose.waitUntil(3_000) { waypoints.size == 1 }
        val create = compose.onNode(hasText(context.getString(R.string.action_create_loop)) and hasClickAction())
        val distance = compose.onNode(hasSetTextAction() and hasText(context.getString(R.string.label_distance)))
        distance.performTextReplacement("900")
        create.assertIsNotEnabled()
        distance.performTextReplacement("7.5")
        text(R.string.surface_trail).performScrollTo().performClick()
        create.performClick()
        compose.waitUntil(20_000) { viewModel.state.value.run { loopSearch == null && draft.isLoop } }
        val draft = viewModel.state.value.draft
        assertEquals(SurfacePreference.TRAIL, draft.preferences.surface)
        assertEquals(7_500.0, draft.loop!!.distanceMeters, 1.0)
        assertEquals(LoopPlanning.LOOP_COUNT, viewModel.state.value.currentAlternatives.size)
        text(R.string.action_follow_route).assertIsDisplayed()
    }

    @Test
    fun aTappedPointCanBeDeleted() {
        val spot = { compose.onRoot().performTouchInput { click(Offset(centerX, centerY - 100f)) } }
        spot()
        compose.waitUntil(3_000) { waypoints.size == 1 }
        spot()
        compose.waitUntil(3_000) { runCatching { text(R.string.action_delete_point).assertExists() }.isSuccess }
        text(R.string.action_delete_point).performClick()
        compose.runOnIdle { assertTrue(waypoints.isEmpty()) }
    }

    @Test
    fun aSavedRouteIsListedAndOpensAgain() {
        val points = listOf(46.948 to 7.447, 46.944 to 7.459)
        compose.runOnIdle { points.forEach(viewModel::addWaypoint) }
        compose.waitUntil(5_000) { viewModel.state.value.hasRoute && !viewModel.state.value.draft.isRouting }
        text(R.string.action_save).performClick()
        compose.onNode(hasText(context.getString(R.string.action_save)) and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(5_000) { viewModel.savedRoutes.value.size == 1 }
        val name = viewModel.savedRoutes.value.single().name
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithText(name).assertIsDisplayed() }.isSuccess }
        compose.runOnIdle {
            viewModel.clear()
            assertTrue(waypoints.isEmpty())
        }
        compose.onNodeWithText(name).performClick()
        compose.runOnIdle {
            assertEquals(points, waypoints)
            assertEquals(1, viewModel.state.value.draft.legs.size)
            assertEquals(name, viewModel.state.value.draft.name)
        }
    }

    /** The map library empties the route line's arrow list when the map closes. */
    @Test
    fun thePlannerClosesWithARouteOnTheMap() {
        compose.runOnIdle {
            viewModel.addWaypoint(46.948 to 7.447)
            viewModel.addWaypoint(46.944 to 7.459)
        }
        compose.waitUntil(5_000) { viewModel.state.value.hasRoute && !viewModel.state.value.draft.isRouting }
        compose.runOnIdle { isOpen = false }
        icon(R.string.action_draw_route).assertDoesNotExist()
    }
}
