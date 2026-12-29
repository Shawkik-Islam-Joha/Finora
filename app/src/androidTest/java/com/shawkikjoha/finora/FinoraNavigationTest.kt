package com.shawkikjoha.finora

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import org.junit.Rule
import org.junit.Test

class FinoraNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun categoryDraftKeepsNameAndColorAcrossRecreation() {
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithText("Categories").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("add-category").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("add-category").performClick()
        // Exercise typing first as well as the picker-first flow in CategoriesScreenTest.
        compose.onNodeWithTag("category-name").performTextReplacement("Draft only")
        Espresso.closeSoftKeyboard()
        compose.onNodeWithContentDescription("Teal")
            .performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("category-name").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("category-name").assert(hasText("Draft only"))
        compose.onNodeWithContentDescription("Teal").assertIsSelected()
        compose.onNodeWithTag("confirm-category").assertIsDisplayed()
    }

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
        compose.onNodeWithText("Finora ${BuildConfig.VERSION_NAME}").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun allTopLevelDestinationsAreReachable() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Your finances").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Your finances").assertIsDisplayed()
        compose.onNodeWithTag("nav-activity").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("activity-search").fetchSemanticsNodes().isNotEmpty() }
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
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Your finances").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Your finances").assertIsDisplayed()
    }

    @Test fun activityQueryAndUnappliedFilterChoicesSurviveRecreation() {
        compose.onNodeWithTag("nav-activity").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("activity-search").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("activity-search").performTextReplacement("চা")
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag("activity-filters").performClick()
        compose.onNodeWithTag("filter-date-TODAY").performScrollTo().performClick()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("filter-date-TODAY").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("filter-date-TODAY").assertIsSelected()
        compose.onNodeWithTag("apply-filters").performClick()
        compose.onNodeWithTag("activity-search").assert(hasText("চা"))
        compose.onNodeWithTag("remove-period").assertIsDisplayed()
    }
}
