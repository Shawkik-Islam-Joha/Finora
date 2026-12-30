package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class FinancialHealthTest {
    private val today = LocalDate.of(2024, 2, 10)
    private val period = ReportPeriod(today.withDayOfMonth(1), today.plusDays(1))
    private val zero = BigInteger.ZERO
    private fun sample(income: Long, expenses: List<Long>, service: Long = 0): FinancialReport {
        val account = LedgerAccount("a", AccountType.CASH, today.minusYears(1), Bdt(9000))
        val ledger = LedgerSnapshot(listOf(account), emptyList(), emptyList()).summary()
        val summary = WealthSummary(Bdt(9000), Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, emptySet())
        val point = WealthPoint(today, summary, ledger, zero, zero, zero, zero, emptyList())
        fun row(i: Int, amount: Long, kind: TransactionKind): AnalysisEntry {
            val entry = LedgerEntry(kind.name + i, "a", kind, Bdt(amount), 1)
            return AnalysisEntry(PostedTransaction(entry, null, 1, 1), period.start.plusDays(i.toLong()), "Cash", "Test")
        }
        val incoming = if (income > 0) listOf(row(0, income, TransactionKind.INCOME)) else emptyList()
        val spending = expenses.mapIndexed { i, n -> row(i, n, TransactionKind.EXPENSE) }
        val book = StatementBook(listOf(account), mapOf("a" to "Cash"), period, ledger, ledger,
            (incoming + spending).map { FundsLine(it, null) })
        val data = FinancialPeriod(period, FlowAnalysis(incoming, period), FlowAnalysis(spending, period),
            point, point, zero, zero, zero, zero, emptyList(), book, service.toBigInteger())
        return FinancialReport(data, data.copy(period = period.previous(), spending = FlowAnalysis(emptyList(), period.previous())))
    }

    private fun HealthReview.value(title: String) = readings.single { it.title == title }.value

    @Test fun distinguishesMissingFromConfirmed() {
        val data = sample(100, emptyList())
        assertEquals("Unavailable", healthReview(data, null, today, false).value("Savings rate"))
        val confirmed = healthReview(data, null, today, true)
        assertEquals("100.0%", confirmed.value("Savings rate"))
        assertEquals("0.0%", confirmed.value("Expense-to-income ratio"))
        assertEquals("Unavailable", confirmed.value("Emergency coverage"))
        assertEquals("Unavailable", healthReview(sample(0, listOf(10)), null, today, false).value("Savings rate"))
    }

    @Test fun paceAndCoverageUseObservedData() {
        val data = sample(10000, listOf(1000, 1000, 1000), 1250)
        val plan = BudgetPlan(YearMonth.from(today), fixed = Bdt(5000))
        val cycle = BudgetProgress(plan, PeriodAnalytics(FlowTotals(expenses = 3000.toBigInteger()), emptyMap(), emptyMap()))
        val result = healthReview(data, cycle, today, false)
        assertEquals("70.0%", result.value("Savings rate"))
        assertEquals("12.5%", result.value("Repayment burden"))
        assertEquals("30 days", result.value("Emergency coverage"))
        assertEquals("0.0% variation", result.value("Spending consistency"))
        assertEquals("60.0% used", result.value("Budget adherence"))
        assertEquals("৳87.00", result.value("Projected cycle spending"))
        assertEquals(false, healthReview(data, cycle, today.plusDays(1), false).readings.any { it.title.startsWith("Projected") })
        assertEquals(false, result.readings.any { it.title == "Spending change" })
    }

    @Test fun insufficientOrStaleData() {
        val data = sample(100, listOf(200))
        val last = data.selected.closing.copy(staleMetalIds = listOf("gold"))
        val result = healthReview(data.copy(selected = data.selected.copy(closing = last)), null, today, false)
        assertEquals("-100.0%", result.value("Savings rate"))
        for (title in listOf("Spending consistency", "Wealth growth", "Budget adherence", "Emergency coverage")) {
            assertEquals("Unavailable", result.value(title))
        }
        assertEquals("66.7%", spendingVariation(listOf(1, 1, 4).map { it.toBigInteger() }))
    }
}
