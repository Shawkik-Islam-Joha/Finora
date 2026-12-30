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
import com.shawkikjoha.finora.ui.components.DiscardDialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.BuildConfig
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.data.repository.RoomWealthRepository
import com.shawkikjoha.finora.ui.home.LocalWealth
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.AccountRepository
import com.shawkikjoha.finora.domain.CategoryRepository
import com.shawkikjoha.finora.domain.TransactionRepository
import com.shawkikjoha.finora.ui.accounts.AccountsRoute
import com.shawkikjoha.finora.ui.home.homeStore
import com.shawkikjoha.finora.ui.categories.CategoriesRoute
import com.shawkikjoha.finora.ui.components.EmptyPanel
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
    val selected = Destination.valueOf(selectedName)
    val activityList = rememberLazyListState()
    BackHandler(enabled = selected != Destination.HOME) {
        if (showCategories) showCategories = false else selectedName = Destination.HOME.name
    }

    val short = LocalConfiguration.current.screenHeightDp < 480
    val navigation = TabNavigation(selected) {
        showCategories = false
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
                        Text(stringResource(title), Modifier.semantics { heading() })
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
                    previewId = previewId, consumed = { previewId = null })
                return@Scaffold
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(insets)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (selected) {
                    Destination.HOME, Destination.ACTIVITY, Destination.ACCOUNTS -> Unit
                    Destination.INSIGHTS -> Unit
                    Destination.MORE -> MoreScreen(transactions) { showCategories = true }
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
    Dialog(back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(LocalTabs provides navigation) {
            Scaffold(
                modifier = Modifier.fillMaxSize().imePadding(),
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

@Composable
private fun MoreScreen(transactions: TransactionRepository, onCategories: () -> Unit) {
    Text(stringResource(R.string.more_heading), style = MaterialTheme.typography.headlineSmall)
    Card(onClick = onCategories, modifier = Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.categories)) },
            supportingContent = { Text(stringResource(R.string.categories_detail)) },
            leadingContent = { Icon(painterResource(R.drawable.ic_category_tag), null) },
            trailingContent = { Icon(painterResource(R.drawable.ic_category_next), null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        )
    }
    var budgets by rememberSaveable { mutableStateOf(false) }
    Card(onClick = { budgets = true }, modifier = Modifier.fillMaxWidth().testTag("budgets")) {
        ListItem(
            headlineContent = { Text("Monthly budgets") },
            supportingContent = { Text("Plan spending and track what’s left") },
            leadingContent = { Icon(painterResource(R.drawable.ic_account_calendar), null) },
            trailingContent = { Icon(painterResource(R.drawable.ic_category_next), null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        )
    }
    if (budgets) {
        val app = LocalContext.current.applicationContext as FinoraApplication
        com.shawkikjoha.finora.ui.budgets.BudgetScreen(app.budgets) { budgets = false }
    }
    var metals by rememberSaveable { mutableStateOf(false) }
    Card(onClick = { metals = true }, modifier = Modifier.fillMaxWidth().testTag("metals")) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.metals_title)) },
            supportingContent = { Text(stringResource(R.string.metals_detail)) },
            leadingContent = { Icon(painterResource(R.drawable.ic_accounts), null) },
            trailingContent = { Icon(painterResource(R.drawable.ic_category_next), null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        )
    }
    if (metals) {
        val app = LocalContext.current.applicationContext as com.shawkikjoha.finora.FinoraApplication
        com.shawkikjoha.finora.ui.accounts.MetalScreen(app.metals, transactions) { metals = false }
    }
    var investments by rememberSaveable { mutableStateOf(false) }
    Card(onClick = { investments = true }, modifier = Modifier.fillMaxWidth().testTag("investments")) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.assets_title)) },
            supportingContent = { Text(stringResource(R.string.assets_detail)) },
            leadingContent = { Icon(painterResource(R.drawable.ic_insights), null) },
            trailingContent = { Icon(painterResource(R.drawable.ic_category_next), null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        )
    }
    if (investments) {
        val app = LocalContext.current.applicationContext as com.shawkikjoha.finora.FinoraApplication
        com.shawkikjoha.finora.ui.accounts.InvestmentScreen(app.investments, transactions) { investments = false }
    }
    var debts by rememberSaveable { mutableStateOf(false) }
    Card(onClick = { debts = true }, modifier = Modifier.fillMaxWidth().testTag("debts")) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.debts_title)) },
            supportingContent = { Text(stringResource(R.string.debts_detail)) },
            leadingContent = { Icon(painterResource(R.drawable.ic_account_wallet), null) },
            trailingContent = { Icon(painterResource(R.drawable.ic_category_next), null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        )
    }
    if (debts) {
        val app = LocalContext.current.applicationContext as com.shawkikjoha.finora.FinoraApplication
        com.shawkikjoha.finora.ui.accounts.DebtScreen(app.debts, transactions) { debts = false }
    }
    var goals by rememberSaveable { mutableStateOf(false) }
    var deposits by rememberSaveable { mutableStateOf(false) }
    val app = LocalContext.current.applicationContext as FinoraApplication
    Card(Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.savings_assets)) },
            supportingContent = { Text(stringResource(R.string.savings_assets_detail)) },
        )
        for ((title, open) in listOf(
            R.string.financial_goals to { goals = true },
            R.string.deposits_title to { deposits = true },
        )) {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Surface(onClick = open) {
                ListItem(
                    headlineContent = { Text(stringResource(title)) },
                    trailingContent = { Icon(painterResource(R.drawable.ic_category_next), null) },
                )
            }
        }
    }
    if (goals) com.shawkikjoha.finora.ui.accounts.GoalScreen(app.goals, app.wealth, transactions) { goals = false }
    if (deposits) com.shawkikjoha.finora.ui.accounts.DepositScreen(app.deposits, transactions) { deposits = false }
    EmptyPanel(R.drawable.ic_more, R.string.privacy, R.string.privacy_detail)
    Text(stringResource(R.string.foundation_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
