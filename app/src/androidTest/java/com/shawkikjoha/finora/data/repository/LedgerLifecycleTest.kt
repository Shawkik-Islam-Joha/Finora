package com.shawkikjoha.finora.data.repository

import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.domain.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class LedgerLifecycleTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = "qa-${UUID.randomUUID()}.db"
    private val clock = Clock.fixed(Instant.parse("2026-02-15T04:00:00Z"), ZoneId.of("Asia/Dhaka"))
    private val day = LocalDate.of(2026, 1, 1)
    private val cash = Account("cash", "Cash", AccountType.CASH, day, Bdt(100_000))
    private val reserve = Account("reserve", "Reserve", AccountType.SAVINGS, day, Bdt(20_000))
    private var db = FinoraDatabase.open(context, file)
    private val accounts get() = RoomAccountRepository(db, clock)
    private val postings get() = RoomTransactionRepository(db, clock)

    @After fun cleanup() {
        db.close()
        context.deleteDatabase(file)
    }

    private fun reopen() {
        db.close()
        db = FinoraDatabase.open(context, file)
    }

    @Test fun editedAndArchivedHistoryMatchesTheAccountsScreenAfterReopening() = runBlocking {
        accounts.save(cash)
        accounts.save(reserve)
        val categories = RoomCategoryRepository(db)
        val food = categories.observe().first().single { it.name == "Food & dining" }
        val time = clock.millis()
        postings.create(LedgerEntry("salary", cash.id, TransactionKind.INCOME, Bdt(50_025), time - 3))
        val lunch = postings.create(LedgerEntry("lunch", cash.id, TransactionKind.EXPENSE,
            Bdt(10_000), time - 2, categoryId = food.id), "দুপুর")
        val correction = postings.update(lunch, lunch.entry.copy(amount = Bdt(12_075)))
        postings.create(LedgerEntry("save", cash.id, TransactionKind.TRANSFER, Bdt(30_000),
            time - 1, destinationAccountId = reserve.id))
        val extra = postings.create(LedgerEntry("void", cash.id, TransactionKind.EXPENSE, Bdt(1), time))
        postings.delete(extra)
        val renamed = food.copy(name = "Meals")
        categories.save(renamed, food)
        categories.setArchived(renamed, true)
        accounts.setArchived(reserve, true)
        val before = postings.observeOverview().first()
        reopen()
        val after = postings.observeOverview().first()
        assertEquals(before, after)
        assertEquals(after.accounts, accounts.observe().first())
        assertEquals(listOf("save", "lunch", "salary"), after.history.map { it.entry.id })
        assertEquals(correction, after.history[1])
        assertEquals(renamed.copy(archived = true), after.categories.single { it.id == food.id })
        assertNull(postings.find("void"))
        val summary = after.accounts.summary
        assertEquals(Bdt(108_950), summary.available)
        assertEquals(Bdt(50_000), summary.archived)
        assertEquals(Bdt.ZERO, summary.savings)
        assertEquals(Bdt(158_950), summary.total)
        accounts.setArchived(reserve.copy(archived = true), false)
        reopen()
        val restored = postings.observeOverview().first().accounts.summary
        assertEquals(Bdt(50_000), restored.savings)
        assertEquals(summary.total, restored.total)
        assertEquals(Bdt(50_025), restored.income)
        assertEquals(Bdt(12_075), restored.expenses)
    }

    @Test fun concurrentTransfersSurviveReopeningWithoutLostOrDuplicateRows() = runBlocking {
        accounts.save(cash)
        accounts.save(reserve)
        val repository = postings
        val rows = List(64) { index ->
            val reverse = index % 4 == 0
            LedgerEntry("move-$index", if (reverse) reserve.id else cash.id,
                TransactionKind.TRANSFER, Bdt(1), clock.millis(),
                destinationAccountId = if (reverse) cash.id else reserve.id)
        }
        rows.map { row -> async { repository.create(row) } }.awaitAll()
        reopen()
        val result = postings.observeOverview().first()
        assertEquals(rows.sortedByDescending { it.id }, result.history.map { it.entry })
        assertEquals(64, postings.observeForAccount(reserve.id).first().size)
        val summary = result.accounts.summary
        assertEquals(Bdt(99_968), summary.available)
        assertEquals(Bdt(20_032), summary.savings)
        assertEquals(Bdt(120_000), summary.total)
        assertEquals(Bdt.ZERO, summary.expenses)
        assertEquals(Bdt.ZERO, summary.income)
    }

    @Test fun racingArchiveAndTransferCannotCommitAHalfTransfer() = runBlocking {
        accounts.save(cash)
        accounts.save(reserve)
        val entry = LedgerEntry("race", cash.id, TransactionKind.TRANSFER, Bdt(25),
            clock.millis(), destinationAccountId = reserve.id)
        val archive = async { accounts.setArchived(reserve, true) }
        val transfer = async {
            try {
                postings.create(entry)
                true
            } catch (failure: LedgerViolation) {
                assertEquals(LedgerError.ACCOUNT_ARCHIVED, failure.reason)
                false
            }
        }
        archive.await()
        val committed = transfer.await()
        val result = postings.observeOverview().first()
        assertEquals(if (committed) listOf(entry) else emptyList(), result.history.map { it.entry })
        val delta = if (committed) entry.amount else Bdt.ZERO
        assertEquals(cash.opening - delta, result.accounts.summary.available)
        assertEquals(reserve.opening + delta, result.accounts.summary.archived)
        assertEquals(cash.opening + reserve.opening, result.accounts.summary.total)
    }
}
