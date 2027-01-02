package com.shawkikjoha.finora.ui.home

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.*
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.repository.RoomAccountRepository
import com.shawkikjoha.finora.data.repository.RoomWealthRepository
import com.shawkikjoha.finora.data.repository.RoomCategoryRepository
import com.shawkikjoha.finora.data.repository.RoomTransactionRepository
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.FinoraApp
import com.shawkikjoha.finora.ui.transactions.QuickAddModel
import com.shawkikjoha.finora.ui.transactions.QuickTemplate
import com.shawkikjoha.finora.ui.transactions.TransactionDraft
import androidx.lifecycle.viewModelScope
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class HomeDashboardTest {
    @Test fun loadingFailureAndMaskDoNotShowPreviousWealth() {
        val state = androidx.compose.runtime.mutableStateOf(DashboardState())
        val hide = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent { FinoraTheme { WealthCard(HomeSection.WEALTH, state.value, hide.value) } }
        compose.onNodeWithText("Loading…").assertIsDisplayed()
        compose.runOnIdle { state.value = DashboardState(failed = true) }
        compose.onNodeWithText("Unable to load. Open Insights to retry.").assertIsDisplayed()
        compose.runOnIdle { hide.value = true }
        compose.onNodeWithText("••••").assertIsDisplayed()
        compose.onNodeWithText("Unable to load. Open Insights to retry.").assertDoesNotExist()
        compose.onNodeWithTag("wealth-net").assertDoesNotExist()
    }

    @Test fun insightsJumpsToLastOfThousandGoalsInShortViewport() {
        runBlocking {
            db.withTransaction {
                repeat(1000) { i ->
                    val id = i.toString().padStart(4, '0')
                    db.wealth().addGoal(com.shawkikjoha.finora.data.local.entity.GoalEntity(id, "Goal " + id, 100000))
                }
            }
        }
        compose.setContent {
            FinoraTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalWealth provides wealth) {
                    WealthDashboard(store, Modifier.width(360.dp).height(200.dp))
                }
            }
        }
        waitFor(hasTestTag("wealth-list"))
        waitFor(hasTestTag("insight-Wealth"))
        compose.onNodeWithTag("insight-Wealth").performScrollTo().performClick()
        compose.onNodeWithTag("insight-Wealth").assertIsSelected()
        compose.waitUntil(15000) {
            val config = compose.onNodeWithTag("wealth-list").fetchSemanticsNode().config
            config[androidx.compose.ui.semantics.SemanticsProperties.IndexForKey]("goal:0999") >= 0
        }
        val elapsed = kotlin.system.measureTimeMillis {
            compose.onNodeWithTag("wealth-list").performScrollToKey("goal:0999")
            compose.onNodeWithTag("progress-0999").assertIsDisplayed()
        }
        compose.onNodeWithTag("progress-0000").assertDoesNotExist()
        com.shawkikjoha.finora.profileLog("list", "1000 goals jump and assertion ms=" + elapsed)
    }

    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = File(context.cacheDir, UUID.randomUUID().toString() + ".preferences_pb")
    private var job = SupervisorJob()
    private fun newStore() = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { file }
    private val store = newStore()
    private val db = Room.inMemoryDatabaseBuilder(context, FinoraDatabase::class.java).build()
    private val wealth = RoomWealthRepository(db)
    private val accounts = RoomAccountRepository(db)
    private val transactions = RoomTransactionRepository(db)
    private val categories = RoomCategoryRepository(db)
    private val today = LocalDate.now()
    private val cash = Account("cash", "Cash", AccountType.CASH, today.minusYears(1), Bdt(10000))

    @After fun close() {
        runBlocking { job.cancelAndJoin() }
        file.delete()
        db.close()
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun scroll(tag: String) {
        compose.onNodeWithTag("finance-list").performScrollToNode(hasTestTag(tag))
    }

    private fun openCustomization() {
        compose.onNodeWithTag("home-customize").assertDoesNotExist()
        compose.onNodeWithTag("home-budgets").assertDoesNotExist()
        tap("nav-more")
        tap("settings")
        tap("settings-home")
        waitFor(hasTestTag("home-save"))
    }

    private fun saveAndReturnHome() {
        tap("home-save")
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("home-save").fetchSemanticsNodes().isEmpty() }
        tap("settings-close")
        tap("nav-home")
        waitFor(hasTestTag("home-total"))
    }

    private fun render() {
        runBlocking {
            accounts.save(cash)
            val prior = today.withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1
            val time = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            transactions.create(LedgerEntry("past", cash.id, TransactionKind.INCOME, Bdt(3000), prior))
            transactions.create(LedgerEntry("current", cash.id, TransactionKind.EXPENSE, Bdt(1250), time), "Tea with friends")
        }
        compose.setContent { FinoraTheme { FinoraApp(accounts, categories, transactions, store, wealth) } }
        waitFor(hasTestTag("home-total") and hasText("৳117.50"))
    }

    @Test fun healthRequiresExplicitZeroAndResetsAfterLedgerChange() {
        runBlocking {
            accounts.save(cash)
            transactions.create(LedgerEntry("pay", cash.id, TransactionKind.INCOME, Bdt(10000),
                System.currentTimeMillis()))
        }
        compose.setContent { FinoraTheme { FinoraApp(accounts, categories, transactions, store, wealth) } }
        waitFor(hasTestTag("home-total"))
        tap("nav-insights")
        waitFor(hasTestTag("health-open"))
        tap("health-open")
        waitFor(hasTestTag("health-confirm"))
        tap("health-confirm")
        val list = compose.onNodeWithTag("health-list")
        val rate = "health-Savings rate"
        list.performScrollToNode(hasTestTag(rate))
        compose.onNodeWithTag(rate).assertTextEquals("100.0%")
        runBlocking {
            transactions.create(LedgerEntry("meal", cash.id, TransactionKind.EXPENSE, Bdt(2500),
                System.currentTimeMillis()))
        }
        compose.waitUntil(10000) { compose.onAllNodesWithText("100.0%").fetchSemanticsNodes().isEmpty() }
        list.performScrollToNode(hasTestTag(rate))
        compose.onNodeWithTag(rate).assertTextEquals("75.0%")
        tap("health-close")
        waitFor(hasTestTag("health-open"))
    }

    @Test fun optionalWealthAndInsightsShareBalancesAndPrivacy() {
        runBlocking {
            HomePreferences.save(store, HomeSettings(
                order = listOf(HomeSection.WEALTH) + HomeSection.entries.filterNot { it == HomeSection.WEALTH },
                disabled = optionalSections - HomeSection.WEALTH))
        }
        render()
        scroll("home-WEALTH")
        waitFor(hasTestTag("wealth-net") and hasText("৳117.50"))
        tap("nav-insights")
        waitFor(hasTestTag("wealth-list"))
        waitFor(hasTestTag("wealth-net") and hasText("৳117.50"))
        compose.onNodeWithTag("wealth-visibility").assertDoesNotExist()
        tap("nav-home")
        waitFor(hasTestTag("home-visibility"))
        tap("home-visibility")
        waitFor(hasTestTag("home-total") and hasText("••••"))
        tap("nav-insights")
        waitFor(hasText("Amounts are hidden on Home and Insights."))
        compose.onNodeWithTag("health-open").assertDoesNotExist()
        compose.onNodeWithTag("wealth-net").assertDoesNotExist()
        tap("nav-more")
        for (tag in listOf("financial-reports", "advanced-analytics")) {
            compose.onNodeWithTag(tag).performScrollTo().performClick()
            waitFor(hasTestTag("report-back"))
            compose.onNodeWithTag("report-list").assertDoesNotExist()
            compose.onNodeWithTag("analytics-groups").assertDoesNotExist()
            compose.onNodeWithText("৳117.50").assertDoesNotExist()
            tap("report-back")
        }
        tap("nav-home")
        waitFor(hasTestTag("home-total") and hasText("••••"))
        compose.onNodeWithText("৳117.50").assertDoesNotExist()
    }

    @Test fun insightPeriodPersistsAcrossSectionsAndCanBeCancelled() {
        render()
        tap("nav-insights")
        waitFor(hasTestTag("insight-date"))
        tap("insight-date")
        tap("period-WEEK")
        tap("period-apply")
        waitFor(hasText("Week ·", substring = true))
        tap("insight-Spending")
        waitFor(hasText("Week ·", substring = true))
        tap("insight-date")
        tap("period-CUSTOM")
        compose.onNodeWithText("Cancel").performClick()
        waitFor(hasText("Week ·", substring = true))
    }

    @Test fun changingPeriodLeavesBalancesAndRecentHistoryIntact() {
        render()
        scroll("home-income")
        compose.onNodeWithTag("home-income").assertTextEquals("৳0.00")
        compose.onNodeWithTag("home-net").assertTextEquals("-৳12.50")
        compose.onNodeWithTag("home-ratio").assertTextEquals("—")
        tap("home-period-FLOW")
        tap("period-LAST_MONTH")
        waitFor(hasTestTag("home-income") and hasText("৳30.00"))
        compose.onNodeWithTag("home-expenses").assertTextEquals("৳0.00")
        scroll("home-total")
        compose.onNodeWithTag("home-total").assertTextEquals("৳117.50")
        scroll("tx-current")
        compose.onNodeWithTag("tx-current").assertTextContains("Tea with friends")
    }

    @Test fun privacyMasksEverySectionAndLayoutResetKeepsItHidden() {
        render()
        tap("home-visibility")
        waitFor(hasTestTag("home-total") and hasText("••••"))
        scroll("home-FLOW")
        compose.onNodeWithTag("home-income").assertDoesNotExist()
        scroll("home-account-cash")
        compose.onNodeWithTag("home-account-cash").assertTextContains("••••")
        scroll("tx-current")
        compose.onNodeWithTag("tx-current").assertTextContains("••••")
        compose.onNodeWithText("Tea with friends").assertDoesNotExist()
        openCustomization()
        tap("home-reset")
        saveAndReturnHome()
        scroll("home-total")
        compose.onNodeWithTag("home-total").assertTextEquals("••••")
        tap("home-visibility")
        waitFor(hasTestTag("home-total") and hasText("৳117.50"))
    }

    @Test fun optionalBudgetCardUsesCurrentCycleAndMasksAmounts() {
        runBlocking {
            HomePreferences.save(store, HomeSettings(
                order = listOf(HomeSection.BUDGET) + HomeSection.entries.filterNot { it == HomeSection.BUDGET },
                disabled = optionalSections - HomeSection.BUDGET))
            wealth.insightBudgets.save(BudgetPlan(YearMonth.from(today), fixed = Bdt(50000)))
        }
        render()
        scroll("home-BUDGET")
        waitFor(hasText("৳487.50"))
        tap("home-visibility")
        waitFor(hasTestTag("home-total") and hasText("••••"))
        compose.onNodeWithText("৳487.50").assertDoesNotExist()
    }

    @Test fun quickAddPersistsAndChangesOnlyTheRequestedEntry() = runBlocking {
        accounts.save(cash)
        val item = QuickTemplate("Tea", TransactionDraft(source = cash.id, amount = "12.50", description = "Breakfast"))
        // A database or DataStore observer can emit before the main-thread write
        // finishes. Match the UI, which disables the next operation while busy.
        suspend fun QuickAddModel.awaitWrite() = withContext(Dispatchers.Main) {
            withTimeout(10000) { while (busy) delay(10) }
            assertNull(error)
        }
        val first = QuickAddModel(transactions, store)
        // Keep a collector attached while the editor is open, as the screen does.
        val active = launch { first.state.collect { } }
        withTimeout(10000) { first.state.first { it.data != null } }
        withContext(Dispatchers.Main) { first.save(item) }
        first.awaitWrite()
        withTimeout(10000) { first.state.first { it.templates.isNotEmpty() } }
        assertTrue(transactions.observeAll().first().isEmpty())
        active.cancelAndJoin()
        first.viewModelScope.cancel()
        job.cancelAndJoin()
        job = SupervisorJob()
        val model = QuickAddModel(transactions, newStore())
        val collector = launch { model.state.collect { } }
        try {
            val restored = withTimeout(10000) { model.state.first { it.templates.isNotEmpty() }.templates.single() }
            assertEquals(item.encode(), restored.encode())
            withContext(Dispatchers.Main) { model.post(restored); model.post(restored) }
            model.awaitWrite()
            val posted = withTimeout(10000) { transactions.observeAll().first { it.isNotEmpty() }.single() }
            assertEquals("Breakfast", posted.description)
            val report = wealth.analytics(AnalysisRange.TODAY.compare(today, java.time.DayOfWeek.MONDAY, true))
            assertEquals(1250.toBigInteger(), report.selected.spending.total)
            assertEquals(8750.toBigInteger(), report.selected.statements.all.closing)
            val edited = restored.copy(name = "Coffee", draft = restored.draft.copy(amount = "17"))
            withContext(Dispatchers.Main) { model.save(edited) }
            model.awaitWrite()
            withTimeout(10000) { model.state.first { it.templates.firstOrNull()?.name == "Coffee" } }
            accounts.setArchived(cash, true)
            val archived = withTimeout(10000) { model.state.first { it.data?.accounts?.rows?.single()?.account?.archived == true } }
            assertFalse(edited.valid(requireNotNull(archived.data)))
            withContext(Dispatchers.Main) { model.save(edited, delete = true) }
            model.awaitWrite()
            withTimeout(10000) { model.state.first { it.templates.isEmpty() } }
            assertEquals(listOf(posted), transactions.observeAll().first())
        } finally {
            collector.cancelAndJoin()
            model.viewModelScope.cancel()
        }
    }

    @Test fun quickAddRecordsAndUndoesFromMore() {
        runBlocking { accounts.save(cash) }
        compose.setContent { FinoraTheme { FinoraApp(accounts, categories, transactions, store, wealth) } }
        waitFor(hasTestTag("home-total"))
        tap("nav-more")
        tap("quick-add")
        waitFor(hasTestTag("quick-new"))
        tap("quick-new")
        compose.onNodeWithTag("quick-name").performTextReplacement("Tea")
        compose.onNodeWithTag("quick-amount").performTextReplacement("৭.২৫")
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        tap("quick-source")
        tap("option-cash")
        tap("quick-save")
        waitFor(hasText("Record"))
        compose.onNodeWithText("Record").performSemanticsAction(SemanticsActions.OnClick)
        waitFor(hasText("Undo"))
        assertEquals(Bdt(725), runBlocking { transactions.observeAll().first().single().entry.amount })
        compose.onNodeWithText("Undo").performSemanticsAction(SemanticsActions.OnClick)
        waitFor(hasText("Entry undone"))
        assertEquals(Bdt(10000), runBlocking { transactions.observeOverview().first().accounts.summary.total })
        assertTrue(runBlocking { transactions.observeAll().first().isEmpty() })
    }

    @Test fun accountDeletionProtectsTemplatesAndClearsOnlyMatchingProfile() = runBlocking {
        val repo = RoomAccountRepository(db, home = store, savings = store)
        repo.save(cash)
        val key = stringSetPreferencesKey("quick-add-v1")
        val digits = stringPreferencesKey("digits:cash")
        val other = stringPreferencesKey("digits:other")
        store.edit {
            it[key] = setOf(QuickTemplate("Tea", TransactionDraft(source = cash.id, amount = "3")).encode())
            it[digits] = "0123"
            it[other] = "4567"
        }
        val error = runCatching { repo.delete(cash) }.exceptionOrNull() as AccountException
        assertEquals(AccountIssue.TEMPLATE, error.issue)
        assertEquals("0123", store.data.first()[digits])
        store.edit { it.remove(key) }
        repo.delete(cash)
        assertNull(store.data.first()[digits])
        assertEquals("4567", store.data.first()[other])
    }

    @Test fun settingsPersistAcrossARealStoreReopen() = runBlocking {
        val settings = HomeSettings(disabled = setOf(HomeSection.CHART, HomeSection.ACCOUNTS),
            recent = 10, default = Selection(Period.CUSTOM, YearMonth.of(2025, 12)), masked = true)
            .move(HomeSection.FLOW, -1)
        HomePreferences.save(store, settings)
        job.cancelAndJoin()
        job = SupervisorJob()
        assertEquals(settings, HomePreferences.decode(newStore().data.first()))
    }

    @Test fun reorderWithoutDragging() {
        render()
        openCustomization()
        val flow = compose.onNodeWithTag("section-FLOW").performScrollTo()
        val actions = flow.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { check(actions.single { it.label.endsWith(" up") }.action()) }
        compose.waitForIdle()
        check(flow.fetchSemanticsNode().config[SemanticsActions.CustomActions].none { it.label.endsWith(" up") })
        saveAndReturnHome()
        assertEquals(HomeSection.FLOW, runBlocking { HomePreferences.decode(store.data.first()).order.first() })
    }

    @Test fun customizeReordersAndHidesSectionsAndKeepsPostingAvailable() {
        render()
        openCustomization()
        tap("section-QUICK")
        compose.onNodeWithTag("drag-FLOW").performScrollTo().performTouchInput {
            swipe(center, center.copy(y = center.y - height * 1.15f), 400)
        }
        compose.onNodeWithTag("count-3").performScrollTo()
        tap("count-3")
        compose.onNodeWithTag("home-default").performScrollTo()
        tap("home-default")
        tap("period-ALL")
        saveAndReturnHome()
        waitFor(hasTestTag("add-tx"))
        val saved = runBlocking { HomePreferences.decode(store.data.first()) }
        assertEquals(3, saved.recent)
        assertEquals(Period.ALL, saved.default.period)
        assertEquals(HomeSection.FLOW, saved.order.first())
        assertEquals(optionalSections + HomeSection.QUICK, saved.disabled)
        waitFor(hasTestTag("home-net") and hasText("৳17.50"))
        tap("add-tx")
        compose.onNodeWithTag("tx-amount").assertExists()
    }

    @Test fun chartProvidesDailyAmountsAndPreviewOpensAccountDetails() {
        render()
        scroll("home-bars")
        val target = compose.onNodeWithTag("bar-" + today.toEpochDay())
        target.performScrollTo().assertWidthIsAtLeast(androidx.compose.ui.unit.Dp(48f)).assertIsOff()
        tap("bar-" + today.toEpochDay())
        target.assertIsOn()
        compose.onNodeWithTag("home-day-detail").assertTextContains("৳12.50", substring = true)
        scroll("home-account-cash")
        tap("home-account-cash")
        waitFor(hasTestTag("detail-balance") and hasText("৳117.50"))
        compose.onNodeWithTag("detail-name").assertTextEquals("Cash")
    }
}
