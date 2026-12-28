package com.shawkikjoha.finora

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class FinoraNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun categoriesSurviveRecreationAndBackReturnsToMore() {
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithText("Categories").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Expenses").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Income").performClick()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Income").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Income").assertIsSelected()
        compose.onNodeWithContentDescription("Back to More").performClick()
        compose.onNodeWithText("Finora features").assertIsDisplayed()
    }

    @Test
    fun allTopLevelDestinationsAreReachable() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Your finances").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Your finances").assertIsDisplayed()
        compose.onNodeWithTag("nav-activity").performClick()
        compose.onNodeWithTag("finance-list").assertIsDisplayed()
        compose.onNodeWithTag("nav-accounts").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("No accounts yet").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Total funds").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Add account").assertIsDisplayed()
        compose.onNodeWithTag("nav-insights").performClick()
        compose.onNodeWithText("No insights yet").assertIsDisplayed()
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithText("Finora features").assertIsDisplayed()
        compose.onNodeWithText("Categories").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Expenses").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Back to More").performClick()
        compose.onNodeWithText("Finora features").assertIsDisplayed()
        compose.onNodeWithTag("nav-home").performClick()
        compose.onNodeWithText("Your finances").assertIsDisplayed()
    }
}
