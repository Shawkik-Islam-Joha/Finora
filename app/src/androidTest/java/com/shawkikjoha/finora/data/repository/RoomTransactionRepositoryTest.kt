package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.AccountEntity
import com.shawkikjoha.finora.data.local.entity.CategoryEntity
import com.shawkikjoha.finora.domain.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class RoomTransactionRepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java,
    ).build()
    private val clock = Clock.fixed(Instant.parse("2026-01-15T06:00:00Z"), ZoneId.of("Asia/Dhaka"))
    private val repository: TransactionRepository = RoomTransactionRepository(db, clock)
    private val ledger = RoomLedgerRepository(db)
    private val day = LocalDate.of(2026, 1, 1)
    private val first = day.atStartOfDay(clock.zone).toInstant().toEpochMilli()
    private val cash = AccountEntity("cash", "Cash", AccountType.CASH, day.toEpochDay(), 10_000)
    private val savings = AccountEntity("save", "Savings", AccountType.SAVINGS, day.toEpochDay())
    private val income = LedgerEntry("pay", cash.id, TransactionKind.INCOME, Bdt(3_000), first, categoryId = "salary")
    private val expense = LedgerEntry("meal", cash.id, TransactionKind.EXPENSE, Bdt(501), first, categoryId = "food")
    private val transfer = LedgerEntry(
        "move", cash.id, TransactionKind.TRANSFER, Bdt(2_000), first + 1, destinationAccountId = savings.id,
    )

    @Before fun setUp() = runBlocking {
        db.accounts().insert(cash)
        db.accounts().insert(savings)
        db.categories().insert(CategoryEntity("salary", "Salary", CategoryKind.INCOME))
        db.categories().insert(CategoryEntity("food", "Food", CategoryKind.EXPENSE))
    }

    @After fun close() = db.close()

    private suspend fun summary() = ledger.snapshot().summary()

    private suspend fun rejects(reason: LedgerError, operation: suspend () -> Unit) {
        try {
            operation()
            fail("Expected $reason")
        } catch (failure: LedgerViolation) {
            assertEquals(reason, failure.reason)
        }
    }

    @Test fun postsAndReversesTransfersWithoutInflatingCashFlow() = runBlocking {
        val pay = repository.create(income)
        val meal = repository.create(expense, "  Lunch  ")
        val before = summary()
        assertEquals(Bdt(12_499), before.total)
        assertEquals("Lunch", repository.find(meal.entry.id)?.description)
        val move = repository.create(transfer)
        val after = summary()
        assertEquals(Bdt(10_499), after.available)
        assertEquals(Bdt(2_000), after.savings)
        assertEquals(before.total, after.total)
        assertEquals(income.amount, after.income)
        assertEquals(expense.amount, after.expenses)
        assertEquals(listOf(move, pay, meal), repository.observeAll().first())
        assertEquals(listOf(move), repository.observeForAccount(savings.id).first())
        assertEquals(listOf(move, pay, meal), repository.observeForAccount(cash.id).first())

        val back = repository.update(move, transfer.copy(
            accountId = savings.id, destinationAccountId = cash.id, amount = Bdt(99),
        ))
        val reversed = summary()
        assertEquals(setOf(savings.id), reversed.negativeAccountIds)
        assertEquals(Bdt(12_598), reversed.available)
        assertEquals(after.total, reversed.total)
        assertEquals(listOf(back), repository.observeForAccount(savings.id).first())
        repository.delete(back)
        assertEquals(before, summary())
        assertTrue(repository.observeForAccount(savings.id).first().isEmpty())
        assertNull(repository.find(transfer.id))
    }

    @Test fun editingKindAccountsAndTimeMovesTheEntryBetweenHistoryWindows() = runBlocking {
        val move = repository.create(transfer, "Transfer")
        val meal = repository.update(move, expense.copy(id = transfer.id), description = null)
        assertEquals(listOf(meal), repository.observeBetween(first, first + 1).first())
        assertTrue(repository.observeBetween(first + 1, first + 2).first().isEmpty())
        assertTrue(repository.observeForAccount(savings.id).first().isEmpty())
        assertEquals(Bdt(9_499), summary().available)
        assertEquals(Bdt(501), summary().expenses)
        val pay = repository.update(meal, income.copy(
            id = transfer.id, accountId = savings.id, occurredAtMillis = clock.millis(),
        ))
        assertTrue(repository.observeBetween(first, clock.millis()).first().isEmpty())
        assertEquals(listOf(pay), repository.observeForAccount(savings.id).first())
        assertTrue(repository.observeForAccount(cash.id).first().isEmpty())
        assertEquals(Bdt.ZERO, summary().expenses)
        assertEquals(Bdt(3_000), summary().income)
        assertEquals(Bdt(13_000), summary().total)
    }

    @Test fun metadataUsesTheCommitClockAndStaleVersionsNeverOverwrite() = runBlocking {
        val original = repository.create(expense, "   ")
        assertNull(original.description)
        assertEquals(clock.millis(), original.createdAtMillis)
        assertEquals(original.createdAtMillis, original.updatedAtMillis)
        assertEquals(first, original.entry.occurredAtMillis)
        assertEquals(original, repository.update(original, description = " "))
        val edited = repository.update(original, description = "  খাবার  ")
        assertEquals("খাবার", edited.description)
        assertEquals(original.createdAtMillis, edited.createdAtMillis)
        assertTrue(edited.updatedAtMillis > original.updatedAtMillis)
        val restored = repository.update(edited, description = null)
        assertTrue(restored.updatedAtMillis > edited.updatedAtMillis)
        rejects(LedgerError.ENTRY_CHANGED) { repository.delete(original) }
        rejects(LedgerError.ENTRY_CHANGED) { repository.update(edited, description = "Stale") }
        rejects(LedgerError.ENTRY_CHANGED) { repository.update(restored, expense.copy(id = "other")) }
        assertEquals(restored, repository.find(expense.id))
        repository.delete(restored)
        rejects(LedgerError.ENTRY_CHANGED) { repository.update(restored, description = "Lost") }
        rejects(LedgerError.ENTRY_CHANGED) { repository.delete(restored) }
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test fun simultaneousRetriesPostOnceAndCompetingEditsHaveOneWinner() = runBlocking {
        val attempts = List(100) { async {
            try {
                repository.create(income)
                null
            } catch (failure: LedgerViolation) {
                failure.reason
            }
        } }.awaitAll()
        assertEquals(1, attempts.count { it == null })
        assertEquals(99, attempts.count { it == LedgerError.DUPLICATE_ID })
        val original = repository.observeAll().first().single()
        val edits = listOf(1L, 2L).map { value -> async {
            try {
                repository.update(original, income.copy(amount = Bdt(value)))
            } catch (failure: LedgerViolation) {
                assertEquals(LedgerError.ENTRY_CHANGED, failure.reason)
                null
            }
        } }.awaitAll()
        val winner = edits.filterNotNull().single()
        assertEquals(winner, repository.find(income.id))
        assertEquals(winner.entry.amount, summary().income)
    }

    @Test fun badSubmissionsAndInvalidEditsLeaveTheOriginalUntouched() = runBlocking {
        db.accounts().insert(AccountEntity("late", "Later", AccountType.BANK, day.plusDays(1).toEpochDay()))
        val move = repository.create(transfer, "Before")
        val before = summary()
        rejects(LedgerError.NON_POSITIVE_AMOUNT) { repository.create(income.copy(amount = Bdt.ZERO)) }
        rejects(LedgerError.BLANK_ID) { repository.create(income.copy(id = " ")) }
        rejects(LedgerError.DESCRIPTION_TOO_LONG) { repository.create(income, "a".repeat(501)) }
        rejects(LedgerError.FUTURE_POSTING) { repository.create(income.copy(occurredAtMillis = clock.millis() + 1)) }
        rejects(LedgerError.BEFORE_OPENING) { repository.create(income.copy(occurredAtMillis = first - 1)) }
        rejects(LedgerError.CATEGORY_KIND_MISMATCH) { repository.create(income.copy(categoryId = "food")) }
        rejects(LedgerError.CATEGORY_MISSING) { repository.create(expense.copy(categoryId = "missing")) }
        rejects(LedgerError.ACCOUNT_MISSING) { repository.create(expense.copy(accountId = "missing")) }
        val invalid = listOf(
            transfer.copy(amount = Bdt(-1)) to LedgerError.NON_POSITIVE_AMOUNT,
            transfer.copy(destinationAccountId = "missing") to LedgerError.ACCOUNT_MISSING,
            transfer.copy(destinationAccountId = "late") to LedgerError.BEFORE_OPENING,
            transfer.copy(destinationAccountId = cash.id) to LedgerError.SAME_ACCOUNT,
            transfer.copy(destinationAccountId = null) to LedgerError.DESTINATION_REQUIRED,
            transfer.copy(categoryId = "food") to LedgerError.TRANSFER_CATEGORY,
            transfer.copy(occurredAtMillis = clock.millis() + 1) to LedgerError.FUTURE_POSTING,
        )
        for ((entry, reason) in invalid) rejects(reason) { repository.update(move, entry) }
        assertEquals(listOf(move), repository.observeAll().first())
        assertEquals(before, summary())
    }

    @Test fun freshWritesRecheckArchivedReferencesEvenAfterSuccessfulPreview() = runBlocking {
        val food = repository.create(expense)
        val snapshot = ledger.snapshot()
        snapshot.previewNew(transfer, clock.zone)
        db.accounts().setArchived(savings.id, true)
        db.categories().setArchived("food", true)
        rejects(LedgerError.ACCOUNT_ARCHIVED) { repository.create(transfer) }
        rejects(LedgerError.CATEGORY_ARCHIVED) { repository.create(expense.copy(id = "new")) }
        rejects(LedgerError.CATEGORY_ARCHIVED) { repository.update(food, expense.copy(amount = Bdt(1))) }
        val note = repository.update(food, description = "Historical")
        assertEquals(note, repository.observeAll().first().single())
        assertEquals(expense.amount, summary().expenses)
        val plain = repository.update(note, expense.copy(categoryId = null))
        assertNull(plain.entry.categoryId)
        assertEquals(expense.amount, summary().expenses)
    }

    @Test fun overflowRollsBackCreationReplacementAndDeletion() = runBlocking {
        db.accounts().update(cash.copy(openingBalanceMinor = Long.MAX_VALUE))
        val debit = repository.create(expense.copy(amount = Bdt(2)))
        val credit = repository.create(income.copy(amount = Bdt(2)))
        rejects(LedgerError.OVERFLOW) { repository.create(income.copy(id = "extra", amount = Bdt(1))) }
        rejects(LedgerError.OVERFLOW) { repository.update(debit, expense.copy(amount = Bdt(1))) }
        rejects(LedgerError.OVERFLOW) { repository.delete(debit) }
        assertEquals(listOf(credit, debit), repository.observeAll().first())
        assertEquals(Bdt(Long.MAX_VALUE), summary().total)
        val changed = repository.update(debit, expense.copy(amount = Bdt(3)))
        assertEquals(Bdt(Long.MAX_VALUE - 1), summary().total)
        repository.delete(credit)
        repository.delete(changed)
        assertEquals(Bdt(Long.MAX_VALUE), summary().total)
    }

    @Test fun observersSeeBothSidesOfTheSameCommittedTransfer() = runBlocking {
        withTimeout(10_000L) {
            val accountsReady = CompletableDeferred<Unit>()
            val historyReady = CompletableDeferred<Unit>()
            val totals = async {
                RoomAccountRepository(db, clock).observe().first {
                    if (it.summary.savings == Bdt.ZERO) accountsReady.complete(Unit)
                    it.summary.savings != Bdt.ZERO
                }.summary
            }
            val history = async {
                repository.observeForAccount(savings.id).first {
                    if (it.isEmpty()) historyReady.complete(Unit)
                    it.isNotEmpty()
                }
            }
            accountsReady.await()
            historyReady.await()
            val posted = repository.create(transfer)
            assertEquals(listOf(posted), history.await())
            assertEquals(Bdt(8_000), totals.await().available)
            assertEquals(Bdt(2_000), totals.await().savings)
            assertEquals(Bdt(10_000), totals.await().total)
        }
    }

    @Test fun undoRestoresBothSidesOnceAndInvalidatesOldEditors() = runBlocking {
        val posted = repository.create(transfer, "সঞ্চয়\nReserve")
        db.accounts().setArchived(savings.id, true)
        val before = summary()
        val undo = repository.delete(posted)
        assertEquals(Bdt.ZERO, summary().archived)
        val restored = undo.restore()
        assertEquals(before, summary())
        assertTrue(restored.updatedAtMillis > posted.updatedAtMillis)
        assertEquals(posted.copy(updatedAtMillis = restored.updatedAtMillis), restored)
        rejects(LedgerError.ENTRY_CHANGED) { repository.update(posted, description = "Old") }
        repository.delete(restored)
        rejects(LedgerError.ENTRY_CHANGED) { undo.restore() }
        assertNull(repository.find(transfer.id))
    }

    @Test fun undoRechecksReferencesAndNeverOverwritesAnotherRow() = runBlocking {
        val movement = repository.delete(repository.create(transfer))
        db.accounts().setArchived(savings.id, true)
        rejects(LedgerError.ENTRY_CHANGED) { movement.restore() }
        val meal = repository.delete(repository.create(expense))
        db.categories().setArchived("food", true)
        rejects(LedgerError.ENTRY_CHANGED) { meal.restore() }
        val credit = repository.delete(repository.create(income))
        val newer = repository.create(income.copy(amount = Bdt(1)))
        rejects(LedgerError.ENTRY_CHANGED) { credit.restore() }
        assertEquals(listOf(newer), repository.observeAll().first())
    }

    @Test fun undoRollsBackIfAnotherDepositWouldCauseOverflow() = runBlocking {
        val undo = repository.delete(repository.create(income))
        val other = repository.create(income.copy(id = "other", amount = Bdt(Long.MAX_VALUE - 10_000)))
        rejects(LedgerError.OVERFLOW) { undo.restore() }
        assertEquals(listOf(other), repository.observeAll().first())
        assertEquals(Bdt(Long.MAX_VALUE), summary().total)
    }

    @Test fun tenThousandPostingsAcrossTiedPageBoundariesRemainOrderedAndComplete() = runBlocking {
        db.withTransaction {
            repeat(10_000) { i ->
                db.transactions().insert(TransactionEntity("row-$i", cash.id, TransactionKind.INCOME,
                    1L, first + i / 800, first))
            }
        }
        val overview = repository.observeOverview().first()
        assertEquals(10_000, overview.history.size)
        assertEquals(10_000, overview.history.map { it.entry.id }.toSet().size)
        assertEquals(Bdt(20_000), overview.accounts.summary.total)
        assertEquals(repository.observeAll().first(), overview.history)
        val plan = db.openHelper.readableDatabase.query(
            "EXPLAIN QUERY PLAN SELECT * FROM transactions WHERE occurredAtMillis <= 123 " +
                "AND (occurredAtMillis < 123 OR id < 'x') ORDER BY occurredAtMillis DESC, id DESC LIMIT 512"
        ).use { cursor ->
            buildString { while (cursor.moveToNext()) append(cursor.getString(3)) }
        }
        assertTrue(plan, plan.contains("index_transactions_occurredAtMillis_id"))
        assertFalse(plan, plan.contains("TEMP B-TREE"))
        repository.create(income)
        assertEquals(Bdt(23_000), summary().total)
    }
}
