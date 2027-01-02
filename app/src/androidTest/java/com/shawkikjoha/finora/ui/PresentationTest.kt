package com.shawkikjoha.finora.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.shawkikjoha.finora.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PresentationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun externalLinksHandleMissingAndRestrictedBrowsers() {
        val repo = "https://github.com/Shawkik-Islam-Joha/Finora"
        val links = mapOf("release-history" to "/releases",
            "report-issue" to "/issues/new",
            "license" to "/blob/main/LICENSE", "repository" to "")
        var last: Intent? = null
        ui.setContent {
            FinoraTheme {
                AboutScreen({}) { intent ->
                    last = intent
                    if (intent.dataString == repo) throw SecurityException()
                    throw ActivityNotFoundException()
                }
            }
        }
        ui.onNodeWithText("com.shawkikjoha.finora").assertExists()
        ui.onNodeWithText("Shawkik Islam Joha").assertExists()
        ui.onNodeWithTag("changes").performScrollTo().performClick()
        ui.onNodeWithText("What’s new in this build", substring = true).assertExists()
        assertNull(last)
        ui.onNodeWithText("OK").performClick()
        ui.onNodeWithTag("update-preferences").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("include-prereleases").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("include-prereleases").assertIsOff()
        ui.onNodeWithTag("auto-checks").assertIsOn()
        ui.onNodeWithText("Frequency · Weekly").assertExists()
        ui.onNodeWithTag("wifi-only").assertIsOn()
        ui.onNodeWithTag("update-notices").assertIsOn()
        ui.onNodeWithTag("check-now").assertExists()
        assertNull(last)
        ui.onNodeWithTag("updates-close").performClick()
        for ((tag, path) in links) {
            ui.onNodeWithTag(tag).performScrollTo().performClick()
            ui.onNodeWithText(repo + path, substring = true).assertExists()
            assertEquals(Intent.ACTION_VIEW, last?.action)
            assertEquals(repo + path, last?.dataString)
            ui.onNodeWithText("OK").performClick()
        }
        ui.onNodeWithTag("privacy-info").performScrollTo().performClick()
        ui.onNodeWithText("Network access is limited to app updates", substring = true).assertExists()
    }

    @Test fun previewModesAndDynamicFallback() {
        val surfaces = mutableMapOf<Appearance, Pair<Color, Color>>()
        var night = false
        ui.setContent {
            night = isSystemInDarkTheme()
            for (mode in DisplayMode.entries) for (palette in Palette.entries) for (black in listOf(false, true)) {
                val draft = Appearance(mode, palette, 0x00ff00, black)
                AppearanceTheme(draft) {
                    val colors = MaterialTheme.colorScheme
                    SideEffect { surfaces[draft] = colors.surface to colors.onSurface }
                }
            }
        }
        ui.runOnIdle {
            assertEquals(3 * Palette.entries.size * 2, surfaces.size)
            for ((draft, pair) in surfaces) {
                val dark = draft.mode == DisplayMode.DARK || draft.mode == DisplayMode.SYSTEM && night
                val (surface, ink) = pair
                if (dark && draft.black) assertEquals(Color.Black, surface)
                assertEquals(dark, surface.luminance() < ink.luminance())
                val a = surface.luminance() + .05f
                val b = ink.luminance() + .05f
                assertTrue(draft.toString(), maxOf(a, b) / minOf(a, b) >= 4.5f)
                if (draft.palette == Palette.DYNAMIC && Build.VERSION.SDK_INT < 31)
                    assertEquals(surfaces[draft.copy(palette = Palette.FOREST)], pair)
            }
        }
    }
}
