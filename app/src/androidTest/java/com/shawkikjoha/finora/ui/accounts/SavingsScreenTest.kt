package com.shawkikjoha.finora.ui.accounts

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.GoalEntity
import com.shawkikjoha.finora.data.repository.*
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Rule
import org.junit.Test

class SavingsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "savings-test-${java.util.UUID.randomUUID()}.db"
    private val db = FinoraDatabase.open(context, name)

    @After fun close() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test fun separatesLockedAndReservedSavingsAndPreselectsDepositDestination() {
        val accounts = RoomAccountRepository(db)
        val wealth = RoomWealthRepository(db)
        val transactions = RoomTransactionRepository(db)
        val account = Account("s", "Travel", AccountType.SAVINGS, LocalDate.of(2020, 1, 1), Bdt(1800000))
        runBlocking {
            accounts.save(account)
            accounts.save(account.copy(id = "d", name = "DPS", type = AccountType.DEPOSIT, opening = Bdt(400000)))
            accounts.save(account.copy(id = "c", name = "Cash", type = AccountType.CASH))
            db.wealth().addGoal(GoalEntity("g", "Goal", 900000))
            wealth.allocate(SavingsAllocation("a", "g", "s", Bdt(800000)))
        }
        compose.setContent { FinoraTheme { SavingsScreen(transactions, {}, {}, wealth) } }
        compose.waitUntil(15000) { compose.onAllNodesWithTag("savings-total").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("savings-total").assertTextEquals("৳22,000.00")
        compose.onAllNodesWithText("৳10,000.00").onFirst().assertIsDisplayed()
        compose.onNodeWithTag("savings-list").performScrollToNode(hasTestTag("deposit-s"))
        compose.onNodeWithTag("deposit-s").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("tx-destination").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("tx-destination").assert(hasText("Travel", substring = true))
    }

    @Test fun createGoalWithInitialSavingsAndReleaseWithoutPostingCash() {
        val goals = RoomGoalRepository(db)
        val wealth = RoomWealthRepository(db)
        val transactions = RoomTransactionRepository(db)
        runBlocking {
            RoomAccountRepository(db).save(Account("s", "Savings", AccountType.SAVINGS,
                LocalDate.of(2020, 1, 1), Bdt(5000000)))
        }
        var ledgerRequested = false
        val tracked = object : TransactionRepository by transactions {
            override fun observeOverview(): kotlinx.coroutines.flow.Flow<FinanceOverview> {
                ledgerRequested = true
                return transactions.observeOverview()
            }
        }
        val loadError = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(com.shawkikjoha.finora.R.string.sv_load_error)
        compose.setContent { FinoraTheme { GoalScreen(goals, wealth, tracked) {} } }
        fun awaitTag(tag: String) {
            try {
                compose.waitUntil(15000) {
                    compose.onNodeWithText(loadError).assertDoesNotExist()
                    compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
                }
            } catch (timeout: ComposeTimeoutException) {
                val roots = compose.onAllNodes(isRoot()).fetchSemanticsNodes()
                throw AssertionError("Waiting for $tag. Roots " + roots.indices.joinToString {
                    compose.onAllNodes(isRoot())[it].printToString()
                }, timeout)
            }
        }
        fun fill(label: Int, value: String) {
            compose.onNodeWithTag("goal-field-" + label).performScrollTo().performTextReplacement(value)
        }
        awaitTag("new-goal")
        compose.runOnIdle { org.junit.Assert.assertFalse(ledgerRequested) }
        compose.onNodeWithTag("new-goal").performClick()
        awaitTag("save-goal")
        val field = "Preferred savings account (optional)"
        compose.onNodeWithTag("choice-$field").performScrollTo().performClick()
        compose.onNodeWithTag("option-$field-").performClick()
        compose.onNodeWithTag("choice-$field").assertTextContains("None").performClick()
        compose.onNodeWithTag("option-$field-s").performClick()
        compose.runOnIdle { org.junit.Assert.assertTrue(ledgerRequested) }
        fill(com.shawkikjoha.finora.R.string.goal_name, "Tuition")
        fill(com.shawkikjoha.finora.R.string.goal_target, "100000")
        fill(com.shawkikjoha.finora.R.string.goal_initial, "৩৫০০০")
        compose.onNodeWithTag("save-goal").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithText("Tuition").fetchSemanticsNodes().isNotEmpty() &&
            compose.onAllNodesWithTag("save-goal").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Tuition").performClick()
        awaitTag("goal-RELEASE")
        compose.onNodeWithTag("goal-RELEASE").performScrollTo().performClick()
        awaitTag("save-goal")
        fill(com.shawkikjoha.finora.R.string.goal_amount, "5000")
        compose.onNodeWithTag("save-goal").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithTag("save-goal").fetchSemanticsNodes().isEmpty() }
        runBlocking {
            org.junit.Assert.assertEquals(Bdt(3000000), wealth.reserved("s"))
            org.junit.Assert.assertTrue(transactions.observeAll().first().isEmpty())
        }
    }

    @Test fun openDpsWithoutPostingFutureInstallments() {
        val deposits = RoomDepositRepository(db)
        val transactions = RoomTransactionRepository(db)
        val accounts = RoomAccountRepository(db)
        runBlocking {
            accounts.save(Account("d", "Deposit", AccountType.DEPOSIT, LocalDate.of(2020,1,1)))
            accounts.save(Account("c", "Cash", AccountType.CASH, LocalDate.of(2020,1,1), Bdt(5000000)))
        }
        var ledgerRequests = 0
        val tracked = object : TransactionRepository by transactions {
            override fun observeOverview(): kotlinx.coroutines.flow.Flow<FinanceOverview> {
                ledgerRequests++
                return transactions.observeOverview()
            }
        }
        compose.setContent { FinoraTheme { DepositScreen(deposits, tracked) {} } }
        fun awaitText(text: String) {
            compose.waitUntil(15000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        }
        try {
            compose.waitUntil(15000) {
                compose.onNodeWithText("Couldn’t load deposits", substring = true).assertDoesNotExist()
                compose.onAllNodesWithTag("new-dps").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (timeout: ComposeTimeoutException) {
            val roots = compose.onAllNodes(isRoot())
            throw AssertionError(roots.fetchSemanticsNodes().indices.joinToString { roots[it].printToString() }, timeout)
        }
        compose.runOnIdle { org.junit.Assert.assertEquals(0, ledgerRequests) }
        compose.onNodeWithTag("new-dps").assertTextEquals("New DPS").assertIsEnabled().performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithTag("deposit-save").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { org.junit.Assert.assertEquals(1, ledgerRequests) }
        compose.onNodeWithTag("Institution").performScrollTo().performTextReplacement("Test Bank")
        compose.onNodeWithTag("Monthly installment (BDT)").performScrollTo().performTextReplacement("২০০০")
        compose.onNodeWithTag("deposit-save").performClick()
        awaitText("DPS · Test Bank")
        compose.onNodeWithText("DPS · Test Bank").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithTag("deposit-details").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("deposit-details").performScrollToNode(hasText("Pay installments"))
        awaitText("Pay installments")
        compose.runOnIdle { org.junit.Assert.assertEquals(1, ledgerRequests) }
        runBlocking {
            org.junit.Assert.assertEquals(Bdt(2400000), deposits.observe().first().single().terms.total)
            org.junit.Assert.assertTrue(transactions.observeAll().first().isEmpty())
        }
    }
}
