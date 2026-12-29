package com.shawkikjoha.finora.ui.transactions

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.categories.symbol
import com.shawkikjoha.finora.ui.components.*
import com.shawkikjoha.finora.ui.theme.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun FinanceRoute(
    repository: TransactionRepository,
    home: Boolean,
    onActivity: () -> Unit,
    onAccounts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val model = viewModel<FinanceViewModel> { FinanceViewModel(repository) }
    val state by model.state.collectAsStateWithLifecycle()
    val data = state.overview
    val snackbar = remember { SnackbarHostState() }
    val notice = state.notice
    val message = notice?.let { stringResource(it.message) }
    val undo = stringResource(R.string.tx_undo)
    LaunchedEffect(notice) {
        if (notice != null && message != null) {
            val result = snackbar.showSnackbar(
                message, actionLabel = if (notice.undo == null) null else undo,
                duration = if (notice.undo == null) SnackbarDuration.Short else SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) model.undo(notice) else model.clear(notice)
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            state.loadFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.tx_load_failed))
                TextButton(onClick = model::load) { Text(stringResource(R.string.retry_load)) }
            }
            data == null -> CircularProgressIndicator()
            else -> key(home) {
                OverviewList(data, home, state.saved, model::acknowledged, model::start, onActivity, onAccounts,
                    snackbar, model::open)
            }
        }
    }
    if (data != null && state.draft != null) {
        TransactionEditor(data, state, model)
    } else if (data != null && state.selected != null) {
        TransactionDetails(data, state, model)
    }
}

@Composable
private fun OverviewList(
    data: FinanceOverview,
    home: Boolean,
    saved: PostedTransaction?,
    acknowledged: () -> Unit,
    add: () -> Unit,
    onActivity: () -> Unit,
    onAccounts: () -> Unit,
    snackbar: SnackbarHostState,
    open: (PostedTransaction) -> Unit,
) {
    val accounts = remember(data.accounts) { data.accounts.rows.associate { it.account.id to it.account } }
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    val canPost = accounts.values.any { !it.archived }
    val list = rememberLazyListState()
    // Wait for the committed version before scrolling an edited or backdated entry.
    val index = remember(saved, data.history) {
        if (saved == null) -1 else data.history.indexOf(saved)
    }
    LaunchedEffect(saved, index) {
        if (index >= 0) {
            list.scrollToItem(if (home) 0 else if (canPost) index else index + 1)
            acknowledged()
        }
    }
    ActionList(R.string.tx_add, "add-tx", canPost, add, snackbar) {
        LazyColumn(
            state = list, modifier = Modifier.fillMaxSize().testTag("finance-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (home) {
                item { Text(stringResource(R.string.overview), style = MaterialTheme.typography.headlineSmall) }
                if (accounts.isNotEmpty()) item { Totals(data.accounts) }
            }
            if (!canPost) item {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(if (accounts.isEmpty()) R.string.tx_setup else R.string.tx_restore))
                        Button(onClick = onAccounts, modifier = Modifier.testTag("go-accounts")) {
                            Text(stringResource(R.string.tx_open_accounts))
                        }
                    }
                }
            }
            if (home) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.recent_activity), style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = onActivity) { Text(stringResource(R.string.view_activity)) }
                }
            }
            if (data.history.isEmpty()) item {
                EmptyPanel(R.drawable.ic_activity, R.string.empty_activity, R.string.empty_activity_detail)
            }
            items(if (home) data.history.take(3) else data.history, key = { it.entry.id }) { row ->
                HistoryRow(row, accounts, row.entry.categoryId?.let { categories[it] }) { open(row) }
            }
        }
    }
}

@Composable
private fun Totals(data: AccountOverview) {
    val summary = data.summary
    val palette = LocalFinanceColors.current
    BalancePanel(R.string.available_balance, summary.available, "home-available") {
        BalanceLine(R.string.savings, summary.savings, "home-savings", palette.savings)
        if (data.rows.any { it.account.archived }) {
            BalanceLine(R.string.archived_accounts, summary.archived, "home-archived", palette.archived)
        }
        BalanceLine(R.string.total_funds, summary.total, "home-total")
        HorizontalDivider(color = LocalContentColor.current.copy(alpha = .2f))
        Text(stringResource(R.string.tx_all_time), style = MaterialTheme.typography.labelLarge)
        BalanceLine(R.string.income, summary.income, "home-income", palette.income)
        BalanceLine(R.string.expenses, summary.expenses, "home-expenses", palette.expense)
    }
}

internal fun TransactionKind.label() = when (this) {
    TransactionKind.INCOME -> R.string.income
    TransactionKind.EXPENSE -> R.string.tx_expense
    TransactionKind.TRANSFER -> R.string.tx_transfer
}

@Composable
private fun HistoryRow(posted: PostedTransaction, accounts: Map<String, Account>, category: Category?, open: () -> Unit) {
    val entry = posted.entry
    val source = accounts.getValue(entry.accountId)
    val target = entry.destinationAccountId?.let { accounts.getValue(it) }
    val kind = stringResource(entry.kind.label())
    val headline = category?.name ?: kind
    val route = if (target == null) source.name else stringResource(R.string.tx_route, source.name, target.name)
    val archived = source.archived || target?.archived == true || category?.archived == true
    val date = Instant.ofEpochMilli(entry.occurredAtMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    val money = entry.amount.format()
    val amount = when (entry.kind) {
        TransactionKind.INCOME -> "+$money"
        TransactionKind.EXPENSE -> "−$money"
        TransactionKind.TRANSFER -> money
    }
    val colors = MaterialTheme.colorScheme
    val accent = category?.colorArgb
    val fallback = when (entry.kind) {
        TransactionKind.INCOME -> R.drawable.ic_account_money
        TransactionKind.EXPENSE -> R.drawable.ic_account_wallet
        TransactionKind.TRANSFER -> R.drawable.ic_transfer
    }
    val palette = LocalFinanceColors.current
    val surface = colors.surfaceContainerLow
    val ink = when (entry.kind) {
        TransactionKind.INCOME -> palette.income
        TransactionKind.EXPENSE -> palette.expense
        TransactionKind.TRANSFER -> palette.transfer
    }.onSurfaceOf(surface)
    Surface(onClick = open, modifier = Modifier.fillMaxWidth().testTag("tx-" + entry.id), shape = MaterialTheme.shapes.large,
        color = surface) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = accent?.let { Color(it) } ?: ink.copy(alpha = .10f),
                contentColor = if (accent == null) ink else Color.White.onSurfaceOf(Color(accent))) {
                Icon(painterResource(category?.symbol()?.icon ?: fallback), null, Modifier.size(40.dp).padding(9.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AmountLine(headline, amount, ink, Modifier.testTag("tx-amount-" + entry.id), emphasized = true)
                Text(route, style = MaterialTheme.typography.bodyMedium)
                posted.description?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val details = listOfNotNull(date, if (category != null) kind else null,
                    if (archived) stringResource(R.string.archived_accounts) else null)
                Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = if (archived) palette.archived.onSurfaceOf(surface) else colors.onSurfaceVariant)
            }
        }
    }
}
