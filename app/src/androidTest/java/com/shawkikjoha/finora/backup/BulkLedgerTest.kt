package com.shawkikjoha.finora.backup

import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.AccountEntity
import com.shawkikjoha.finora.domain.AccountType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class BulkLedgerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, FinoraDatabase::class.java).build()
    private val settings: BulkSettings = { mapOf("dashboard" to emptyPreferences(), "savings" to emptyPreferences()) }
    @After fun close() = db.close()

    private suspend fun preview(): BulkPlan {
        val csv = readBulk(bulkCsv.byteInputStream())
        val json = readBulk(bulkJson.byteInputStream())
        assertEquals(csv.rows.map { it.copy(line = 0) }, json.rows.map { it.copy(line = 0) })
        val choices = csv.refs.associateWith { if (it.kind == null) "new:CASH" else "new:category" }
        return db.bulkPlan(csv, choices)
    }

    @Test fun templateCommitRepeatAndUndo() = runBlocking {
        val review = preview()
        assertTrue(review.ready)
        assertTrue(db.accounts().all().isEmpty())
        val undo = db.commitBulk(review, settings) {}
        assertEquals(2, db.accounts().all().size)
        assertEquals(2, db.categories().all().size)
        assertEquals(3, db.transactions().analyticsEntries().size)
        assertEquals(2985000L, review.ledger.after.total.poisha)
        val repeated = db.bulkPlan(readBulk(bulkJson.byteInputStream()))
        assertEquals(3, repeated.duplicates.size)
        assertEquals(0, repeated.ledger.accepted)
        assertEquals(1, db.bulkPlan(repeated.file, repeats = setOf(1)).ledger.accepted)
        undo.undo(settings)
        assertTrue(db.transactions().analyticsEntries().isEmpty())
        assertTrue(db.categories().all().isEmpty())
        assertTrue(db.accounts().all().isEmpty())
    }

    @Test fun recoveryFailureRollbackAndStaleUndo() = runBlocking {
        val review = preview()
        assertTrue(runCatching { db.commitBulk(review, settings) { error("No backup") } }.isFailure)
        assertTrue(db.accounts().all().isEmpty())
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail_bulk BEFORE INSERT ON transactions BEGIN SELECT RAISE(ABORT, 'stop'); END")
        assertTrue(runCatching { db.commitBulk(review, settings) {} }.isFailure)
        assertTrue(db.accounts().all().isEmpty())
        assertTrue(db.categories().all().isEmpty())
        sql.execSQL("DROP TRIGGER fail_bulk")
        val undo = db.commitBulk(review, settings) {}
        db.accounts().insert(AccountEntity("later", "Other", AccountType.CASH, 0))
        assertTrue(runCatching { undo.undo(settings) }.exceptionOrNull() is StaleImport)
        assertEquals(3, db.transactions().analyticsEntries().size)
    }

    @Test fun archivedMappingSameAccountAndMalformedJson() = runBlocking {
        db.accounts().insert(AccountEntity("old", "Bank", AccountType.CASH, 0, isArchived = true))
        val file = readBulk(bulkJson.byteInputStream())
        assertNull(db.bulkPlan(file).mappings.first { it.ref.name == "Bank" }.selected)
        db.accounts().insert(AccountEntity("cash", "Cash", AccountType.CASH, 0))
        val review = db.bulkPlan(file, mapOf(Ref("Bank") to "use:cash"))
        assertTrue(3 in review.errors)
        assertTrue(runCatching { readBulk("""[{"date":"x","date":"y"}]""".byteInputStream()) }.isFailure)
    }
}
