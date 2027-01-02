package com.shawkikjoha.finora.data.repository

import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.domain.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

// Use a private throwaway database, never the installed ledger or its preferences.
class ReleaseBaselineTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val clock = Clock.fixed(Instant.parse("2026-01-15T06:00:00Z"), ZoneId.of("Asia/Dhaka"))

    @Test fun emptyLedger() = checkLedger(false)
    @Test fun everydayLedger() = checkLedger(true)

    private fun checkLedger(populate: Boolean) {
        val name = "baseline-${UUID.randomUUID()}.db"
        fun open() = FinoraDatabase.open(context, name)
        runBlocking {
            var db = open()
            try {
                if (populate) {
                    val accounts = RoomAccountRepository(db, clock)
                    val day = LocalDate.now(clock).withDayOfMonth(1)
                    accounts.save(Account("c", "Cash", AccountType.CASH, day, Bdt(100000)))
                    accounts.save(Account("s", "Savings", AccountType.SAVINGS, day, Bdt(25000)))
                    val tx = RoomTransactionRepository(db, clock)
                    val at = clock.millis()
                    tx.create(LedgerEntry("pay", "c", TransactionKind.INCOME, Bdt(50025), at - 2))
                    tx.create(LedgerEntry("tea", "c", TransactionKind.EXPENSE, Bdt(7535), at - 1), "চা, দুধ")
                    tx.create(LedgerEntry("move", "c", TransactionKind.TRANSFER, Bdt(20000), at, "s"))
                }
                val expected = if (populate) LedgerSummary(
                    balances = mapOf("c" to Bdt(122490), "s" to Bdt(45000)),
                    income = Bdt(50025), expenses = Bdt(7535), available = Bdt(122490),
                    savings = Bdt(45000), archived = Bdt.ZERO, total = Bdt(167490),
                ) else LedgerSummary(emptyMap(), Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, Bdt.ZERO)
                suspend fun verify() {
                    assertEquals(expected, RoomLedgerRepository(db).snapshot().summary())
                    val tx = RoomTransactionRepository(db, clock)
                    assertEquals(if (populate) 3 else 0, tx.observeAll().first().size)
                    if (populate) assertEquals("চা, দুধ", tx.find("tea")?.description)
                    db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
                }
                verify()
                db.close()
                db = open()
                verify()
            } finally {
                db.close()
                context.deleteDatabase(name)
            }
        }
    }
}
