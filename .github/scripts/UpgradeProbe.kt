package com.shawkikjoha.finora

import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.domain.*
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

// Only compiled into the historical instrumentation APK on disposable CI emulators.
// The same probe runs in the installed app's process before and after replacement.
class UpgradeProbe {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication
    private val day = LocalDate.of(2025, 1, 1)
    private val accounts = listOf(
        Account("cash", "Cash", AccountType.CASH, day, Bdt(500000), notes = "নগদ"),
        Account("bank", "Bank", AccountType.BANK, day, Bdt(2000000)),
        Account("wallet", "Wallet", AccountType.MOBILE_WALLET, day, Bdt(300000)),
        Account("savings", "Savings", AccountType.SAVINGS, day, Bdt(1000000)),
        Account("dps", "DPS", AccountType.DEPOSIT, day, Bdt(200000)),
    )
    private val tea = Category("custom", "চা", CategoryKind.EXPENSE, "food", 0xFF006B58.toInt())
    private val time = 1750000000000L
    private val rows = listOf(
        LedgerEntry("1", "bank", TransactionKind.INCOME, Bdt(3000000), time, categoryId = "income.salary"),
        LedgerEntry("2", "cash", TransactionKind.EXPENSE, Bdt(25000), time, categoryId = "expense.food"),
        LedgerEntry("3", "wallet", TransactionKind.EXPENSE, Bdt(15075), time, categoryId = tea.id),
        LedgerEntry("4", "cash", TransactionKind.INCOME, Bdt(50025), time),
        LedgerEntry("5", "bank", TransactionKind.TRANSFER, Bdt(500000), time, "cash"),
        LedgerEntry("6", "cash", TransactionKind.TRANSFER, Bdt(100000), time, "wallet"),
        LedgerEntry("7", "bank", TransactionKind.TRANSFER, Bdt(1000000), time, "savings"),
        LedgerEntry("8", "savings", TransactionKind.TRANSFER, Bdt(200000), time, "dps"),
    )
    private val snapshot = File(app.filesDir, "ci-upgrade-records.txt")

    @Suppress("DEPRECATION")
    private fun version(code: Int) {
        val installed = app.packageManager.getPackageInfo(app.packageName, 0)
        assertEquals(code, installed.versionCode)
        assertEquals(if (code == 6) "0.9.0-dev" else "0.$code.0", installed.versionName)
        assertEquals(when (code) { 5, 6 -> 10; 4 -> 7; else -> 1 }, app.database.openHelper.readableDatabase.version)
    }

    // Keep storage-level checks independent of repository mapping and data class equality.
    private val raw = File(app.filesDir, "ci-upgrade-raw.txt")

    private fun stored(): String = buildString {
        val db = app.database.openHelper.readableDatabase
        db.query("PRAGMA integrity_check").use { check(it.moveToFirst() && it.getString(0) == "ok") }
        db.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) }
        for (table in listOf("accounts", "categories", "transactions")) {
            db.query("SELECT * FROM $table ORDER BY id").use { cursor ->
                appendLine(cursor.columnNames.joinToString("|"))
                while (cursor.moveToNext()) {
                    for (i in 0 until cursor.columnCount) {
                        val value = if (cursor.isNull(i)) "" else cursor.getString(i)
                        append(cursor.getType(i)).append(':').append(value.length).append(':').append(value)
                    }
                    appendLine()
                }
            }
        }
        if (db.version >= 7) {
            for (table in listOf("goals", "deposit_plans", "holdings", "loans", "wealth_events")) {
                db.query("SELECT 1 FROM $table LIMIT 1").use { check(!it.moveToFirst()) }
            }
        }
    }

    private suspend fun verify(extra: Long = 0): String {
        val data = app.transactions.observeOverview().first()
        assertEquals(accounts.map { it.copy(archived = it.id == "dps") }.sortedBy { it.id },
            data.accounts.rows.map { it.account }.sortedBy { it.id })
        assertEquals(21, data.categories.size)
        assertTrue(tea.copy(archived = true) in data.categories)
        assertEquals(rows.reversed().map { if (it.id == "4") it.copy(amount = Bdt(50025 + extra)) else it },
            data.history.map { it.entry })
        assertEquals("স্থানান্তর · ৬", data.history.single { it.entry.id == "6" }.description)
        val summary = data.accounts.summary
        assertEquals(mapOf("cash" to Bdt(925025 + extra), "wallet" to Bdt(384925), "bank" to Bdt(3500000),
            "savings" to Bdt(1800000), "dps" to Bdt(400000)), summary.balances)
        assertEquals(Bdt(4809950 + extra), summary.available)
        assertEquals(Bdt(1800000), summary.savings)
        assertEquals(Bdt(400000), summary.archived)
        assertEquals(Bdt(7009950 + extra), summary.total)
        assertEquals(Bdt(3050025 + extra), summary.income)
        assertEquals(Bdt(40075), summary.expenses)
        // Compare all stored fields, including original timestamps and nulls.
        return listOf(data.accounts.rows.sortedBy { it.account.id }, data.categories.sortedBy { it.id },
            data.history).joinToString("\n")
    }

    @Test fun seed() = runBlocking {
        version(requireNotNull(InstrumentationRegistry.getArguments().getString("baseline")).toInt())
        check(app.accounts.observe().first().rows.isEmpty())
        for (account in accounts) app.accounts.save(account)
        app.categories.save(tea)
        for (entry in rows) app.transactions.create(entry, if (entry.id == "6") "স্থানান্তর · ৬" else null)
        app.categories.setArchived(tea, true)
        app.accounts.setArchived(accounts.last(), true)
        snapshot.writeText(verify())
        raw.writeText(stored())
    }

    @Test fun upgrade() = runBlocking {
        version(6)
        assertEquals(raw.readText(), stored())
        assertEquals(snapshot.readText(), verify())
        val original = requireNotNull(app.transactions.find("4"))
        app.transactions.update(original, original.entry.copy(amount = Bdt(50026)), null)
        snapshot.writeText(verify(1))
        raw.writeText(stored())
    }

    @Test fun reopen() = runBlocking {
        version(6)
        assertEquals(raw.readText(), stored())
        assertEquals(snapshot.readText(), verify(1))
    }
}
