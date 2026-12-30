package com.shawkikjoha.finora.domain

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerSnapshotTest {
    @Test fun historyIncludesBoundaryEventsAndBothTransferLegsOnlyAfterOpening() {
        val later = savings.copy(openedOn = day.plusDays(1), archived = true)
        val accounts = listOf(cash, later)
        val rows = listOf(expense.copy(occurredAtMillis = midnight + 2), transfer, pay)
        val snapshot = ledger(rows, accounts)
        val dates = List(3) { day.plusDays(it.toLong()) }
        val actual = snapshot.history(dates, listOf(midnight, midnight + 1, midnight + 2))
        assertEquals(ledger(listOf(pay), listOf(cash)).summary(), actual.first())
        assertEquals(ledger(listOf(pay, transfer), accounts).summary(), actual[1])
        assertEquals(snapshot.summary(), actual.last())
        assertEquals(actual.first().total, actual[1].total)
        assertEquals(transfer.amount, actual[1].archived)
    }

    private val zone = ZoneId.of("Asia/Dhaka")
    private val day = LocalDate.of(2026, 1, 1)
    private val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private val cash = LedgerAccount("cash", AccountType.CASH, day, Bdt(10_000))
    private val savings = LedgerAccount("save", AccountType.SAVINGS, day)
    private val food = LedgerCategory("food", CategoryKind.EXPENSE)
    private val pay = LedgerEntry("pay", cash.id, TransactionKind.INCOME, Bdt(1_000_000), midnight)
    private val expense = pay.copy(
        id = "meal", kind = TransactionKind.EXPENSE, amount = Bdt(100_000), categoryId = food.id,
    )
    private val transfer = pay.copy(
        id = "move", kind = TransactionKind.TRANSFER, amount = Bdt(300_000),
        destinationAccountId = savings.id,
    )

    private fun ledger(
        entries: List<LedgerEntry> = emptyList(),
        accounts: List<LedgerAccount> = listOf(cash, savings),
        categories: List<LedgerCategory> = listOf(food),
    ) = LedgerSnapshot(accounts, categories, entries)

    private fun rejects(error: LedgerError, block: () -> Unit) {
        val failure = assertThrows(LedgerViolation::class.java) { block() }
        assertEquals(error, failure.reason)
    }

    @Test
    fun emptyAndOpeningBalancesDoNotCreateIncome() {
        val empty = ledger(accounts = emptyList()).summary()
        assertEquals(Bdt.ZERO, empty.total)
        assertTrue(empty.balances.isEmpty())
        val initial = ledger().summary()
        assertEquals(cash.opening, initial.available)
        assertEquals(Bdt.ZERO, initial.income)
        assertEquals(Bdt.ZERO, initial.expenses)
    }

    @Test
    fun depositsAndWithdrawalsPreserveCombinedFundsAndCashFlow() {
        val posted = listOf(pay, expense, transfer)
        val snapshot = ledger(posted)
        val before = snapshot.summary()
        assertEquals(Bdt(610_000), before.available)
        assertEquals(Bdt(300_000), before.savings)
        assertEquals(Bdt(910_000), before.total)
        assertEquals(pay.amount, before.income)
        assertEquals(expense.amount, before.expenses)
        val withdrawal = transfer.copy(id = "return", accountId = savings.id, destinationAccountId = cash.id)
        val after = snapshot.previewNew(withdrawal, zone)
        assertEquals(ledger(listOf(pay, expense)).summary(), after)
        assertEquals(before, snapshot.summary())
        assertEquals(before, ledger(posted.reversed()).summary())
    }

    @Test
    fun negativeBalancesAreAllowedAndIdentified() {
        val result = ledger().previewNew(expense, zone)
        assertEquals(Bdt(-90_000), result.available)
        assertEquals(setOf(cash.id), result.negativeAccountIds)
    }

    @Test
    fun archivedHistoryRemainsInTotalsButCannotReceiveNewPostings() {
        val old = ledger(listOf(transfer, expense),
            accounts = listOf(cash, savings.copy(archived = true)),
            categories = listOf(food.copy(archived = true)))
        val result = old.summary()
        assertEquals(Bdt.ZERO, result.savings)
        assertEquals(transfer.amount, result.archived)
        assertEquals(cash.opening - expense.amount, result.total)
        rejects(LedgerError.ACCOUNT_ARCHIVED) { old.previewNew(transfer.copy(id = "other"), zone) }
        rejects(LedgerError.CATEGORY_ARCHIVED) { old.previewNew(expense.copy(id = "other"), zone) }
        rejects(LedgerError.ACCOUNT_ARCHIVED) { old.previewNew(pay.copy(accountId = savings.id), zone) }
    }

    @Test
    fun depositsAreSavingsAndOtherAccountsAreAvailable() {
        val accounts = AccountType.entries.map { LedgerAccount(it.name, it, day, Bdt(1)) }
        val result = ledger(accounts = accounts).summary()
        assertEquals(Bdt(2), result.savings)
        assertEquals(Bdt(4), result.available)
        assertEquals(Bdt(6), result.total)
    }

    @Test
    fun validatesBothOpeningDatesWithAnExplicitTimeZone() {
        assertEquals(pay.amount, ledger().previewNew(pay, zone).income)
        rejects(LedgerError.BEFORE_OPENING) { ledger().previewNew(pay.copy(occurredAtMillis = midnight - 1), zone) }
        rejects(LedgerError.BEFORE_OPENING) { ledger().previewNew(pay, ZoneOffset.UTC) }
        val later = ledger(accounts = listOf(cash, savings.copy(openedOn = day.plusDays(1))))
        rejects(LedgerError.BEFORE_OPENING) { later.previewNew(transfer, zone) }
    }

    @Test
    fun invalidEntriesHaveSpecificRejectionReasons() {
        val cases = listOf(
            pay.copy(id = " ") to LedgerError.BLANK_ID,
            pay.copy(amount = Bdt.ZERO) to LedgerError.NON_POSITIVE_AMOUNT,
            pay.copy(amount = Bdt(-1)) to LedgerError.NON_POSITIVE_AMOUNT,
            pay.copy(accountId = "gone") to LedgerError.ACCOUNT_MISSING,
            pay.copy(destinationAccountId = savings.id) to LedgerError.UNEXPECTED_DESTINATION,
            pay.copy(categoryId = food.id) to LedgerError.CATEGORY_KIND_MISMATCH,
            expense.copy(categoryId = "gone") to LedgerError.CATEGORY_MISSING,
            transfer.copy(destinationAccountId = "gone") to LedgerError.ACCOUNT_MISSING,
            transfer.copy(destinationAccountId = cash.id) to LedgerError.SAME_ACCOUNT,
            transfer.copy(destinationAccountId = null) to LedgerError.DESTINATION_REQUIRED,
            transfer.copy(categoryId = food.id) to LedgerError.TRANSFER_CATEGORY,
        )
        for ((row, error) in cases) rejects(error) { ledger().previewNew(row, zone) }
        assertThrows(IllegalArgumentException::class.java) { cash.copy(currencyCode = "USD") }
    }

    @Test
    fun repeatedIdsAndOrphanedRowsCannotSilentlyChangeTotals() {
        rejects(LedgerError.DUPLICATE_ID) { ledger(listOf(pay)).previewNew(pay, zone) }
        rejects(LedgerError.DUPLICATE_ID) { ledger(listOf(pay, pay)) }
        rejects(LedgerError.DUPLICATE_ID) { ledger(accounts = listOf(cash, cash)) }
        rejects(LedgerError.ACCOUNT_MISSING) { ledger(listOf(transfer), listOf(cash)).summary() }
    }

    @Test
    fun transientOverflowCancelsButFinalOverflowIsRejected() {
        val max = cash.copy(opening = Bdt(Long.MAX_VALUE))
        val min = cash.copy(opening = Bdt(Long.MIN_VALUE))
        val one = pay.copy(amount = Bdt(1))
        val debit = expense.copy(amount = Bdt(1))
        assertEquals(max.opening, ledger(listOf(one, debit), listOf(max)).summary().total)
        assertEquals(min.opening, ledger(listOf(debit, one), listOf(min)).summary().total)
        assertThrows(ArithmeticException::class.java) { ledger(accounts = listOf(max)).previewNew(one, zone) }
        assertThrows(ArithmeticException::class.java) { ledger(accounts = listOf(min)).previewNew(debit, zone) }
        assertThrows(ArithmeticException::class.java) {
            ledger(accounts = listOf(max, savings.copy(opening = Bdt(1)))).summary()
        }
        assertThrows(ArithmeticException::class.java) {
            ledger(listOf(pay.copy(id = "max", amount = max.opening), one), listOf(min)).summary()
        }
    }

    @Test
    fun editingReplacesTheOriginalExactlyOnceAndLeavesTheSnapshotIntact() {
        val snapshot = ledger(listOf(pay, expense, transfer))
        val before = snapshot.summary()
        val reversed = transfer.copy(accountId = savings.id, destinationAccountId = cash.id, amount = Bdt(75))
        assertEquals(ledger(listOf(pay, expense, reversed)).summary(), snapshot.previewEdit(reversed, zone))
        val reclassified = expense.copy(kind = TransactionKind.INCOME, categoryId = null)
        assertEquals(ledger(listOf(pay, reclassified, transfer)).summary(), snapshot.previewEdit(reclassified, zone))
        rejects(LedgerError.ENTRY_CHANGED) { snapshot.previewEdit(pay.copy(id = "missing"), zone) }
        rejects(LedgerError.SAME_ACCOUNT) { snapshot.previewEdit(transfer.copy(destinationAccountId = cash.id), zone) }
        rejects(LedgerError.CATEGORY_KIND_MISMATCH) { snapshot.previewEdit(pay.copy(categoryId = food.id), zone) }
        assertEquals(before, snapshot.summary())
    }

    @Test
    fun editsKeepOriginalInstantsAcrossZonesButRecheckRetimedAndNewAccounts() {
        // Local midnight in Dhaka falls on the prior UTC date.
        val snapshot = ledger(listOf(pay))
        assertEquals(Bdt(42), snapshot.previewEdit(pay.copy(amount = Bdt(42)), ZoneOffset.UTC).income)
        rejects(LedgerError.BEFORE_OPENING) {
            snapshot.previewEdit(pay.copy(occurredAtMillis = midnight - 1), zone)
        }
        rejects(LedgerError.BEFORE_OPENING) {
            snapshot.previewEdit(pay.copy(accountId = savings.id), ZoneOffset.UTC)
        }
        rejects(LedgerError.BEFORE_OPENING) {
            snapshot.previewEdit(transfer.copy(id = pay.id), ZoneOffset.UTC)
        }
    }

    @Test
    fun archivedReferencesRemainReadableButCannotReceiveChangedPostings() {
        val old = ledger(listOf(expense, transfer), accounts = listOf(cash, savings.copy(archived = true)),
            categories = listOf(food.copy(archived = true)))
        assertEquals(old.summary(), old.previewEdit(expense, zone))
        rejects(LedgerError.CATEGORY_ARCHIVED) { old.previewEdit(expense.copy(amount = Bdt(1)), zone) }
        rejects(LedgerError.ACCOUNT_ARCHIVED) { old.previewEdit(transfer.copy(amount = Bdt(1)), zone) }
        assertEquals(old.summary(), old.previewEdit(expense.copy(categoryId = null), zone))
    }

    @Test
    fun editChecksOnlyTheFinalBalanceForOverflow() {
        val max = cash.copy(opening = Bdt(Long.MAX_VALUE))
        val credit = pay.copy(amount = Bdt(2))
        val debit = expense.copy(amount = Bdt(2))
        val snapshot = ledger(listOf(credit, debit), accounts = listOf(max))
        assertEquals(Bdt(Long.MAX_VALUE - 1), snapshot.previewEdit(debit.copy(amount = Bdt(3)), zone).total)
        assertThrows(ArithmeticException::class.java) { snapshot.previewEdit(debit.copy(amount = Bdt(1)), zone) }
        assertEquals(max.opening, snapshot.summary().total)
    }

    @Test
    fun repeatedSmallTransfersDoNotDrift() {
        val entries = List(10_000) { transfer.copy(id = it.toString(), amount = Bdt(1)) }
        val result = ledger(entries).summary()
        assertEquals(Bdt.ZERO, result.available)
        assertEquals(cash.opening, result.savings)
        assertEquals(cash.opening, result.total)
        assertEquals(Bdt.ZERO, result.expenses)
        assertEquals(Bdt.ZERO, result.income)
    }

    @Test fun repeatedEditsOverOneHundredThousandRowsNeverAccumulate() {
        val entries = List(100_000) { transfer.copy(id = "move-$it", amount = Bdt(1)) }
        val snapshot = ledger(entries)
        val start = snapshot.summary()
        repeat(500) { i ->
            val edit = entries[i].copy(amount = Bdt(1L + i))
            val result = snapshot.previewEdit(edit, zone)
            assertEquals(Bdt(-90_000L - i), result.available)
            assertEquals(Bdt(100_000L + i), result.savings)
            assertEquals(cash.opening, result.total)
        }
        assertEquals(start, snapshot.summary())
    }
}
