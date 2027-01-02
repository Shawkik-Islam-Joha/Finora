package com.shawkikjoha.finora

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.data.repository.*
import com.shawkikjoha.finora.domain.*
import java.io.ByteArrayOutputStream
import java.time.*
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class CsvImportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "import-" + UUID.randomUUID() + ".db"
    private var db = FinoraDatabase.open(context, name)
    private val day = LocalDate.of(2025, 5, 16)
    private val zone = ZoneId.systemDefault()
    private val time = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @After fun clean() {
        db.close()
        context.deleteDatabase(name)
    }

    private suspend fun seed(database: FinoraDatabase) {
        database.accounts().insert(AccountEntity("a", "Cash", AccountType.CASH, 0, 10000))
        database.accounts().insert(AccountEntity("b", "Savings", AccountType.SAVINGS, 0))
        database.categories().insert(CategoryEntity("c", "Tea", CategoryKind.EXPENSE))
    }

    @Test fun exportedRowsRepeatAndReopen() = runBlocking {
        seed(db)
        val source = Room.inMemoryDatabaseBuilder(context, FinoraDatabase::class.java).build()
        val bytes = ByteArrayOutputStream()
        val file = object : BackupDestination {
            override fun read() = bytes.toByteArray().inputStream()
            override fun write() = bytes
        }
        try {
            seed(source)
            for (id in listOf("first", "second")) {
                source.transactions().insert(TransactionEntity(id, "a", TransactionKind.EXPENSE, 1250, time, time,
                    categoryId = "c", description = "=চা, \"দুধ\"\nline"))
            }
            source.transactions().insert(TransactionEntity("move", "a", TransactionKind.TRANSFER, 2000, time, time,
                destinationAccountId = "b"))
            source.transactions().insert(TransactionEntity("pay", "a", TransactionKind.INCOME, 5025, time, time,
                description = "'+literal"))
            exportCsv(source, CsvFilter(), 4, context.cacheDir, file)
        } finally { source.close() }
        val month = YearMonth.from(day)
        RoomBudgetRepository(db).save(BudgetPlan(month, fixed = Bdt(5000)))
        val records = file.read().use { readCsv(it) }
        val plan = db.previewImport(records)
        assertEquals(4, plan.accepted)
        assertEquals(1, plan.similar)
        assertEquals(0, db.transactions().analyticsEntries().size)
        assertEquals(Bdt(12525), plan.after.total)
        db.applyImport(plan)
        assertTrue(runCatching { db.applyImport(plan) }.exceptionOrNull() is StaleImport)
        db.close()
        db = FinoraDatabase.open(context, name)
        assertEquals(4, db.previewImport(records).skipped)
        assertEquals(4, db.transactions().analyticsEntries().size)
        assertEquals("=চা, \"দুধ\"\nline", db.transactions().find("first")?.description)
        assertEquals("'+literal", db.transactions().find("pay")?.description)
        assertEquals(mapOf("a" to Bdt(10525), "b" to Bdt(2000)), RoomLedgerRepository(db).snapshot().summary().balances)
        assertEquals(2500.toBigInteger(), RoomBudgetRepository(db).timeline(zone, day).first().getValue(month).remaining)
        val range = ReportPeriod(day, day.plusDays(1))
        val report = RoomWealthRepository(db).analytics(Comparison(range, range.previous(), DayOfWeek.MONDAY))
        assertEquals(2500.toBigInteger(), report.selected.spending.total)
        assertEquals(12525.toBigInteger(), report.selected.statements.all.closing)
    }

    @Test fun filteredRecoveryExplainsLinkedAndRepeatedRows() = runBlocking {
        seed(db)
        val source = Room.inMemoryDatabaseBuilder(context, FinoraDatabase::class.java).build()
        val bytes = ByteArrayOutputStream()
        val destination = object : BackupDestination {
            override fun read() = bytes.toByteArray().inputStream()
            override fun write() = bytes
        }
        val note = "চা, \"দুধ\"\nবিকেল"
        try {
            seed(source)
            val dao = source.transactions()
            dao.insert(TransactionEntity("tea", "a", TransactionKind.EXPENSE, 1250, time, time,
                categoryId = "c", description = note))
            dao.insert(TransactionEntity("move", "a", TransactionKind.TRANSFER, 2000, time, time,
                destinationAccountId = "b"))
            dao.insert(TransactionEntity("loan", "a", TransactionKind.LOAN_IN, 5000, time, time))
            source.wealth().addEvent(WealthEventEntity("fund", WealthKind.LOAN, time))
            source.wealth().link(WealthLinkEntity("loan", "fund", LinkRole.PRINCIPAL))
            dao.insert(TransactionEntity("unrelated", "b", TransactionKind.INCOME, 111, time, time))
            val next = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            dao.insert(TransactionEntity("outside", "a", TransactionKind.INCOME, 222, next, next))
            exportCsv(source, CsvFilter(day, day, "a", zone), 3, context.cacheDir, destination)
        } finally { source.close() }

        // Repeat an actual exported record including the quoted newline.
        val csv = bytes.toString("UTF-8")
        val batch = csv + csv.substring(csv.indexOf("\"tea\","))
        val rows = readCsv(batch.byteInputStream())
        assertEquals(listOf("loan", "move", "tea", "tea"), rows.map { it.cells.first() })
        val preview = db.previewImport(rows)
        assertEquals(listOf(Decision.REJECT, Decision.ACCEPT, Decision.ACCEPT, Decision.SKIP),
            preview.rows.map { it.decision })
        assertEquals(2, preview.rows.first().line)
        assertTrue(preview.rows.first().detail.contains("encrypted restore"))
        assertTrue(preview.rows.last().detail.contains("Already included"))
        assertEquals(Bdt(10000), preview.before.total)
        assertEquals(Bdt(8750), preview.after.total)
        db.applyImport(preview)
        db.close()
        db = FinoraDatabase.open(context, name)
        val repeat = db.previewImport(readCsv(batch.byteInputStream()))
        assertEquals(0, repeat.accepted)
        assertEquals(3, repeat.skipped)
        assertEquals(1, repeat.rejected)
        assertEquals(repeat.before, repeat.after)
        assertEquals(mapOf("a" to Bdt(6750), "b" to Bdt(2000)), repeat.after.balances)
        assertEquals(note, db.transactions().find("tea")?.description)
        assertEquals(2, db.transactions().analyticsEntries().size)
    }

    private fun row(id: String) = listOf(id, Instant.ofEpochMilli(time).toString(), "EXPENSE", "1.00",
        "a", "Cash", "c", "Tea", "", "", "", "false", "")

    @Test fun validationAndInterruptedWrite() = runBlocking {
        seed(db)
        db.accounts().insert(AccountEntity("old", "Old", AccountType.CASH, 0, isArchived = true))
        db.wealth().addGoal(GoalEntity("goal", "Trip", 9000))
        db.wealth().addEvent(WealthEventEntity("reserve", WealthKind.ALLOCATION, time))
        db.wealth().allocate(AllocationEntity("reserve", "goal", "b", 500))
        db.accounts().update(AccountEntity("b", "Savings", AccountType.SAVINGS, 0, 500))
        val records = mutableListOf<CsvRecord>()
        fun add(id: String, vararg changes: Pair<Int, String>) {
            val cells = row(id).toMutableList()
            for ((i, text) in changes) cells[i] = text
            records += CsvRecord(records.size + 2, cells)
        }
        add("one")
        add("one")
        add("two", 4 to "", 6 to "")
        add("linked", 11 to "true")
        add("loan", 2 to "LOAN_IN")
        add("missing", 4 to "unknown")
        add("old", 4 to "old")
        add("badCategory", 6 to "unknown")
        add("invalid", 1 to "not-a-date")
        add("transfer", 2 to "TRANSFER", 8 to "a", 6 to "", 7 to "")
        add("overflow", 3 to "92233720368547758.09")
        add("conflict")
        add("conflict", 3 to "2.11")
        add("reserved", 4 to "b")
        add("tooMuch", 2 to "INCOME", 6 to "", 7 to "", 3 to "92233720368547758.07")
        val plan = db.previewImport(records)
        assertEquals(2, plan.accepted)
        assertEquals(1, plan.skipped)
        assertEquals((5..16).toList(), plan.rows.filter { it.decision == Decision.REJECT }.map { it.line })
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER stop_import BEFORE INSERT ON transactions WHEN NEW.id='two' BEGIN SELECT RAISE(ABORT,'test interruption'); END")
        assertTrue(runCatching { db.applyImport(plan) }.isFailure)
        assertTrue(db.transactions().analyticsEntries().isEmpty())
        sql.execSQL("DROP TRIGGER stop_import")
        db.applyImport(plan)
        assertEquals(2, db.transactions().analyticsEntries().size)
        val clash = row("one").toMutableList().apply { this[3] = "5.00" }
        assertEquals(1, db.previewImport(listOf(CsvRecord(2, clash))).rejected)
    }
}
