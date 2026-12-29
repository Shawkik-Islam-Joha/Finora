package com.shawkikjoha.finora.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class RoomWealthRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "wealth-${UUID.randomUUID()}.db"
    private var db = FinoraDatabase.open(context, name)
    private val wealth get() = RoomWealthRepository(db)
    private val ledger get() = RoomTransactionRepository(db)
    private val accounts get() = RoomAccountRepository(db)
    private val cash = Account("cash", "Cash", AccountType.CASH, LocalDate.of(2020, 1, 1), Bdt(10000))
    private val savings = cash.copy(id = "s", name = "Savings", type = AccountType.SAVINGS, opening = Bdt(2000))
    private val command = SavingsAllocation("submission", "g", "s", Bdt(1500))
    private val now = System.currentTimeMillis() - 1000

    @Before fun seed() = runBlocking {
        accounts.save(cash)
        accounts.save(savings)
        db.wealth().addGoal(GoalEntity("g", "লক্ষ্য", 10000))
        db.wealth().addGoal(GoalEntity("other", "Travel", 10000))
    }

    @After fun close() {
        db.close()
        context.deleteDatabase(name)
    }

    private suspend fun reject(reason: LedgerError, action: suspend () -> Unit) {
        try {
            action()
            fail("Expected $reason")
        } catch (failure: LedgerViolation) {
            assertEquals(reason, failure.reason)
        }
    }

    @Test fun racingRetriesCreateOneTransferAndOneReservationAcrossRestart() = runBlocking {
        val funded = command.copy(funding = Funding.Transfer("cash"))
        val results = List(8) {
            async {
                try {
                    wealth.allocate(funded)
                    null
                } catch (e: LedgerViolation) { e.reason }
            }
        }.awaitAll()
        assertEquals(1, results.count { it == null })
        assertEquals(7, results.count { it == LedgerError.DUPLICATE_ID })
        db.close()
        db = FinoraDatabase.open(context, name)
        val snapshot = ledger.observeOverview().first()
        assertEquals("submission", snapshot.history.single().entry.id)
        val summary = snapshot.accounts.summary
        assertEquals(Bdt(12000), summary.total)
        assertEquals(Bdt(8500), summary.available)
        assertEquals(Bdt(3500), summary.savings)
        assertEquals(Bdt.ZERO, summary.income)
        assertEquals(Bdt.ZERO, summary.expenses)
        assertEquals(Bdt(1500), wealth.reserved("s"))
        assertEquals(Reservation("s", "g", "লক্ষ্য", Bdt(1500)), ledger.observeOverview().first().reservations.single())
        assertEquals(1, db.wealth().goalHistory("g").size)
        assertTrue(db.wealth().linked("submission"))
    }

    @Test fun failedReservationRollsBackAnAlreadyInsertedTransferAndItsLink() = runBlocking {
        accounts.save(savings.copy(opening = Bdt(-1)), savings)
        reject(LedgerError.RESERVED) { wealth.allocate(command.copy(funding = Funding.Transfer("cash"))) }
        assertNull(ledger.find(command.id))
        assertNull(db.wealth().event(command.id))
        assertFalse(db.wealth().linked(command.id))
        assertEquals(Bdt.ZERO, wealth.reserved("s"))
        assertEquals(Bdt(-1), accounts.observe().first().summary.savings)
    }

    @Test fun existingTransferIsNotPostedAgainAndCannotBeReusedOrSilentlyChanged() = runBlocking {
        val posted = ledger.create(LedgerEntry("move", "cash", TransactionKind.TRANSFER, command.delta, now, "s"))
        val link = command.copy(funding = Funding.Existing(posted))
        wealth.allocate(link)
        reject(LedgerError.LINKED) { wealth.allocate(link.copy(id = "retry")) }
        assertNull(db.wealth().event("retry"))
        reject(LedgerError.LINKED) { ledger.update(posted, posted.entry.copy(amount = Bdt(1)), null) }
        reject(LedgerError.LINKED) { ledger.delete(posted) }
        val corrected = ledger.update(posted, posted.entry, "নোট")
        assertEquals(corrected, ledger.observeAll().first().single())
        assertEquals(Bdt(1500), wealth.reserved("s"))
    }

    @Test fun reservationsCannotOverlapOrBeConsumedThroughOrdinaryLedgerWrites() = runBlocking {
        wealth.allocate(command)
        reject(LedgerError.RESERVED) { wealth.allocate(command.copy(id = "two", goalId = "other")) }
        reject(LedgerError.RESERVED) { wealth.allocate(command.copy(id = "three", goalId = "other", delta = Bdt(-1))) }
        val expense = LedgerEntry("debit", "s", TransactionKind.EXPENSE, Bdt(501), now)
        reject(LedgerError.RESERVED) { ledger.create(expense) }
        assertNull(ledger.find("debit"))
        try {
            accounts.setArchived(savings, true)
            fail("Allocated savings cannot be archived")
        } catch (e: AccountException) { assertEquals(AccountIssue.RESERVED, e.issue) }
        assertFalse(requireNotNull(db.accounts().find("s")).isArchived)
        wealth.allocate(command.copy(id = "release", delta = Bdt(-1500)))
        assertTrue(ledger.observeOverview().first().reservations.isEmpty())
        ledger.create(expense)
        assertEquals(Bdt.ZERO, wealth.reserved("s"))
        assertEquals(Bdt(1499), accounts.observe().first().summary.savings)
    }

    @Test fun deletingOrEditingUnlinkedCreditsMustStillRespectReservations() = runBlocking {
        val income = ledger.create(LedgerEntry("extra", "s", TransactionKind.INCOME, Bdt(500), now))
        wealth.allocate(command.copy(delta = Bdt(2500)))
        reject(LedgerError.RESERVED) { ledger.delete(income) }
        reject(LedgerError.RESERVED) { ledger.update(income, income.entry.copy(amount = Bdt(499)), null) }
        assertEquals(income, ledger.find("extra"))
    }

    @Test fun wealthReferencesAndHistoricalCutoffsSurviveReopening() = runBlocking {
        val dao = db.wealth()
        try {
            dao.addValuation(ValuationEntity("v", "missing", now, 100))
            fail("An orphaned price must be rejected")
        } catch (_: SQLiteConstraintException) { }
        dao.addHolding(HoldingEntity("gold", "Gold", "metal", "gram"))
        dao.addEvent(WealthEventEntity("start", WealthKind.ASSET, now))
        dao.addMovement(AssetMovementEntity("start", "gold", AssetAction.OPENING, "0.00000125", 500))
        dao.addValuation(ValuationEntity("a", "gold", now, 500))
        dao.addValuation(ValuationEntity("b", "gold", now, 510))
        dao.addValuation(ValuationEntity("c", "gold", now + 1, 520))
        val deposit = savings.copy(id = "d", name = "DPS", type = AccountType.DEPOSIT)
        accounts.save(deposit)
        dao.addPlan(DepositPlanEntity("plan", "d", DepositType.DPS, "Bank", 10, 500, "7.125"))
        dao.addInstallment(InstallmentEntity("due", "plan", 41, 1000))
        dao.addEvent(WealthEventEntity("pay", WealthKind.DEPOSIT, now))
        dao.addPayment(DepositPaymentEntity("pay", "due", 400))
        dao.addCounterparty(CounterpartyEntity("person", "Friend"))
        dao.addLoan(LoanEntity("loan", "person", LoanDirection.LENT, 5000, 30))
        dao.addEvent(WealthEventEntity("collect", WealthKind.LOAN, now))
        dao.addRepayment(RepaymentEntity("collect", "loan", 1500, 100))
        db.close()
        db = FinoraDatabase.open(context, name)
        val read = db.wealth()
        assertNull(read.valuation("gold", now - 1))
        assertEquals("b", read.valuation("gold", now)?.id)
        assertEquals("0.00000125", read.movements("gold").single().quantity)
        assertEquals("due", read.installments(41, 41).single().id)
        assertEquals(400L, read.payments("due").single().amountMinor)
        assertEquals(LoanDirection.LENT, read.loans().single().direction)
        assertEquals(1500L, read.repayments("loan").single().principalMinor)
        val portfolio = wealth.summary()
        assertEquals(Bdt(3500), portfolio.receivables)
        assertEquals(Bdt(17500), portfolio.netWorth)
        read.addHolding(HoldingEntity("bike", "Bike", "vehicle", "each"))
        read.addEvent(WealthEventEntity("gift", WealthKind.ASSET, now))
        read.addMovement(AssetMovementEntity("gift", "bike", AssetAction.GIFT, "1", 0))
        read.addValuation(ValuationEntity("future", "bike", Long.MAX_VALUE, 42000))
        assertEquals(setOf("bike"), wealth.summary().missingPrices)
        assertNull(wealth.summary().netWorth)
        read.addValuation(ValuationEntity("today", "bike", now, 41000))
        assertEquals(Bdt(58500), wealth.summary().netWorth)
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
    }
}
