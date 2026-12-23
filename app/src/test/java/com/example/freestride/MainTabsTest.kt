package com.example.freestride

import com.example.freestride.ui.navigation.Screen
import com.example.freestride.ui.navigation.TabJump
import com.example.freestride.ui.navigation.bottomNavItems
import com.example.freestride.ui.navigation.tabAlpha
import com.example.freestride.ui.navigation.tabIndexOf
import com.example.freestride.ui.navigation.tabSlide
import com.example.freestride.ui.navigation.tabStretch
import org.junit.Assert.assertEquals
import org.junit.Test

class MainTabsTest {

    private fun jump(from: Float, to: Int, previous: TabJump? = null) = TabJump(
        to = to,
        start = from,
        startAlphas = FloatArray(4) { tabAlpha(it, from, previous) },
        startSlides = FloatArray(4) { tabSlide(it, from, previous) },
        startStretch = tabStretch(from, previous)
    )

    @Test
    fun everyTabMapsToItsRouteAndBack() {
        assertEquals(listOf("feed", "record", "stats", "profile"), bottomNavItems.map { it.screen.route })
        bottomNavItems.forEachIndexed { index, item -> assertEquals(index, tabIndexOf(item.screen)) }
        assertEquals("a detail screen is not a tab", -1, tabIndexOf(Screen.Flyover))
    }

    @Test
    fun aSwipeCrossfadesTheTwoTabsUnderTheFinger() {
        assertEquals(listOf(0f, 0.75f, 0.25f, 0f), List(4) { tabAlpha(it, 1.25f, null) })
        assertEquals(-0.25f, tabSlide(1, 1.25f, null), 1e-6f)
        assertEquals(0.75f, tabSlide(2, 1.25f, null), 1e-6f)
        assertEquals(0.5f, tabStretch(1.5f, null), 0f)
        for (tab in 0..3) assertEquals(0f, tabStretch(tab.toFloat(), null), 0f)
    }

    @Test
    fun aTapThatSkipsTabsNeverShowsTheOnesBetween() {
        val feedToProfile = jump(from = 0f, to = 3)
        for (step in 0..30) {
            val position = step / 10f
            assertEquals(0f, tabAlpha(1, position, feedToProfile), 0f)
            assertEquals(0f, tabAlpha(2, position, feedToProfile), 0f)
            assertEquals(1f, tabAlpha(0, position, feedToProfile) + tabAlpha(3, position, feedToProfile), 1e-5f)
        }
        // The spring overshoots Stats on the way from Feed; Profile must stay hidden
        assertEquals(0f, tabAlpha(3, 2.06f, jump(from = 0f, to = 2)), 0f)
        assertEquals(1f, tabAlpha(2, 2.06f, jump(from = 0f, to = 2)), 0f)
    }

    @Test
    fun aTapDuringASwipeContinuesFromWhatIsOnScreen() {
        val interrupted = jump(from = 0.4f, to = 3)
        for (tab in 0..3) {
            assertEquals(tabAlpha(tab, 0.4f, null), tabAlpha(tab, 0.4f, interrupted), 1e-6f)
            assertEquals(tabSlide(tab, 0.4f, null), tabSlide(tab, 0.4f, interrupted), 1e-6f)
            assertEquals(if (tab == 3) 1f else 0f, tabAlpha(tab, 3f, interrupted), 0f)
        }
        assertEquals(tabStretch(0.4f, null), tabStretch(0.4f, interrupted), 1e-6f)
        assertEquals(0f, tabStretch(3f, interrupted), 0f)
    }

    @Test
    fun aTapOnTheTabTheFingerIsExactlyOverShowsOnlyThatTab() {
        assertEquals(listOf(0f, 1f, 0f, 0f), List(4) { tabAlpha(it, 1f, jump(from = 1f, to = 1)) })
    }
}
