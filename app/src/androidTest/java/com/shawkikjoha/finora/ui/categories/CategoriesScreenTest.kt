package com.shawkikjoha.finora.ui.categories

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.repository.RoomCategoryRepository
import com.shawkikjoha.finora.domain.CategoryKind
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CategoriesScreenTest {
    @get:Rule val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java,
    ).build()
    private val repository = RoomCategoryRepository(db)

    @Before fun render() {
        compose.setContent {
            FinoraTheme { CategoriesRoute(repository, com.shawkikjoha.finora.data.repository.RoomTransactionRepository(db), Modifier.fillMaxSize()) }
        }
        waitFor(hasTestTag("add-category"))
    }

    @After fun close() = db.close()

    private fun waitFor(matcher: SemanticsMatcher) {
        try {
            compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        } catch (timeout: ComposeTimeoutException) {
            throw AssertionError("Waiting for ${matcher.description}\n" + compose.onRoot().printToString(), timeout)
        }
    }

    @Test fun createCustomizeEditArchiveAndRestore() {
        compose.onNodeWithTag("add-category").assertIsDisplayed().performClick()
        // Check both controls before focusing the name field can resize the dialog.
        compose.onNodeWithTag("category-icon-food").performScrollTo().assertIsDisplayed()
            .performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Teal").performScrollTo().assertIsDisplayed()
            .performClick().assertIsSelected()
        compose.onNodeWithTag("category-name").performScrollTo().performTextReplacement("A test")
        compose.onNodeWithTag("confirm-category").performClick()
        waitFor(hasContentDescription("Archive A test"))
        val row = runBlocking { repository.observe().first().single { it.name == "A test" } }
        assertEquals(CategoryKind.EXPENSE, row.kind)
        assertEquals("food", row.iconKey)
        assertEquals(0xFF006B58.toInt(), row.colorArgb ?: 0)

        compose.onNodeWithText("A test").assertIsDisplayed().performClick()
        compose.onNodeWithTag("category-icon-food").assertIsSelected()
        compose.onNodeWithContentDescription("Teal").assertIsSelected()
        compose.onNodeWithTag("category-name").performTextReplacement("A changed")
        compose.onNodeWithTag("confirm-category").performClick()
        waitFor(hasContentDescription("Archive A changed"))
        compose.onNodeWithContentDescription("Archive A changed").performClick()
        compose.onNodeWithTag("confirm-category").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Archive A changed").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithTag("confirm-category").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Archived").performClick()
        waitFor(hasContentDescription("Restore A changed"))
        compose.onNodeWithContentDescription("Restore A changed").performClick()
        compose.onNodeWithTag("confirm-category").performClick()
        waitFor(hasText("No archived categories in this group."))
        compose.onNodeWithText("Archived").performClick()
        waitFor(hasContentDescription("Archive A changed"))
        assertEquals(row.copy(name = "A changed"), runBlocking {
            repository.observe().first().single { it.id == row.id }
        })
    }

    @Test fun incomeRejectsDuplicateAndAllowsCorrection() {
        compose.onNodeWithText("Income").performClick()
        compose.onNodeWithTag("add-category").assertIsDisplayed().performClick()
        compose.onNodeWithTag("category-name").performTextReplacement(" salary ")
        compose.onNodeWithTag("confirm-category").performClick()
        waitFor(hasText("That name is already used", substring = true))
        compose.onNodeWithText("That name is already used", substring = true).assert(
            SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.LiveRegion,
                androidx.compose.ui.semantics.LiveRegionMode.Polite))
        compose.onNodeWithTag("category-name").performTextReplacement("A bonus")
        compose.onNodeWithTag("confirm-category").performClick()
        waitFor(hasContentDescription("Archive A bonus"))
        compose.onNodeWithText("A bonus").assertIsDisplayed()
        compose.onNodeWithText("Expenses").performClick()
        compose.onNodeWithText("A bonus").assertDoesNotExist()
        val row = runBlocking { repository.observe().first().single { it.name == "A bonus" } }
        assertEquals(CategoryKind.INCOME, row.kind)
    }
}
