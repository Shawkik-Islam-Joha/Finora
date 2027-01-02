package com.shawkikjoha.finora.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.components.ChoiceChip
import com.shawkikjoha.finora.ui.components.ChoiceRows
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class ChoiceRowsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun wholeCenteredLabelsAtLargeFontScale() {
        val labels = listOf("Today", "Week", "Month", "Year", "Custom", "Category", "Account", "Expenses", "Income", "Archived")
        ui.setContent {
            FinoraTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                    ChoiceRows(Modifier.width(288.dp)) {
                        labels.forEach { ChoiceChip(it, it == "Month") {} }
                    }
                }
            }
        }
        labels.forEach { label ->
            val results = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val result = results.single()
            assertEquals(label, 1, result.lineCount)
            assertFalse(label, result.hasVisualOverflow)
            assertEquals(label, TextAlign.Center, result.layoutInput.style.textAlign)
        }
    }
}
