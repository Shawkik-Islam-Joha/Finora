package com.shawkikjoha.finora.ui.transactions

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.repository.RoomAccountRepository
import com.shawkikjoha.finora.data.repository.RoomCategoryRepository
import com.shawkikjoha.finora.data.repository.RoomTransactionRepository
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.FinoraApp
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import com.shawkikjoha.finora.ui.theme.CurrencyStyle
import com.shawkikjoha.finora.ui.theme.currencyStyle
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FinanceScreenTest {
    @Test fun chartsFilterSpendingAndExposeDailyValues() {
        val day = LocalDate.of(2024, 2, 8)
        val zone = java.time.ZoneId.of("Asia/Dhaka")
        val at = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val data = InsightSeries.build(day, zone, listOf(
            CashFlowRow(TransactionKind.EXPENSE, 1200, "tea", "cash", at),
            CashFlowRow(TransactionKind.EXPENSE, 500, "bus", "cash", at),
        ), mapOf("tea" to "Tea", "bus" to "Bus"))
        compose.setContent {
            FinoraTheme {
                val selection = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
                androidx.compose.foundation.lazy.LazyColumn {
                    item {
                        com.shawkikjoha.finora.ui.home.CategoryChart(data.expenses, false, selection.value) {
                            selection.value = it
                        }
                    }
                    item {
                        com.shawkikjoha.finora.ui.home.DailyChart(data, false, selection.value?.let { data.expenses[it] })
                    }
                }
            }
        }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasTestTag("category-rank-0"))
        tap("category-rank-0")
        list.performScrollToNode(hasTestTag("daily-category"))
        compose.onNodeWithTag("daily-category").assertTextEquals("Tea")
        list.performScrollToNode(hasTestTag("heat-8"))
        compose.onNodeWithTag("heat-8").assertContentDescriptionEquals(com.shawkikjoha.finora.ui.home.chartDate(day) + " · ৳12.00")
        tap("heat-1")
        compose.onNodeWithTag("heat-1").assertIsSelected()
    }

    @Test fun annualReportExpandsLedgerEntries() {
        runBlocking {
            accounts.save(cash)
            transactions.create(LedgerEntry("snack", cash.id, TransactionKind.EXPENSE, Bdt(1234),
                System.currentTimeMillis()), "Tea test")
        }
        compose.setContent {
            FinoraTheme {
                FinoraApp(accounts, categories, transactions,
                    wealth = com.shawkikjoha.finora.data.repository.RoomWealthRepository(db))
            }
        }
        waitFor(hasTestTag("finance-list"))
        tap("nav-insights")
        waitFor(hasTestTag("insight-Reports") or hasContentDescription("Show amounts"))
        if (compose.onAllNodesWithContentDescription("Show amounts").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithContentDescription("Show amounts").performClick()
        }
        waitFor(hasTestTag("insight-Reports"))
        compose.onNodeWithTag("insight-Reports").performScrollTo().performClick()
        waitFor(hasTestTag("financial-reports"))
        tap("financial-reports")
        waitFor(hasTestTag("report-YEAR"))
        tap("report-YEAR")
        waitFor(hasTestTag("report-list"))
        val list = compose.onNodeWithTag("report-list")
        list.performScrollToNode(hasTestTag("report-group-EXPENSE"))
        val expense = compose.onNodeWithTag("report-group-EXPENSE")
        val original = currencyStyle
        try {
            compose.runOnIdle { currencyStyle = CurrencyStyle.SIGN }
            expense.assert(hasText("৳12.34"))
            compose.runOnIdle { currencyStyle = CurrencyStyle.CODE }
            expense.assert(hasText("BDT 12.34"))
        } finally {
            compose.runOnIdle { currencyStyle = original }
        }
        tap("report-group-EXPENSE")
        list.performScrollToNode(hasText("Tea test"))
        compose.onNodeWithText("Tea test").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("report-group-EXPENSE"))
        tap("report-group-EXPENSE")
        compose.onNodeWithText("Tea test").assertDoesNotExist()
    }

    @Test fun analyticsOpensUnderlyingExpense() {
        runBlocking {
            accounts.save(cash)
            transactions.create(LedgerEntry("snack", cash.id, TransactionKind.EXPENSE, Bdt(1234),
                System.currentTimeMillis()), "Tea test")
        }
        compose.setContent {
            FinoraTheme {
                FinoraApp(accounts, categories, transactions,
                    wealth = com.shawkikjoha.finora.data.repository.RoomWealthRepository(db))
            }
        }
        waitFor(hasTestTag("finance-list"))
        tap("nav-insights")
        waitFor(hasTestTag("insight-Reports") or hasContentDescription("Show amounts"))
        if (compose.onAllNodesWithContentDescription("Show amounts").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithContentDescription("Show amounts").performClick()
        }
        waitFor(hasTestTag("insight-Reports"))
        compose.onNodeWithTag("insight-Reports").performScrollTo().performClick()
        waitFor(hasTestTag("advanced-analytics"))
        tap("advanced-analytics")
        waitFor(hasTestTag("analytics-groups"))
        compose.onNodeWithTag("analytics-groups").performScrollToNode(hasTestTag("analytics-breakdown"))
        tap("analytics-breakdown")
        compose.onNodeWithText("Account").performClick()
        compose.onNodeWithTag("analytics-groups").performScrollToNode(hasTestTag("analytics-group"))
        tap("analytics-group")
        waitFor(hasText("Tea test"))
        compose.onAllNodesWithText("৳12.34").assertCountEquals(2)
    }

    @Test fun rolloverCapValidationAndMonthlySummary() {
        val repo = com.shawkikjoha.finora.data.repository.RoomBudgetRepository(db)
        val last = java.time.YearMonth.now().minusMonths(1)
        runBlocking { repo.save(BudgetPlan(last, fixed = Bdt(200000))) }
        compose.setContent { FinoraTheme { com.shawkikjoha.finora.ui.budgets.BudgetScreen(repo) {} } }
        waitFor(hasTestTag("budget-new"))
        tap("budget-new")
        compose.onNodeWithTag("budget-limit").performTextReplacement("20000")
        compose.onNodeWithTag("rollover-BOTH").performScrollTo()
        tap("rollover-BOTH")
        compose.onNodeWithTag("rollover-cap").performTextReplacement("0")
        compose.onNodeWithTag("budget-save").assertIsNotEnabled()
        compose.onNodeWithTag("rollover-cap").performTextReplacement("১৫০০")
        tap("budget-save")
        waitFor(hasTestTag("budget-carry"))
        compose.onNodeWithTag("budget-carry").assertTextEquals("৳1,500.00")
        compose.onNodeWithTag("budget-pace").performScrollTo().assertIsDisplayed()
        assertEquals(Bdt(150000), runBlocking { repo.plans().first().first().rollover.cap })
    }

    @Test fun categoryLimitRequiresValidAllocationAndThresholds() {
        val repo = com.shawkikjoha.finora.data.repository.RoomBudgetRepository(db)
        runBlocking { categories.save(Category("snacks", "Snacks test", CategoryKind.EXPENSE)) }
        compose.setContent { FinoraTheme { com.shawkikjoha.finora.ui.budgets.BudgetScreen(repo) {} } }
        waitFor(hasTestTag("budget-new"))
        tap("budget-new")
        compose.onNodeWithTag("budget-limit").performTextReplacement("500")
        compose.onNodeWithTag("limit-add").performScrollTo()
        tap("limit-add")
        compose.onNodeWithTag("limit-options").performScrollToNode(hasTestTag("limit-option-snacks"))
        tap("limit-option-snacks")
        compose.onNodeWithTag("limit-value").performTextReplacement("501")
        compose.onNodeWithTag("limit-apply").assertIsNotEnabled()
        compose.onNodeWithTag("limit-value").performTextReplacement("৪৫০")
        compose.onNodeWithTag("limit-caution").performTextReplacement("92")
        compose.onNodeWithTag("limit-apply").assertIsNotEnabled()
        compose.onNodeWithTag("limit-caution").performTextReplacement("65")
        tap("limit-apply")
        waitFor(hasTestTag("limit-edit-snacks"))
        tap("budget-save")
        waitFor(hasTestTag("category-spending-snacks"))
        assertEquals(CategoryLimit(45000, 65, 90), runBlocking { repo.plans().first().single().limits["snacks"] })
    }

    @Test fun budgetDraftCopyAndEditOnlyWriteOnSave() {
        val repo = com.shawkikjoha.finora.data.repository.RoomBudgetRepository(db)
        compose.setContent { FinoraTheme { com.shawkikjoha.finora.ui.budgets.BudgetScreen(repo) {} } }
        waitFor(hasTestTag("budget-new"))
        tap("budget-new")
        compose.onNodeWithTag("budget-limit").performTextReplacement("২০০০০")
        compose.onNodeWithTag("budget-income").performTextReplacement("30000")
        compose.onNodeWithTag("budget-day").performTextReplacement("32")
        compose.onNodeWithTag("budget-save").assertIsNotEnabled()
        compose.onNodeWithTag("budget-day").performTextReplacement("1")
        tap("budget-save")
        waitFor(hasTestTag("budget-summary"))
        val first = runBlocking { repo.plans().first().single() }
        assertEquals(Bdt(2000000), first.fixed)
        assertEquals(Bdt(3000000), first.plannedIncome)
        tap("budget-next")
        waitFor(hasTestTag("budget-copy"))
        tap("budget-copy")
        compose.onNodeWithTag("budget-limit").assert(hasText("20000.00"))
        assertEquals(listOf(first), runBlocking { repo.plans().first() })
        tap("budget-save")
        waitFor(hasTestTag("budget-summary"))
        tap("budget-edit")
        compose.onNodeWithTag("budget-limit").performTextReplacement("500")
        tap("budget-save")
        waitFor(hasTestTag("budget-summary"))
        assertEquals(listOf(first.copy(month = first.month.plusMonths(1), fixed = Bdt(50000)), first),
            runBlocking { repo.plans().first() })
    }

    @get:Rule val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java,
    ).build()
    private val accounts = RoomAccountRepository(db)
    private val categories = RoomCategoryRepository(db)
    private val transactions = RoomTransactionRepository(db)
    private val cash = Account("cash", "Cash", AccountType.CASH, LocalDate.of(2020, 1, 1), Bdt(10_000))
    private val savings = Account("save", "Reserve", AccountType.SAVINGS, cash.openedOn)

    @After fun close() = db.close()

    private fun render(vararg initial: Account) {
        runBlocking { initial.forEach { accounts.save(it) } }
        compose.setContent { FinoraTheme { FinoraApp(accounts, categories, transactions) } }
        waitFor(hasTestTag("finance-list"))
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun select(field: String, id: String) {
        compose.onNodeWithTag(field).performScrollTo()
        tap(field)
        compose.onNodeWithTag("tx-options").performScrollToNode(hasTestTag("option-$id"))
        tap("option-$id")
    }

    private fun start(kind: TransactionKind, amount: String) {
        if (compose.onAllNodesWithTag("home-customize").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag("finance-list").performScrollToNode(hasTestTag("home-quick-" + kind.name))
            tap("home-quick-" + kind.name)
            compose.onNodeWithTag("kind-" + kind.name).assertIsSelected()
        } else {
            compose.onNodeWithTag("add-tx").assertIsDisplayed().performClick()
            tap("kind-" + kind.name)
        }
        compose.onNodeWithTag("tx-amount").performTextReplacement(amount)
    }

    private fun total(tag: String, text: String) {
        if (tag == "home-income" || tag == "home-expenses") {
            waitFor(hasTestTag("home-customize"))
            compose.onNodeWithTag("finance-list").performScrollToNode(hasTestTag(tag))
        }
        waitFor(hasTestTag(tag) and hasText(text))
        compose.onNodeWithTag(tag).assertTextEquals(text)
    }

    private fun saved() = runBlocking { transactions.observeAll().first() }

    @Test fun lastTransactionAndDescriptionClearTheAddButton() {
        runBlocking {
            accounts.save(cash)
            val time = System.currentTimeMillis() - 100
            repeat(14) { index ->
                transactions.create(LedgerEntry("item-$index", cash.id, TransactionKind.EXPENSE,
                    Bdt(1), time + index), "Note $index")
            }
        }
        render()
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        compose.onNodeWithTag("finance-list").performScrollToNode(hasTestTag("tx-item-0"))
        // Scroll through the trailing action clearance, even if the final row is already composed.
        compose.onNodeWithTag("finance-list").performTouchInput { swipeUp() }
        compose.waitForIdle()
        val row = compose.onNodeWithTag("tx-item-0").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val add = compose.onNodeWithTag("add-tx").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("Note 0").assertIsDisplayed()
        compose.onNodeWithTag("tx-amount-item-0", useUnmergedTree = true).assertTextEquals("−৳0.01")
        val viewport = compose.onNodeWithTag("finance-list").fetchSemanticsNode().boundsInRoot
        assertTrue(viewport.bottom > add.bottom)
        assertTrue(row.bottom <= add.top)
    }

    @Test fun emptyAndArchivedAccountsKeepHistoryWithoutOfferingNewEntries() {
        render()
        compose.onNodeWithTag("add-tx").assertDoesNotExist()
        tap("go-accounts")
        waitFor(hasText("No accounts yet"))
        runBlocking {
            accounts.save(cash)
            transactions.create(LedgerEntry("old", cash.id, TransactionKind.INCOME, Bdt(120), System.currentTimeMillis()))
            accounts.setArchived(cash, true)
        }
        tap("nav-home")
        total("home-archived", "৳101.20")
        total("home-available", "৳0.00")
        compose.onNodeWithTag("add-tx").assertDoesNotExist()
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        waitFor(hasTestTag("tx-old"))
        compose.onNodeWithTag("tx-amount-old", useUnmergedTree = true).assertTextEquals("+৳1.20")
    }

    @Test fun recordsIncomeAndExpenseWithExactAmountsAndMatchingCategories() {
        render(cash)
        total("home-total", "৳100.00")
        start(TransactionKind.INCOME, "৫০.০৫")
        select("tx-category", "income.salary")
        compose.onNodeWithTag("tx-note").performScrollTo().performTextReplacement("Sample")
        tap("save-tx")
        total("home-total", "৳150.05")
        total("home-income", "৳50.05")
        start(TransactionKind.EXPENSE, "10.01")
        select("tx-category", "expense.food")
        tap("save-tx")
        total("home-available", "৳140.04")
        total("home-expenses", "৳10.01")
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        val rows = saved()
        assertEquals(2, rows.size)
        assertEquals("expense.food", rows.first().entry.categoryId)
        assertEquals("income.salary", rows.last().entry.categoryId)
        assertEquals("Sample", rows.last().description)
        compose.onNodeWithTag("tx-amount-" + rows.first().entry.id, useUnmergedTree = true).assertTextEquals("−৳10.01")
        compose.onNodeWithTag("finance-list").performScrollToNode(hasText("Salary"))
        compose.onNodeWithText("Salary").assertExists()
        tap("nav-accounts")
        total("account-total", "৳140.04")
    }

    @Test fun transferFromActivityUpdatesBalancesWithoutCountingIncomeOrExpenses() {
        render(cash, savings)
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        compose.onNodeWithText("No transactions yet").assertExists()
        start(TransactionKind.TRANSFER, "25.75")
        compose.onNodeWithTag("tx-category").assertDoesNotExist()
        select("tx-source", "cash")
        tap("save-tx")
        waitFor(hasTestTag("tx-error"))
        assertTrue(saved().isEmpty())
        select("tx-destination", "save")
        total("projected-cash", "৳100.00 → ৳74.25")
        total("projected-save", "৳0.00 → ৳25.75")
        assertTrue(saved().isEmpty())
        tap("save-tx")
        waitFor(hasText("Cash → Reserve"))
        assertEquals(1, saved().size)
        tap("nav-home")
        total("home-available", "৳74.25")
        total("home-savings", "৳25.75")
        total("home-total", "৳100.00")
        total("home-income", "৳0.00")
        total("home-expenses", "৳0.00")
    }

    @Test fun validationPreservesDraftAndDiscardDoesNotPost() {
        render(cash)
        start(TransactionKind.EXPENSE, "1.234")
        tap("save-tx")
        waitFor(hasTestTag("tx-error"))
        compose.onNodeWithTag("tx-amount").performTextReplacement("101")
        waitFor(hasText("negative balance", substring = true))
        tap("cancel-tx")
        compose.onNodeWithText("Discard").performClick()
        compose.onNodeWithTag("tx-amount").assertDoesNotExist()
        assertTrue(saved().isEmpty())
        total("home-total", "৳100.00")
    }

    @Test fun homeEditsInPlaceAndActivityDuplicatesOnlyOnExplicitSave() {
        val original = runBlocking {
            accounts.save(cash)
            transactions.create(LedgerEntry("meal", cash.id, TransactionKind.EXPENSE, Bdt(125),
                System.currentTimeMillis() - 60_000), "Lunch")
        }
        render()
        compose.onNodeWithTag("finance-list").performScrollToNode(hasTestTag("tx-meal"))
        tap("tx-meal")
        tap("edit-tx")
        compose.onNodeWithTag("tx-time").assertExists()
        compose.onNodeWithTag("tx-amount").performTextReplacement("২.৫০")
        compose.onNodeWithTag("tx-note").performScrollTo().performTextReplacement("খাবার\nLunch")
        tap("save-tx")
        total("home-total", "৳97.50")
        val edited = saved().single()
        assertEquals(original.entry.copy(amount = Bdt(250)), edited.entry)
        assertEquals("খাবার\nLunch", edited.description)
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        tap("tx-meal")
        compose.onNodeWithText("Last modified").assertExists()
        tap("duplicate-tx")
        compose.onNodeWithTag("tx-amount").assertTextContains("2.50")
        compose.onNodeWithTag("tx-note").assertTextContains("খাবার\nLunch")
        assertEquals(listOf(edited), saved())
        compose.onNodeWithTag("tx-amount").performTextReplacement("5")
        tap("save-tx")
        waitFor(hasText("−৳5.00"))
        val (copy, retained) = saved()
        assertEquals(edited, retained)
        assertNotEquals(edited.entry.id, copy.entry.id)
        assertEquals(Bdt(500), copy.entry.amount)
        assertEquals(edited.description, copy.description)
        tap("nav-home")
        total("home-total", "৳92.50")
    }

    @Test fun transferDeletionShowsBothBalancesAndSupportsCancelAndUndo() {
        val move = runBlocking {
            accounts.save(cash)
            accounts.save(savings)
            transactions.create(LedgerEntry("move", cash.id, TransactionKind.TRANSFER,
                Bdt(2575), System.currentTimeMillis(), savings.id))
        }
        render()
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        tap("tx-move")
        tap("delete-tx")
        compose.onNodeWithText("৳74.25 → ৳100.00").assertExists()
        compose.onNodeWithText("৳25.75 → ৳0.00").assertExists()
        tap("cancel-delete-tx")
        assertEquals(listOf(move), saved())
        tap("delete-tx")
        val confirm = compose.onNodeWithTag("confirm-delete-tx")
        confirm.performTouchInput { click() }
        assertEquals(listOf(move), saved())
        compose.mainClock.autoAdvance = false
        try {
            confirm.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(450)
            confirm.performTouchInput { up() }
            compose.mainClock.advanceTimeBy(700)
            assertEquals(listOf(move), saved())
            confirm.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(1100)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        waitFor(hasText("Undo"))
        assertTrue(saved().isEmpty())
        compose.onNodeWithText("Undo").performSemanticsAction(SemanticsActions.OnClick)
        waitFor(hasTestTag("tx-move"))
        assertEquals(move.entry, saved().single().entry)
        tap("nav-home")
        total("home-available", "৳74.25")
        total("home-savings", "৳25.75")
    }

    @Test fun copyingAnArchivedCategoryRequiresAnExplicitChoice() {
        runBlocking {
            accounts.save(cash)
            val food = categories.observe().first().single { it.id == "expense.food" }
            transactions.create(LedgerEntry("old", cash.id, TransactionKind.EXPENSE,
                Bdt(25), System.currentTimeMillis() - 60_000, categoryId = food.id))
            categories.setArchived(food, true)
        }
        render()
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        tap("tx-old")
        tap("duplicate-tx")
        tap("save-tx")
        waitFor(hasTestTag("tx-error"))
        assertEquals(1, saved().size)
        select("tx-category", "")
        tap("save-tx")
        waitFor(hasText("Transaction saved"))
        val rows = saved()
        assertEquals(2, rows.size)
        assertNull(rows.first().entry.categoryId)
        assertEquals("expense.food", rows.last().entry.categoryId)
    }

    @Test fun staleEditorKeepsDraftAndCannotOverwriteNewerChanges() {
        val original = runBlocking {
            accounts.save(cash)
            transactions.create(LedgerEntry("old", cash.id, TransactionKind.EXPENSE, Bdt(25), System.currentTimeMillis()))
        }
        render()
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        tap("tx-old")
        tap("edit-tx")
        compose.onNodeWithTag("tx-amount").performTextReplacement("11")
        val newer = runBlocking { transactions.update(original, description = "Changed elsewhere") }
        tap("save-tx")
        waitFor(hasTestTag("tx-error"))
        compose.onNodeWithTag("tx-amount").assertTextContains("11")
        tap("cancel-tx")
        compose.onNodeWithText("Discard").performClick()
        assertEquals(listOf(newer), saved())
    }

    private fun activityWithHistory() {
        runBlocking {
            accounts.save(cash)
            accounts.save(savings)
            val time = System.currentTimeMillis() - 1000
            transactions.create(LedgerEntry("fee", cash.id, TransactionKind.EXPENSE, Bdt(1050), time), "চা\nTea")
            transactions.create(LedgerEntry("move", cash.id, TransactionKind.TRANSFER, Bdt(5000), time + 1, savings.id))
        }
        render()
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        waitFor(hasTestTag("tx-move"))
        compose.onNodeWithTag("activity-matches").assertDoesNotExist()
    }

    @Test fun activitySearchSurvivesNavigationAndEditingRefreshesMatches() {
        activityWithHistory()
        compose.onNodeWithTag("activity-search").performTextReplacement("চা TEA")
        waitFor(hasText("Matches · 1"))
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        tap("nav-home")
        total("home-total", "৳89.50")
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        compose.onNodeWithTag("activity-search").assertTextContains("চা TEA")
        compose.onNodeWithTag("finance-list").performScrollToNode(hasTestTag("tx-fee"))
        tap("tx-fee")
        tap("edit-tx")
        compose.onNodeWithTag("tx-note").performScrollTo().performTextReplacement("Coffee")
        tap("save-tx")
        waitFor(hasText("No matching transactions"))
        waitFor(hasText("Matches · 0"))
        tap("reset-activity")
        waitFor(hasTestTag("tx-move"))
        compose.onNodeWithTag("activity-matches").assertDoesNotExist()
        assertEquals("Coffee", saved().single { it.entry.id == "fee" }.description)
    }

    @Test fun activityFiltersValidateLimitsAndClearIndividually() {
        activityWithHistory()
        val original = saved()
        tap("activity-filters")
        tap("filter-kind-TRANSFER")
        compose.onNodeWithTag("filter-min").performScrollTo().performTextReplacement("৫০")
        compose.onNodeWithTag("filter-max").performScrollTo().performTextReplacement("49")
        compose.onNodeWithTag("apply-filters").assertIsNotEnabled()
        compose.onNodeWithTag("filter-max").performTextReplacement("50")
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        tap("filter-account-save")
        tap("apply-filters")
        compose.waitUntil(10000) { compose.onAllNodesWithTag("tx-fee").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("tx-move").assertExists()
        compose.onNodeWithTag("activity-summary").assertDoesNotExist()
        compose.onNodeWithTag("activity-matches").assertDoesNotExist()
        tap("remove-kind")
        compose.onNodeWithTag("remove-kind").assertDoesNotExist()
        tap("clear-filters")
        waitFor(hasTestTag("tx-fee"))
        compose.onNodeWithTag("activity-matches").assertDoesNotExist()
        assertEquals(original, saved())
    }

    @Test fun activitySortReordersRowsAndCancelledChangesLeaveResultsAlone() {
        activityWithHistory()
        tap("activity-sort")
        tap("sort-LOWEST")
        compose.waitUntil(10000) {
            val fee = compose.onAllNodesWithTag("tx-fee").fetchSemanticsNodes().firstOrNull()
            val move = compose.onAllNodesWithTag("tx-move").fetchSemanticsNodes().firstOrNull()
            fee != null && move != null && fee.boundsInRoot.top < move.boundsInRoot.top
        }
        val fee = compose.onNodeWithTag("tx-fee").fetchSemanticsNode().boundsInRoot
        val move = compose.onNodeWithTag("tx-move").fetchSemanticsNode().boundsInRoot
        assertTrue(fee.top < move.top)
        tap("activity-filters")
        tap("filter-kind-INCOME")
        tap("cancel-filters")
        compose.onNodeWithTag("activity-summary").assertDoesNotExist()
        compose.onNodeWithTag("activity-search").performTextReplacement("RESERVE")
        waitFor(hasText("Matches · 1"))
        tap("clear-search")
        waitFor(hasTestTag("tx-fee"))
        compose.onNodeWithTag("activity-matches").assertDoesNotExist()
    }

    private fun openAccount(id: String) {
        waitFor(hasTestTag("account-list"))
        compose.onNodeWithTag("account-list").performScrollToNode(hasTestTag("account-$id"))
        tap("account-$id")
        waitFor(hasTestTag("detail-balance"))
    }

    private fun viewHistory() {
        compose.onNodeWithTag("account-details").performScrollToNode(hasTestTag("account-history"))
        tap("account-history")
        waitFor(hasTestTag("activity-search"))
    }

    @Test fun accountQuickActionsPrefillTheSourceAndSaveOnlyOnce() {
        render(cash, savings)
        tap("nav-accounts")
        openAccount("cash")
        for (kind in listOf("INCOME", "TRANSFER", "EXPENSE")) {
            tap("quick-$kind")
            compose.onNodeWithTag("kind-$kind").assertIsSelected()
            compose.onNodeWithTag("tx-source").assertTextContains("Cash", substring = true)
            if (kind != "EXPENSE") tap("cancel-tx")
        }
        compose.onNodeWithTag("tx-amount").performTextReplacement("১২.২৫")
        tap("save-tx")
        total("detail-balance", "৳87.75")
        assertEquals("cash", saved().single().entry.accountId)
        tap("account-back")
        total("account-total", "৳87.75")
    }

    @Test fun accountHistoryKeepsRunningBalancesAndDoesNotReplaceActivitySearch() {
        activityWithHistory()
        compose.onNodeWithTag("activity-search").performTextReplacement("Tea")
        waitFor(hasText("Matches · 1"))
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        tap("nav-accounts")
        openAccount("cash")
        total("detail-balance", "৳39.50")
        compose.onNodeWithTag("account-details").performScrollToNode(hasTestTag("detail-out"))
        compose.onNodeWithTag("detail-out").assertTextEquals("৳50.00")
        compose.onNodeWithTag("detail-expenses").assertTextEquals("৳10.50")
        viewHistory()
        waitFor(hasTestTag("tx-move"))
        compose.onNodeWithTag("activity-matches").assertDoesNotExist()
        tap("activity-filters")
        compose.onNodeWithTag("filter-account-save").assertDoesNotExist()
        tap("filter-kind-TRANSFER")
        tap("apply-filters")
        waitFor(hasTestTag("tx-move"))
        compose.onNodeWithTag("finance-list").performScrollToNode(hasTestTag("tx-move"))
        compose.onNodeWithTag("tx-move").assertTextContains("Transfer out").assertTextContains("−৳50.00")
            .assertTextContains("Balance after · ৳39.50")
        tap("tx-move")
        compose.onNodeWithTag("edit-tx").assertExists()
        tap("close-tx")
        tap("account-back")
        tap("account-back")
        tap("nav-activity")
        waitFor(hasTestTag("activity-search"))
        compose.onNodeWithTag("activity-search").assertTextContains("Tea")
        waitFor(hasText("Matches · 1"))
    }

    @Test fun archivedDestinationShowsIncomingTransferAndCannotPostOrRestoreOnTap() {
        activityWithHistory()
        runBlocking { accounts.setArchived(savings, true) }
        tap("nav-accounts")
        waitFor(hasText("Archived · 1"))
        tap("archived-filter")
        openAccount("save")
        total("detail-balance", "৳50.00")
        compose.onNodeWithTag("quick-TRANSFER").assertDoesNotExist()
        compose.onNodeWithTag("confirm-status").assertDoesNotExist()
        viewHistory()
        waitFor(hasTestTag("tx-move"))
        compose.onNodeWithTag("tx-move").assertTextContains("Transfer in").assertTextContains("+৳50.00")
            .assertTextContains("Balance after · ৳50.00")
        compose.onNodeWithTag("add-tx").assertDoesNotExist()
        compose.onNodeWithTag("activity-search").performTextReplacement("Tea")
        waitFor(hasText("No matching transactions"))
        waitFor(hasText("Matches · 0"))
        tap("reset-activity")
        waitFor(hasTestTag("tx-move"))
        assertTrue(runBlocking { accounts.observe().first().rows.single { it.account.id == "save" }.account.archived })
    }

    @Test fun hidingZeroBalanceAccountsKeepsCountsAndProvidesRecovery() {
        render(savings)
        tap("nav-accounts")
        waitFor(hasText("Active · 1"))
        tap("organize-accounts")
        tap("hide-zero")
        waitFor(hasTestTag("show-zero"))
        compose.onNodeWithTag("account-save").assertDoesNotExist()
        compose.onNodeWithTag("active-filter").assertTextContains("Active · 1")
        tap("show-zero")
        tap("organize-accounts")
        tap("group-accounts")
        waitFor(hasTestTag("group-SAVINGS"))
        compose.onNodeWithTag("account-save").assertExists()
        total("account-total", "৳0.00")
    }

    @Test fun categoryCreationPreservesDraftAndHistoryReflectsOnlySavedEntries() {
        render(cash)
        start(TransactionKind.EXPENSE, ".৫0")
        total("projected-cash", "৳100.00 → ৳99.50")
        compose.onNodeWithTag("tx-category").performScrollTo()
        tap("tx-category")
        compose.onNodeWithTag("entry-search").performTextReplacement("FOOD")
        compose.onNodeWithTag("option-expense.food").assertExists()
        tap("entry-create")
        compose.onNodeWithTag("category-name").performTextReplacement("A চা")
        tap("confirm-category")
        waitFor(hasTestTag("tx-category") and hasText("A চা", substring = true))
        compose.onNodeWithTag("tx-amount").assertTextContains(".৫0")
        assertTrue(saved().isEmpty())
        tap("save-tx")
        total("home-available", "৳99.50")
        val row = saved().single().entry
        assertNotNull(row.categoryId)
        tap("nav-more")
        compose.onNodeWithText("Categories").performClick()
        waitFor(hasTestTag("category-history-" + row.categoryId))
        tap("category-history-" + row.categoryId)
        waitFor(hasTestTag("tx-" + row.id))
        compose.onNodeWithText("Transactions · 1").assertExists()
    }

    @Test fun restoredEditorKeepsIdentityAndChecksTheOriginalVersion() {
        val initial = TransactionDraft(source = cash.id, amount = "10.00")
        val posted = PostedTransaction(initial.entry(initial.anchor), null, 1L, 2L)
        val edited = initial.copy(amount = ".৫0", description = "চা")
        val state = FinanceState(selected = posted, initial = initial, draft = edited, saving = true)
        val restored = restoreEditor(state.editorBundle())
        assertEquals(posted, restored.editing)
        assertEquals(edited, restored.draft)
        assertFalse(restored.saving)
        val copy = TransactionDraft.from(posted, true, java.time.ZonedDateTime.now())
        val fresh = restoreEditor(state.copy(initial = copy, draft = copy).editorBundle())
        assertNull(fresh.editing)
        assertEquals(copy, fresh.draft)
        assertNull(restoreEditor(FinanceState().editorBundle()).draft)
    }

    @Test fun rapidTabChangesKeepTheSameCommittedLedger() {
        render(cash)
        repeat(25) {
            tap("nav-activity")
            tap("nav-accounts")
            tap("nav-more")
            tap("nav-home")
        }
        total("home-total", "৳100.00")
        assertTrue(saved().isEmpty())
    }

    @Test fun duplicateWithFocusedNotePostsOnceAndReturnsToActivity() {
        runBlocking {
            accounts.save(cash)
            transactions.create(LedgerEntry("original", cash.id, TransactionKind.EXPENSE,
                Bdt(15075), System.currentTimeMillis() - 60_000), "দুপুরের খাবার")
        }
        render()
        tap("nav-activity")
        waitFor(hasTestTag("tx-original"))
        repeat(3) { index ->
            compose.onNodeWithTag("finance-list").performScrollToNode(hasTestTag("tx-original"))
            tap("tx-original")
            tap("duplicate-tx")
            val note = "Duplicate Test $index"
            compose.onNodeWithTag("tx-note").performScrollTo().performClick().performTextReplacement(note)
            compose.onNodeWithTag("save-tx").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("tx-note").fetchSemanticsNodes().isEmpty() }
            waitFor(hasText(note))
            val rows = saved()
            assertEquals(index + 2, rows.size)
            assertEquals(1, rows.count { it.description == note })
        }
    }
}
