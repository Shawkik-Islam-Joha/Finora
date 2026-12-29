package com.shawkikjoha.finora.ui.accounts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.components.WealthProgress
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import org.junit.Rule
import org.junit.Test

class WealthControlsTest {
    @Test fun searchNarrowsLargeGoalChoicesAndKeepsTheCorrectId() {
        var picked: String? = null
        val choices = List(1000) { it.toString() to ("Tuition " + it) }
        compose.setContent {
            FinoraTheme {
                Column { LongChoiceList(choices, null) { picked = it } }
            }
        }
        compose.onNodeWithText("Tuition 999").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("Tuition 999")
        compose.onNodeWithText("Tuition 999").performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals("999", picked) }
    }

    @get:Rule val compose = createComposeRule()

    @Test fun bilingualInputAndProgressAreAccessibleAtDoubleScale() {
        val dark = mutableStateOf(false)
        compose.setContent {
            FinoraTheme(darkTheme = dark.value, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    Column(Modifier.width(340.dp).height(190.dp).verticalScroll(rememberScrollState())) {
                        var value by remember { mutableStateOf("12") }
                        CountField("Months", value) { value = it }
                        WealthProgress("Savings", 0.75)
                    }
                }
            }
        }
        val field = compose.onNodeWithTag("Months")
        field.performClick().assertIsFocused().performTextReplacement("১২")
        compose.onNodeWithContentDescription("Increase Months", useUnmergedTree = true)
            .assertWidthIsAtLeast(48.dp).performClick()
        field.assertTextContains("13")
        field.performTextReplacement("1201")
        compose.onNodeWithText("Enter a whole number from 1 to 1200").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { dark.value = true }
        field.performTextReplacement("1")
        compose.onNodeWithContentDescription("Decrease Months", useUnmergedTree = true).assertIsNotEnabled()
        compose.onNodeWithContentDescription("Savings").performScrollTo().assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(.75f, 0f..1f)))
    }
}
