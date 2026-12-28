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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.categories.symbol
import kotlinx.coroutines.launch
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
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            state.loadFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.tx_load_failed))
                TextButton(onClick = model::load) { Text(stringResource(R.string.retry_load)) }
            }
            data == null -> CircularProgressIndicator()
            else -> key(home) {
                OverviewList(data, home, state.savedId, model::acknowledged, model::start, onActivity, onAccounts)
            }
        }
    }
    if (data != null && state.draft != null) {
        TransactionEditor(data, state, model)
    }
}

@Composable
private fun OverviewList(
    data: FinanceOverview,
    home: Boolean,
    savedId: String?,
    acknowledged: () -> Unit,
    add: () -> Unit,
    onActivity: () -> Unit,
    onAccounts: () -> Unit,
) {
    val accounts = remember(data.accounts) { data.accounts.rows.associate { it.account.id to it.account } }
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    val canPost = accounts.values.any { !it.archived }
    val list = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val message = stringResource(R.string.tx_saved)
    val index = remember(savedId, data.history) {
        if (savedId == null) -1 else data.history.indexOfFirst { it.entry.id == savedId }
    }
    LaunchedEffect(savedId, index) {
        if (index >= 0) {
            // Activity has no header when an active account exists.
            list.scrollToItem(if (home) 0 else index)
            scope.launch { snackbar.showSnackbar(message) }
            acknowledged()
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list, modifier = Modifier.fillMaxSize().testTag("finance-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (home) {
                item { Text(stringResource(R.string.overview), style = MaterialTheme.typography.headlineSmall) }
                if (accounts.isNotEmpty()) item { Totals(data.accounts) }
            }
            if (!canPost) item {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.empty_activity), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.empty_activity_detail), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(if (home) data.history.take(3) else data.history, key = { it.entry.id }) { row ->
                HistoryRow(row, accounts, row.entry.categoryId?.let { categories[it] })
            }
        }
        if (canPost) {
            ExtendedFloatingActionButton(
                onClick = add, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("add-tx"),
                icon = { Icon(painterResource(R.drawable.ic_account_plus), null) },
                text = { Text(stringResource(R.string.tx_add)) },
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    }
}

@Composable
private fun Totals(data: AccountOverview) {
    val summary = data.summary
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.available_balance), style = MaterialTheme.typography.labelLarge)
            Text(summary.available.format(), style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("home-available"))
            TotalLine(R.string.savings, summary.savings, "home-savings")
            if (data.rows.any { it.account.archived }) TotalLine(R.string.archived_accounts, summary.archived, "home-archived")
            TotalLine(R.string.total_funds, summary.total, "home-total")
            HorizontalDivider(color = LocalContentColor.current.copy(alpha = .22f))
            Text(stringResource(R.string.tx_all_time), style = MaterialTheme.typography.labelLarge)
            TotalLine(R.string.income, summary.income, "home-income")
            TotalLine(R.string.expenses, summary.expenses, "home-expenses")
        }
    }
}

@Composable
private fun TotalLine(label: Int, amount: Bdt, tag: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(amount.format(), Modifier.weight(1.5f).testTag(tag), textAlign = TextAlign.End,
            style = MaterialTheme.typography.titleSmall)
    }
}

internal fun TransactionKind.label() = when (this) {
    TransactionKind.INCOME -> R.string.income
    TransactionKind.EXPENSE -> R.string.tx_expense
    TransactionKind.TRANSFER -> R.string.tx_transfer
}

@Composable
private fun HistoryRow(posted: PostedTransaction, accounts: Map<String, Account>, category: Category?) {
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
    Surface(Modifier.fillMaxWidth().testTag("tx-" + entry.id), shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = accent?.let { Color(it) } ?: colors.secondaryContainer,
                contentColor = if (accent == null) colors.onSecondaryContainer else Color.White) {
                Icon(painterResource(category?.symbol()?.icon ?: fallback), null, Modifier.padding(9.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(headline, style = MaterialTheme.typography.titleMedium)
                Text(amount, style = MaterialTheme.typography.titleMedium, color = colors.primary,
                    modifier = Modifier.testTag("tx-amount-" + entry.id))
                Text(route, style = MaterialTheme.typography.bodyMedium)
                posted.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                val details = listOfNotNull(date, if (category != null) kind else null,
                    if (archived) stringResource(R.string.archived_accounts) else null)
                Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
    }
}
