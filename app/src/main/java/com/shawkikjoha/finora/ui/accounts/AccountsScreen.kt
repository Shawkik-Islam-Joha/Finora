package com.shawkikjoha.finora.ui.accounts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.AccountBalance
import com.shawkikjoha.finora.domain.isSavings
import com.shawkikjoha.finora.domain.AccountOverview
import com.shawkikjoha.finora.domain.AccountRepository
import com.shawkikjoha.finora.domain.AccountType
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.domain.TransactionRepository
import com.shawkikjoha.finora.ui.components.*
import com.shawkikjoha.finora.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountsRoute(
    repository: AccountRepository,
    transactions: TransactionRepository,
    modifier: Modifier = Modifier,
    previewId: String? = null,
    consumed: () -> Unit = {},
) {
    val model = viewModel<AccountsViewModel> { AccountsViewModel(repository) }
    var savings by rememberSaveable { mutableStateOf(false) }
    var goals by rememberSaveable { mutableStateOf(false) }
    var deposits by rememberSaveable { mutableStateOf(false) }
    val state by model.state.collectAsStateWithLifecycle()
    val data = state.overview
    val snackbar = rememberSaveFeedback(model.feedback)
    LaunchedEffect(previewId, data) {
        if (previewId != null && data != null) {
            data.rows.firstOrNull { it.account.id == previewId }?.let {
                model.showArchived(it.account.archived)
                model.open(it.account)
            }
            consumed()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            state.loadFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.account_load_failed))
                TextButton(onClick = model::load) { Text(stringResource(R.string.retry_load)) }
            }
            data == null -> CircularProgressIndicator()
            data.rows.isEmpty() -> EmptyAccounts { model.edit(null) }
            else -> {
                val rows = remember(data.rows, state.options, state.archived) {
                    state.options.rows(data.rows, state.archived)
                }
                val archivedCount = data.rows.count { it.account.archived }
                val activeCount = data.rows.size - archivedCount
                ActionList(R.string.add_account, "add-account", true, { model.edit(null) }, snackbar) { endSpace ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("account-list"),
                        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 12.dp + endSpace),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item { Overview(data) }
                        item {
                            PlanningShortcuts(
                                data.rows.any { !it.account.archived && it.account.isSavings() },
                                { savings = true }, { deposits = true }, { goals = true }
                            )
                        }
                        item {
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = !state.archived, onClick = { model.showArchived(false) },
                                    label = { Text(stringResource(R.string.account_count,
                                        stringResource(R.string.active_accounts), activeCount)) },
                                    modifier = Modifier.testTag("active-filter"),
                                )
                                FilterChip(
                                    selected = state.archived, onClick = { model.showArchived(true) },
                                    label = { Text(stringResource(R.string.account_count,
                                        stringResource(R.string.archived_accounts), archivedCount)) },
                                    modifier = Modifier.testTag("archived-filter"),
                                )
                                OrganizeMenu(state.options, model::organize)
                            }
                        }
                        if (rows.isEmpty()) item {
                            if ((if (state.archived) archivedCount else activeCount) > 0) {
                                Column {
                                    Text(stringResource(R.string.account_zeros_hidden))
                                    TextButton({ model.organize(state.options.copy(hideZero = false)) },
                                        modifier = Modifier.testTag("show-zero")) {
                                        Text(stringResource(R.string.account_show_zero))
                                    }
                                }
                            } else {
                                EmptyPanel(R.drawable.ic_account_wallet,
                                    if (state.archived) R.string.no_archived else R.string.no_active)
                            }
                        }
                        itemsIndexed(rows, key = { _, row -> row.account.id }) { index, row ->
                            Column {
                                if (state.options.group && rows.getOrNull(index - 1)?.account?.type != row.account.type) {
                                    Text(stringResource(row.account.type.style().label),
                                        Modifier.padding(vertical = 8.dp).testTag("group-" + row.account.type.name),
                                        style = MaterialTheme.typography.titleMedium)
                                }
                                AccountCard(row, { model.open(row.account) },
                                    { model.confirmArchive(row.account) }, { model.edit(row.account) })
                            }
                        }
                    }
                }
            }
        }
    }

    if (deposits) {
        val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.shawkikjoha.finora.FinoraApplication
        DepositScreen(app.deposits, transactions) { deposits = false }
    }
    if (goals) {
        val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.shawkikjoha.finora.FinoraApplication
        GoalScreen(app.goals, app.wealth, transactions) { goals = false }
    }
    if (savings) SavingsScreen(transactions, { savings = false }, { savings = false; model.edit(it) })
    state.detailsId?.let { id ->
        AccountDetails(id, transactions, model)
    }
    state.editor?.let {
        AccountEditor(it, state.issue, state.saving, model::change, model::dismiss, model::submit, model::close)
    }
    state.pendingArchive?.let { account ->
        val action = if (account.archived) R.string.restore_account else R.string.archive_account
        AlertDialog(
            onDismissRequest = model::dismiss,
            title = { Text(stringResource(action)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(
                        if (account.archived) R.string.restore_message else R.string.archive_message,
                        account.name,
                    ))
                    state.issue?.let { Text(stringResource(it.message()), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = model::submit, enabled = !state.saving,
                    modifier = Modifier.testTag("confirm-status")) { Text(stringResource(action)) }
            },
            dismissButton = {
                TextButton(onClick = model::dismiss, enabled = !state.saving) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun PlanningShortcuts(hasSavings: Boolean, savings: () -> Unit, deposits: () -> Unit, goals: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.25f
        val shortcuts: @Composable (Modifier) -> Unit = { tile ->
            if (hasSavings) PlanningTile(tile, stacked, "manage-savings", R.drawable.ic_account_savings,
                R.string.manage_savings, R.string.sv_savings, savings)
            PlanningTile(tile, stacked, "deposits", R.drawable.ic_account_deposit,
                R.string.deposits_title, R.string.short_deposits, deposits)
            PlanningTile(tile, stacked, "goals", R.drawable.ic_category_flag,
                R.string.financial_goals, R.string.short_goals, goals)
        }
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shortcuts(Modifier.fillMaxWidth())
        } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            shortcuts(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun PlanningTile(modifier: Modifier, stacked: Boolean, tag: String, icon: Int,
                         title: Int, short: Int, open: () -> Unit) {
    val name = stringResource(title)
    Surface(onClick = open, modifier = modifier.testTag(tag).semantics { contentDescription = name },
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        val symbol: @Composable () -> Unit = {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        }
        if (stacked) Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            symbol()
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(R.drawable.ic_category_next), null)
        } else Column(Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            symbol()
            Text(stringResource(short), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun EmptyAccounts(onAdd: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(28.dp),
    ) {
        item {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(painterResource(R.drawable.ic_account_wallet), null, Modifier.padding(24.dp).size(48.dp))
            }
        }
        item { Text(stringResource(R.string.empty_accounts), style = MaterialTheme.typography.headlineSmall) }
        item {
            Text(stringResource(R.string.empty_accounts_detail), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Button(onClick = onAdd) {
                Icon(painterResource(R.drawable.ic_account_plus), null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.add_account))
            }
        }
    }
}

@Composable
private fun Overview(data: AccountOverview) {
    val summary = data.summary
    val palette = LocalFinanceColors.current
    BalancePanel(R.string.total_funds, summary.total, "account-total") {
        BalanceLine(R.string.available_balance, summary.available, "account-available")
        BalanceLine(R.string.savings, summary.savings, "account-savings", palette.savings)
        if (data.rows.any { it.account.archived }) {
            BalanceLine(R.string.archived_accounts, summary.archived, "account-archived", palette.archived)
        }
    }
}

@Composable
private fun AccountCard(row: AccountBalance, open: () -> Unit, changeStatus: () -> Unit, edit: () -> Unit) {
    val account = row.account
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val palette = LocalFinanceColors.current
    val surface = colors.surfaceContainerLow
    val role = when {
        account.archived -> palette.archived
        account.type == AccountType.SAVINGS || account.type == AccountType.DEPOSIT -> palette.savings
        else -> colors.onSurface
    }
    Card(
        onClick = open,
        modifier = Modifier.fillMaxWidth().testTag("account-" + account.id),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = surface),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            AccountAvatar(iconFor(account.iconKey, account.type), account.colorArgb)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AmountLine(account.name, row.balance.format(), balanceColor(row.balance, surface, role),
                    Modifier.testTag("balance-" + account.id), emphasized = true)
                Text(stringResource(account.type.style().label), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
                if (row.balance < Bdt.ZERO) {
                    Text(stringResource(R.string.negative_balance), style = MaterialTheme.typography.labelMedium,
                        color = palette.expense.onSurfaceOf(surface))
                }
            }
            Box {
                IconButton(onClick = { expanded = true }, modifier = Modifier.testTag("actions-" + account.id)) {
                    Icon(painterResource(R.drawable.ic_more), stringResource(R.string.account_actions, account.name))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    if (!account.archived) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.edit_short)) },
                            onClick = { expanded = false; edit() })
                    }
                    val label = if (account.archived) R.string.restore_account else R.string.archive_account
                    val tag = if (account.archived) "restore-" else "archive-"
                    DropdownMenuItem(text = { Text(stringResource(label)) },
                        modifier = Modifier.testTag(tag + account.id),
                        onClick = { expanded = false; changeStatus() })
                }
            }
        }
    }
}

@Composable
private fun OrganizeMenu(options: AccountOptions, change: (AccountOptions) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.testTag("organize-accounts")) {
            Icon(painterResource(R.drawable.ic_activity_sort), stringResource(R.string.account_options),
                tint = if (options == AccountOptions()) LocalContentColor.current else MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            AccountOrder.entries.forEach { order ->
                val label = when (order) {
                    AccountOrder.NAME -> R.string.account_name_order
                    AccountOrder.HIGH -> R.string.account_high
                    AccountOrder.LOW -> R.string.account_low
                }
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { RadioButton(selected = order == options.order, onClick = null) },
                    modifier = Modifier.testTag("order-" + order.name),
                    onClick = {
                        change(options.copy(order = order))
                        expanded = false
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.account_group)) },
                leadingIcon = { Checkbox(checked = options.group, onCheckedChange = null) },
                modifier = Modifier.testTag("group-accounts"),
                onClick = {
                    change(options.copy(group = !options.group))
                    expanded = false
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.account_hide_zero)) },
                leadingIcon = { Checkbox(checked = options.hideZero, onCheckedChange = null) },
                modifier = Modifier.testTag("hide-zero"),
                onClick = {
                    change(options.copy(hideZero = !options.hideZero))
                    expanded = false
                },
            )
        }
    }
}
