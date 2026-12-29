package com.shawkikjoha.finora.ui.accounts

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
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
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java).build()

    @After fun close() = db.close()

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
        compose.setContent { FinoraTheme { GoalScreen(goals, wealth, transactions) {} } }
        fun awaitTag(tag: String) {
            compose.waitUntil(15000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        }
        fun fill(label: Int, value: String) {
            compose.onNodeWithTag("goal-field-" + label).performScrollTo().performTextReplacement(value)
        }
        awaitTag("new-goal")
        compose.onNodeWithTag("new-goal").performClick()
        awaitTag("save-goal")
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
}
