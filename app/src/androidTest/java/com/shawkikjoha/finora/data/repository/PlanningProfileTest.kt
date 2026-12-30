package com.shawkikjoha.finora.data.repository

import android.os.Build
import android.os.Debug
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.profileLog
import java.time.*
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlanningProfileTest {
    @Test fun reportChartAndBudgetAgreeAcrossLeapDayAndCorrections() {
        if (Build.VERSION.SDK_INT != 35) return
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "planning-${UUID.randomUUID()}.db"
        val reads = AtomicInteger()
        val db = Room.databaseBuilder(context, FinoraDatabase::class.java, name)
            .setQueryCallback(object : RoomDatabase.QueryCallback {
                override fun onQuery(sqlQuery: String, bindArgs: List<Any?>) {
                    if (sqlQuery.trimStart().startsWith("SELECT", ignoreCase = true)) reads.incrementAndGet()
                }
            }, Executor { it.run() }).build()
        try {
            runBlocking(Dispatchers.Default) {
                val zone = ZoneId.of("Asia/Dhaka")
                val end = LocalDate.of(2024, 2, 29)
                val start = end.withDayOfMonth(1)
                val clock = Clock.fixed(end.atTime(23, 59).atZone(zone).toInstant(), zone)
                val repo = RoomWealthRepository(db, clock)
                val tx = RoomTransactionRepository(db, clock)
                val budget = RoomBudgetRepository(db)
                val accounts = RoomAccountRepository(db)
                accounts.save(Account("c", "Cash", AccountType.CASH, start.minusYears(1), Bdt(10000)))
                accounts.save(Account("s", "Savings", AccountType.SAVINGS, start.minusYears(1)))
                val month = YearMonth.from(end)
                budget.save(BudgetPlan(month, fixed = Bdt(700000)))
                budget.save(BudgetPlan(month.plusMonths(1), fixed = Bdt(700000),
                    rollover = RolloverRule(Rollover.BOTH)))
                val at = start.atStartOfDay(zone).toInstant().toEpochMilli()
                val now = clock.millis()
                // Each four rows add 100.01 income, 2.00 spending and a 5.00 internal transfer.
                db.withTransaction {
                    db.openHelper.writableDatabase.execSQL("""
                        WITH RECURSIVE seq(i) AS (SELECT 0 UNION ALL SELECT i+1 FROM seq WHERE i<11999)
                        INSERT INTO transactions(id,accountId,kind,amountMinor,occurredAtMillis,
                            createdAtMillis,updatedAtMillis,destinationAccountId)
                        SELECT 'e'||i,'c',CASE i%4 WHEN 0 THEN 'INCOME' WHEN 2 THEN 'TRANSFER' ELSE 'EXPENSE' END,
                            CASE i%4 WHEN 0 THEN 10001 WHEN 1 THEN 125 WHEN 2 THEN 500 ELSE 75 END,
                            $at+(i%29)*86400000,$now,$now,CASE WHEN i%4=2 THEN 's' END FROM seq
                    """.trimIndent())
                }
                val comparison = AnalysisRange.MONTH.compare(end, DayOfWeek.MONDAY, false)
                val samples = mutableListOf<String>()
                suspend fun measure(label: String, action: suspend () -> Unit) {
                    reads.set(0)
                    val before = Debug.getPss()
                    val elapsed = measureTimeMillis { action() }
                    val count = reads.get()
                    samples.add("$label ms=$elapsed selects=$count pssKiB=$before/${Debug.getPss()}")
                    assertTrue("Unexpected SELECT count $count for $label", count in 1..150)
                }
                measure("report") {
                    val data = repo.analytics(comparison)
                    val funds = data.selected.statements
                    assertEquals(12000, funds.all.lines.size)
                    assertEquals(30003000.toBigInteger(), funds.all.income)
                    assertEquals(600000.toBigInteger(), funds.all.expenses)
                    assertEquals(29413000.toBigInteger(), funds.all.closing)
                    assertEquals(1500000.toBigInteger(), data.selected.netSaved)
                    assertTrue((funds.individual.values + funds.all).all { it.difference.signum() == 0 })
                    assertEquals("98.0%", data.selected.savingsRate)
                }
                measure("chart") {
                    val series = repo.charts(start, end, zone).first()
                    assertEquals(29, series.buckets.size)
                    assertEquals(600000.toBigInteger(), series.flows.sumOf { it.expenses })
                    assertEquals(30003000.toBigInteger(), series.flows.sumOf { it.income })
                    assertTrue(series.flows.last().expenses.signum() > 0)
                }
                suspend fun carry() = budget.timeline(zone, end.plusDays(1)).first().getValue(month.plusMonths(1)).carry
                measure("budget") { assertEquals(100000.toBigInteger(), carry()) }
                val original = requireNotNull(tx.find("e1"))
                val edited = tx.update(original, original.entry.copy(amount = Bdt(126)))
                assertEquals(99999.toBigInteger(), carry())
                val undo = tx.delete(edited)
                assertEquals(100125.toBigInteger(), carry())
                undo.restore()
                assertEquals(99999.toBigInteger(), carry())
                assertEquals(600001.toBigInteger(), repo.analytics(comparison).selected.spending.total)
                profileLog("planning", "API35 12000 rows " + samples.joinToString(" | "))
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
