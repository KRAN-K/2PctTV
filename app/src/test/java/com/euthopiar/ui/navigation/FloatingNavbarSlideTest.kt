package com.euthopiar.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.euthopiar.data.preferences.GlassStyle
import com.euthopiar.data.preferences.NavbarStyle
import com.euthopiar.ui.theme.EuthopiarTheme
import com.euthopiar.ui.theme.LocalGlassStyle
import com.euthopiar.ui.theme.LocalReduceMotion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FloatingNavbarSlideTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @After
    fun tearDown() {
        navbarPillPositionObserverForTest = null
    }

    private fun runSlideScenario(
        startTabTitle: String = "Home",
        endTabTitle: String = "Library",
        steps: Int = 12,
        stepDelayMs: Long = 16L,
        liftJitterPx: Float = 0f,
        verticalDriftPx: Float = 0f,
        targetFraction: Float = 1f
    ): Pair<String, List<Float>> {
        var finalRoute = NavTab.HOME.route
        val positions = mutableListOf<Float>()
        navbarPillPositionObserverForTest = { pos ->
            if (positions.lastOrNull() != pos) positions.add(pos)
        }

        composeTestRule.setContent {
            val navController = rememberNavController()
            val entry by navController.currentBackStackEntryAsState()
            val currentRoute = entry?.destination?.route ?: NavTab.HOME.route
            finalRoute = currentRoute

            EuthopiarTheme {
                CompositionLocalProvider(
                    LocalGlassStyle provides GlassStyle.LIQUID,
                    LocalReduceMotion provides false
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        NavHost(
                            navController = navController,
                            startDestination = NavTab.HOME.route
                        ) {
                            NavTab.entries.forEach { tab ->
                                composable(tab.route) { Text("Screen:${tab.route}") }
                            }
                        }
                        FloatingNavbar(
                            currentRoute = currentRoute,
                            style = NavbarStyle.FLOATING,
                            onTabSelected = { tab ->
                                if (tab == NavTab.HOME) {
                                    navController.popBackStack(NavTab.HOME.route, inclusive = false)
                                } else {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.startDestinationId) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val startBounds = composeTestRule.onNodeWithText(startTabTitle).fetchSemanticsNode().boundsInRoot
        val endBounds = composeTestRule.onNodeWithText(endTabTitle).fetchSemanticsNode().boundsInRoot

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithText(startTabTitle).performTouchInput {
            val start = Offset(startBounds.width * 0.5f, startBounds.height * 0.5f)
            val fullEndX = endBounds.center.x - startBounds.left
            val endX = start.x + (fullEndX - start.x) * targetFraction
            down(start)
            for (s in 1..steps) {
                val frac = s / steps.toFloat()
                moveTo(Offset(start.x + (endX - start.x) * frac, start.y + verticalDriftPx * frac))
                advanceEventTime(stepDelayMs)
            }
            if (liftJitterPx != 0f) {
                moveTo(Offset(endX + liftJitterPx, start.y + verticalDriftPx))
                advanceEventTime(4L)
            }
            up()
        }

        for (frame in 0..60) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }
        return finalRoute to positions
    }

    @Test
    fun slideHomeToLibrary_slowSlide_reachesLibraryWithoutBounceToHome() {
        val (route, pos) = runSlideScenario(steps = 14)
        println("POS_SLOW=$pos")
        assertEquals(NavTab.LIBRARY.route, route)
        val after = pos.dropWhile { it < 1.8f }
        assertTrue("Positions after reaching Library dipped < 1.5f: $after", after.all { it > 1.5f })
    }

    @Test
    fun slideHomeToLibrary_withBackwardLiftJitter_staysOnLibraryWithoutPullingBack() {
        val (route, pos) = runSlideScenario(steps = 10, liftJitterPx = -16f)
        println("POS_JITTER=$pos")
        assertEquals(NavTab.LIBRARY.route, route)
        val after = pos.dropWhile { it < 1.7f }
        assertTrue("Positions with lift jitter dipped < 1.5f: $after", after.all { it > 1.5f })
    }

    @Test
    fun slideStartingOnSearchToLibrary_reachesLibrarySmoothly() {
        val (route, pos) = runSlideScenario(startTabTitle = "Search", endTabTitle = "Library", steps = 8)
        println("POS_SEARCH_TO_LIB=$pos")
        assertEquals(NavTab.LIBRARY.route, route)
        val after = pos.dropWhile { it < 1.7f }
        assertTrue("Positions starting on Search dipped < 1.5f: $after", after.all { it > 1.5f })
    }

    @Test
    fun partialShortSlide_homeTowardSearch_returnsSmoothlyToHome() {
        // Far enough to clear the touch slop on narrow tabs, but short of halfway to Search.
        val (route, pos) = runSlideScenario(endTabTitle = "Search", targetFraction = 0.6f, steps = 10, stepDelayMs = 30L)
        println("POS_PARTIAL=$pos")
        assertEquals(NavTab.HOME.route, route)
        assertTrue("Should move smoothly > 0.1f and return to 0f: $pos", pos.max() > 0.1f && kotlin.math.abs(pos.last()) < 0.05f)
    }
}
