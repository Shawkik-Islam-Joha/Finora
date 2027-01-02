package com.shawkikjoha.finora

import android.content.res.Configuration
import android.view.Surface
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WindowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun offlineRotationWithCutout() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("windowFixture") == "yes")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun await(tag: String) {
            ui.waitUntil(20000) {
                ui.onAllNodesWithTag(tag).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
        }
        fun rotate(rotation: Int, orientation: Int) {
            assertTrue(automation.setRotation(rotation))
            ui.waitUntil(20000) { ui.activity.resources.configuration.orientation == orientation }
            await("nav-more")
            ui.waitForIdle()
        }
        try {
            rotate(Surface.ROTATION_0, Configuration.ORIENTATION_PORTRAIT)
            ui.onNodeWithTag("nav-more").performClick()
            await("settings")
            ui.onNodeWithTag("settings").performScrollTo().performClick()
            await("settings-search")
            ui.onNodeWithTag("settings-search").performClick()
            ui.onNode(hasSetTextAction()).performTextInput("CSV")
            Espresso.closeSoftKeyboard()
            rotate(Surface.ROTATION_90, Configuration.ORIENTATION_LANDSCAPE)
            await("import-csv")
            ui.onNodeWithTag("import-csv").performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("theme-settings").assertDoesNotExist()
            Espresso.pressBack()
            await("theme-settings")
            Espresso.pressBack()
            await("settings")
            val decor = ui.activity.window.decorView
            val cutout = ui.runOnIdle { requireNotNull(androidx.core.view.ViewCompat.getRootWindowInsets(decor)?.displayCutout) }
            assertTrue(cutout.safeInsetLeft + cutout.safeInsetRight > 0)
            for (tab in listOf("home", "activity", "accounts", "insights", "more")) {
                val node = ui.onNodeWithTag("nav-$tab").assertIsDisplayed()
                val bounds = node.fetchSemanticsNode().boundsInWindow
                assertTrue(bounds.left >= cutout.safeInsetLeft && bounds.right <= decor.width - cutout.safeInsetRight)
                node.performClick()
                node.assertIsSelected()
            }
            rotate(Surface.ROTATION_0, Configuration.ORIENTATION_PORTRAIT)
            ui.onNodeWithTag("nav-more").assertIsSelected()
            await("about")
            ui.onNodeWithTag("about").performScrollTo().performClick()
            await("privacy-info")
            ui.onNodeWithTag("privacy-info").performScrollTo().performClick()
            ui.onNodeWithText("no internet permission", substring = true).assertExists()
        } finally {
            automation.setRotation(android.app.UiAutomation.ROTATION_UNFREEZE)
        }
    }
}
