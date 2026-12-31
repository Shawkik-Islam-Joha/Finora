package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.GoalEntity
import com.shawkikjoha.finora.domain.*
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class ReleasePortfolioTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "release-" + UUID.randomUUID() + ".db"

    @Test fun mixedPortfolioReconcilesAfterReopening() = runBlocking {
        val today = LocalDate.now()
        val day = today.minusDays(2)
        var db = FinoraDatabase.open(context, name)
        try {
            val accounts = RoomAccountRepository(db)
            accounts.save(Account("c", "Cash", AccountType.CASH, day, Bdt(1000000)))
            accounts.save(Account("s", "Savings", AccountType.SAVINGS, day, Bdt(200000)))
            accounts.save(Account("d", "DPS", AccountType.DEPOSIT, day))
            db.wealth().addGoal(GoalEntity("g", "শিক্ষা", 80000))
            RoomWealthRepository(db).allocate(SavingsAllocation("hold", "g", "s", Bdt(50000)))
            val deposits = RoomDepositRepository(db)
            deposits.open(DepositTerms("plan", "d", "c", "Bank", day, day.plusYears(1),
                Bdt(100000), day.dayOfMonth, 12, "8", quote = Bdt(1300000)))
            deposits.post("plan", DepositEvent("fund", DepositOperation.PAY, day, Bdt(100000)))
            deposits.post("plan", DepositEvent("coupon", DepositOperation.INTEREST, day, Bdt(5000), Bdt(200)))

            val metals = RoomMetalRepository(db)
            val lot = MetalLot("Ring", "Gold", "Jewelry", 22.toBigDecimal(), 16.toBigDecimal(),
                BigDecimal.ZERO, WeightUnit.ANA, Bdt(75000), Bdt.ZERO, Bdt.ZERO, "সোনা")
            metals.acquire("ring", lot, day, MetalAction.OPENING, null)
            assertNull(RoomWealthRepository(db).summary().netWorth)
            metals.price(metals.observe().first().single(), "rate", day, WeightUnit.BHORI, Bdt(100000), 10.toBigDecimal())

            val assets = RoomInvestmentRepository(db)
            val info = AssetInfo("Equity", AssetClass.SHARES, "share", 50.toBigDecimal())
            suspend fun asset() = assets.observe().first().single()
            assets.save(info, InvestmentEntry("buy", day, InvestmentAction.PURCHASE,
                3.toBigDecimal(), Bdt(30000), Bdt(1), account = "c"))
            assets.save(info, InvestmentEntry("quote", day, InvestmentAction.UNIT, amount = Bdt(25001)), asset())
            assets.save(info, InvestmentEntry("sell", day, InvestmentAction.SALE,
                BigDecimal.ONE, Bdt(15000), Bdt(100), account = "c"), asset())
            assertEquals(Bdt(20001), asset().position.basis)

            val loans = RoomDebtRepository(db)
            suspend fun loan(id: String) = loans.observe().first().single { it.terms.id == id }
            loans.open(DebtTerms("out", "Sam", LoanDirection.LENT, Bdt(80000), Bdt(80000), today, null, "c", true))
            loans.pay(loan("out"), DebtPayment("collect", today, Bdt(20000), Bdt(1000), account = "c"))
            // Independent expected schedule. 12% flat annual interest on 20,000 BDT.
            val dues = List(4) { LoanDue(today.plusMonths(it + 1L), Bdt(500000), Bdt(20000), Bdt(100)) }
            loans.open(DebtTerms("in", "Bank", LoanDirection.BORROWED, Bdt(2000000), Bdt(2000000),
                today, dues.last().date, "c", false, method = LoanMethod.FLAT, rate = 12.toBigDecimal(), schedule = dues))
            loans.pay(loan("in"), DebtPayment("pay", today, Bdt(500000), Bdt(20000), Bdt(100), "c", installment = 1))

            // The posted cash, reserved savings and funded deposit must each survive a deletion attempt.
            for (row in accounts.observe().first().rows) {
                val failure = runCatching { accounts.delete(row.account) }.exceptionOrNull()
                assertEquals(row.account.id, AccountIssue.LINKED, (failure as AccountException).issue)
            }
            val before = RoomWealthRepository(db).dashboard()
            db.close()
            db = FinoraDatabase.open(context, name)
            val after = RoomWealthRepository(db).dashboard()
            assertEquals(before, after)
            // Poisha. Keep the oracle independent of production formulas and linked transfer IDs.
            assertEquals(mapOf("c" to Bdt(310599), "s" to Bdt(200000), "d" to Bdt(100000)), after.point.ledger.balances)
            assertEquals(Bdt(6000), after.point.ledger.income)
            assertEquals(Bdt(20300), after.point.ledger.expenses)
            assertEquals(50000.toBigInteger(), after.reserved)
            assertEquals(100000.toBigInteger(), after.locked)
            assertEquals(90000.toBigInteger(), after.point.metals)
            assertEquals(4900.toBigInteger(), after.point.realized)
            assertEquals(20000.toBigInteger(), after.point.unrealized)
            assertEquals(Bdt(610599), after.point.summary.funds)
            assertEquals(Bdt(115001), after.point.summary.pricedAssets)
            assertEquals(Bdt(60000), after.point.summary.receivables)
            assertEquals(Bdt(1500000), after.point.summary.liabilities)
            assertEquals(Bdt(785600), after.point.summary.totalAssets)
            assertEquals(Bdt(-714400), after.point.summary.netWorth)
            val period = ReportPeriod(day, today.plusDays(1))
            val report = RoomWealthRepository(db).analytics(StatementRange.CUSTOM.comparison(period)).selected
            assertEquals(100000.toBigInteger(), report.dps)
            assertEquals(500000.toBigInteger(), report.repaid)
            assertEquals(20000.toBigInteger(), report.recovered)
            assertEquals(520100.toBigInteger(), report.debtService)
            assertEquals(610599.toBigInteger(), report.statements.all.closing)
            assertEquals(Bdt(-714400), report.closing.summary.netWorth)
            assertTrue((report.statements.individual.values + report.statements.all).all { it.difference.signum() == 0 })
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun cancellationAfterLinkedWriteRollsBackAndAllowsExactlyOneRetry() = runBlocking {
        val day = LocalDate.now().minusDays(1)
        var db = FinoraDatabase.open(context, name)
        try {
            val accounts = RoomAccountRepository(db)
            accounts.save(Account("c", "Cash", AccountType.CASH, day, Bdt(10000)))
            accounts.save(Account("s", "Savings", AccountType.SAVINGS, day))
            db.wealth().addGoal(GoalEntity("g", "Travel", 10000))
            val command = SavingsAllocation("retry", "g", "s", Bdt(2500), Funding.Transfer("c"))
            val ready = CompletableDeferred<Unit>()
            val writer = launch(Dispatchers.IO) {
                db.withTransaction {
                    RoomWealthRepository(db).allocate(command)
                    check(db.wealth().linked("retry"))
                    ready.complete(Unit)
                    awaitCancellation()
                }
            }
            withTimeout(15000) { ready.await() }
            writer.cancelAndJoin()
            db.close()
            db = FinoraDatabase.open(context, name)
            assertNull(db.wealth().event("retry"))
            assertFalse(db.wealth().linked("retry"))
            val repo = RoomWealthRepository(db)
            assertEquals(Bdt.ZERO, repo.reserved("s"))
            assertTrue(RoomTransactionRepository(db).observeAll().first().isEmpty())
            repo.allocate(command)
            assertEquals(Bdt(2500), repo.reserved("s"))
            assertEquals(1, RoomTransactionRepository(db).observeAll().first().size)
            assertEquals(Bdt(10000), repo.summary().netWorth)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
