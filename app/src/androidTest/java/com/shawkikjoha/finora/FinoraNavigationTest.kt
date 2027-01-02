package com.shawkikjoha.finora

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import android.accessibilityservice.AccessibilityService
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso
import org.junit.Rule
import org.junit.Test

class FinoraNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun categoryDraftKeepsNameAndColorAcrossRecreation() {
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithText("Categories").performScrollTo().performClick()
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
        compose.onNodeWithText("Categories").performScrollTo().performClick()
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
        compose.onNodeWithText("Your money").assertIsDisplayed()
        compose.onNodeWithTag("settings").performScrollTo().performClick()
        compose.onNodeWithTag("settings-about").assertDoesNotExist()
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
        compose.onNodeWithTag("wealth-list").assertIsDisplayed()
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithText("Your money").assertIsDisplayed()
        compose.onNodeWithText("Categories").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Expenses").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Back to More").performClick()
        compose.onNodeWithText("Your money").assertIsDisplayed()
        compose.onNodeWithTag("nav-home").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Your finances").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Your finances").assertIsDisplayed()
    }

    @Test fun reminderSurvivesReopening() {
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithTag("reminders").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("new-reminder").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("new-reminder").performClick()
        compose.onNodeWithTag("reminder-title").performTextReplacement("Rent reminder")
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag("save-reminder").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Pause").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Pause").performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Resume").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithTag("reminders").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Resume").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Rent reminder").assertIsDisplayed()
        compose.onNodeWithText("Resume").performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Pause").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun csvImportCanBeDismissedBeforeReading() {
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithTag("settings").performScrollTo().performClick()
        compose.onNodeWithTag("import-csv").performScrollTo().performClick()
        compose.onNodeWithTag("csv-choose").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("confirm-import").assertDoesNotExist()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithTag("import-csv").assertIsDisplayed()
    }

    @Test fun csvExportOpensFromSettingsAndKeepsFiltersOnRotation() {
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithTag("settings").performScrollTo().performClick()
        compose.onNodeWithTag("export-csv").performScrollTo().performClick()
        compose.onNodeWithText("Custom").performScrollTo().performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Through  ", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("csv-account").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("csv-save").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Close").performScrollTo().performClick()
        compose.onNodeWithTag("export-csv").assertIsDisplayed()
    }

    @Test fun restoreCanBeCancelledBeforeFileSelection() {
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithTag("settings").performScrollTo().performClick()
        compose.onNodeWithTag("restore").performScrollTo().performClick()
        compose.onNodeWithText("Choose backup").assertIsDisplayed()
        compose.onNodeWithTag("restore-confirm").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        compose.onNodeWithTag("restore").assertIsDisplayed()
    }

    @Test fun cancellingAutomaticFolderPickerKeepsBackupsOff() {
        // Connect before creating popup windows. API 26 can dispatch to a detached popup on connection.
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithTag("settings").performScrollTo().performClick()
        compose.onNodeWithTag("backup").performScrollTo().performClick()
        compose.onNodeWithTag("automatic-backup").performScrollTo().performClick()
        compose.onNodeWithTag("choice-Frequency").performScrollTo().performClick()
        compose.onNodeWithTag("option-Frequency-MONTHLY").performScrollTo().performClick()
        compose.onNodeWithTag("auto-folder").performScrollTo().performClick()
        compose.waitUntil(20_000) {
            automation.rootInActiveWindow?.packageName?.toString()
                ?.endsWith(".documentsui", ignoreCase = true) == true
        }
        check(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Folder selection cancelled.")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Enable and back up").performScrollTo().assertIsNotEnabled()
        check((compose.activity.application as FinoraApplication).automatic.folder == null)
    }

    @Test fun backupRequiresMatchingPassphrases() {
        compose.onNodeWithTag("nav-more").performClick()
        compose.onNodeWithTag("settings").performScrollTo().performClick()
        compose.onNodeWithTag("backup").performScrollTo().performClick()
        compose.onNodeWithTag("backup-save").assertIsNotEnabled()
        compose.onNodeWithTag("backup-password").performTextReplacement("sample backup test")
        compose.onNodeWithTag("backup-confirm").performTextReplacement("different password")
        compose.onNodeWithTag("backup-save").assertIsNotEnabled()
        compose.onNodeWithTag("backup-confirm").performTextReplacement("sample backup test")
        Espresso.closeSoftKeyboard()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.onNodeWithTag("backup-save").assertIsEnabled().performScrollTo().performClick()
        // Exercise the system picker on the Android CI images without writing a file.
        compose.waitUntil(20_000) {
            automation.rootInActiveWindow?.packageName?.toString()
                ?.endsWith(".documentsui", ignoreCase = true) == true
        }
        check(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Backup cancelled.")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithTag("backup-save").assertIsNotEnabled()
        compose.onNodeWithText("Close").performScrollTo().performClick()
    }

    @Test fun planningToolsOpenFromMoreAndReturnToTheList() {
        compose.onNodeWithTag("nav-accounts").performClick()
        val tools = listOf("manage-savings" to "Savings", "deposits" to "DPS and fixed deposits",
            "goals" to "Financial goals")
        tools.forEach { (tag, _) -> compose.onNodeWithTag(tag).assertDoesNotExist() }
        compose.onNodeWithTag("nav-more").performClick()
        tools.forEach { (tag, title) ->
            compose.onNodeWithTag(tag).performScrollTo().performClick()
            compose.onNodeWithText("Close").assertIsDisplayed()
            if (tag == "manage-savings") {
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithTag("savings-list").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("savings-list").assertIsDisplayed()
            } else {
                compose.onNodeWithText(title).assertIsDisplayed()
            }
            compose.onNodeWithText("Close").performClick()
            compose.onNodeWithTag(tag).assertIsDisplayed()
        }
    }

    @Test fun annualReportRestoresWhileReloadingLedger() {
        compose.onNodeWithTag("nav-insights").performClick()
        fun await(tag: String) {
            compose.waitUntil(15000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        }
        await("insight-Overview")
        compose.onNodeWithTag("insight-Reports").assertDoesNotExist()
        compose.onNodeWithTag("nav-more").performClick()
        await("financial-reports")
        compose.onNodeWithTag("financial-reports").performScrollTo().performClick()
        await("report-YEAR")
        compose.onNodeWithTag("report-YEAR").performClick()
        compose.activityRule.scenario.recreate()
        await("report-list")
        compose.onNodeWithTag("report-YEAR").assertIsSelected()
        compose.onNodeWithText("Close").performClick()
        await("financial-reports")
        compose.onNodeWithTag("nav-more").assertIsSelected()
    }

    @Test fun activityQueryAndUnappliedFilterChoicesSurviveRecreation() {
        compose.onNodeWithTag("nav-activity").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("activity-search").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("activity-search").performTextReplacement("চা")
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag("activity-filters").performClick()
        // Establish the draft before recreating the window, independent of IME movement.
        compose.onNodeWithTag("filter-date-TODAY").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("filter-date-TODAY").assertIsSelected()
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
