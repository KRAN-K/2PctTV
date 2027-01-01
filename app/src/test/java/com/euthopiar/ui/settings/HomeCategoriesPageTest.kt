package com.euthopiar.ui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.euthopiar.core.util.CategoryRequest
import com.euthopiar.core.util.CustomCategory
import com.euthopiar.core.util.HomeCategoryChoices
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.ui.settings.pages.HomeCategoriesPage
import com.euthopiar.ui.theme.EuthopiarTheme
import com.euthopiar.ui.theme.LocalReduceMotion
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HomeCategoriesPageTest {
    @get:Rule val compose = createComposeRule()
    private val settings = PreferencesRepository.getInstance(ApplicationProvider.getApplicationContext<Context>())
    private val asked = mutableListOf<CategoryRequest>()

    @Before @After fun reset() = runBlocking { settings.updateHomeCategories { HomeCategoryChoices() } }

    private fun choices() = runBlocking { settings.homeCategories.first() }
    private fun waitFor(check: (HomeCategoryChoices) -> Boolean) = compose.waitUntil(10_000) { check(choices()) }

    private fun open(create: suspend (CategoryRequest) -> CustomCategory? = { asked += it; CustomCategory(it.title(), "/discover/movie?x=1") }) {
        compose.setContent {
            EuthopiarTheme { CompositionLocalProvider(LocalReduceMotion provides true) { HomeCategoriesPage(onBack = {}, create = create) } }
        }
        compose.waitForIdle()
    }

    @Test fun `rows can be turned off and back on`() {
        open()
        shot("categories-top")
        compose.onNodeWithText("Cinemax Shows").performScrollTo().performClick()
        waitFor { it.hidden == setOf("Cinemax Shows") }
        shot("categories-list")
        compose.onNodeWithText("Show everything").performScrollTo().press()
        waitFor { it.hidden.isEmpty() }
    }

    @Test fun `rows can be moved and put back`() {
        open()
        compose.onNodeWithText("Change the order").performClick()
        compose.onNodeWithContentDescription("Move HBO Shows up", substring = true).performScrollTo().press()
        waitFor { it.order.indexOf("HBO Shows") in 0 until it.order.indexOf("Netflix Shows") }
        compose.onNodeWithContentDescription("Move Cinemax Shows to the top", substring = true).performScrollTo().press()
        waitFor { it.order.first() == "Cinemax Shows" }
        compose.onNodeWithContentDescription("Move Cinemax Shows down", substring = true).performScrollTo().press()
        waitFor { it.order.take(2) == listOf("Top 10 today", "Cinemax Shows") }
        shot("categories-order")
        compose.onNodeWithText("Use the usual order").performScrollTo().press()
        waitFor { it.order.isEmpty() }
    }

    @Config(qualifiers = "w384dp-h854dp-port-xhdpi")
    @Test fun `the order list fits a phone`() {
        open()
        compose.onNodeWithText("Change the order").performClick()
        compose.onNodeWithText("Paramount+ Shows").performScrollTo().assertIsDisplayed()
        shot("categories-order-phone")
    }

    @Test fun `a category can be added and removed`() {
        open()
        compose.onNodeWithText("Add a category").performClick()
        compose.onNodeWithText("Horror").performScrollTo().performClick()
        compose.onNodeWithText("1980s").performScrollTo().performClick()
        shot("categories-add")
        compose.onNodeWithText("Name (optional)").performScrollTo().performTextInput("Scary night")
        compose.onNodeWithText("Add \"Scary night\"").performScrollTo().performClick()
        waitFor { it.custom.map { row -> row.title } == listOf("Scary night") }
        assertEquals(1980, asked.single().decade)
        compose.onNodeWithText("Added Scary night.").assertIsDisplayed()
        shot("categories-added")
        compose.onNodeWithContentDescription("Remove Scary night", substring = true).performScrollTo().press()
        waitFor { it.custom.isEmpty() }
    }

    @Test fun `a category that finds nothing is not added`() {
        open { null }
        compose.onNodeWithText("Add a category").performClick()
        compose.onNodeWithText("Western").performScrollTo().performClick()
        compose.onNodeWithText("Add \"Western Movies\"").performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Nothing matches that", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(choices().custom.isEmpty())
    }

    @Test fun `the last row cannot be turned off`() {
        val builtIn = com.euthopiar.core.util.builtInHomeCategories(com.euthopiar.core.model.ContentRegionPreset.fromId(null))
        runBlocking { settings.updateHomeCategories { HomeCategoryChoices(hidden = builtIn.toSet() - "Netflix Shows") } }
        open()
        compose.onNodeWithText("Netflix Shows").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue("Netflix Shows" !in choices().hidden)
    }

    // Scrolling up to a button leaves it under the page's top bar, where a tap would hit the bar.
    private fun SemanticsNodeInteraction.press() = performSemanticsAction(SemanticsActions.OnClick)

    private fun shot(name: String) {
        val folder = System.getenv("SCREENSHOT_DIR") ?: return
        val view = (compose.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().fetchSemanticsNode().root as ViewRootForTest).view
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(image)) }
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
