package com.shawkikjoha.finora

import com.shawkikjoha.finora.domain.BaseCurrency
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
        tap("date-ISO")
        tap("clock-TWELVE")
        tap("palette-MOCHA")
        ui.onNodeWithTag("palette-MOCHA").assertIsSelected()
        tap("palette-CUSTOM")
        for ((label, value) in listOf("Red" to 12f, "Green" to 90f, "Blue" to 255f)) {
            ui.onNodeWithTag("rgb-$label").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        }
        ui.onNodeWithTag("rgb-Blue").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "255"))
        ui.onNodeWithTag("rgb-value").assertTextEquals("#0C5AFF")
        ui.onNodeWithTag("save-theme").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Dark · Custom RGB").fetchSemanticsNodes().isNotEmpty() }
        ui.activityRule.scenario.recreate()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Dark · Custom RGB").fetchSemanticsNodes().isNotEmpty() }
        val raw = runBlocking { store.data.first()[Appearance.key] }
        assertEquals(Appearance(DisplayMode.DARK, Palette.CUSTOM, 0x0C5AFF, dateStyle = DateStyle.ISO, clockStyle = ClockStyle.TWELVE), Appearance.decode(requireNotNull(raw)))
        tap("theme-settings")
        ui.onNodeWithTag("mode-DARK").assertIsSelected()
        ui.onNodeWithTag("palette-CUSTOM").assertIsSelected()
        ui.onNodeWithTag("date-ISO").assertIsSelected()
        ui.onNodeWithTag("clock-TWELVE").assertIsSelected()
        ui.onNodeWithText("Reset to defaults").performScrollTo().performClick()
        ui.onNodeWithTag("save-theme").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("System · Dynamic").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun clockBoundariesAndDateOrder() {
        val sample = java.time.LocalDateTime.of(2027, 12, 31, 0, 5)
        val formats = DisplayFormats(DateStyle.DMY, ClockStyle.SYSTEM, false, java.util.Locale.US)
        assertEquals("31/12/2027 · 12:05 AM", sample.format(formats.stamp))
        assertEquals("12:05 PM", sample.plusHours(12).format(formats.time))
        assertEquals("00:05", sample.format(formats.copy(system24 = true).time))
        assertEquals("12/31/2027", sample.format(formats.copy(day = DateStyle.MDY).date))
        assertEquals("17:05", sample.plusHours(17).format(formats.copy(clock = ClockStyle.TWENTY_FOUR).time))
    }

    @Test fun discardRestoredDraftKeepsSavedAppearance() {
        val store = ui.activity.applicationContext.homeStore
        val initial = runBlocking { store.data.first()[Appearance.key] }
        fun tap(tag: String) {
            ui.waitUntil(15000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag(tag).performScrollTo().performClick()
        }
        ui.onNodeWithTag("nav-more").performClick()
        tap("settings")
        ui.waitUntil(15000) { ui.onAllNodesWithText("System · Dynamic").fetchSemanticsNodes().isNotEmpty() }
        tap("theme-settings")
        tap("mode-LIGHT")
        ui.onNodeWithTag("mode-LIGHT").assertIsSelected()
        tap("mode-DARK")
        tap("palette-MONOCHROME")
        tap("pure-black")
        ui.activityRule.scenario.recreate()
        ui.waitUntil(15000) { ui.onAllNodesWithTag("pure-black").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("pure-black").assertIsOn()
        ui.onNodeWithTag("mode-DARK").assertIsSelected()
        ui.onNodeWithTag("palette-MONOCHROME").assertIsSelected()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithText("Discard").performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithTag("save-theme").fetchSemanticsNodes().isEmpty() }
        assertEquals(initial, runBlocking { store.data.first()[Appearance.key] })
    }

    @Test fun settingsSearchAndCurrency() {
        fun tap(tag: String) {
            ui.waitUntil(10000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag(tag).performScrollTo().performClick()
        }
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNodeWithTag("backup").assertDoesNotExist()
        ui.onNodeWithTag("app-lock").assertDoesNotExist()
        tap("about")
        ui.onNodeWithText("Version " + BuildConfig.VERSION_NAME, substring = true).assertExists()
        ui.onNodeWithTag("about-close").performClick()
        tap("settings")
        ui.onNodeWithTag("settings-search").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("CSV")
        ui.onNodeWithTag("import-csv").assertExists()
        ui.onNodeWithTag("theme-settings").assertDoesNotExist()
        ui.onNodeWithTag("settings-search").performClick()
        tap("base-currency")
        tap("currency-CODE")
        ui.onNodeWithTag("currency-save").performClick()
        ui.waitUntil(10000) { currencyStyle == CurrencyStyle.CODE }
        assertEquals("-BDT 1,23,456.78", com.shawkikjoha.finora.domain.Bdt(-12345678).displayAmount())
        ui.activityRule.scenario.recreate()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Bangladeshi taka · BDT").fetchSemanticsNodes().isNotEmpty() }
        tap("base-currency")
        tap("currency-unit")
        tap("unit-USD")
        ui.onNodeWithTag("currency-save").performClick()
        ui.waitUntil(10000) { baseCurrency == BaseCurrency.USD }
        assertEquals("-USD 123,456.78", com.shawkikjoha.finora.domain.Bdt(-12345678).displayAmount())
        ui.activityRule.scenario.recreate()
        ui.waitUntil(10000) { ui.onAllNodesWithText("US dollar · USD").fetchSemanticsNodes().isNotEmpty() }
        tap("base-currency")
        tap("currency-SIGN")
        ui.onNodeWithTag("currency-save").performClick()
        ui.waitUntil(10000) { currencyStyle == CurrencyStyle.SIGN }
        assertEquals("$123.45", com.shawkikjoha.finora.domain.Bdt(12345).displayAmount())
        tap("base-currency")
        tap("currency-unit")
        tap("unit-BDT")
        ui.onNodeWithTag("currency-save").performClick()
        ui.waitUntil(10000) { baseCurrency == BaseCurrency.BDT }
        ui.waitUntil(10000) { currencyStyle == CurrencyStyle.SIGN }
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
        assertEquals(Appearance(DisplayMode.DARK, Palette.MOCHA, 1), Appearance.decode("DARK:MOCHA:1"))
        for (unit in BaseCurrency.entries) for (style in CurrencyStyle.entries) {
            val appearance = Appearance(unit = unit, currency = style)
            assertEquals(appearance, Appearance.decode(appearance.encode()))
        }
        for (bad in listOf("DARK:MOCHA:1:true:SIGN:XYZ", "DARK:MOCHA:1:true:USD", "DARK:MOCHA:1:bad:CODE", "DARK:CUSTOM:-1", "LIGHT:CUSTOM:16777216", "FAKE:MOCHA:0", "SYSTEM:NONE:0")) {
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
