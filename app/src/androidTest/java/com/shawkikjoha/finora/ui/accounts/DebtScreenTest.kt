package com.shawkikjoha.finora.ui.accounts

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.repository.*
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DebtScreenTest {
    @get:Rule val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
        FinoraDatabase::class.java).build()
    private val debts = RoomDebtRepository(db)
    private val ledger = RoomTransactionRepository(db)

    @After fun close() = db.close()

    private fun awaitText(text: String) {
        compose.waitUntil(15000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun field(label: String, value: String) {
        compose.onNodeWithTag(label).performScrollTo().performTextReplacement(value)
    }

    private fun save() {
        compose.onNodeWithTag("save-debt").assertIsEnabled().performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithTag("save-debt").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun openingBalanceCollectionAndCorrection() {
        runBlocking {
            RoomAccountRepository(db).save(Account("c", "Cash", AccountType.CASH, LocalDate.now()))
        }
        var ledgerRequested = false
        val tracked = object : TransactionRepository by ledger {
            override fun observeOverview(): kotlinx.coroutines.flow.Flow<FinanceOverview> {
                ledgerRequested = true
                return ledger.observeOverview()
            }
        }
        compose.setContent { FinoraTheme { DebtScreen(debts, tracked) {} } }
        val failed = hasText("Couldn’t load debts", substring = true)
        compose.waitUntil(15000) {
            compose.onAllNodes(hasTestTag("new-debt") or failed).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(failed).assertDoesNotExist()
        compose.runOnIdle { assertFalse(ledgerRequested) }
        compose.onNodeWithTag("new-debt").assertContentDescriptionEquals("Add lending")
            .assertIsDisplayed().assertHasClickAction().performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithTag("save-debt").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { assertTrue(ledgerRequested) }
        field("Person or institution", "Sam")
        field("Original principal (৳)", "৫০০০")
        save()
        awaitText("Outstanding ৳5,000.00")
        runBlocking { assertTrue(ledger.observeAll().first().isEmpty()) }
        compose.onNodeWithText("Outstanding ৳5,000.00").performClick()
        awaitText("Collect")
        compose.onNodeWithText("Collect").performScrollTo().performClick()
        field("Principal (৳)", "2000")
        field("Interest (৳)", "100")
        compose.onNodeWithText("Remaining principal · ৳3,000.00").assertExists()
        save()
        awaitText("Outstanding ৳3,000.00")
        compose.onNodeWithTag("debt-list").performScrollToNode(hasText("Edit last payment"))
        compose.onNodeWithText("Edit last payment").performScrollTo().performClick()
        field("Principal (৳)", "5000.01")
        compose.onNodeWithTag("save-debt").assertIsNotEnabled()
        field("Principal (৳)", "1500")
        compose.onNodeWithText("Cash · ৳2,100.00 → ৳1,600.00").assertExists()
        save()
        awaitText("Outstanding ৳3,500.00")
        runBlocking {
            assertEquals(Bdt(160000), ledger.observeOverview().first().accounts.summary.total)
            assertEquals(1, debts.observe().first().single().history.size)
        }
    }
}
