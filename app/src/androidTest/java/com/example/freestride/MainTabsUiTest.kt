package com.example.freestride

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.navigation.FreeStrideNavHost
import com.example.freestride.ui.navigation.MainTabs
import com.example.freestride.ui.navigation.MainTabsState
import com.example.freestride.ui.navigation.Screen
import com.example.freestride.ui.navigation.TAB_PILL_TAG
import com.example.freestride.ui.navigation.bottomNavItems
import com.example.freestride.ui.navigation.rememberMainTabsState
import com.example.freestride.ui.navigation.tabIndexOf
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LocalGlassRenderMode
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainTabsUiTest {
    @get:Rule
    val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var tabs: MainTabsState

    private fun tab(index: Int) = compose.onNode(hasText(context.getString(bottomNavItems[index].labelRes)) and isSelectable())

    private fun showTabs(
        direction: LayoutDirection = LayoutDirection.Ltr,
        glassMode: GlassRenderMode = GlassRenderMode.FROSTED_FALLBACK
    ) = compose.setContent {
        CompositionLocalProvider(
            LocalLayoutDirection provides direction,
            LocalGlassRenderMode provides glassMode
        ) {
            tabs = rememberMainTabsState()
            val scope = rememberCoroutineScope()
            MainTabs(tabs, onTabSelected = { scope.launch { tabs.select(it) } }) { page ->
                Text("page $page", Modifier.fillMaxSize().testTag("page$page"))
            }
        }
    }

    private fun assertPillRestsOn(index: Int) {
        compose.waitForIdle()
        tab(index).assertIsSelected()
        val pill = compose.onNodeWithTag(TAB_PILL_TAG).getUnclippedBoundsInRoot()
        val target = tab(index).getUnclippedBoundsInRoot()
        assertEquals("pill over tab $index", target.left.value, pill.left.value, 1.dp.value)
        assertEquals("pill at rest is not stretched", target.right.value, pill.right.value, 1.dp.value)
        assertEquals(index.toFloat(), tabs.position, 0f)
    }

    /** Record's map must reach the top edge; a reserved status bar shows up as a dark band above it. */
    @Test
    fun standardTabsReachBehindTheStatusBar() {
        showTabs(glassMode = GlassRenderMode.STANDARD_SOLID)
        assertEquals(0f, compose.onNodeWithTag("page0").getUnclippedBoundsInRoot().top.value, 0f)
    }

    @Test
    fun pillRestsOnTheSelectedTabAfterTapsAndSwipes() {
        showTabs()
        for (index in listOf(3, 0, 2, 1, 3, 2, 0)) {
            tab(index).performClick()
            assertPillRestsOn(index)
        }
        compose.onNodeWithTag("page0").performTouchInput { swipeLeft() }
        assertPillRestsOn(1)
        compose.onNodeWithTag("page1").performTouchInput { swipeRight() }
        assertPillRestsOn(0)
    }

    @Test
    fun pillRestsOnTheSelectedTabInRightToLeftLayouts() {
        showTabs(LayoutDirection.Rtl)
        for (index in listOf(3, 1, 0)) {
            tab(index).performClick()
            assertPillRestsOn(index)
        }
        compose.onNodeWithTag("page0").performTouchInput { swipeRight() }
        assertPillRestsOn(1)
    }

    @Test
    fun aCancelledSwipeAndTapsThatInterruptEachOtherEndInSync() {
        showTabs()
        compose.onNodeWithTag("page0").performTouchInput {
            down(center)
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(-width * 0.03f, 0f), delayMillis = 40) }
            advanceEventTime(300)
            up()
        }
        assertPillRestsOn(0)

        compose.mainClock.autoAdvance = false
        for (index in listOf(3, 1, 2)) {
            tab(index).performClick()
            compose.mainClock.advanceTimeBy(96)
        }
        compose.mainClock.autoAdvance = true
        assertPillRestsOn(2)
    }

    @Test
    fun aQuickStartOpensTheRecordTab() {
        val container = (context.applicationContext as FreeStrideApp).container
        var quickStart by mutableStateOf<SportType?>(SportType.RIDE)
        compose.setContent {
            FreeStrideNavHost(container, showOnboarding = false, quickStartSport = quickStart, onQuickStartHandled = { quickStart = null })
        }
        compose.waitForIdle()
        assertNull(quickStart)
        tab(tabIndexOf(Screen.Record)).assertIsSelected()
    }
}
