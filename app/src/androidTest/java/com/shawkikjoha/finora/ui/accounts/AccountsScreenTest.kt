package com.shawkikjoha.finora.ui.accounts

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.repository.RoomAccountRepository
import com.shawkikjoha.finora.data.repository.RoomTransactionRepository
import com.shawkikjoha.finora.domain.AccountType
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class AccountsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java,
    ).build()
    private val repository = RoomAccountRepository(db)
    private val transactions = RoomTransactionRepository(db)

    @Before fun render() {
        compose.setContent {
            FinoraTheme { AccountsRoute(repository, transactions, Modifier.fillMaxSize()) }
        }
        waitFor(hasText("Add account"))
        compose.onNodeWithText("Add account").performClick()
    }

    @After fun close() = db.close()

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun savedAccount() = runBlocking { repository.observe().first().rows.single().account }

    @Test fun unusedAccountRequiresHold() {
        compose.onNodeWithTag("account-name").performScrollTo().performTextReplacement("Spare")
        compose.onNodeWithTag("opening-amount").performScrollTo().performTextReplacement("25.00")
        compose.onNodeWithTag("save-account").performClick()
        waitFor(hasTestTag("account-total"))
        val id = savedAccount().id
        compose.onNodeWithTag("actions-$id").performScrollTo().performClick()
        compose.onNodeWithTag("delete-account-$id").performClick()
        waitFor(hasTestTag("confirm-delete-account"))
        compose.onNodeWithText("opening balance of ৳25.00", substring = true).assertExists()
        val confirm = compose.onNodeWithTag("confirm-delete-account")
        confirm.performTouchInput { click() }
        assertEquals(id, savedAccount().id)
        compose.mainClock.autoAdvance = false
        try {
            confirm.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(1100)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        waitFor(hasText("Account deleted"))
        waitFor(hasText("Add account"))
        assertEquals(0, runBlocking { repository.observe().first().rows.size })
    }

    @Test
    fun createCustomizeEditArchiveAndRestore() {
        // Keep the keyboard closed while tapping controls in the scrollable editor.
        compose.onNodeWithTag("choice-Account type").performScrollTo().performClick()
        compose.onNodeWithTag("option-Account type-MOBILE_WALLET").performScrollTo().performClick()
        compose.onNodeWithTag("choice-Account type").assertTextContains("Mobile wallet")
        compose.onNodeWithTag("icon-savings").performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Teal").performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithTag("account-name").performScrollTo().performTextReplacement("My wallet")
        compose.onNodeWithTag("opening-amount").performScrollTo().performTextReplacement("102.50")
        compose.onNodeWithTag("account-notes").performScrollTo().performTextReplacement("Personal")
        compose.onNodeWithTag("save-account").performClick()
        waitFor(hasTestTag("account-total"))
        val row = savedAccount()
        val active = compose.onNodeWithTag("active-filter").fetchSemanticsNode().boundsInRoot
        val archived = compose.onNodeWithTag("archived-filter").fetchSemanticsNode().boundsInRoot
        val sort = compose.onNodeWithTag("account-sort-slot").fetchSemanticsNode().boundsInRoot
        assertEquals(active.width, archived.width, 1f)
        assertEquals(compose.onNodeWithTag("account-list").fetchSemanticsNode().boundsInRoot.right - sort.right, active.left, 2f)
        assertEquals(AccountType.MOBILE_WALLET, row.type)
        assertEquals(Bdt(10_250), row.opening)
        assertEquals("savings", row.iconKey)
        assertEquals(0xFF006B58.toInt(), row.colorArgb ?: 0)
        assertEquals("Personal", row.notes)
        compose.onNodeWithTag("account-total").assertTextEquals("৳102.50")

        compose.onNodeWithTag("account-" + row.id).performClick()
        waitFor(hasTestTag("detail-balance"))
        compose.onNodeWithTag("detail-balance").assertTextEquals("৳102.50")
        compose.onNodeWithTag("account-name").assertDoesNotExist()
        compose.onNodeWithTag("account-details").performScrollToNode(hasTestTag("detail-notes"))
        compose.onNodeWithTag("detail-notes").assertTextEquals("Personal")
        compose.onNodeWithTag("account-details").performScrollToNode(hasTestTag("detail-edit"))
        compose.onNodeWithTag("detail-edit").performClick()
        compose.onNodeWithTag("account-name").performTextReplacement("Updated")
        compose.onNodeWithTag("opening-amount").performTextReplacement("-1.25")
        compose.onNodeWithTag("save-account").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("save-account").fetchSemanticsNodes().isEmpty() }
        // Notes may have scrolled the name and balance out of the lazy list.
        compose.onNodeWithTag("account-details").performScrollToIndex(0)
        waitFor(hasText("Updated") and hasTestTag("detail-name"))
        compose.onNodeWithTag("detail-balance").assertTextEquals("-৳1.25")
        compose.onNodeWithTag("account-back").performClick()
        waitFor(hasText("Updated") and hasTestTag("account-" + row.id))
        compose.onNodeWithTag("account-total").assertTextEquals("-৳1.25")
        compose.onNodeWithText("Negative balance").assertExists()
        compose.onNodeWithTag("actions-" + row.id).performScrollTo().performClick()
        compose.onNodeWithTag("archive-" + row.id).assertIsDisplayed().performClick()
        compose.onNodeWithTag("confirm-status").performClick()
        waitFor(hasText("No active accounts.", substring = true))
        compose.onNodeWithTag("account-total").assertTextEquals("-৳1.25")
        compose.onNodeWithTag("archived-filter").performClick()
        compose.onNodeWithTag("account-" + row.id).performScrollTo().performClick()
        waitFor(hasTestTag("detail-status"))
        compose.onNodeWithTag("confirm-status").assertDoesNotExist()
        compose.onNodeWithTag("quick-INCOME").assertDoesNotExist()
        compose.onNodeWithTag("detail-edit").assertDoesNotExist()
        compose.onNodeWithTag("detail-status").assertIsDisplayed().performClick()
        assertEquals(true, savedAccount().archived)
        compose.onNodeWithTag("confirm-status").performClick()
        waitFor(hasTestTag("archived-filter") and isNotSelected())
        waitFor(hasTestTag("actions-" + row.id))
        assertEquals(row.copy(name = "Updated", opening = Bdt(-125)), savedAccount())
    }

    @Test
    fun invalidDraftStaysOpenAndCanBeCorrected() {
        compose.onNodeWithTag("save-account").performClick()
        waitFor(hasTestTag("account-error"))
        compose.onNodeWithTag("account-name").performTextReplacement("Cash")
        compose.onNodeWithTag("opening-amount").performTextReplacement("1.234")
        compose.onNodeWithTag("save-account").performClick()
        waitFor(hasText("without commas", substring = true))
        assertEquals(0, runBlocking { db.accounts().all().size })
        compose.onNodeWithTag("opening-amount").performTextReplacement("১২.৫০")
        compose.onNodeWithTag("save-account").performClick()
        waitFor(hasTestTag("account-total"))
        compose.onNodeWithTag("account-total").assertTextEquals("৳12.50")
    }
}
