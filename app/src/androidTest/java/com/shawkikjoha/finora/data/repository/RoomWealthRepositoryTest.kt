package com.shawkikjoha.finora.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.math.BigInteger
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
    @Test fun healthBudgetStopsAtTheSelectedDay() = runBlocking {
        val zone = java.time.ZoneId.systemDefault()
        val day = LocalDate.of(2024, 3, 8)
        val repo = RoomBudgetRepository(db)
        repo.save(BudgetPlan(java.time.YearMonth.from(day), fixed = Bdt(50000)))
        for (i in 0L..1L) {
            val at = day.plusDays(i).atStartOfDay(zone).toInstant().toEpochMilli()
            db.transactions().insert(TransactionEntity("cost-$i", "cash", TransactionKind.EXPENSE, 5000, at, at))
        }
        val historical = repo.timelineThrough(zone, day.plusDays(1), day).first().values.single()
        val full = repo.timeline(zone, day.plusDays(1)).first().values.single()
        assertEquals(5000.toBigInteger(), historical.analytics.totals.expenses)
        assertEquals(10000.toBigInteger(), full.analytics.totals.expenses)
    }

    @Test fun analyticsReconcilesTransfersReservationsAndCorrections() = runBlocking {
        val day = LocalDate.of(2024, 3, 8)
        val at = day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        db.transactions().insert(TransactionEntity("prior", "cash", TransactionKind.EXPENSE, 2000, at - 1, at))
        db.transactions().insert(TransactionEntity("salary", "cash", TransactionKind.INCOME, 30000, at, at))
        val expense = TransactionEntity("food", "cash", TransactionKind.EXPENSE, 5000, at, at)
        db.transactions().insert(expense)
        db.transactions().insert(TransactionEntity("reserve", "cash", TransactionKind.TRANSFER, 6000, at, at,
            destinationAccountId = "s"))
        db.wealth().addEvent(WealthEventEntity("alloc", WealthKind.ALLOCATION, at))
        db.wealth().allocate(AllocationEntity("alloc", "g", "s", 1500))
        val selection = AnalysisRange.TODAY.compare(day, java.time.DayOfWeek.MONDAY, true)
        val report = wealth.analytics(selection)
        assertEquals(2000.toBigInteger(), report.previous.spending.total)
        val book = report.selected.statements
        assertEquals(BigInteger.ZERO, book.all.difference)
        assertEquals(3, book.all.lines.size)
        assertEquals(6000.toBigInteger(), book.individual.getValue("s").transfers)
        assertEquals((-6000).toBigInteger(), book.individual.getValue("cash").transfers)
        assertEquals(25000.toBigInteger(), report.selected.net)
        assertEquals(report.selected.net, report.selected.change)
        assertEquals("83.3%", report.selected.savingsRate)
        assertEquals(6000.toBigInteger(), report.selected.netSaved)
        assertEquals(1500.toBigInteger(), report.selected.goals.single().after)
        db.transactions().update(expense.copy(amountMinor = 4000))
        assertEquals(26000.toBigInteger(), wealth.observeAnalytics(selection).first().selected.change)
    }

    @Test fun upgradeNinePreservesLimitsAndRecalculatesRolloverAfterCorrections() = runBlocking {
        openPriorSchema(9) { raw ->
            raw.execSQL("INSERT INTO budgets VALUES ('2024-01',19723,1,5000,NULL,NULL,0,0)")
            raw.execSQL("INSERT INTO categories (id,name,kind,isArchived) VALUES ('food','Food','EXPENSE',0)")
            raw.execSQL("INSERT INTO category_limits VALUES ('2024-01','food',2000,70,90)")
            raw.execSQL("INSERT INTO accounts (id,name,type,openedOnEpochDay,openingBalanceMinor,currencyCode,isArchived) VALUES ('a','Cash','CASH',1,9000,'BDT',0)")
        }
        val repo = RoomBudgetRepository(db)
        val jan = repo.plans().first().single()
        assertEquals(RolloverRule(), jan.rollover)
        assertEquals(CategoryLimit(2000), jan.limits["food"])
        val feb = jan.copy(month = jan.month.plusMonths(1), rollover = RolloverRule(Rollover.BOTH, Bdt(2500)))
        repo.saveMonth(feb, null, true, feb.period.start)
        repo.advance(feb.period.endExclusive)
        val zone = java.time.ZoneId.of("Asia/Dhaka")
        val stream = repo.timeline(zone, feb.period.endExclusive)
        val time = feb.period.start.atStartOfDay(zone).toInstant().toEpochMilli()
        val item = TransactionEntity("exp", "a", TransactionKind.EXPENSE, 3000, time - 1, time)
        db.transactions().insert(item)
        assertEquals(7000.toBigInteger(), stream.first().getValue(feb.month).limit)
        db.transactions().update(item.copy(amountMinor = 6000))
        assertEquals(4000.toBigInteger(), stream.first().getValue(feb.month).limit)
        db.transactions().update(item.copy(occurredAtMillis = time))
        val corrected = stream.first().getValue(feb.month)
        assertEquals(2500.toBigInteger(), corrected.carry)
        assertEquals(4500.toBigInteger(), corrected.remaining)
        db.transactions().deleteById("exp")
        assertEquals(7500.toBigInteger(), stream.first().getValue(feb.month).limit)
        assertEquals(feb.rollover, stream.first().getValue(feb.month.plusMonths(1)).plan.rollover)
        repo.delete(jan)
        assertEquals(BigInteger.ZERO, stream.first().getValue(feb.month).carry)
        assertTrue(ledger.observeAll().first().isEmpty())
        assertEquals(9000L, db.accounts().all().single().openingBalanceMinor)
    }

    @Test fun upgradeEightPreservesMonthlyPlanAndCategoryAllocationsAreIndependent() = runBlocking {
        openPriorSchema(8) { raw ->
            raw.execSQL("INSERT INTO budgets VALUES ('2024-01',19723,1,5000,NULL,NULL,0,0)")
        }
        val repo = RoomBudgetRepository(db)
        val jan = java.time.YearMonth.of(2024, 1)
        val plan = BudgetPlan(jan, fixed = Bdt(5000))
        assertEquals(plan, repo.plans().first().single())
        val categories = RoomCategoryRepository(db)
        val food = Category("custom-food", "নাশতা", CategoryKind.EXPENSE)
        categories.save(food)
        val other = repo.expenseCategories().first().first { it.id != food.id }
        val original = plan.copy(limits = mapOf(food.id to CategoryLimit(2000, 50, 80)))
        repo.saveMonth(original, plan, true, jan.atDay(1))
        repo.advance(jan.plusMonths(1).atDay(1))
        val changed = original.copy(limits = mapOf(food.id to CategoryLimit(1500), other.id to CategoryLimit(500)))
        repo.saveMonth(changed, original, false, jan.atDay(1))
        val feb = original.copy(month = jan.plusMonths(1))
        assertTrue(feb in repo.plans().first())
        categories.setArchived(food, true)
        repo.advance(jan.plusMonths(2).atDay(1))
        assertTrue(plan.copy(month = jan.plusMonths(2)) in repo.plans().first())
        assertTrue(changed in repo.plans().first())
        repo.delete(changed)
        assertTrue(feb in repo.plans().first())
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
    }

    @Test fun monthlyRecurrenceProtectsHistoryAndSkipsPausedCycles() = runBlocking {
        val repo = RoomBudgetRepository(db)
        val january = java.time.YearMonth.of(2024, 1)
        val original = BudgetPlan(january, 31, Bdt(1000))
        val today = january.atEndOfMonth()
        repo.saveMonth(original, null, true, today)
        repo.advance(LocalDate.of(2024, 2, 28))
        assertEquals(2, repo.plans().first().size)
        val feb = original.copy(month = january.plusMonths(1))
        val leap = feb.month.atEndOfMonth()
        repo.advance(leap)
        assertTrue(feb in repo.plans().first())
        repo.saveMonth(feb.copy(archived = true), feb, false, leap)
        repo.advance(leap)
        assertTrue(feb.copy(archived = true) in repo.plans().first())
        repo.saveMonth(feb, feb.copy(archived = true), false, leap)
        repo.delete(feb)
        repo.advance(leap)
        assertFalse(feb in repo.plans().first())
        val template = repo.plans().first().single { it.template }
        repo.setPaused(template, true, leap)
        val april = LocalDate.of(2024, 4, 30)
        repo.advance(april)
        repo.setPaused(template.copy(archived = true), false, april)
        repo.advance(LocalDate.of(2024, 5, 31))
        val saved = repo.plans().first().filterNot { it.template }
        assertEquals(listOf(original.copy(month = january.plusMonths(4)), original), saved)
        repo.delete(repo.plans().first().single { it.template })
        assertEquals(saved, repo.plans().first())
        assertTrue(ledger.observeAll().first().isEmpty())
    }

    @Test fun dashboardReconcilesMilestoneExampleAndRespectsEffectiveDates() = runBlocking {
        val dao = db.wealth()
        val day = LocalDate.now().minusDays(3)
        fun time(offset: Long) = day.plusDays(offset).atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        val old = cash.copy(id = "old", name = "Old", opening = Bdt(6870325))
        accounts.save(old)
        accounts.setArchived(old, true)
        accounts.save(savings.copy(id = "deposit", name = "Deposit", type = AccountType.DEPOSIT,
            opening = Bdt(100000)))
        wealth.allocate(command)
        dao.addHolding(HoldingEntity("land", "Land share", "property", "share"))
        dao.addEvent(WealthEventEntity("start", WealthKind.ASSET, time(-1)))
        dao.addMovement(AssetMovementEntity("start", "land", AssetAction.OPENING, "1", 35000000))
        dao.addValuation(ValuationEntity("first", "land", time(0), 40000000))
        dao.addCounterparty(CounterpartyEntity("party", "Bank"))
        dao.addLoan(LoanEntity("out", "party", LoanDirection.LENT, 1500000, day.toEpochDay()))
        dao.addLoan(LoanEntity("loan", "party", LoanDirection.BORROWED, 5000000, day.toEpochDay()))
        dao.addLoan(LoanEntity("bill", "party", LoanDirection.BORROWED, 500000, day.toEpochDay()))
        val current = wealth.observeDashboard(null, true).first()
        assertEquals(5, current.history.size)
        assertEquals(1500.toBigInteger(), current.reserved)
        assertEquals(100000.toBigInteger(), current.locked)
        assertEquals(Bdt(6982325), current.point.summary.funds)
        assertEquals(Bdt(48482325), current.point.summary.totalAssets)
        assertEquals(Bdt(42982325), current.point.summary.netWorth)
        assertEquals(5000000.toBigInteger(), current.point.unrealized)
        ledger.create(LedgerEntry("move", "cash", TransactionKind.TRANSFER, Bdt(500), time(1), "s"))
        assertEquals(current.point.summary, wealth.dashboard().point.summary)
        dao.addValuation(ValuationEntity("later", "land", time(2), 41000000))
        dao.addEvent(WealthEventEntity("paid", WealthKind.LOAN, time(2)))
        dao.addRepayment(RepaymentEntity("paid", "loan", 10000))
        accounts.save(cash.copy(id = "new", name = "New", openedOn = day.plusDays(2), opening = Bdt(100)))
        assertEquals(Bdt(43992425), wealth.dashboard().point.summary.netWorth)
        val then = wealth.dashboard(day)
        assertEquals(current.point.summary, then.point.summary)
        assertEquals(cash.opening, then.point.ledger.balances["cash"])
        assertTrue(then.goals.isEmpty())
        val unpriced = wealth.dashboard(day.minusDays(1))
        assertEquals(listOf("Land share"), unpriced.missing)
        assertNull(unpriced.point.summary.netWorth)
    }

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

    @Test fun goalCreationAndReallocationCommitOnceAndFailedWithdrawalsRollBack() = runBlocking {
        val goals = RoomGoalRepository(db)
        val goal = Goal("new", "বাড়ি", Bdt(5000), LocalDate.of(2030, 2, 1), GoalType.SINKING,
            Priority.HIGH, preferred = "s", notes = "৩", icon = "bank", color = 44)
        val initial = command.copy(goalId = goal.id, funding = Funding.Transfer("cash"))
        reject(LedgerError.RESERVED) { goals.save(goal, initial = command.copy(goalId = goal.id, delta = Bdt(2001))) }
        assertNull(db.wealth().goal(goal.id))
        goals.save(goal, initial = initial)
        reject(LedgerError.ENTRY_CHANGED) { goals.save(goal, initial = initial) }
        goals.move("move", goal.id, "s", Bdt(700), otherGoal = "g")
        reject(LedgerError.DUPLICATE_ID) { goals.move("move", goal.id, "s", Bdt(700), otherGoal = "g") }
        reject(LedgerError.ACCOUNT_MISSING) { goals.move("bad", goal.id, "s", Bdt(800), destination = "missing") }
        assertNull(db.wealth().event("bad"))
        assertEquals(Bdt(1500), wealth.reserved("s"))
        goals.move("out", goal.id, "s", Bdt(100), destination = "cash")
        db.close()
        db = FinoraDatabase.open(context, name)
        val records = RoomGoalRepository(db).observe().first()
        val record = records.single { it.goal.id == goal.id }
        assertEquals(goal, record.goal)
        assertEquals(Bdt(700), record.saved)
        assertEquals(2, record.history.count { it.transfer })
        assertEquals("লক্ষ্য", record.history.single { it.eventId == "move" }.peer)
        assertEquals(Bdt(700), records.single { it.goal.id == "g" }.saved)
        val overview = ledger.observeOverview().first()
        assertEquals(2, overview.history.size)
        assertEquals(Bdt(12000), overview.accounts.summary.total)
        assertEquals(Bdt(3400), overview.accounts.summary.savings)
        assertEquals(Bdt.ZERO, overview.accounts.summary.income)
        assertEquals(Bdt.ZERO, overview.accounts.summary.expenses)
    }

    @Test fun pausedAndCompletedGoalsGuardContributionsAndArchives() = runBlocking {
        val goals = RoomGoalRepository(db)
        val goal = Goal("trip", "Trip", Bdt(2000))
        val seed = command.copy(goalId = goal.id)
        goals.save(goal, initial = seed)
        val paused = goal.copy(status = GoalStatus.PAUSED, target = Bdt(1500))
        goals.save(paused, goal)
        try {
            wealth.allocate(seed.copy(id = "blocked", delta = Bdt(1)))
            fail("Paused goal accepted a contribution")
        } catch (_: IllegalArgumentException) { }
        assertNull(db.wealth().event("blocked"))
        val done = paused.copy(status = GoalStatus.COMPLETE)
        goals.save(done, paused)
        reject(LedgerError.RESERVED) { goals.save(done.copy(archived = true), done) }
        goals.move("unreserve", goal.id, "s", Bdt(1500))
        val active = done.copy(status = GoalStatus.ACTIVE)
        val archived = active.copy(archived = true)
        goals.save(archived, active)
        goals.save(active, archived)
        assertEquals(2, goals.observe().first().single { it.goal == active }.history.size)
        assertTrue(ledger.observeAll().first().isEmpty())
    }

    private fun openPriorSchema(version: Int, populate: (android.database.sqlite.SQLiteDatabase) -> Unit) {
        db.close()
        context.deleteDatabase(name)
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val path = "com.shawkikjoha.finora.data.local.database.FinoraDatabase/$version.json"
        val schema = assets.open(path).bufferedReader().use { org.json.JSONObject(it.readText()) }
        val tables = schema.getJSONObject("database").getJSONArray("entities")
        context.openOrCreateDatabase(name, 0, null).use { raw ->
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                fun create(sql: String) = raw.execSQL(sql.replace("\${TABLE_NAME}", table.getString("tableName")))
                create(table.getString("createSql"))
                val indices = table.optJSONArray("indices") ?: continue
                for (index in 0 until indices.length()) create(indices.getJSONObject(index).getString("createSql"))
            }
            populate(raw)
            raw.version = version
        }
        db = FinoraDatabase.open(context, name)
    }

    @Test fun upgradeSevenAndObserveBudgetCorrections() = runBlocking {
        openPriorSchema(7) { raw ->
            raw.execSQL("INSERT INTO accounts (id,name,type,openedOnEpochDay,openingBalanceMinor,currencyCode,isArchived) VALUES ('a','Cash','CASH',1,5000,'BDT',1)")
            raw.execSQL("INSERT INTO goals (id,name,targetMinor,archived) VALUES ('g','লক্ষ্য',10000,0)")
        }
        val repo = RoomBudgetRepository(db)
        assertTrue(repo.plans().first().isEmpty())
        assertEquals(10, db.openHelper.readableDatabase.version)
        assertEquals("লক্ষ্য", RoomGoalRepository(db).observe().first().single().goal.name)
        val month = java.time.YearMonth.of(2026, 12)
        val zone = java.time.ZoneId.of("Asia/Dhaka")
        val template = BudgetPlan(month, fixed = Bdt(1000), template = true)
        repo.save(template)
        assertNull(repo.materialize(month.minusMonths(1)))
        val plan = template.copy(template = false)
        assertEquals(listOf(plan, plan), List(2) { async { repo.materialize(month) } }.awaitAll())
        repo.save(template.copy(fixed = Bdt(2000)))
        assertEquals(plan, repo.materialize(month))
        assertEquals(2, repo.plans().first().size)
        val start = plan.period.start.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = plan.period.endExclusive.atStartOfDay(zone).toInstant().toEpochMilli()
        val expense = TransactionEntity("e", "a", TransactionKind.EXPENSE, 501, start, start)
        val dao = db.transactions()
        dao.insert(expense.copy(id = "before", occurredAtMillis = start - 1))
        dao.insert(expense.copy(id = "after", occurredAtMillis = end))
        val stream = repo.progress(month, zone)
        kotlinx.coroutines.withTimeout(15000L) {
            val observed = async { stream.first { it?.remaining == 499.toBigInteger() } }
            dao.insert(expense)
            assertEquals(plan, observed.await()?.plan)
            dao.update(expense.copy(amountMinor = 1001))
            assertEquals((-1).toBigInteger(), stream.first()?.remaining)
            dao.deleteById("e")
            assertEquals(1000.toBigInteger(), stream.first()?.remaining)
        }
        assertEquals(Bdt(5000), db.accounts().all().single().let { Bdt(it.openingBalanceMinor) })
    }

    @Test fun upgradePopulatedSchemaFivePreservesMetalsAndSeparatesNewInvestments() = runBlocking {
        openPriorSchema(5) { raw ->
            raw.execSQL("INSERT INTO holdings VALUES ('gold','Ring','METAL','GRAM')")
            raw.execSQL("INSERT INTO metal_details VALUES ('gold','gold','Ring','22','2','0','BHORI',0,'সোনা')")
            raw.execSQL("INSERT INTO wealth_events VALUES ('gold','ASSET',100)")
            raw.execSQL("INSERT INTO asset_movements VALUES ('gold','gold','OPENING','23.328',123,0)")
            raw.execSQL("INSERT INTO metal_prices VALUES ('p','gold','22',100,'BHORI',15000000,'0')")
        }
        val repo = RoomInvestmentRepository(db)
        assertTrue(repo.observe().first().isEmpty())
        assertEquals(Bdt(30000000), wealth.summary().pricedAssets)
        val day = LocalDate.now().minusDays(1)
        val info = AssetInfo("Fund", AssetClass.FUND, "units", 100.toBigDecimal())
        repo.save(info, InvestmentEntry("fund", day, InvestmentAction.GIFT, 2.toBigDecimal()))
        repo.save(info, InvestmentEntry("price", day, InvestmentAction.UNIT, amount = Bdt(101)), repo.observe().first().single())
        assertEquals(Bdt(30000202), wealth.summary().netWorth)
        assertEquals("সোনা", RoomMetalRepository(db).observe().first().single().lot.notes)
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
    }

    @Test fun upgradePopulatedSchemaTwoKeepsGoalAndReservation() = runBlocking {
        openPriorSchema(2) { raw ->
            raw.execSQL("INSERT INTO accounts (id,name,type,openedOnEpochDay,openingBalanceMinor,currencyCode,isArchived) VALUES ('s','Savings','SAVINGS',1,5000,'BDT',0)")
            raw.execSQL("INSERT INTO goals (id,name,targetMinor,archived) VALUES ('g','লক্ষ্য',10000,0)")
            raw.execSQL("INSERT INTO wealth_events VALUES ('event','ALLOCATION',100)")
            raw.execSQL("INSERT INTO goal_allocations (eventId,goalId,accountId,deltaMinor) VALUES ('event','g','s',2501)")
        }
        val record = RoomGoalRepository(db).observe().first().single()
        assertEquals(Goal("g", "লক্ষ্য", Bdt(10000)), record.goal)
        assertEquals(Bdt(2501), record.saved)
        assertEquals(Bdt(5000), ledger.observeOverview().first().accounts.summary.savings)
        assertEquals(10, db.openHelper.readableDatabase.version)
    }

    @Test fun upgradePopulatedSchemaSixKeepsOriginalDebtAndLegacyPayment() = runBlocking {
        openPriorSchema(6) { raw ->
            raw.execSQL("INSERT INTO counterparties VALUES ('p','রহিম')")
            raw.execSQL("INSERT INTO loans (id,counterpartyId,direction,principalMinor,startDay,annualPercent) VALUES ('l','p','LENT',500000,1,'0')")
            raw.execSQL("INSERT INTO wealth_events VALUES ('old','LOAN',172800000)")
            raw.execSQL("INSERT INTO repayments (eventId,loanId,principalMinor,interestMinor,feeMinor) VALUES ('old','l',200000,10000,0)")
        }
        val debts = RoomDebtRepository(db)
        val old = debts.observe().first().single()
        assertEquals("রহিম", old.terms.party)
        assertEquals(Bdt(300000), old.remaining)
        assertFalse(old.managed)
        assertEquals(Bdt(300000), wealth.summary().receivables)
        assertTrue(ledger.observeAll().first().isEmpty())
        debts.pay(old, DebtPayment("loss", LocalDate.now(), old.remaining, note = "Forgiven", writeOff = true))
        assertEquals(Bdt.ZERO, wealth.summary().receivables)
        debts.reverse(debts.observe().first().single())
        assertEquals(old, debts.observe().first().single())
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
    }

    @Test fun correctingACollectionChecksOnlyFinalCoverageAndRollsBackOnConflict() = runBlocking {
        val repo = RoomDebtRepository(db)
        val today = LocalDate.now()
        val amount = Bdt(5000)
        repo.open(DebtTerms("personal", "Sam", LoanDirection.LENT, amount, amount, today, null, "s", false))
        suspend fun debt() = repo.observe().first().single()
        val payment = DebtPayment("receipt", today, Bdt(1000), account = "s")
        repo.pay(debt(), payment)
        wealth.allocate(command.copy(delta = Bdt(3000)))
        repo.correct(debt(), payment.copy(id = "higher", principal = Bdt(1001)))
        val before = debt()
        val saved = ledger.observeOverview().first()
        reject(LedgerError.RESERVED) {
            repo.correct(before, payment.copy(id = "lower", principal = Bdt(999)))
        }
        reject(LedgerError.RESERVED) { repo.reverse(before) }
        assertEquals(before, debt())
        assertEquals(saved.history, ledger.observeOverview().first().history)
        assertNull(db.wealth().event("lower"))
        assertEquals(Bdt(3000), wealth.reserved("s"))
    }
}
