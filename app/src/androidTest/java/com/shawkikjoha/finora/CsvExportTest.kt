package com.shawkikjoha.finora

import androidx.room.Room
import com.shawkikjoha.finora.ui.theme.CurrencyStyle
import com.shawkikjoha.finora.ui.theme.currencyStyle
import com.shawkikjoha.finora.data.repository.RoomTransactionRepository
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.data.repository.RoomBudgetRepository
import com.shawkikjoha.finora.domain.*
import java.io.*
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class CsvExportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, FinoraDatabase::class.java).build()
    private val dir = File(context.cacheDir, "csv-test").apply { mkdirs() }
    private val csv = File(dir, "result.csv").apply { writeBytes(byteArrayOf()) }
    private val target = object : BackupDestination {
        override fun read() = csv.inputStream()
        override fun write() = csv.outputStream()
    }
    private val day = LocalDate.of(2025, 3, 9)
    private val zone = ZoneId.of("America/New_York")
    private val filter = CsvFilter(day, day, "a", zone)
    private val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    @After fun cleanup() {
        db.close()
        if (InstrumentationRegistry.getArguments().getString("keepFixture") != "yes") dir.deleteRecursively()
    }

    private suspend fun seed() {
        db.accounts().insert(AccountEntity("a", "সঞ্চয়", AccountType.SAVINGS, 0, isArchived = true))
        db.accounts().insert(AccountEntity("b", "Cash", AccountType.CASH, 0))
        db.categories().insert(CategoryEntity("food", "Food, tea", CategoryKind.EXPENSE))
        db.transactions().insert(TransactionEntity("before", "a", TransactionKind.EXPENSE, 10, start-1, 1))
        db.transactions().insert(TransactionEntity("after", "a", TransactionKind.EXPENSE, 10, end, 1))
        db.transactions().insert(TransactionEntity("other", "b", TransactionKind.INCOME, 70, start, 1))
        db.transactions().insert(TransactionEntity("incoming", "b", TransactionKind.TRANSFER, 250, start, 1, destinationAccountId = "a"))
        db.transactions().insert(TransactionEntity("outgoing", "a", TransactionKind.TRANSFER, 150, start+1, 1, destinationAccountId = "b"))
        db.transactions().insert(TransactionEntity("loan", "a", TransactionKind.LOAN_IN, 100, start+2, 1, description = "  =1+1"))
        db.wealth().addEvent(WealthEventEntity("fund", WealthKind.LOAN, start+2))
        db.wealth().link(WealthLinkEntity("loan", "fund", LinkRole.PRINCIPAL))
        db.transactions().insert(TransactionEntity("salary", "a", TransactionKind.INCOME, 98765, end-1, 1))
    }

    @Test fun displayChoicePreservesLedgerAndCsv() = runBlocking {
        seed()
        val tx = RoomTransactionRepository(db)
        val before = tx.observeAll().first()
        val original = currencyStyle
        try {
            currencyStyle = CurrencyStyle.SIGN
            assertEquals(4L, exportCsv(db, filter, 4, dir, target))
            val sign = csv.readBytes()
            assertTrue(sign.decodeToString().contains("\"987.65\""))
            csv.writeBytes(byteArrayOf())
            currencyStyle = CurrencyStyle.CODE
            assertEquals(4L, exportCsv(db, filter, 4, dir, target))
            assertArrayEquals(sign, csv.readBytes())
            assertEquals(before, tx.observeAll().first())
        } finally {
            currencyStyle = original
        }
    }

    @Test fun selectedLedger() = runBlocking {
        db.withTransaction {
            seed()
            repeat(10000) { i ->
                db.transactions().insert(TransactionEntity("tea-$i", "a", TransactionKind.EXPENSE, 125,
                    start + 1000 + i, 1, categoryId = "food", description = when (i) {
                        0 -> "চা, \"দুধ\"\nline"
                        1 -> "@name"
                        2 -> "+123"
                        3 -> "-123"
                        4 -> "\tformula"
                        else -> null
                    }))
            }
        }
        assertEquals(23L * 3600000, end - start)
        assertEquals(10004L, db.csvCount(filter).first())
        assertEquals(10005L, db.csvCount(filter.copy(account = null)).first())
        assertEquals(3L, db.csvCount(filter.copy(account = "b")).first())
        assertEquals(10007L, db.csvCount(CsvFilter()).first())
        assertEquals(10004L, exportCsv(db, filter, 10004, dir, target))
        val totals = RoomBudgetRepository(db).analytics(ReportPeriod(day, day.plusDays(1)), zone)
            .first().accounts.getValue("a")
        val values = csv.useLines { lines ->
            lines.filter { it.startsWith("\"tea-") || it.startsWith("\"salary\"") }
                .groupBy { it.split('"')[5] }
                .mapValues { (_, rows) -> rows.sumOf { it.split('"')[7].replace(".", "").toBigInteger() } }
        }
        assertEquals(totals.income, values["INCOME"])
        assertEquals(totals.expenses, values["EXPENSE"])
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun emptyAndChangedResultsAndWriteFailures() = runBlocking {
        assertEquals(0L, exportCsv(db, filter, 0, dir, target))
        assertTrue(csv.readLines().single().startsWith("id,timestamp,kind,amount_bdt"))
        val original = csv.readBytes()
        seed()
        assertTrue(runCatching { exportCsv(db, filter, 4, dir, target) }.isFailure)
        assertArrayEquals(original, csv.readBytes())
        csv.writeBytes(byteArrayOf())
        assertTrue(runCatching { exportCsv(db, filter, 0, dir, target) }.exceptionOrNull() is ChangedCsvCount)
        assertEquals(0L, csv.length())
        val truncated = object : BackupDestination {
            override fun read() = ByteArrayInputStream(byteArrayOf())
            override fun write() = ByteArrayOutputStream()
        }
        assertTrue(runCatching { exportCsv(db, filter, 4, dir, truncated) }.isFailure)
        assertEquals(1, dir.listFiles()!!.size)
    }
}
