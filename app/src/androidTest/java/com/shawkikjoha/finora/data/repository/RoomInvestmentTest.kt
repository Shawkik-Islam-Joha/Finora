package com.shawkikjoha.finora.data.repository

import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.GoalEntity
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.InvestmentAction.*
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RoomInvestmentTest {
    @Test fun accountLinksAndBasisSurviveReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "investments-" + UUID.randomUUID()
        var db = FinoraDatabase.open(context, name)
        try {
            val today = LocalDate.now().minusDays(1)
            val repo = RoomInvestmentRepository(db)
            val ledger = RoomTransactionRepository(db)
            val wealth = RoomWealthRepository(db)
            val info = AssetInfo("Shares", AssetClass.SHARES, "share", 50.toBigDecimal())
            val buy = InvestmentEntry("buy", today, PURCHASE, 10.toBigDecimal(), Bdt(9900), Bdt(100), account = "s")
            val sale = InvestmentEntry("sell", today, SALE, 4.toBigDecimal(), Bdt(5100), Bdt(100), account = "s")
            val payout = InvestmentEntry("pay", today, DIVIDEND, amount = Bdt(300), account = "s")
            suspend fun row() = repo.observe().first().single()
            suspend fun reject(block: suspend () -> Unit) {
                try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) { }
            }
            RoomAccountRepository(db).save(Account("s", "Savings", AccountType.SAVINGS, today, Bdt(20000)))
            db.wealth().addGoal(GoalEntity("goal", "Travel", 20000))
            wealth.allocate(SavingsAllocation("reserve", "goal", "s", Bdt(10000)))
            reject { repo.save(info, buy.copy(id = "bad", fees = Bdt(101))) }
            assertNull(db.wealth().event("bad"))
            assertTrue(repo.observe().first().isEmpty())
            repo.save(info, buy)
            reject { repo.save(info, buy) }
            assertNull(wealth.summary().netWorth)
            assertEquals(Bdt(10000), wealth.summary().funds)
            reject { ledger.delete(ledger.find("buy")!!) }
            val before = row()
            repo.save(info, InvestmentEntry("quote", today, UNIT, amount = Bdt(3000)), before)
            reject { repo.save(info, sale, before) }
            reject { repo.save(info, sale.copy(quantity = 11.toBigDecimal()), row()) }
            repo.save(info, sale, row())
            repo.save(info, payout, row())
            reject { repo.save(info, payout, row()) }
            reject { ledger.delete(ledger.find("pay")!!) }
            val overview = ledger.observeOverview().first()
            assertEquals(setOf("buy", "sell", "pay"), overview.investmentLinks)
            assertEquals(Bdt(15300), overview.accounts.summary.savings)
            assertEquals(Bdt(300), overview.accounts.summary.income)
            assertEquals(Bdt.ZERO, overview.accounts.summary.expenses)
            assertEquals(Bdt(24300), wealth.summary().netWorth)
            repo.edit(row(), "শেয়ার", "shares")
            db.close()
            db = FinoraDatabase.open(context, name)
            val reopened = RoomInvestmentRepository(db)
            suspend fun saved() = reopened.observe().first().single()
            assertEquals("শেয়ার", saved().info.name)
            assertEquals(Bdt(6000), saved().position.basis)
            assertEquals(Bdt(1000), saved().realized)
            assertEquals(Bdt(3000), saved().unrealized)
            assertEquals(Bdt(300), saved().dividends)
            reopened.reverse(saved())
            val savings = RoomWealthRepository(db)
            savings.allocate(SavingsAllocation("extra", "goal", "s", Bdt(1)))
            reject { reopened.reverse(saved()) }
            assertEquals(Bdt(15000), savings.summary().funds)
            assertTrue(db.wealth().linked("sell"))
            assertEquals(Bdt(6000), saved().position.basis)
            savings.allocate(SavingsAllocation("release", "goal", "s", Bdt(-1)))
            repeat(3) { reopened.reverse(saved()) }
            assertTrue(reopened.observe().first().isEmpty())
            assertTrue(RoomTransactionRepository(db).observeAll().first().isEmpty())
            assertEquals(Bdt(20000), RoomWealthRepository(db).summary().netWorth)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
