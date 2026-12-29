package com.shawkikjoha.finora.data.repository

import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.LoanDirection.*
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RoomDebtTest {
    @Test fun grossBalancesAndReversalsAcrossRestart() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "debt-" + UUID.randomUUID()
        var db = FinoraDatabase.open(context, name)
        try {
            val day = LocalDate.now()
            val accounts = RoomAccountRepository(db)
            accounts.save(Account("cash", "Cash", AccountType.CASH, day, Bdt(1000000)))
            accounts.save(Account("bank", "Bank", AccountType.BANK, day))
            fun repo() = RoomDebtRepository(db)
            suspend fun record(id: String) = repo().observe().first().single { it.terms.id == id }
            suspend fun totals() = RoomWealthRepository(db).summary()
            suspend fun overview() = RoomTransactionRepository(db).observeOverview().first()
            suspend fun reject(block: suspend () -> Unit) {
                try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) { }
            }
            val lent = DebtTerms("lend", "Sam", LENT, Bdt(500000), Bdt(500000), day, null, "cash", true)
            repo().open(lent)
            reject { repo().open(lent) }
            assertEquals(Bdt(500000), totals().funds)
            assertEquals(Bdt(500000), totals().receivables)
            assertEquals(Bdt(1000000), totals().netWorth)
            val collection = DebtPayment("collect", day, Bdt(200000), Bdt(10000), account = "cash")
            repo().pay(record("lend"), collection)
            reject { repo().pay(record("lend"), collection) }
            assertEquals(Bdt(710000), overview().accounts.summary.balances["cash"])
            assertEquals(Bdt(300000), totals().receivables)
            assertEquals(Bdt(1010000), totals().netWorth)
            val dues = loanSchedule(Bdt(1000000), day.plusMonths(1), 5, LoanFrequency.MONTHLY,
                LoanMethod.FLAT, 30.toBigDecimal(), Bdt(5000))
            repo().open(DebtTerms("borrow", "sam", BORROWED, Bdt(1000000), Bdt(1000000), day, dues.last().date,
                "bank", true, "ঋণ", LoanMethod.FLAT, LoanFrequency.MONTHLY, 30.toBigDecimal(), dues))
            assertEquals(1, db.debts().parties().size)
            assertEquals(Bdt(1000000), totals().liabilities)
            assertEquals(Bdt(1010000), totals().netWorth)
            assertEquals(Bdt(10000), overview().accounts.summary.income)
            val bill = DebtPayment("pay", day, Bdt(200000), Bdt(25000), Bdt(5000), "bank", installment = 1)
            val before = record("borrow")
            repo().pay(before, bill)
            reject { repo().pay(before, bill.copy(id = "stale")) }
            reject { repo().pay(record("borrow"), bill.copy(id = "duplicate")) }
            reject { repo().pay(record("borrow"), bill.copy(id = "excess", principal = Bdt(800001), installment = null)) }
            assertEquals(Bdt(770000), overview().accounts.summary.balances["bank"])
            assertEquals(Bdt(800000), totals().liabilities)
            assertEquals(Bdt(30000), overview().accounts.summary.expenses)
            assertEquals(Bdt(980000), totals().netWorth)
            assertEquals(7, overview().history.size)
            assertEquals(7, overview().loanLinks.size)
            val ledger = RoomTransactionRepository(db)
            reject { ledger.delete(overview().history.first()) }
            db.close()
            db = FinoraDatabase.open(context, name)
            assertEquals("ঋণ", record("borrow").terms.notes)
            assertEquals(2, record("borrow").next!!.number)
            assertEquals(Bdt(980000), totals().netWorth)
            repo().reverse(record("borrow"))
            assertEquals(before, record("borrow"))
            assertEquals(Bdt(1000000), overview().accounts.summary.balances["bank"])
            assertEquals(Bdt.ZERO, overview().accounts.summary.expenses)
            assertEquals(Bdt(1010000), totals().netWorth)
            assertEquals(4, overview().history.size)
            val loss = DebtPayment("loss", day, Bdt(300000), note = "Forgiven", writeOff = true)
            repo().pay(record("lend"), loss)
            repo().update(record("lend"), "Closed", true)
            assertTrue(record("lend").archived)
            assertEquals(Bdt.ZERO, totals().receivables)
            assertEquals(Bdt(1710000), totals().funds)
            repo().update(record("lend"), "Restored", false)
            repo().reverse(record("lend"))
            repo().reverse(record("borrow"))
            assertEquals(Bdt.ZERO, totals().liabilities)
            assertEquals(Bdt(300000), totals().receivables)
            assertEquals(Bdt(1010000), totals().netWorth)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
