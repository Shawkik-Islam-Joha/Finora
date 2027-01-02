package com.shawkikjoha.finora.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.home.DashboardReport
import com.shawkikjoha.finora.ui.home.Selection
import com.shawkikjoha.finora.ui.transactions.*
import java.math.BigInteger
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class FinancialReconciliationTest {
    private val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
        FinoraDatabase::class.java).build()
    private val zone = ZoneId.of("Asia/Dhaka")
    private val feb = LocalDate.of(2024, 2, 1)
    private val march = feb.plusMonths(1)
    private val today = march.plusDays(15)
    private val clock = Clock.fixed(today.atTime(12, 0).atZone(zone).toInstant(), zone)
    private val tx = RoomTransactionRepository(db, clock)
    private val accounts = RoomAccountRepository(db, clock)
    private val wealth = RoomWealthRepository(db, clock)
    private val budgets = RoomBudgetRepository(db)
    private fun midnight(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()

    @After fun close() = db.close()

    private suspend fun openAccounts() {
        accounts.save(Account("c", "Cash", AccountType.CASH, feb.minusMonths(1), Bdt(10000)))
        accounts.save(Account("s", "Savings", AccountType.SAVINGS, feb.minusMonths(1), Bdt(2000)))
    }

    @Test fun editDeleteAndUndoKeepBothLegsInBalance() = runBlocking {
        openAccounts()
        suspend fun checkFunds(cash: Long, saved: Long, total: Long, rows: Int) {
            val data = tx.observeOverview().first()
            assertEquals(rows, data.history.size)
            assertEquals(mapOf("c" to Bdt(cash), "s" to Bdt(saved)), data.accounts.summary.balances)
            assertEquals(Bdt(total), data.accounts.summary.total)
            assertEquals(Bdt(total), wealth.summary().netWorth)
            val book = wealth.analytics(StatementRange.MONTH.comparison(ReportPeriod(feb, march))).selected.statements
            assertEquals(total.toBigInteger(), book.all.closing)
            assertEquals(BigInteger.ZERO, book.all.transfers)
            assertTrue((book.individual.values + book.all).all { it.difference == BigInteger.ZERO })
        }
        checkFunds(10000, 2000, 12000, 0)
        val at = midnight(feb)
        tx.create(LedgerEntry("salary", "c", TransactionKind.INCOME, Bdt(1250), at))
        assertNull(TransactionDraft(amount = "১২০.০০৫").parsedAmount())
        val amount = requireNotNull(TransactionDraft(amount = "১২০.০১").parsedAmount())
        val spent = tx.create(LedgerEntry("tea", "c", TransactionKind.EXPENSE, amount, at + 1), "চা")
        checkFunds(-751, 2000, 1249, 2)
        tx.update(spent, spent.entry.copy(amount = Bdt(10001)))
        checkFunds(1249, 2000, 3249, 2)
        val moved = tx.create(LedgerEntry("move", "s", TransactionKind.TRANSFER, Bdt(500), at + 2, "c"))
        checkFunds(1749, 1500, 3249, 3)
        val undo = tx.delete(moved)
        checkFunds(1249, 2000, 3249, 2)
        undo.restore()
        checkFunds(1749, 1500, 3249, 3)
        val repeated = runCatching { undo.restore() }.exceptionOrNull()
        assertEquals(LedgerError.ENTRY_CHANGED, (repeated as LedgerViolation).reason)
        checkFunds(1749, 1500, 3249, 3)
    }

    @Test fun leapDayAndRolloverAgreeAcrossViews() = runBlocking {
        openAccounts()
        val first = midnight(feb)
        val next = midnight(march)
        tx.create(LedgerEntry("jan", "c", TransactionKind.EXPENSE, Bdt(100), first - 1))
        tx.create(LedgerEntry("feb", "c", TransactionKind.INCOME, Bdt(20001), first))
        tx.create(LedgerEntry("meal", "c", TransactionKind.EXPENSE, Bdt(301), midnight(feb.plusDays(13))))
        tx.create(LedgerEntry("save", "c", TransactionKind.TRANSFER, Bdt(15000), next - 2, "s"))
        val leap = tx.create(LedgerEntry("leap", "c", TransactionKind.EXPENSE, Bdt(9700), next - 1))
        tx.create(LedgerEntry("mar", "c", TransactionKind.EXPENSE, Bdt(101), next))
        tx.create(LedgerEntry("pay", "c", TransactionKind.INCOME, Bdt(200), midnight(march.plusDays(14))))
        tx.create(LedgerEntry("later", "c", TransactionKind.EXPENSE, Bdt(300), midnight(today)))
        budgets.save(BudgetPlan(YearMonth.from(feb), fixed = Bdt(10000)))
        budgets.save(BudgetPlan(YearMonth.from(march), fixed = Bdt(5000), rollover = RolloverRule(Rollover.BOTH)))

        // Expected values in poisha are independent of chart and report calculations.
        suspend fun compare(start: LocalDate, end: LocalDate, income: Int, expense: Int,
                            opening: Int, closing: Int, transfers: Int) {
            val period = ReportPeriod(start, end.plusDays(1))
            val data = tx.observeOverview().first()
            val activity = ActivityIndex(data, ActivityCalendar(zone, today)).run(ActivityQuery(
                filters = ActivityFilters(period = PeriodFilter.CUSTOM, start = start, end = end)))
            val budget = budgets.analytics(period, zone).first().totals
            val chart = wealth.charts(start, end, zone).first()
            val report = wealth.analytics(StatementRange.CUSTOM.comparison(period)).selected
            val funds = report.statements.all
            if (start.dayOfMonth == 1 && YearMonth.from(start) == YearMonth.from(end)) {
                val home = DashboardReport(data, Selection(), end, zone)
                assertEquals(start..end, home.window.dates)
                assertEquals(Bdt(income.toLong()), home.flow.income)
                assertEquals(Bdt(expense.toLong()), home.flow.expenses)
                assertEquals(expense.toLong(), home.spending.sumOf { it.amount.poisha })
            }
            assertEquals(transfers.toBigInteger(), activity.totals.transfers)
            assertEquals(transfers.toBigInteger(), report.netSaved)
            listOf(activity.totals.income.poisha.toBigInteger(), budget.income, chart.flows.sumOf { it.income },
                chart.income.sumOf { it.total }, report.income.total, funds.income).forEach { assertEquals(income.toBigInteger(), it) }
            listOf(activity.totals.expenses.poisha.toBigInteger(), budget.expenses, chart.flows.sumOf { it.expenses },
                chart.expenses.sumOf { it.total }, report.spending.total, funds.expenses).forEach { assertEquals(expense.toBigInteger(), it) }
            assertEquals(opening.toBigInteger(), funds.opening)
            assertEquals(closing.toBigInteger(), funds.closing)
            assertEquals(BigInteger.ZERO, funds.difference)
            assertEquals(activity.rows.map { it.entry.id }.sorted(), funds.lines.map { it.entry.id }.sorted())
        }
        compare(feb, march.minusDays(1), 20001, 10001, 11900, 21900, 15000)
        compare(march.minusDays(1), march, 0, 9801, 31600, 21799, 15000)
        compare(march, today.minusDays(1), 200, 101, 21900, 21999, 0)
        suspend fun marchBudget() = budgets.timeline(zone, today).first().getValue(YearMonth.from(march))
        assertEquals((-1).toBigInteger(), marchBudget().carry)
        assertEquals(4598.toBigInteger(), marchBudget().remaining)
        tx.update(leap, leap.entry.copy(amount = Bdt(9698)))
        assertEquals(BigInteger.ONE, marchBudget().carry)
        assertEquals(4600.toBigInteger(), marchBudget().remaining)
        compare(feb, march.minusDays(1), 20001, 9999, 11900, 21902, 15000)
    }
}
