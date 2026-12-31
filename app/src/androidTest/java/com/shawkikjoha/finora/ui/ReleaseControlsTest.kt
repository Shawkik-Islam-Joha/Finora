@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.shawkikjoha.finora.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.components.DiscardDialog
import com.shawkikjoha.finora.ui.components.HoldToConfirm
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ReleaseControlsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun keyboardHoldAndAccessibilityActionAtLargeText() {
        var count = 0
        ui.setContent {
            FinoraTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.8f)) {
                    Column { HoldToConfirm(Modifier.testTag("hold")) { count++ } }
                }
            }
        }
        val button = ui.onNodeWithTag("hold").assertHeightIsAtLeast(48.dp)
        button.assert(hasText("Hold to delete")).assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        button.performSemanticsAction(SemanticsActions.RequestFocus)
        ui.mainClock.autoAdvance = false
        try {
            button.performKeyInput { keyDown(Key.Spacebar) }
            ui.mainClock.advanceTimeBy(350)
            button.performKeyInput { keyUp(Key.Spacebar) }
            ui.mainClock.advanceTimeBy(800)
            assertEquals(0, count)
            button.performKeyInput { keyDown(Key.Enter) }
            ui.mainClock.advanceTimeBy(1200)
            button.performKeyInput { keyUp(Key.Enter) }
        } finally { ui.mainClock.autoAdvance = true }
        ui.runOnIdle { assertEquals(1, count) }
        button.performSemanticsAction(SemanticsActions.OnLongClick)
        ui.runOnIdle { assertEquals(2, count) }
    }

    @Test fun discardStaysSingleTap() {
        var count = 0
        ui.setContent { FinoraTheme(darkTheme = false) { DiscardDialog({ count++ }, {}) } }
        ui.onNodeWithText("Discard").assertHasClickAction().performClick()
        ui.runOnIdle { assertEquals(1, count) }
    }
}
