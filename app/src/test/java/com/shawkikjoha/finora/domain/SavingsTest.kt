package com.shawkikjoha.finora.domain

import java.math.BigDecimal
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class SavingsTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private val month = YearMonth.of(2026, 12)
    private val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    private val regular = Account("s", "Savings", AccountType.SAVINGS, LocalDate.of(2020, 1, 1), Bdt(1800000))
    private val deposit = regular.copy(id = "d", type = AccountType.DEPOSIT, opening = Bdt(400000))
    private val cash = regular.copy(id = "c", type = AccountType.CASH)
    private fun report(vararg postings: LedgerEntry): SavingsReport {
        val accounts = listOf(regular, deposit, cash, regular.copy(id = "old", archived = true))
        val snapshot = LedgerSnapshot(accounts.map { LedgerAccount(it.id, it.type, it.openedOn, it.opening, it.archived) },
            emptyList(), postings.toList()).summary()
        val overview = AccountOverview(accounts.map { AccountBalance(it, snapshot.balances.getValue(it.id)) }, snapshot)
        val data = FinanceOverview(overview, emptyList(), postings.map { PostedTransaction(it, "সঞ্চয়", start, start) })
        return data.savingsReport(listOf(Reservation("s", "g", "Home", Bdt(800000))), month, zone)
    }

    @Test fun lockedAndReservedAmountsAreCountedOnce() {
        val result = report()
        assertEquals(2, result.accounts.size)
        assertEquals(2200000.toBigInteger(), result.total)
        assertEquals(400000.toBigInteger(), result.locked)
        assertEquals(800000.toBigInteger(), result.reserved)
        assertEquals(1000000.toBigInteger(), result.free)
    }

    @Test fun monthUsesLocalMidnightAndInternalTransfersOnlyAppearInHistory() {
        val result = report(
            LedgerEntry("old", "s", TransactionKind.INCOME, Bdt(300000), start - 1),
            LedgerEntry("in", "c", TransactionKind.TRANSFER, Bdt(30001), start, "s"),
            LedgerEntry("out", "s", TransactionKind.TRANSFER, Bdt(5001), start, "c"),
            LedgerEntry("move", "s", TransactionKind.TRANSFER, Bdt(2500), start, "d"),
            LedgerEntry("unrelated", "c", TransactionKind.EXPENSE, Bdt(90), start))
        assertEquals(4, result.history.size)
        assertEquals(30001.toBigInteger(), result.deposits)
        assertEquals(5001.toBigInteger(), result.withdrawals)
        assertEquals(25000.toBigInteger(), result.net)
        assertEquals(BigDecimal("1.00"), result.growth)
        assertEquals(2525000.toBigInteger(), result.total)
    }

    @Test fun projectionCompoundsBeforeEachContributionAndRejectsOverflow() {
        assertEquals(Bdt(122110), projectSavings(Bdt(100000), Bdt(10000), BigDecimal("12"), 2))
        assertEquals(Bdt(12000), projectSavings(Bdt.ZERO, Bdt(1000), BigDecimal.ZERO, 12))
        assertThrows(ArithmeticException::class.java) { projectSavings(Bdt(Long.MAX_VALUE), Bdt(1), BigDecimal.ZERO, 1) }
        assertThrows(IllegalArgumentException::class.java) { projectSavings(Bdt.ZERO, Bdt.ZERO, BigDecimal.ONE, 0) }
    }
}
