package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.domain.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ActivityQueryTest {
    private val today = LocalDate.of(2026, 1, 1)
    private val calendar = ActivityCalendar(ZoneId.of("Asia/Dhaka"), today, DayOfWeek.SUNDAY)
    private val midnight = today.atStartOfDay(calendar.zone).toInstant().toEpochMilli()
    private val cash = Account("cash", "Cash", AccountType.CASH, today.minusYears(1))
    private val wallet = cash.copy(id = "wallet", name = "bKash", archived = true)
    private val bank = cash.copy(id = "bank", name = "Bank")
    private val accounts = AccountOverview(listOf(cash, wallet, bank).map { AccountBalance(it, Bdt.ZERO) },
        LedgerSummary(emptyMap(), Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, Bdt.ZERO))
    private val categories = listOf(Category("food", "খাবার", CategoryKind.EXPENSE, archived = true),
        Category("pay", "Salary", CategoryKind.INCOME))
    private fun row(id: String, kind: TransactionKind, amount: Long, delta: Long, from: String = "cash",
        to: String? = null, category: String? = null, note: String? = null) = PostedTransaction(
        LedgerEntry(id, from, kind, Bdt(amount), midnight + delta, to, category), note, midnight, midnight)
    private val history = listOf(
        row("move", TransactionKind.TRANSFER, 100025, 1, to = "wallet", note = "বাড়ি\nRent"),
        row("meal", TransactionKind.EXPENSE, 2575, 0, category = "food"),
        row("extra", TransactionKind.INCOME, 2575, 0, from = "bank"),
        row("old", TransactionKind.INCOME, 80000, -1, from = "wallet", category = "pay"),
    )
    private val data = FinanceOverview(accounts, categories, history)
    private val index = ActivityIndex(data, calendar)
    private fun ids(f: ActivityFilters = ActivityFilters(), text: String = "", sort: ActivitySort = ActivitySort.NEWEST) =
        index.run(ActivityQuery(text, f, sort)).rows.map { it.entry.id }

    @Test fun normalizedSearchIncludesArchivedReferencesBothTransferEndsAndMultilineNotes() {
        for (term in listOf("বাড়ি RENT", "Cash → bKASH", "৳১,০০০.২৫", "BDT 1,000.25", "USD 1,000.25", "$1,000.25", "₹১,০০০.২৫", "transfer bdt ১,০০০.২৫", "1000.25", "ট্রান্সফার", "transfer")) {
            assertEquals(term, listOf("move"), ids(text = term))
        }
        assertEquals(listOf("meal"), ids(text = "খাবার"))
        assertEquals(listOf("old"), ids(text = " salary BKASH "))
        assertEquals(emptyList<String>(), ids(text = "missing"))
        assertEquals(emptyList<String>(), ids(text = "BDT"))
        assertEquals(history.map { it.entry.id }, ids(text = "  "))
    }

    @Test fun accountAndStatusMatchTheSameSideAndNeverDuplicateTransfers() {
        val both = ActivityFilters(accounts = setOf("cash", "wallet"))
        assertEquals(listOf("move", "meal", "old"), ids(both))
        assertEquals(listOf("move", "old"), ids(both.copy(accountScope = AccountScope.ARCHIVED)))
        assertTrue(ids(both.copy(accounts = setOf("cash"), accountScope = AccountScope.ARCHIVED)).isEmpty())
        assertEquals(listOf("move", "meal", "extra"), ids(ActivityFilters(accountScope = AccountScope.ACTIVE)))
        assertEquals(listOf("move"), ids(both.copy(kind = TransactionKind.TRANSFER)))
    }

    @Test fun filterGroupsIntersectWhileCategoriesAndAccountsWithinEachGroupCombine() {
        val f = ActivityFilters(categories = setOf("food", "pay"), accounts = setOf("cash", "wallet"),
            minimum = "২৫.৭৫", maximum = "800", categoryScope = CategoryScope.CATEGORIZED)
        assertEquals(listOf("meal", "old"), ids(f))
        assertEquals(listOf("meal"), ids(f.copy(kind = TransactionKind.EXPENSE, period = PeriodFilter.TODAY), "cash"))
        assertEquals(listOf("old"), ids(f.copy(minimum = "25.76")))
        assertEquals(listOf("extra"), ids(ActivityFilters(categoryScope = CategoryScope.UNCATEGORIZED)))
        for (invalid in listOf("-1", "0.001", "1e9", "801")) assertFalse(f.copy(minimum = invalid).validAmounts)
    }

    @Test fun localCalendarIncludesEndpointsAndCrossesYearBoundaries() {
        val custom = ActivityFilters(period = PeriodFilter.CUSTOM, start = today.minusDays(1), end = today)
        assertEquals(ids(), ids(custom))
        assertFalse(custom.copy(end = today.minusDays(2)).validDates)
        assertEquals(listOf("old"), ids(custom.copy(end = today.minusDays(1))))
        assertEquals(listOf("old"), ids(ActivityFilters(period = PeriodFilter.YESTERDAY)))
        assertEquals(listOf("old"), ids(ActivityFilters(period = PeriodFilter.LAST_MONTH)))
        assertEquals(listOf("move", "meal", "extra"), ids(ActivityFilters(period = PeriodFilter.THIS_YEAR)))
        fun days(p: PeriodFilter) = ActivityFilters(period = p).days(calendar)
        assertEquals(today.minusDays(6)..today, days(PeriodFilter.LAST_7))
        assertEquals(today.minusDays(29)..today, days(PeriodFilter.LAST_30))
        assertEquals(today.minusDays(4)..today, days(PeriodFilter.THIS_WEEK))
        assertEquals(today.minusDays(11)..today.minusDays(5), days(PeriodFilter.LAST_WEEK))
        assertEquals(today..today, days(PeriodFilter.THIS_MONTH))
    }

    @Test fun stableOrderingAcrossDaysAndTiesLeavesSourceHistoryIntact() {
        assertEquals(listOf("old", "extra", "meal", "move"), ids(sort = ActivitySort.OLDEST))
        assertEquals(listOf("move", "old", "meal", "extra"), ids(sort = ActivitySort.HIGHEST))
        assertEquals(listOf("meal", "extra", "old", "move"), ids(sort = ActivitySort.LOWEST))
        assertEquals(listOf("move", "meal", "extra", "old"), ids())
    }

    @Test fun summariesUseOnlyMatchesAndExcludeTransfersFromNet() {
        val r = index.run(ActivityQuery(filters = ActivityFilters(accounts = setOf("cash", "wallet"))))
        assertEquals(3, r.rows.size)
        assertEquals(Bdt(80000), r.totals.income)
        assertEquals(Bdt(2575), r.totals.expenses)
        assertEquals(Bdt(77425), r.totals.net)
        assertEquals(100025L.toBigInteger(), r.totals.transfers)
        assertEquals(setOf(0, 2), r.days.keys)
        assertEquals(today, r.days.getValue(0).first)
        assertEquals(Bdt(-2575), r.days.getValue(0).second.net)
        assertEquals(today.minusDays(1), r.days.getValue(2).first)
        assertEquals(Bdt(80000), r.days.getValue(2).second.net)
    }

    @Test fun cumulativeTransferVolumeCanExceedTheBalanceStorageLimit() {
        val rows = listOf(row("a", TransactionKind.TRANSFER, Long.MAX_VALUE, 1, to = "bank"),
            row("b", TransactionKind.TRANSFER, Long.MAX_VALUE, 0, from = "bank", to = "cash"))
        val totals = ActivityIndex(data.copy(history = rows), calendar).run(ActivityQuery()).totals
        assertEquals("৳184467440737095516.14", Bdt.formatPoisha(totals.transfers).replace(",", ""))
        assertEquals(Bdt.ZERO, totals.net)
    }
}
