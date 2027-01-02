package com.shawkikjoha.finora.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.shawkikjoha.finora.lock.*
import com.shawkikjoha.finora.ui.components.DiscardDialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.ui.home.HomeViewModel
import com.shawkikjoha.finora.ui.home.FinancialReports
import com.shawkikjoha.finora.ui.home.AdvancedAnalytics
import com.shawkikjoha.finora.ui.home.reportingCalendar
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.data.repository.RoomWealthRepository
import com.shawkikjoha.finora.ui.home.LocalWealth
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.AccountRepository
import com.shawkikjoha.finora.domain.CategoryRepository
import com.shawkikjoha.finora.domain.TransactionRepository
import com.shawkikjoha.finora.ui.accounts.*
import com.shawkikjoha.finora.ui.budgets.BudgetScreen
import com.shawkikjoha.finora.ui.home.homeStore
import com.shawkikjoha.finora.ui.categories.CategoriesRoute
import com.shawkikjoha.finora.ui.transactions.FinanceRoute
import com.shawkikjoha.finora.ui.transactions.LocalEntryCategories

private enum class Destination(val label: Int, val icon: Int) {
    HOME(R.string.nav_home, R.drawable.ic_home),
    ACTIVITY(R.string.nav_activity, R.drawable.ic_activity),
    ACCOUNTS(R.string.nav_accounts, R.drawable.ic_accounts),
    INSIGHTS(R.string.nav_insights, R.drawable.ic_insights),
    MORE(R.string.nav_more, R.drawable.ic_more)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinoraApp(
    accounts: AccountRepository,
    categories: CategoryRepository,
    transactions: TransactionRepository,
    preferences: DataStore<Preferences> = LocalContext.current.applicationContext.homeStore,
    wealth: RoomWealthRepository = (LocalContext.current.applicationContext as FinoraApplication).wealth,
) {
    CompositionLocalProvider(LocalEntryCategories provides categories, LocalWealth provides wealth) {
        FinoraContent(accounts, categories, transactions, preferences)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinoraContent(
    accounts: AccountRepository,
    categories: CategoryRepository,
    transactions: TransactionRepository,
    preferences: DataStore<Preferences>,
) {
    var selectedName by rememberSaveable { mutableStateOf(Destination.HOME.name) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    var previewId by rememberSaveable { mutableStateOf<String?>(null) }
    var editPreview by rememberSaveable { mutableStateOf(false) }
    val selected = Destination.valueOf(selectedName)
    val activityList = rememberLazyListState()
    BackHandler(enabled = selected != Destination.HOME) {
        if (showCategories) showCategories = false else selectedName = Destination.HOME.name
    }

    val short = LocalConfiguration.current.screenHeightDp < 480
    val navigation = TabNavigation(selected) {
        showCategories = false
        previewId = null
        editPreview = false
        selectedName = it.name
    }
    CompositionLocalProvider(LocalTabs provides navigation) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                if (!short || showCategories) TopAppBar(
                    title = {
                        val title = when {
                            showCategories -> R.string.categories
                            selected == Destination.HOME -> R.string.app_name
                            else -> selected.label
                        }
                        Text(stringResource(title), Modifier.semantics { heading() },
                            style = if (selected == Destination.HOME) MaterialTheme.typography.headlineSmall
                                else LocalTextStyle.current)
                    },
                    navigationIcon = {
                        if (showCategories) {
                            IconButton(onClick = { showCategories = false }) {
                                Icon(painterResource(R.drawable.ic_category_back), stringResource(R.string.back_to_more))
                            }
                        }
                    },
                )
            },
            bottomBar = {
                Tabs(navigation)
            }
        ) { insets ->
            if (showCategories) {
                CategoriesRoute(categories, transactions, Modifier.fillMaxSize().padding(insets))
                return@Scaffold
            }
            if (selected == Destination.HOME || selected == Destination.ACTIVITY) {
                FinanceRoute(
                    repository = transactions,
                    activityList = activityList,
                    preferences = preferences,
                    home = selected == Destination.HOME,
                    onActivity = { selectedName = Destination.ACTIVITY.name },
                    openAccount = { id ->
                        previewId = id
                        selectedName = Destination.ACCOUNTS.name
                    },
                    onAccounts = { selectedName = Destination.ACCOUNTS.name },
                    modifier = Modifier.fillMaxSize().padding(insets),
                )
                return@Scaffold
            }
            if (selected == Destination.INSIGHTS) {
                com.shawkikjoha.finora.ui.home.WealthDashboard(preferences, Modifier.fillMaxSize().padding(insets))
                return@Scaffold
            }
            if (selected == Destination.ACCOUNTS) {
                AccountsRoute(accounts, transactions, Modifier.fillMaxSize().padding(insets),
                    previewId = previewId, editPreview = editPreview,
                    consumed = { previewId = null; editPreview = false })
                return@Scaffold
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(insets)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp)
            ) {
                MoreScreen(transactions, preferences, onCategories = { showCategories = true }) { id ->
                    previewId = id
                    editPreview = true
                    selectedName = Destination.ACCOUNTS.name
                }
            }
        }
    }
}

private data class TabNavigation(val current: Destination, val select: (Destination) -> Unit)
private val LocalTabs = staticCompositionLocalOf<TabNavigation?> { null }

@Composable
private fun Tabs(navigation: TabNavigation, enabled: Boolean = true) {
    val config = LocalConfiguration.current
    val compact = config.screenHeightDp < 480 || config.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.2f
    NavigationBar(windowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)) {
        Destination.entries.forEach { destination ->
            val name = stringResource(destination.label)
            NavigationBarItem(
                selected = navigation.current == destination,
                enabled = enabled,
                onClick = { navigation.select(destination) },
                icon = { Icon(painterResource(destination.icon), if (compact) name else null) },
                label = if (compact) null else ({ Text(name) }),
                modifier = Modifier.testTag("nav-" + destination.name.lowercase(java.util.Locale.ROOT))
            )
        }
    }
}

// Full-screen dialogs own a separate window. Propagate tab changes through each
// parent so nested pages close in order and editors can protect unsaved changes.
@Composable
internal fun FeaturePage(
    back: () -> Unit,
    leave: () -> Unit = back,
    dirty: Boolean = false,
    busy: Boolean = false,
    secure: Boolean = false,
    content: @Composable () -> Unit,
) {
    val parent = LocalTabs.current
    var pending by rememberSaveable { mutableStateOf<Destination?>(null) }
    val navigation = parent?.let {
        TabNavigation(it.current) { next ->
            if (!busy) {
                if (dirty) pending = next
                else {
                    leave()
                    it.select(next)
                }
            }
        }
    }
    Dialog(back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        securePolicy = if (secure || LocalLock.current?.enabled == true) SecureFlagPolicy.SecureOn
            else SecureFlagPolicy.Inherit)) {
        CompositionLocalProvider(LocalTabs provides navigation) {
            Scaffold(
                modifier = Modifier.fillMaxSize().imePadding().watchActivity(LocalLock.current),
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = { if (navigation != null) Tabs(navigation, !busy) },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) { content() }
            }
            pending?.let { next ->
                DiscardDialog({
                    pending = null
                    if (!busy) {
                        leave()
                        parent?.select(next)
                    }
                }) { pending = null }
            }
        }
    }

}

private enum class MoreItem(val title: Int, val icon: Int, val tag: String, val detail: String) {
    ABOUT(R.string.about, R.drawable.ic_info, "about", "Version and app information"),
    SETTINGS(R.string.app_settings, R.drawable.ic_settings, "settings", "Appearance, currency, privacy and data"),
    REMINDERS(R.string.reminders, R.drawable.ic_account_calendar, "reminders", "Manage upcoming payments and alerts"),
    QUICK(R.string.quick_add, R.drawable.ic_category_bolt, "quick-add", "Save and reuse frequent transactions"),
    CATEGORIES(R.string.categories, R.drawable.ic_category_tag, "categories", "Organize income and expenses"),
    BUDGETS(R.string.monthly_budgets, R.drawable.ic_account_calendar, "budgets", "Set spending limits and track progress"),
    SAVINGS(R.string.sv_savings, R.drawable.ic_account_savings, "manage-savings", "Review savings accounts and targets"),
    DEPOSITS(R.string.short_deposits, R.drawable.ic_account_deposit, "deposits", "Track installments and maturities"),
    GOALS(R.string.short_goals, R.drawable.ic_category_flag, "goals", "Set targets and allocate savings"),
    DEBTS(R.string.debts_title, R.drawable.ic_account_wallet, "debts", "Track borrowing, lending and repayments"),
    REPORTS(R.string.financial_reports, R.drawable.ic_csv, "financial-reports", "Review statements, budgets and wealth"),
    ANALYTICS(R.string.advanced_analytics, R.drawable.ic_insights, "advanced-analytics", "Compare periods and explore transactions"),
    INVESTMENTS(R.string.assets_title, R.drawable.ic_insights, "investments", "Review holdings and valuations"),
    METALS(R.string.metals_title, R.drawable.ic_accounts, "metals", "Track purchases, sales and prices"),
}

@Composable
private fun MoreSection(title: Int, items: List<MoreItem>, open: (MoreItem) -> Unit) {
    HorizontalDivider()
    Text(stringResource(title), Modifier.padding(16.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    items.forEach { item ->
        SettingsRow(item.icon, stringResource(item.title), item.detail, item.tag) { open(item) }
    }
}

@Composable
private fun ReportPage(item: MoreItem, store: DataStore<Preferences>, close: () -> Unit) {
    val model = viewModel<HomeViewModel> { HomeViewModel(store) }
    val state by model.state.collectAsStateWithLifecycle()
    val prefs = state.settings
    if (prefs == null || prefs.masked) {
        FeaturePage(close) {
            Column {
                PageTitle(stringResource(item.title), close, "report-back")
                when {
                    prefs != null -> {
                        Text("Amounts are hidden. Showing them also reveals Home and Insights.", Modifier.padding(16.dp))
                        TextButton({ model.save(prefs.copy(masked = false)) }, enabled = !state.saving) { Text("Show amounts") }
                        if (state.failed) Text(stringResource(R.string.home_save_error))
                    }
                    state.failed -> TextButton(model::load) { Text("Retry preferences") }
                    else -> CircularProgressIndicator()
                }
            }
        }
    } else if (item == MoreItem.REPORTS) {
        val (zone, today) = reportingCalendar()
        FinancialReports(today, zone, close)
    } else AdvancedAnalytics(close)
}

@Composable
private fun MoreScreen(
    transactions: TransactionRepository,
    preferences: DataStore<Preferences>,
    onCategories: () -> Unit,
    editSavings: (String) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf<MoreItem?>(null) }
    val app = LocalContext.current.applicationContext as FinoraApplication
    val close = { page = null }
    FinoraMark()
    MoreSection(R.string.more_app, listOf(MoreItem.SETTINGS, MoreItem.ABOUT)) { page = it }
    MoreSection(R.string.more_heading, listOf(
        MoreItem.CATEGORIES, MoreItem.BUDGETS, MoreItem.QUICK, MoreItem.SAVINGS, MoreItem.DEPOSITS,
        MoreItem.GOALS, MoreItem.DEBTS, MoreItem.REMINDERS, MoreItem.REPORTS, MoreItem.ANALYTICS,
    )) { if (it == MoreItem.CATEGORIES) onCategories() else page = it }
    MoreSection(R.string.more_assets, listOf(MoreItem.INVESTMENTS, MoreItem.METALS)) { page = it }
    when (val current = page) {
        MoreItem.REPORTS, MoreItem.ANALYTICS -> ReportPage(current, preferences, close)
        MoreItem.ABOUT -> AboutScreen(close)
        MoreItem.SETTINGS -> SettingsScreen(app, preferences, close)
        MoreItem.REMINDERS -> RemindersScreen(app, preferences, close)
        MoreItem.QUICK -> com.shawkikjoha.finora.ui.transactions.QuickAddScreen(transactions, preferences, close)
        MoreItem.BUDGETS -> BudgetScreen(app.budgets) { close() }
        MoreItem.SAVINGS -> SavingsScreen(transactions, close, { editSavings(it.id) })
        MoreItem.DEPOSITS -> DepositScreen(app.deposits, transactions) { close() }
        MoreItem.GOALS -> GoalScreen(app.goals, app.wealth, transactions) { close() }
        MoreItem.DEBTS -> DebtScreen(app.debts, transactions) { close() }
        MoreItem.INVESTMENTS -> InvestmentScreen(app.investments, transactions) { close() }
        MoreItem.METALS -> MetalScreen(app.metals, transactions) { close() }
        MoreItem.CATEGORIES, null -> Unit
    }
}
