package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.domain.*
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class DashboardTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private val today = LocalDate.of(2026, 3, 12)
    private val zero = Bdt.ZERO
    private val accounts = AccountOverview(emptyList(), LedgerSummary(emptyMap(), zero, zero, zero, zero, zero, zero))

    private fun post(day: LocalDate, amount: Long, kind: TransactionKind = TransactionKind.EXPENSE,
        category: String? = null, offset: Long = 0): PostedTransaction {
        val time = day.atStartOfDay(zone).toInstant().toEpochMilli() + offset
        val entry = LedgerEntry("$time-$amount", "cash", kind, Bdt(amount), time,
            if (kind == TransactionKind.TRANSFER) "bank" else null, category)
        return PostedTransaction(entry, null, time, time)
    }

    private fun report(vararg rows: PostedTransaction, selection: Selection = Selection(), date: LocalDate = today) =
        DashboardReport(FinanceOverview(accounts, emptyList(), rows.toList()), selection, date, zone)

    @Test fun metalPrincipalDoesNotChangeCashFlowOrSpending() {
        val result = report(post(today, 400, TransactionKind.METAL_BUY), post(today, 500, TransactionKind.METAL_SALE))
        assertEquals(zero, result.flow.income)
        assertEquals(zero, result.flow.expenses)
        assertTrue(result.spending.isEmpty())
        assertEquals(zero, result.daily[today])
    }

    @Test fun periodsUseLocalBoundariesAndComparableDates() {
        val first = today.withDayOfMonth(1)
        val result = report(post(first, 1234), post(first, 99, offset = -1), post(today.minusMonths(1), 75),
            post(today, 101, offset = 86_399_999), post(first.minusMonths(1), 10, offset = -1))
        assertEquals(Bdt(1335), result.flow.expenses)
        assertEquals(Bdt(75), result.previous?.expenses)
        assertEquals(Bdt(101), result.daily[today])
        assertEquals(7, result.daily.size)
        assertEquals(today.minusDays(6), result.daily.keys.first())
        assertEquals(1, report(date = first).daily.size)
    }

    @Test fun previousAndCustomMonthsIncludeTheirWholeLastDayEvenInLeapYears() {
        val leap = LocalDate.of(2024, 2, 29)
        val march = leap.plusDays(2)
        val last = Selection(Period.LAST_MONTH).window(march)
        assertEquals(leap, last.end)
        assertEquals(leap.withDayOfMonth(1)..leap, last.dates)
        assertEquals(LocalDate.of(2024, 1, 31), last.previous?.endInclusive)
        assertEquals(last, Selection(Period.CUSTOM, YearMonth.of(2024, 2)).window(today))
        val year = Selection(Period.YEAR).window(leap)
        assertEquals(LocalDate.of(2023, 2, 28), year.previous?.endInclusive)
        assertEquals(LocalDate.of(2024, 1, 1), year.dates?.start)
        assertEquals(LocalDate.of(2025, 12, 31), Selection(Period.LAST_MONTH).window(today.withMonth(1)).end)
    }

    @Test fun transfersNeverInflateCashFlowCategoriesOrChart() {
        val result = report(post(today, 4500000, TransactionKind.INCOME),
            post(today, 2250000), post(today, Long.MAX_VALUE, TransactionKind.TRANSFER))
        assertEquals(Bdt(2250000), result.flow.net)
        assertEquals(BigDecimal("50.0"), result.flow.ratio)
        assertEquals(SpendShare(null, Bdt(2250000)), result.spending.single())
        assertEquals(Bdt(2250000), result.daily[today])
        assertNull(report(post(today, 10)).flow.ratio)
        assertEquals(BigDecimal("-50.0"), report(post(today, 10, TransactionKind.INCOME), post(today, 15)).flow.ratio)
    }

    @Test fun allTimePreservesOldHistoryAndNoFabricatedComparison() {
        val all = report(post(today.minusYears(4), 999), post(today, 101), selection = Selection(Period.ALL))
        assertEquals(Bdt(1100), all.flow.expenses)
        assertNull(all.previous)
        assertEquals(Bdt(101), all.daily.values.fold(zero, Bdt::plus))
        assertTrue(report().spending.isEmpty())
        assertNull(report().flow.ratio)
    }

    @Test fun categorySharesReconcileWithUncategorizedRemainderAndLargeAmounts() {
        val rows = (1L..7L).map { post(today, it, category = "category-$it") } + post(today, 8)
        val result = report(*rows.toTypedArray())
        assertEquals(6, result.spending.size)
        assertEquals(SpendShare(null, Bdt(8)), result.spending.first())
        assertEquals(SpendShare(null, Bdt(6), remainder = true), result.spending.last())
        assertEquals(result.flow.expenses, result.spending.fold(zero) { sum, item -> sum + item.amount })
        assertEquals(BigDecimal("100.0"), percentage(Bdt(Long.MAX_VALUE), Bdt(Long.MAX_VALUE)))
    }

    @Test fun movingSectionsIsBoundedAndKeepsHiddenSections() {
        val start = HomeSettings(disabled = setOf(HomeSection.CHART))
        assertEquals(start, start.move(HomeSection.QUICK, -1))
        val changed = start.move(HomeSection.FLOW, -1)
        assertEquals(HomeSection.FLOW, changed.order.first())
        assertEquals(start.disabled, changed.disabled)
        assertEquals(start, changed.move(HomeSection.FLOW, 1))
    }
}
