package com.shawkikjoha.finora.ui.transactions

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.repository.RoomAccountRepository
import com.shawkikjoha.finora.data.repository.RoomCategoryRepository
import com.shawkikjoha.finora.data.repository.RoomTransactionRepository
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.FinoraApp
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FinanceScreenTest {
    @get:Rule val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java,
    ).build()
    private val accounts = RoomAccountRepository(db)
    private val categories = RoomCategoryRepository(db)
    private val transactions = RoomTransactionRepository(db)
    private val cash = Account("cash", "Cash", AccountType.CASH, LocalDate.of(2020, 1, 1), Bdt(10_000))
    private val savings = Account("save", "Reserve", AccountType.SAVINGS, cash.openedOn)

    @After fun close() = db.close()

    private fun render(vararg initial: Account) {
        runBlocking { initial.forEach { accounts.save(it) } }
        compose.setContent { FinoraTheme { FinoraApp(accounts, categories, transactions) } }
        waitFor(hasTestTag("finance-list"))
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun select(field: String, id: String) {
        compose.onNodeWithTag(field).performScrollTo()
        tap(field)
        compose.onNodeWithTag("tx-options").performScrollToNode(hasTestTag("option-$id"))
        tap("option-$id")
    }

    private fun start(kind: TransactionKind, amount: String) {
        compose.onNodeWithTag("add-tx").assertIsDisplayed().performClick()
        tap("kind-" + kind.name)
        compose.onNodeWithTag("tx-amount").performTextReplacement(amount)
    }

    private fun total(tag: String, text: String) {
        waitFor(hasTestTag(tag) and hasText(text))
        compose.onNodeWithTag(tag).assertTextEquals(text)
    }

    private fun saved() = runBlocking { transactions.observeAll().first() }

    @Test fun lastTransactionAndDescriptionClearTheAddButton() {
        runBlocking {
            accounts.save(cash)
            val time = System.currentTimeMillis() - 100
            repeat(14) { index ->
                transactions.create(LedgerEntry("item-$index", cash.id, TransactionKind.EXPENSE,
                    Bdt(1), time + index), "Note $index")
            }
        }
        render()
        tap("nav-activity")
        compose.onNodeWithTag("finance-list").performScrollToNode(hasTestTag("tx-item-0"))
        val row = compose.onNodeWithTag("tx-item-0").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val add = compose.onNodeWithTag("add-tx").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("Note 0").assertIsDisplayed()
        compose.onNodeWithTag("tx-amount-item-0").assertTextEquals("−৳0.01")
        assertTrue(row.bottom <= add.top)
    }

    @Test fun emptyAndArchivedAccountsKeepHistoryWithoutOfferingNewEntries() {
        render()
        compose.onNodeWithTag("add-tx").assertDoesNotExist()
        tap("go-accounts")
        waitFor(hasText("No accounts yet"))
        runBlocking {
            accounts.save(cash)
            transactions.create(LedgerEntry("old", cash.id, TransactionKind.INCOME, Bdt(120), System.currentTimeMillis()))
            accounts.setArchived(cash, true)
        }
        tap("nav-home")
        total("home-archived", "৳101.20")
        total("home-available", "৳0.00")
        compose.onNodeWithTag("add-tx").assertDoesNotExist()
        tap("nav-activity")
        waitFor(hasTestTag("tx-old"))
        compose.onNodeWithTag("tx-amount-old").assertTextEquals("+৳1.20")
    }

    @Test fun recordsIncomeAndExpenseWithExactAmountsAndMatchingCategories() {
        render(cash)
        total("home-total", "৳100.00")
        start(TransactionKind.INCOME, "৫০.০৫")
        select("tx-category", "income.salary")
        compose.onNodeWithTag("tx-note").performScrollTo().performTextReplacement("Sample")
        tap("save-tx")
        total("home-income", "৳50.05")
        total("home-total", "৳150.05")
        start(TransactionKind.EXPENSE, "10.01")
        select("tx-category", "expense.food")
        tap("save-tx")
        total("home-expenses", "৳10.01")
        total("home-available", "৳140.04")
        tap("nav-activity")
        val rows = saved()
        assertEquals(2, rows.size)
        assertEquals("expense.food", rows.first().entry.categoryId)
        assertEquals("income.salary", rows.last().entry.categoryId)
        assertEquals("Sample", rows.last().description)
        compose.onNodeWithTag("tx-amount-" + rows.first().entry.id).assertTextEquals("−৳10.01")
        compose.onNodeWithText("Salary").assertExists()
        tap("nav-accounts")
        total("account-total", "৳140.04")
    }

    @Test fun transferFromActivityUpdatesBalancesWithoutCountingIncomeOrExpenses() {
        render(cash, savings)
        tap("nav-activity")
        compose.onNodeWithText("No transactions yet").assertExists()
        start(TransactionKind.TRANSFER, "25.75")
        compose.onNodeWithTag("tx-category").assertDoesNotExist()
        select("tx-source", "cash")
        tap("save-tx")
        waitFor(hasTestTag("tx-error"))
        assertTrue(saved().isEmpty())
        select("tx-destination", "save")
        tap("save-tx")
        waitFor(hasText("Cash → Reserve"))
        assertEquals(1, saved().size)
        tap("nav-home")
        total("home-available", "৳74.25")
        total("home-savings", "৳25.75")
        total("home-total", "৳100.00")
        total("home-income", "৳0.00")
        total("home-expenses", "৳0.00")
    }

    @Test fun validationPreservesDraftAndDiscardDoesNotPost() {
        render(cash)
        start(TransactionKind.EXPENSE, "1.234")
        tap("save-tx")
        waitFor(hasTestTag("tx-error"))
        compose.onNodeWithTag("tx-amount").performTextReplacement("101")
        waitFor(hasText("negative balance", substring = true))
        tap("cancel-tx")
        compose.onNodeWithText("Discard").performClick()
        compose.onNodeWithTag("tx-amount").assertDoesNotExist()
        assertTrue(saved().isEmpty())
        total("home-total", "৳100.00")
    }
}
