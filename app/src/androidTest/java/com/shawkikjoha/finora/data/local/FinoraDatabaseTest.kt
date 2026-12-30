package com.shawkikjoha.finora.data.local

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.AccountEntity
import com.shawkikjoha.finora.data.local.entity.CategoryEntity
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import com.shawkikjoha.finora.data.repository.RoomLedgerRepository
import com.shawkikjoha.finora.domain.AccountType
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.domain.CategoryKind
import com.shawkikjoha.finora.domain.TransactionKind
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FinoraDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-${UUID.randomUUID()}.db"
    private lateinit var db: FinoraDatabase

    private val cash = AccountEntity("cash", "Cash", AccountType.CASH, 0L, 10_001L)
    private val bank = AccountEntity("bank", "Bank", AccountType.BANK, 0L)
    private val food = CategoryEntity("food", "Food", CategoryKind.EXPENSE)
    private val expense = TransactionEntity(
        id = "e", accountId = cash.id, kind = TransactionKind.EXPENSE,
        amountMinor = 125_075L, occurredAtMillis = 10L, createdAtMillis = 12L,
        categoryId = food.id, description = "Test ৳",
    )
    private val transfer = expense.copy(
        id = "t", kind = TransactionKind.TRANSFER, categoryId = null,
        destinationAccountId = bank.id, occurredAtMillis = 20L,
    )

    @Before
    fun setUp() {
        db = FinoraDatabase.open(context, name)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private suspend fun seed() {
        db.accounts().insert(cash)
        db.accounts().insert(bank)
        db.categories().insert(food)
    }

    private suspend fun expectConstraint(write: suspend () -> Unit) {
        try {
            write()
            fail("Expected a SQLite constraint violation")
        } catch (_: SQLiteConstraintException) {
            // Only the expected integrity error counts as a successful rejection.
        }
    }

    @Test
    fun repositoryRecomputesFromCommittedRowsAndKeepsOldSnapshotsStable() = runBlocking {
        seed()
        val repository = RoomLedgerRepository(db)
        val before = repository.snapshot()
        db.transactions().insert(expense)
        db.transactions().insert(transfer)
        db.accounts().setArchived(bank.id, true)
        db.categories().setArchived(food.id, true)
        val posted = repository.snapshot().summary()
        assertEquals(Bdt(10_001), before.summary().total)
        assertEquals(Bdt(-240_149), posted.balances[cash.id])
        assertEquals(Bdt(125_075), posted.archived)
        assertEquals(Bdt(125_075), posted.expenses)
        assertEquals(Bdt.ZERO, posted.income)
        assertEquals(Bdt(-115_074), posted.total)
        db.transactions().update(expense.copy(amountMinor = 1))
        assertEquals(Bdt(10_000), repository.snapshot().summary().total)
        db.transactions().deleteById(transfer.id)
        val after = repository.snapshot().summary()
        assertEquals(Bdt.ZERO, after.archived)
        assertEquals(Bdt(10_000), after.available)
    }

    @Test
    fun newDatabaseIsEmptyAndRecordsSurviveReopening() = runBlocking {
        assertTrue(db.accounts().observe(true).first().isEmpty())
        assertTrue(db.categories().observe(true).first().isEmpty())
        assertTrue(db.transactions().observeBetween(0, 100).first().isEmpty())
        seed()
        db.transactions().insert(expense)
        db.close()
        db = FinoraDatabase.open(context, name)
        assertEquals(cash, db.accounts().find(cash.id))
        assertEquals(food, db.categories().find(food.id))
        assertEquals(expense, db.transactions().find(expense.id))
    }

    @Test
    fun transfersAppearOnceAcrossTheLedgerAndAreVisibleAtBothEnds() = runBlocking {
        seed()
        val ledger = db.transactions()
        ledger.insert(transfer)
        ledger.insert(expense)
        val income = expense.copy(id = "i", kind = TransactionKind.INCOME, categoryId = null)
        ledger.insert(income)
        assertEquals(listOf(transfer, income, expense), ledger.observeForAccount(cash.id).first())
        assertEquals(listOf(transfer), ledger.observeForAccount(bank.id).first())
        assertEquals(listOf(income, expense), ledger.observeBetween(10, 20).first())
        assertEquals(listOf(transfer), ledger.observeBetween(20, 21).first())
    }

    @Test
    fun missingReferencesAndWrongCategoryKindsAreRejected() = runBlocking {
        seed()
        val ledger = db.transactions()
        expectConstraint { ledger.insert(expense.copy(accountId = "missing")) }
        expectConstraint { ledger.insert(transfer.copy(destinationAccountId = "missing")) }
        expectConstraint { ledger.insert(expense.copy(categoryId = "missing")) }
        expectConstraint { ledger.insert(expense.copy(kind = TransactionKind.INCOME)) }
        assertTrue(ledger.observeBetween(0, 100).first().isEmpty())
    }

    @Test
    fun duplicateIdAbortsTheWholeWriteAndPreservesTheOriginal() = runBlocking {
        seed()
        db.transactions().insert(expense)
        expectConstraint {
            db.withTransaction {
                db.transactions().insert(transfer)
                db.transactions().insert(expense.copy(amountMinor = 1))
            }
        }
        assertNull(db.transactions().find(transfer.id))
        assertEquals(expense, db.transactions().find(expense.id))
    }

    @Test
    fun archivingKeepsReferencesAndDeletionIsRestricted() = runBlocking {
        seed()
        db.transactions().insert(expense)
        db.transactions().insert(transfer)
        db.accounts().setArchived(cash.id, true)
        db.categories().setArchived(food.id, true)
        assertEquals(listOf(bank), db.accounts().observe().first())
        assertTrue(db.categories().observe().first().isEmpty())
        assertEquals(2, db.accounts().observe(true).first().size)
        assertEquals(food.copy(isArchived = true), db.categories().find(food.id))
        val sql = db.openHelper.writableDatabase
        expectConstraint { sql.execSQL("DELETE FROM categories WHERE id = 'food'") }
        expectConstraint { sql.execSQL("DELETE FROM accounts WHERE id = 'cash'") }
        expectConstraint { sql.execSQL("DELETE FROM accounts WHERE id = 'bank'") }
        assertEquals(expense, db.transactions().find(expense.id))
        assertEquals(transfer, db.transactions().find(transfer.id))
    }

    @Test
    fun failedEditPreservesTheRowAndSuccessfulEditsAndDeletesAreVisible() = runBlocking {
        seed()
        val ledger = db.transactions()
        ledger.insert(transfer)
        expectConstraint { ledger.update(transfer.copy(destinationAccountId = "missing")) }
        assertEquals(transfer, ledger.find(transfer.id))
        val edited = transfer.copy(amountMinor = 1L, updatedAtMillis = 50L)
        assertEquals(1, ledger.update(edited))
        assertEquals(listOf(edited), ledger.observeForAccount(bank.id).first())
        assertEquals(1, ledger.deleteById(transfer.id))
        assertEquals(0, ledger.deleteById(transfer.id))
        assertTrue(ledger.observeForAccount(cash.id).first().isEmpty())
        assertTrue(ledger.observeForAccount(bank.id).first().isEmpty())
    }

    @Test
    fun unsupportedVersionDoesNotWipeTheLedger() = runBlocking {
        seed()
        db.transactions().insert(expense)
        // Simulate a newer app having opened this isolated test file.
        val futureVersion = db.openHelper.writableDatabase.version + 1
        db.openHelper.writableDatabase.version = futureVersion
        db.close()
        db = FinoraDatabase.open(context, name)
        try {
            db.openHelper.writableDatabase
            fail("Opening a newer database without a migration must fail")
        } catch (error: IllegalStateException) {
            assertTrue(error.message.orEmpty().contains("migration", ignoreCase = true))
        }
        val path = context.getDatabasePath(name).absolutePath
        SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            assertEquals(futureVersion, raw.version)
            raw.rawQuery("SELECT amountMinor FROM transactions WHERE id = 'e'", null).use {
                assertTrue(it.moveToFirst())
                assertEquals(expense.amountMinor, it.getLong(0))
            }
        }
    }
}
