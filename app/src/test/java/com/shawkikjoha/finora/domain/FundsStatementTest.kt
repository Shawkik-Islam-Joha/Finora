package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class FundsStatementTest {
    private val today = LocalDate.of(2025, 3, 9)

    @Test fun completeAndPartialCalendarComparisons() {
        val leap = LocalDate.of(2024, 2, 14)
        val month = StatementRange.MONTH
        val year = StatementRange.YEAR
        val february = month.comparison(month.period(leap, today, leap))
        assertEquals(29L, february.selected.days)
        assertEquals(31L, february.previous.days)
        assertEquals(9L, month.comparison(month.period(today, today, leap)).previous.days)
        val annual = year.comparison(year.period(leap, today, leap))
        assertEquals(366L, annual.selected.days)
        assertEquals(365L, annual.previous.days)
        val single = StatementRange.CUSTOM.comparison(StatementRange.CUSTOM.period(today, today, today))
        assertEquals(1L, single.selected.days)
        assertEquals(today, single.previous.endExclusive)
        assertEquals(today.minusDays(1), single.previous.start)
    }

    @Test fun accountAndCombinedStatementsMatchIndependentLedgerSnapshots() {
        val accounts = listOf(
            LedgerAccount("a", AccountType.BANK, today.minusDays(1), Bdt(9000), archived = true),
            LedgerAccount("b", AccountType.SAVINGS, today, Bdt(500)),
        )
        val posted = TransactionKind.entries.mapIndexed { index, kind ->
            LedgerEntry(kind.name, "a", kind, Bdt((index + 1L) * 101), 1L,
                destinationAccountId = if (kind == TransactionKind.TRANSFER) "b" else null)
        }
        val history = LedgerSnapshot(accounts, emptyList(), posted)
            .history(listOf(today.minusDays(1), today), listOf(0L, 2L))
        val book = StatementBook(accounts, mapOf("a" to "Bank", "b" to "Savings"),
            ReportPeriod(today, today.plusDays(1)), history.first(), history.last(), posted.map {
                FundsLine(AnalysisEntry(PostedTransaction(it, null, 1L, 1L), today, "Bank", "Uncategorized"),
                    it.destinationAccountId)
            })
        assertEquals(9000.toBigInteger(), book.all.opening)
        assertEquals(500.toBigInteger(), book.all.introduced)
        assertEquals(101.toBigInteger(), book.all.income)
        assertEquals(202.toBigInteger(), book.all.expenses)
        assertEquals(303.toBigInteger(), book.all.principal)
        assertEquals(BigInteger.ZERO, book.all.transfers)
        assertEquals((-303).toBigInteger(), book.individual.getValue("a").transfers)
        assertEquals(303.toBigInteger(), book.individual.getValue("b").transfers)
        assertEquals(803.toBigInteger(), book.individual.getValue("b").closing)
        for (statement in book.individual.values + book.all) assertEquals(BigInteger.ZERO, statement.difference)
    }
}
