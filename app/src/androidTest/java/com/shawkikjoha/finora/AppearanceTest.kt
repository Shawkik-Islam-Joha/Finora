package com.shawkikjoha.finora

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.shawkikjoha.finora.ui.home.homeStore
import com.shawkikjoha.finora.ui.theme.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AppearanceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun savedRgbAndModeSurviveRecreation() {
        val store = ui.activity.applicationContext.homeStore
        fun tap(tag: String) {
            ui.waitUntil(10000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag(tag).performScrollTo().performClick()
        }
        ui.onNodeWithTag("nav-more").performClick()
        tap("settings")
        ui.waitUntil(10000) { ui.onAllNodesWithText("System · Dynamic").fetchSemanticsNodes().isNotEmpty() }
        tap("theme-settings")
        tap("mode-DARK")
        tap("palette-MOCHA")
        ui.onNodeWithTag("palette-MOCHA").assertIsSelected()
        tap("palette-CUSTOM")
        for ((label, value) in listOf("Red" to 12f, "Green" to 90f, "Blue" to 255f)) {
            ui.onNodeWithTag("rgb-$label").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        }
        ui.onNodeWithTag("rgb-value").assertTextEquals("#0C5AFF")
        ui.onNodeWithTag("save-theme").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Dark · Custom RGB").fetchSemanticsNodes().isNotEmpty() }
        ui.activityRule.scenario.recreate()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Dark · Custom RGB").fetchSemanticsNodes().isNotEmpty() }
        val raw = runBlocking { store.data.first()[Appearance.key] }
        assertEquals(Appearance(DisplayMode.DARK, Palette.CUSTOM, 0x0C5AFF), Appearance.decode(requireNotNull(raw)))
        tap("theme-settings")
        ui.onNodeWithTag("mode-DARK").assertIsSelected()
        ui.onNodeWithTag("palette-CUSTOM").assertIsSelected()
        ui.onNodeWithText("Reset to defaults").performScrollTo().performClick()
        ui.onNodeWithTag("save-theme").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("System · Dynamic").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun paletteContrastAndInvalidInput() {
        fun readable(ink: Color, bg: Color) {
            val a = ink.luminance() + .05f
            val b = bg.luminance() + .05f
            assertTrue("Low contrast for $ink and $bg", maxOf(a,b) / minOf(a,b) >= 4.5f)
        }
        for (rgb in Palette.entries.map { it.rgb } + listOf(0, 0xFFFFFF, 0x0000FF, 0xFFFF00, 0x00FF00)) {
            for (dark in listOf(false, true)) with(seededScheme(rgb, dark)) {
                readable(onPrimary, primary)
                readable(onSurface, surface)
                readable(onPrimaryContainer, primaryContainer)
                readable(onSecondaryContainer, secondaryContainer)
                readable(onSurfaceVariant, surfaceVariant)
                readable(primary, surface)
            }
        }
        for (bad in listOf("DARK:CUSTOM:-1", "LIGHT:CUSTOM:16777216", "FAKE:MOCHA:0", "SYSTEM:NONE:0")) {
            assertTrue(runCatching { Appearance.decode(bad) }.isFailure)
        }
    }

    @Test fun fullWidthInsightDate() {
        ui.onNodeWithTag("nav-insights").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithTag("health-open").fetchSemanticsNodes().isNotEmpty() }
        val date = ui.onNodeWithTag("insight-date").fetchSemanticsNode().boundsInRoot
        val health = ui.onNodeWithTag("health-open").fetchSemanticsNode().boundsInRoot
        assertEquals(health.left, date.left, 1f)
        assertEquals(health.right, date.right, 1f)
    }
}
