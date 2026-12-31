package com.shawkikjoha.finora.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import com.shawkikjoha.finora.domain.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RoomAccountRepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java,
    ).build()
    private val clock = Clock.fixed(Instant.parse("2026-01-15T00:00:00Z"), ZoneId.of("Asia/Dhaka"))
    private val repository = RoomAccountRepository(db, clock)
    private val date = LocalDate.of(2026, 1, 1)
    private val cash = Account("cash", "Cash", AccountType.CASH, date, Bdt(10_000))
    private val bank = Account("bank", "Bank", AccountType.SAVINGS, date)

    @After fun close() = db.close()

    private suspend fun rejects(expected: AccountIssue, operation: suspend () -> Unit) {
        try {
            operation()
            fail("Expected $expected")
        } catch (error: AccountException) {
            assertEquals(expected, error.issue)
        }
    }

    private suspend fun transfer() {
        repository.save(cash)
        repository.save(bank)
        val millis = date.plusDays(2).atStartOfDay(clock.zone).toInstant().toEpochMilli()
        db.transactions().insert(TransactionEntity(
            "transfer", cash.id, TransactionKind.TRANSFER, 1234, millis, millis,
            destinationAccountId = bank.id,
        ))
    }

    @Test fun deletionChecksLatestLinksAndBothSidesOfTransfers() = runBlocking {
        transfer()
        for (row in listOf(cash, bank)) {
            rejects(AccountIssue.LINKED) { repository.checkDeletion(row) }
            rejects(AccountIssue.LINKED) { repository.delete(row) }
        }
        assertNotNull(db.transactions().find("transfer"))
        assertEquals(2, repository.observe().first().rows.size)
    }

    @Test fun unusedAccountsCanBeRemovedAfterRevalidation() = runBlocking {
        repository.save(cash)
        repository.checkDeletion(cash)
        repository.setArchived(cash, true)
        rejects(AccountIssue.CHANGED) { repository.delete(cash) }
        repository.delete(cash.copy(archived = true))
        assertTrue(repository.observe().first().rows.isEmpty())
        repository.save(bank)
        repository.checkDeletion(bank)
        RoomGoalRepository(db).save(Goal("goal", "Trip", Bdt(500), preferred = bank.id))
        rejects(AccountIssue.LINKED) { repository.delete(bank) }
        assertNotNull(db.accounts().find(bank.id))
    }

    @Test fun deletionRollsBackIfRemainingAccountsOverflow() = runBlocking {
        val offset = cash.copy(opening = Bdt(-1))
        repository.save(offset)
        repository.save(cash.copy(id = "large", name = "Large", opening = Bdt(Long.MAX_VALUE)))
        repository.save(cash.copy(id = "extra", name = "Extra", opening = Bdt(1)))
        rejects(AccountIssue.OVERFLOW) { repository.delete(offset) }
        assertNotNull(db.accounts().find(offset.id))
    }

    @Test
    fun bothSidesOfATransferProtectTheOpeningDateAndKeepHistory() = runBlocking {
        transfer()
        for (account in listOf(cash, bank)) {
            rejects(AccountIssue.AFTER_POSTING) {
                repository.save(account.copy(openedOn = date.plusDays(3)), account)
            }
        }
        repository.save(cash.copy(openedOn = date.plusDays(2), opening = Bdt(20_000)), cash)
        repository.setArchived(bank, true)
        val archived = repository.observe().first().summary
        assertEquals(Bdt(18_766), archived.available)
        assertEquals(Bdt(1_234), archived.archived)
        assertEquals(Bdt(20_000), archived.total)
        assertEquals(Bdt.ZERO, archived.income)
        repository.setArchived(bank.copy(archived = true), false)
        assertEquals(Bdt(1_234), repository.observe().first().summary.savings)
        assertNotNull(db.transactions().find("transfer"))
    }

    @Test
    fun competingCreatesAndStaleUpdatesCannotOverwriteRecords() = runBlocking {
        val attempts = listOf(cash, bank.copy(name = "  CASH ")).map { row ->
            async { runCatching { repository.save(row) } }
        }.map { it.await() }
        assertEquals(1, attempts.count { it.isSuccess })
        assertEquals(AccountIssue.DUPLICATE_NAME,
            (attempts.single { it.isFailure }.exceptionOrNull() as AccountException).issue)
        val saved = repository.observe().first().rows.single().account
        repository.setArchived(saved, true)
        rejects(AccountIssue.CHANGED) { repository.save(saved.copy(name = "Old"), saved) }
        rejects(AccountIssue.DUPLICATE_NAME) { repository.save(cash.copy(id = "new")) }
        assertTrue(repository.observe().first().rows.single().account.archived)
    }

    @Test
    fun rollsBackAnyWriteThatWouldOverflow() = runBlocking {
        repository.save(cash.copy(opening = Bdt(Long.MAX_VALUE)))
        rejects(AccountIssue.OVERFLOW) { repository.save(bank.copy(opening = Bdt(1))) }
        assertNull(db.accounts().find(bank.id))
    }

    @Test
    fun activeObserverSeesACommittedTransaction() = runBlocking {
        repository.save(cash)
        withTimeout(10_000L) {
            val initial = CompletableDeferred<Unit>()
            val updated = async {
                repository.observe().first {
                    if (it.summary.income == Bdt.ZERO) initial.complete(Unit)
                    it.summary.income == Bdt(5)
                }
            }
            initial.await()
            db.transactions().insert(TransactionEntity(
                "pay", cash.id, TransactionKind.INCOME, 5, clock.millis(), clock.millis(),
            ))
            assertEquals(Bdt(10_005), updated.await().rows.single().balance)
        }
    }
}
