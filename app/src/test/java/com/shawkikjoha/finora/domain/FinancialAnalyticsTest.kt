package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.DayOfWeek.MONDAY
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class FinancialAnalyticsTest {
    private val day = LocalDate.of(2024, 3, 8)

    @Test fun calendarWindowsRespectLeapDaysAndWeekStart() {
        val march = AnalysisRange.MONTH.compare(day, MONDAY, true)
        assertEquals(8L, march.previous.days)
        assertEquals(day.minusMonths(1).withDayOfMonth(1), march.previous.start)
        assertEquals(29L, AnalysisRange.MONTH.compare(day, MONDAY, false).previous.days)
        assertEquals(29L, AnalysisRange.MONTH.compare(day.withDayOfMonth(31), MONDAY, true).previous.days)
        assertEquals(5L, AnalysisRange.WEEK.compare(day, MONDAY, true).previous.days)
        assertEquals(365L, AnalysisRange.YEAR.compare(LocalDate.of(2024, 12, 31), MONDAY, true).previous.days)
        val range = ReportPeriod(day.minusDays(10), day)
        val custom = AnalysisRange.CUSTOM.compare(day, MONDAY, true, range)
        assertEquals(range.start, custom.previous.endExclusive)
        assertEquals(range.days, custom.previous.days)
        assertFalse(range.containsDate(day))
    }

    @Test fun groupTotalsReconcileAndEmptyMonthsCount() {
        fun row(id: String, days: Long, amount: Long) = AnalysisEntry(
            PostedTransaction(LedgerEntry(id, "cash", TransactionKind.INCOME, Bdt(amount), 1L), " Client ", 1, 1),
            day.plusDays(days), "Cash", "Uncategorized")
        val flow = FlowAnalysis(listOf(row("fri", 0, 101), row("sun", 2, 100)),
            ReportPeriod(day.withDayOfYear(1), day.plusDays(3)))
        assertEquals(1, flow.activeMonths)
        assertEquals(3L, flow.months)
        assertEquals(BigInteger.ZERO, flow.lowest?.second)
        assertEquals(101.toBigInteger(), flow.average)
        assertEquals("Client", flow.groups(Breakdown.NOTE, MONDAY).single().label)
        assertEquals(listOf(100.toBigInteger(), 101.toBigInteger()), flow.groups(Breakdown.WEEKEND, MONDAY).map { it.total })
        for (by in Breakdown.entries) assertEquals(flow.total, flow.groups(by, MONDAY).sumOf { it.total })
    }

    @Test fun wideAmountsAndUndefinedRates() {
        val large = Long.MAX_VALUE.toBigInteger() * BigInteger.TEN
        assertNull(large.rateOf(BigInteger.ZERO))
        assertNull(large.rateOf(-large))
        assertNull(large.mean(0))
        assertEquals("-33.3%", (-large).rateOf(large * 3.toBigInteger()))
    }
}
