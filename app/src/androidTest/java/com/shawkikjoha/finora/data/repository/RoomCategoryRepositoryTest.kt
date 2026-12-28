package com.shawkikjoha.finora.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.AccountEntity
import com.shawkikjoha.finora.data.local.entity.CategoryEntity
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import com.shawkikjoha.finora.domain.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RoomCategoryRepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java,
    ).build()
    private val repository = RoomCategoryRepository(db)

    @After fun close() = db.close()

    private suspend fun expectIssue(expected: CategoryIssue, block: suspend () -> Unit) {
        try {
            block()
            fail("Expected $expected")
        } catch (failure: CategoryException) {
            assertEquals(expected, failure.issue)
        }
    }

    @Test fun simultaneousFirstReadsSeedOnceAndAllArchivedStaysEmpty() = runBlocking {
        val lists = List(3) { async { RoomCategoryRepository(db).observe().first() } }.awaitAll()
        val rows = lists.first()
        assertTrue(lists.all { it == rows })
        assertEquals(8, rows.count { it.kind == CategoryKind.INCOME })
        assertEquals(12, rows.count { it.kind == CategoryKind.EXPENSE })
        assertEquals(20, rows.distinctBy { it.kind to it.name.lowercase() }.size)
        for (row in rows) repository.setArchived(row, true)
        assertTrue(db.categories().observe().first().isEmpty())
        assertEquals(rows.map { it.copy(archived = true) }, repository.observe().first())
    }

    @Test fun existingCategoriesAreNotReplacedOrSupplemented() = runBlocking {
        db.categories().insert(CategoryEntity("c", "Custom", CategoryKind.INCOME))
        assertEquals("Custom", repository.observe().first().single().name)
    }

    @Test fun conflictingWritesCheckArchivedNamesAndAllowSameLabelInOtherGroup() = runBlocking {
        val a = Category("a", "  Example  ", CategoryKind.EXPENSE)
        val b = a.copy(id = "b", name = "example")
        val results = listOf(a, b).map { async {
            try {
                repository.save(it)
                null
            } catch (error: CategoryException) {
                error.issue
            }
        } }.awaitAll()
        assertEquals(listOf(CategoryIssue.DUPLICATE), results.filterNotNull())
        val stored = repository.observe().first().single { it.name.equals("Example", ignoreCase = true) }
        repository.setArchived(stored, true)
        expectIssue(CategoryIssue.DUPLICATE) { repository.save(b.copy(id = "c")) }
        repository.save(b.copy(id = "d", kind = CategoryKind.INCOME))
        assertEquals("example", db.categories().find("d")?.name)
    }

    @Test fun editsAndArchivingPreserveHistoryAndGuardAgainstStaleChanges() = runBlocking {
        val row = repository.observe().first().first { it.kind == CategoryKind.EXPENSE }
        db.accounts().insert(AccountEntity("a", "Cash", AccountType.CASH, 0L))
        val entry = TransactionEntity("t", "a", TransactionKind.EXPENSE, 5L, 1L, 1L, categoryId = row.id)
        db.transactions().insert(entry)
        val changed = row.copy(name = "Updated", iconKey = "bank", colorArgb = 42)
        repository.save(changed, row)
        expectIssue(CategoryIssue.CHANGED) { repository.setArchived(row, true) }
        expectIssue(CategoryIssue.CHANGED) { repository.save(row, row) }
        expectIssue(CategoryIssue.CHANGED) { repository.save(changed.copy(kind = CategoryKind.INCOME), changed) }
        repository.setArchived(changed, true)
        val archived = changed.copy(archived = true)
        expectIssue(CategoryIssue.CHANGED) { repository.save(changed, archived) }
        assertEquals(entry, db.transactions().find("t"))
        repository.setArchived(archived, false)
        assertEquals(changed, repository.observe().first().single { it.id == row.id })
        assertEquals(entry, db.transactions().find("t"))
    }
}
