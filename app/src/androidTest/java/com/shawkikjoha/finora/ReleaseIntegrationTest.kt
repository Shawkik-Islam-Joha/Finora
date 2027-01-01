package com.shawkikjoha.finora

import android.os.*
import android.util.Log
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.data.ReminderStore
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.accounts.savingsStore
import com.shawkikjoha.finora.ui.home.homeStore
import com.shawkikjoha.finora.ui.transactions.ActivityIndex
import com.shawkikjoha.finora.ui.transactions.ActivityCalendar
import com.shawkikjoha.finora.ui.transactions.ActivityQuery
import java.io.File
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

// Only the isolated upgrade runner installs and populates the synthetic v0.5.0 app.
class ReleaseIntegrationTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication
    private val zone = ZoneId.of("Asia/Dhaka")
    private val day = LocalDate.of(2025, 7, 2)
    private val secret = "Disposable fixture only"
    private fun fixture() = org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("baseline") == "5")

    private class Document(val file: File) : BackupDestination {
        // The document picker creates an empty file before returning its URI.
        init { check(file.createNewFile()) }
        override fun read() = file.inputStream()
        override fun write() = file.outputStream()
    }

    private suspend fun <T> measure(label: String, work: suspend () -> T): T {
        val before = Debug.getPss()
        val start = SystemClock.elapsedRealtime()
        val result = work()
        val elapsed = SystemClock.elapsedRealtime() - start
        Log.i("FinoraRelease", "$label elapsedMs=$elapsed pssKiB=$before->${Debug.getPss()}")
        return result
    }

    @Test fun roundTrip() {
        fixture()
        runBlocking(Dispatchers.Default) {
            assertEquals("1.0.0", BuildConfig.VERSION_NAME)
            assertEquals(7, BuildConfig.VERSION_CODE)
            assertEquals(10005L, app.database.csvCount(CsvFilter()).first())
            assertEquals(Bdt(1138501), app.ledger.snapshot().summary().total)
            val reminder = Reminder(UUID.randomUUID().toString(), "Synthetic", LocalTime.NOON,
                LocalDate.now().plusDays(1), Cadence.MONTHLY)
            ReminderStore.change(app.homeStore, null, reminder)
            val zip = Document(File(app.filesDir, "release.zip"))
            val csv = Document(File(app.filesDir, "release.csv"))
            val heartbeat = launch(Dispatchers.Main, start = CoroutineStart.LAZY) {
                var previous = SystemClock.elapsedRealtime()
                var worst = 0L
                var ticks = 0
                try {
                    while (isActive) {
                        delay(50)
                        val now = SystemClock.elapsedRealtime()
                        worst = maxOf(worst, now - previous)
                        previous = now
                        ticks++
                    }
                } finally {
                    Log.i("FinoraRelease", "mainLoop ticks=$ticks maxIntervalMs=$worst")
                    assertTrue(ticks > 0)
                }
            }
            heartbeat.start()
            try {
                measure("backup") {
                    createBackup(app.database, { mapOf("dashboard" to app.homeStore.data.first(),
                        "savings" to app.savingsStore.data.first()) }, app.cacheDir, secret.toCharArray(), zip)
                }
                val stamp = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                app.database.withTransaction {
                    repeat(10_000) { i ->
                        app.database.transactions().insert(TransactionEntity("expense-$i", "cash",
                            TransactionKind.EXPENSE, 25L, stamp + i, stamp + i, description = "চা, $i"))
                    }
                }
                measure("export") { exportCsv(app.database, CsvFilter(day, day, zone = zone), 10000L, app.cacheDir, csv) }
                ReminderStore.change(app.homeStore, reminder, null)
                measure("restore") {
                    val preview = stageRestore(app, secret.toCharArray()) { zip.read() }
                    assertEquals(10005L, preview.meta.rows.getValue("transactions"))
                    assertEquals(Bdt(1138501), preview.summary.total)
                    assertEquals(Bdt(888501), app.ledger.snapshot().summary().total)
                    preview.replace(app)
                }
                assertEquals(listOf(reminder), ReminderStore.observe(app.homeStore).first())
                val records = measure("parse") { csv.read().use { readCsv(it) } }
                val plan = measure("preview") { app.database.previewImport(records) }
                assertEquals(10000, plan.accepted)
                assertEquals(0, plan.rejected)
                assertEquals(Bdt(888501), plan.after.total)
                measure("import") { app.database.applyImport(plan) }
                val repeat = measure("repeat") { app.database.previewImport(records) }
                assertEquals(10000, repeat.skipped)
                assertEquals(0, repeat.accepted)
                verify()
            } finally {
                heartbeat.cancelAndJoin()
            }
        }
    }

    @Test fun reopen() {
        fixture()
        runBlocking { verify() }
    }

    private suspend fun verify() {
        val database = app.database
        assertEquals(20005L, database.csvCount(CsvFilter()).first())
        assertEquals("চা, 9999", database.transactions().find("expense-9999")?.description)
        assertEquals(Bdt(4000), app.wealth.reserved("s"))
        assertEquals(1, ReminderStore.observe(app.homeStore).first().size)
        assertFalse(app.reminderAlarms.enabled.value)
        assertEquals(Bdt(888501), app.ledger.snapshot().summary().total)
        val period = ReportPeriod(day.minusDays(1), day.plusDays(1))
        val report = measure("report") {
            app.wealth.analytics(Comparison(period, period.previous(), DayOfWeek.MONDAY))
        }
        assertEquals(250000.toBigInteger(), report.selected.spending.total)
        assertEquals(888501.toBigInteger(), report.selected.statements.all.closing)
        val overview = measure("overview") { app.transactions.observeOverview().first() }
        val index = ActivityIndex(overview, ActivityCalendar(zone))
        val found = measure("search") { index.run(ActivityQuery(search = "expense 9999")) }
        assertEquals("expense-9999", found.rows.single().entry.id)
        val again = measure("indexed") { index.run(ActivityQuery(search = "expense 9998")) }
        assertEquals("expense-9998", again.rows.single().entry.id)
        database.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
        Log.i("FinoraRelease", "verified rows=20005 reminders=1 fundsPoisha=888501")
    }
}
