package com.shawkikjoha.finora.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.DepositOperation.*
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class RoomDepositTest {
    private val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
        FinoraDatabase::class.java).build()
    private val deposits = RoomDepositRepository(db)
    private val ledger = RoomTransactionRepository(db)
    private val today = LocalDate.now()
    private val dps = DepositTerms("plan", "deposit", "cash", "Bank", today.minusMonths(12), today,
        Bdt(200000), 31, 12, "7.5")
    private val fdr = dps.copy(months = 1, dueDay = 0)
    private suspend fun current() = deposits.observe().first().single { !it.closed }

    @Before fun setup() = runBlocking {
        val accounts = RoomAccountRepository(db)
        accounts.save(Account("cash", "Cash", AccountType.CASH, today.minusYears(2), Bdt(5000000)))
        accounts.save(Account("deposit", "DPS", AccountType.DEPOSIT, today.minusYears(2), Bdt(400000)))
    }
    @After fun done() = db.close()

    private suspend fun rejected(block: suspend () -> Unit) {
        try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) { }
    }

    @Test fun partialMultipleAndHistoricalPaymentsReconcileExactlyOnce() = runBlocking {
        deposits.open(dps)
        deposits.post("plan", DepositEvent("past", IMPORT, dps.start, Bdt(400000)))
        rejected { deposits.post("plan", DepositEvent("again", IMPORT, today, Bdt(1))) }
        val payment = DepositEvent("pay", PAY, today, Bdt(1999999), Bdt(55))
        deposits.post("plan", payment)
        rejected { deposits.post("plan", payment) }
        assertEquals(Bdt(199999), current().schedule.last().paid)
        deposits.post("plan", DepositEvent("last", PAY, today, Bdt(1)))
        assertEquals(Bdt(2400000), current().paid)
        assertTrue(current().schedule.all { it.paid == it.amount })
        val summary = ledger.observeOverview().first().accounts.summary
        assertEquals(Bdt(2400000), summary.savings)
        assertEquals(Bdt(55), summary.expenses)
        assertEquals(Bdt.ZERO, summary.income)
        assertEquals(Bdt(5399945), RoomWealthRepository(db).summary().netWorth)
        rejected { ledger.create(LedgerEntry("x", "deposit", TransactionKind.EXPENSE, Bdt(1), System.currentTimeMillis())) }
        deposits.reverse("plan", "last")
        assertEquals(Bdt(2399999), current().paid)
        assertNull(ledger.find("last-TRANSFER"))
    }

    @Test fun existingTransferIsLinkedOnlyOnceAndCorrectionKeepsOriginal() = runBlocking {
        val entry = LedgerEntry("transfer", "cash", TransactionKind.TRANSFER, Bdt(200000),
            System.currentTimeMillis(), "deposit")
        val posted = ledger.create(entry)
        deposits.open(dps)
        val event = DepositEvent("link", LINK, today, entry.amount, existing = posted)
        deposits.post("plan", event)
        rejected { deposits.post("plan", event.copy(id = "twice")) }
        rejected { ledger.update(posted, entry.copy(amount = Bdt(1))) }
        rejected { ledger.delete(posted) }
        assertEquals(1, ledger.observeAll().first().size)
        assertTrue(entry.id in ledger.observeOverview().first().linkedTransfers)
        deposits.reverse("plan", "link")
        assertEquals(posted, ledger.find("transfer"))
        assertEquals(Bdt.ZERO, current().paid)
        assertFalse(db.wealth().linked("transfer"))
        assertFalse(entry.id in ledger.observeOverview().first().linkedTransfers)
    }

    @Test fun interestPartialSettlementRenewalAndEarlyClosure() = runBlocking {
        deposits.open(fdr, DepositEvent("fund", PAY, fdr.start, fdr.total))
        deposits.post("plan", DepositEvent("coupon", INTEREST, today, Bdt(5000), Bdt(200)))
        deposits.post("plan", DepositEvent("part", SETTLE, today, Bdt(25000)))
        val renewed = fdr.copy(id = "next", start = today, maturity = today.plusYears(1),
            principal = Bdt(175000), previous = "plan")
        rejected { deposits.open(renewed.copy(principal = Bdt(175001))) }
        assertEquals(Bdt(175000), current().outstanding)
        val partial = ledger.observeOverview().first()
        assertEquals(Bdt(175000), partial.lockedPrincipal["deposit"])
        assertEquals(Bdt(5404800), RoomWealthRepository(db).summary().netWorth)
        deposits.open(renewed)
        assertEquals(Bdt(175000), current().outstanding)
        deposits.post("next", DepositEvent("close", CLOSE, today, Bdt(175000)))
        assertTrue(deposits.observe().first().all { it.closed && it.outstanding == Bdt.ZERO })
        val summary = ledger.observeOverview().first().accounts.summary
        assertEquals(Bdt(5000), summary.income)
        assertEquals(Bdt(200), summary.expenses)
        assertEquals(Bdt(5404800), summary.total)
        assertEquals(Bdt(400000), summary.savings)
        assertEquals(Bdt(5004800), summary.available)
        assertEquals(Bdt(5404800), RoomWealthRepository(db).summary().netWorth)
    }

    @Test fun failedCorrectionLeavesFundingAndSettlementIntact() = runBlocking {
        deposits.open(fdr, DepositEvent("fund", PAY, fdr.start, fdr.total))
        deposits.post("plan", DepositEvent("part", SETTLE, today, Bdt(50000)))
        rejected { deposits.reverse("plan", "fund") }
        assertEquals(Bdt(150000), current().outstanding)
        assertEquals(Bdt(150000), ledger.observeOverview().first().lockedPrincipal["deposit"])
        assertNotNull(ledger.find("fund-TRANSFER"))
        assertTrue(db.wealth().linked("fund-TRANSFER"))
        deposits.reverse("plan", "part")
        deposits.reverse("plan", "fund")
        assertEquals(Bdt.ZERO, current().paid)
        assertTrue(ledger.observeAll().first().isEmpty())
        assertTrue(current().history.all { it.reversed })
    }
}
