package com.shawkikjoha.finora.domain

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DepositsTest {
    private val start = LocalDate.of(2024, 1, 31)
    private val dps = DepositTerms("p", "d", "a", "Bank", start, start.plusYears(1), Bdt(200000), 31, 12)

    @Test fun monthEndAndZeroRate() {
        assertEquals(start, dps.due(0))
        assertEquals(LocalDate.of(2024, 2, 29), dps.due(1))
        assertEquals(LocalDate.of(2024, 3, 31), dps.due(2))
        assertEquals(Bdt(2400000), dps.total)
        assertEquals(dps.total, dps.estimatedProceeds())
        val shifted = dps.copy(dueDay = 15)
        assertEquals(LocalDate.of(2024, 2, 15), shifted.due(0))
        assertEquals(LocalDate.of(2025, 1, 15), shifted.due(11))
    }

    @Test fun fdrSimpleCompoundQuoteAndDeductions() {
        val fdr = dps.copy(dueDay = 0, months = 1, rate = "12", principal = Bdt(100000))
        assertEquals(Bdt(112033), fdr.estimatedProceeds())
        assertEquals(Bdt(112683), fdr.copy(compounds = 1).estimatedProceeds())
        assertEquals(Bdt(112000), fdr.copy(compounds = 12).estimatedProceeds())
        assertEquals(Bdt(109985), fdr.copy(quote = Bdt(110000), tax = Bdt(10), fees = Bdt(8), adjustment = Bdt(3)).estimatedProceeds())
        assertThrows(ArithmeticException::class.java) { dps.copy(principal = Bdt(Long.MAX_VALUE)) }
    }

    @Test fun agendaShowsNextShortfallAndHeldPrincipalWithoutProjectedInterest() {
        val terms = dps.copy(quote = Bdt(3000000))
        val rows = List(12) { i ->
            val paid = when (i) {
                0 -> terms.principal
                1 -> Bdt(50000)
                else -> Bdt.ZERO
            }
            Installment(i.toString(), terms.due(i), terms.principal, paid, null)
        }
        val record = DepositRecord(terms, rows, emptyList(), false)
        val events = agenda(listOf(record, record.copy(closed = true)), emptyList())
        assertEquals(listOf(terms.due(1), terms.maturity), events.map { it.date })
        assertEquals(listOf(Bdt(150000), Bdt(250000)), events.map { it.amount })
    }

    @Test fun calendarStates() {
        val row = Installment("a", start, Bdt(2), Bdt.ZERO, null)
        assertEquals(DueStatus.UPCOMING, row.status(start.minusDays(1)))
        assertEquals(DueStatus.DUE, row.status(start))
        assertEquals(DueStatus.OVERDUE, row.status(start.plusDays(1)))
        assertEquals(DueStatus.MISSED, row.status(start.plusMonths(1)))
        assertEquals(DueStatus.PARTIAL, row.copy(paid = Bdt(1)).status(start))
        assertEquals(DueStatus.PAID, row.copy(paid = Bdt(2), last = start).status(start))
        assertEquals(DueStatus.ADVANCE, row.copy(paid = Bdt(2), last = start.minusDays(1)).status(start))
    }
}
