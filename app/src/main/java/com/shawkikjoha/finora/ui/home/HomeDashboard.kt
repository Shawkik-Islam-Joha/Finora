package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.accounts.AccountAvatar
import com.shawkikjoha.finora.ui.accounts.iconFor
import com.shawkikjoha.finora.ui.components.*
import com.shawkikjoha.finora.ui.theme.*
import com.shawkikjoha.finora.ui.transactions.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun HomeDashboard(
    data: FinanceOverview,
    state: FinanceState,
    finance: FinanceViewModel,
    store: DataStore<Preferences>,
    onActivity: () -> Unit,
    onAccounts: () -> Unit,
    openAccount: (String) -> Unit,
    snackbar: SnackbarHostState,
) {
    val home = viewModel<HomeViewModel> { HomeViewModel(store) }
    val ui by home.state.collectAsStateWithLifecycle()
    val settings = ui.settings
    val calendar = state.calendar
    LifecycleResumeEffect(finance) {
        finance.refreshDate()
        onPauseOrDispose { }
    }
    LaunchedEffect(finance) {
        while (true) {
            delay(60_000)
            finance.refreshDate()
        }
    }
    if (settings == null) {
        if (ui.failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.home_error))
                TextButton(home::load) { Text(stringResource(R.string.retry_load)) }
            }
        } else CircularProgressIndicator()
        return
    }
    val result by produceState<DashboardReport?>(null, data, ui.selection, calendar) {
        value = withContext(Dispatchers.Default) {
            DashboardReport(data, ui.selection, calendar.today, calendar.zone)
        }
    }
    val report = result
    if (report == null) {
        CircularProgressIndicator()
        return
    }
    val snapshot = report.overview
    val accounts = remember(snapshot.accounts) { snapshot.accounts.rows.associate { it.account.id to it.account } }
    val categories = remember(snapshot.categories) { snapshot.categories.associateBy { it.id } }
    val active = remember(snapshot.accounts) { snapshot.accounts.rows.filterNot { it.account.archived } }
    val list = rememberLazyListState()
    LaunchedEffect(state.saved, snapshot.history) {
        if (state.saved != null && state.saved in snapshot.history) {
            list.requestScrollToItem(0)
            finance.acknowledged()
        }
    }
    val masked = settings.masked
    val wealth = if (!masked && wealthSections.any { it !in settings.disabled }) {
        dashboardState(null, history = false)
    } else null
    var showBudget by rememberSaveable { mutableStateOf(false) }
    var showHealth by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val enabled = if (masked) emptySet() else (planSections + analysisSections) - settings.disabled
    val planning = if (enabled.isEmpty()) null else planningState(calendar, enabled, retry)
    if (showBudget) com.shawkikjoha.finora.ui.budgets.BudgetScreen(LocalWealth.current.insightBudgets) { showBudget = false }
    if (showHealth && !masked) HealthScreen(monthToDate(calendar.today), calendar.today, calendar.zone) { showHealth = false }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.overview), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            IconButton({ showBudget = true }, Modifier.testTag("home-budgets")) {
                Icon(painterResource(R.drawable.ic_account_calendar), stringResource(R.string.monthly_budgets))
            }
            IconButton({ home.save(settings.copy(masked = !masked)) }, Modifier.testTag("home-visibility"),
                enabled = !ui.saving) {
                Icon(painterResource(if (masked) R.drawable.ic_home_hidden else R.drawable.ic_home_visible),
                    stringResource(if (masked) R.string.home_show else R.string.home_hide))
            }
            IconButton({ home.customize(settings) }, Modifier.testTag("home-customize"), enabled = !ui.saving) {
                Icon(painterResource(R.drawable.ic_activity_filter), stringResource(R.string.home_customize))
            }
        }
        if (ui.failed) Text(stringResource(R.string.home_save_error), color = MaterialTheme.colorScheme.error)
        ActionList(R.string.tx_add, "add-tx", active.isNotEmpty() && HomeSection.QUICK in settings.disabled,
            finance::start, snackbar) { endSpace ->
            LazyColumn(
                state = list, modifier = Modifier.fillMaxSize().testTag("finance-list"),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 8.dp + endSpace),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (accounts.isNotEmpty()) item(key = "home:balances") { HomeBalances(snapshot.accounts, masked) }
                if (active.isEmpty()) item(key = "home:setup") { SetupCard(accounts.isEmpty(), onAccounts) }
                for (section in settings.order) {
                    if (section in settings.disabled) continue
                    when (section) {
                        HomeSection.QUICK -> if (active.isNotEmpty()) item(key = "home:quick") { QuickActions(finance::start) }
                        HomeSection.FLOW, HomeSection.SPENDING, HomeSection.CHART ->
                            if (accounts.isNotEmpty()) item(key = "report:" + section.name) {
                                ReportCard(section, report, categories, masked, home::select)
                            }
                        HomeSection.ACCOUNTS -> if (active.isNotEmpty()) item(key = "home:accounts") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HomeHeading(R.string.home_accounts, "home-accounts", onAccounts)
                                active.take(3).forEach { row ->
                                    AccountPreview(row, masked) { openAccount(row.account.id) }
                                }
                            }
                        }
                        HomeSection.RECENT -> {
                            item(key = "home:recent") {
                                HomeHeading(R.string.recent_activity, "home-activity") {
                                    finance.activity.reset()
                                    onActivity()
                                }
                            }
                            if (snapshot.history.isEmpty()) item {
                                EmptyPanel(R.drawable.ic_activity, R.string.empty_activity, R.string.empty_activity_detail)
                            }
                            items(snapshot.history.take(settings.recent), key = { "entry:" + it.entry.id }, contentType = { "entry" }) { row ->
                                HistoryRow(row, accounts, row.entry.categoryId?.let { categories[it] }, masked = masked) {
                                    finance.open(row)
                                }
                            }
                        }
                        in planSections, in analysisSections -> item(key = "plan:" + section.name) {
                            PlanningCard(section, planning, masked, calendar.today, { retry++ },
                                { showBudget = true }, { showHealth = true })
                        }
                        else -> item(key = "wealth:" + section.name) {
                            WealthCard(section, wealth, masked)
                        }
                    }
                }
            }
        }
    }
    ui.draft?.let { HomeSettingsDialog(it, ui, home) }
}

@Composable
private fun HomeBalances(data: AccountOverview, masked: Boolean) {
    val summary = data.summary
    val palette = LocalFinanceColors.current
    BalancePanel(R.string.available_balance, summary.available, "home-available", masked) {
        BalanceLine(R.string.savings, summary.savings, "home-savings", palette.savings, masked)
        if (data.rows.any { it.account.archived }) {
            BalanceLine(R.string.archived_accounts, summary.archived, "home-archived", palette.archived, masked)
        }
        BalanceLine(R.string.total_funds, summary.total, "home-total", masked = masked)
    }
}

@Composable
private fun QuickActions(start: (TransactionKind) -> Unit) {
    val palette = LocalFinanceColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        for (kind in TransactionKind.entries) {
            val (icon, role) = when (kind) {
                TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT, TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN -> continue
                TransactionKind.INCOME -> R.drawable.ic_home_in to palette.income
                TransactionKind.EXPENSE -> R.drawable.ic_home_out to palette.expense
                TransactionKind.TRANSFER -> R.drawable.ic_transfer to palette.transfer
            }
            val surface = MaterialTheme.colorScheme.surfaceContainerLow
            Surface(onClick = { start(kind) }, shape = MaterialTheme.shapes.large, color = surface,
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("home-quick-" + kind.name)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                    Icon(painterResource(icon), null, tint = role.onSurfaceOf(surface))
                    Text(stringResource(kind.label()), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun HomeHeading(title: Int, tag: String, open: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        val action = stringResource(R.string.open_section, stringResource(title))
        TextButton(open, Modifier.testTag(tag).semantics { contentDescription = action }) { Text(stringResource(R.string.view_activity)) }
    }
}

@Composable
private fun AccountPreview(row: AccountBalance, masked: Boolean, open: () -> Unit) {
    val account = row.account
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(onClick = open, color = surface, shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().testTag("home-account-" + account.id)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccountAvatar(iconFor(account.iconKey, account.type), account.colorArgb)
            Column(Modifier.weight(1f)) {
                AmountLine(account.name, if (masked) stringResource(R.string.home_hidden) else row.balance.displayAmount(),
                    if (masked) LocalContentColor.current else balanceColor(row.balance, surface), emphasized = true)
            }
            Icon(painterResource(R.drawable.ic_category_next), null)
        }
    }
}
