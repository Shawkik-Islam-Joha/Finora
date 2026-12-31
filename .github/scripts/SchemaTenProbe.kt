package com.shawkikjoha.finora

import androidx.datastore.preferences.core.*
import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.entity.GoalEntity
import com.shawkikjoha.finora.data.repository.RoomDebtRepository
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.accounts.*
import com.shawkikjoha.finora.ui.home.*
import com.shawkikjoha.finora.ui.transactions.QuickTemplate
import com.shawkikjoha.finora.ui.transactions.TransactionDraft
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

// Shared synthetic ledger for all schema 10 install probes.
class SchemaTenProbe {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication
    private val date = LocalDate.of(2025, 6, 15)
    private val june = YearMonth.from(date)
    private val zone = ZoneId.of("Asia/Dhaka")
    private val at = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val info = AssetInfo("Shares", AssetClass.SHARES, "unit", 100.toBigDecimal())
    private val profile = SavingsProfile("Test Bank", "সঞ্চয়", "0123", "4.25")
    private val quick = stringSetPreferencesKey("quick-add-v1")
    private val tea = QuickTemplate("চা", TransactionDraft(id = "tea", amount = "12.50", source = "cash", description = "চা"))
    internal val settings = HomeSettings(recent = 10, default = Selection(Period.CUSTOM, june),
        masked = InstrumentationRegistry.getArguments().getString("masked") == "true")
    private val plan = BudgetPlan(june, fixed = Bdt(5000), limits = mapOf("food" to CategoryLimit(2000)))

    @Test fun seed() = runBlocking {
        seedRecords()
        verify(5, false)
    }

    internal suspend fun seedRecords() {
        assertTrue(app.accounts.observe().first().rows.isEmpty())
        app.accounts.save(Account("cash", "Cash", AccountType.CASH, date, Bdt(100000)))
        app.accounts.save(Account("s", "সঞ্চয়", AccountType.SAVINGS, date, Bdt(20000)))
        app.accounts.save(Account("other", "Other", AccountType.OTHER, date))
        val category = Category("food", "চা", CategoryKind.EXPENSE)
        app.categories.save(category)
        app.transactions.create(LedgerEntry("income", "cash", TransactionKind.INCOME, Bdt(10001), at))
        app.transactions.create(LedgerEntry("move", "cash", TransactionKind.TRANSFER, Bdt(5000), at, "s"))
        app.transactions.create(LedgerEntry("cost", "cash", TransactionKind.EXPENSE, Bdt(1250), at,
            categoryId = "food"), "চা, দুধ")
        app.transactions.create(LedgerEntry("negative", "other", TransactionKind.EXPENSE, Bdt(250), at))
        app.database.wealth().addGoal(GoalEntity("g", "ভ্রমণ", 10000))
        app.wealth.allocate(SavingsAllocation("reserve", "g", "s", Bdt(4000)))
        // Funded loans must open on the repository clock’s current date.
        val debts = RoomDebtRepository(app.database, Clock.fixed(Instant.ofEpochMilli(at), zone))
        debts.open(DebtTerms("loan", "Test", LoanDirection.BORROWED, Bdt(10000), Bdt(10000), date, null, "cash", true))
        app.investments.save(info, InvestmentEntry("units", date, InvestmentAction.OPENING, 2.toBigDecimal(), Bdt(2000)))
        app.budgets.save(plan)
        app.budgets.save(BudgetPlan(june.plusMonths(1), fixed = Bdt(5000), rollover = RolloverRule(Rollover.BOTH)))
        app.budgets.save(plan.copy(month = june.plusMonths(2), template = true, archived = true))
        app.categories.setArchived(category, true)
        HomePreferences.save(app.homeStore, settings)
        app.homeStore.edit { it[quick] = setOf(tea.encode()) }
        app.savingsStore.edit { it[monthlyTarget] = 12345L; profile.save(it, "s") }
    }

    @Test fun seedVolume() = runBlocking {
        verify(5, false)
        val timestamp = LocalDate.of(2025, 7, 1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        app.database.withTransaction {
            repeat(10_000) { i ->
                app.database.transactions().insert(TransactionEntity("income-$i", "cash", TransactionKind.INCOME,
                    100L, timestamp + i, timestamp + i, description = "আয় $i"))
            }
        }
    }

    @Test fun upgrade() = runBlocking {
        verify(6, false)
        app.investments.save(info, InvestmentEntry("price", date.plusDays(1), InvestmentAction.UNIT,
            amount = Bdt(1500)), app.investments.observe().first().single())
        verify(6, true)
    }

    @Test fun reopen() = runBlocking { verify(6, true) }

    @Suppress("DEPRECATION")
    internal suspend fun verify(code: Int, priced: Boolean, expectedHome: HomeSettings = settings) {
        assertEquals(code, app.packageManager.getPackageInfo(app.packageName, 0).versionCode)
        val sql = app.database.openHelper.readableDatabase
        assertEquals(10, sql.version)
        sql.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
        sql.query("PRAGMA integrity_check").use { assertTrue(it.moveToFirst()); assertEquals("ok", it.getString(0)) }
        val data = app.transactions.observeOverview().first()
        assertEquals(5, data.history.size)
        assertTrue(data.categories.single { it.id == "food" }.archived)
        assertEquals("চা, দুধ", data.history.single { it.entry.id == "cost" }.description)
        assertTrue(app.database.wealth().linked(data.history.single { it.entry.kind == TransactionKind.LOAN_IN }.entry.id))
        assertEquals(mapOf("cash" to Bdt(113751), "other" to Bdt(-250), "s" to Bdt(25000)), data.accounts.summary.balances)
        assertEquals(Bdt(113501), data.accounts.summary.available)
        assertEquals(Bdt(138501), data.accounts.summary.total)
        assertEquals(Bdt(4000), app.wealth.reserved("s"))
        val plans = app.budgets.plans().first()
        assertEquals(plan, plans.single { it.month == june })
        assertTrue(plans.single { it.template }.archived)
        val july = app.budgets.timeline(zone, date.plusMonths(1)).first().getValue(june.plusMonths(1))
        assertEquals(3500.toBigInteger(), july.carry)
        assertEquals(8500.toBigInteger(), july.adjusted)
        val holding = app.investments.observe().first().single()
        assertEquals(0, holding.position.units.compareTo(2.toBigDecimal()))
        assertEquals(if (priced) Bdt(3000) else null, holding.value)
        val summary = app.wealth.summary()
        assertEquals(Bdt(10000), summary.liabilities)
        assertEquals(if (priced) Bdt(131501) else null, summary.netWorth)
        assertEquals(!priced, "units" in summary.missingPrices)
        val home = app.homeStore.data.first()
        assertEquals(expectedHome, HomePreferences.decode(home))
        assertEquals(setOf(tea.encode()), home[quick])
        val savings = app.savingsStore.data.first()
        assertEquals(profile, savings.profile("s"))
        assertEquals(12345L, savings[monthlyTarget])
    }
}
