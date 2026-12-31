package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.FeaturePage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.*
import com.shawkikjoha.finora.ui.theme.*
import com.shawkikjoha.finora.ui.transactions.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun AccountDetails(id: String, transactions: TransactionRepository, accounts: AccountsViewModel) {
    var fullHistory by rememberSaveable(id) { mutableStateOf(false) }
    val detailsList = rememberLazyListState()
    val historyList = rememberLazyListState()
    val back: () -> Unit = { if (fullHistory) fullHistory = false else accounts.close() }

    FeaturePage(back, leave = accounts::close) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(back, Modifier.testTag("account-back")) {
                        Icon(painterResource(R.drawable.ic_category_back), stringResource(
                            if (fullHistory) R.string.account_back_details else R.string.account_back))
                    }
                    Text(stringResource(if (fullHistory) R.string.account_history else R.string.account_details),
                        style = MaterialTheme.typography.titleLarge)
                }
                FinanceHost(transactions, Modifier.weight(1f).fillMaxWidth()) { data, state, model, snackbar ->
                    val row = data.accounts.rows.firstOrNull { it.account.id == id }
                    if (row == null) {
                        Text(stringResource(R.string.account_changed))
                        return@FinanceHost
                    }
                    val snapshot by produceState<AccountHistory?>(null, data, id) {
                        value = withContext(Dispatchers.Default) { AccountHistory(data, row) }
                    }
                    val history = snapshot
                    if (history == null) {
                        CircularProgressIndicator()
                        return@FinanceHost
                    }
                    LaunchedEffect(state.saved, fullHistory) {
                        val saved = state.saved?.entry ?: return@LaunchedEffect
                        if (!fullHistory || (saved.accountId != id && saved.destinationAccountId != id)) {
                            model.acknowledged()
                        }
                    }
                    if (fullHistory) {
                        AccountTransactions(history, accounts.history, state, model, historyList, snackbar, back)
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f)) {
                                AccountOverviewList(history, accounts, model, detailsList) { fullHistory = true }
                            }
                            SnackbarHost(snackbar, Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountTransactions(
    history: AccountHistory,
    controls: HistoryControls,
    state: FinanceState,
    model: FinanceViewModel,
    list: LazyListState,
    snackbar: SnackbarHostState,
    back: () -> Unit,
) {
    val query by controls.query.collectAsStateWithLifecycle()
    val calendar = state.calendar
    // Restrict the source rows before searching. Even a cleared query stays in this account.
    val index = remember(history, calendar) { lazy { ActivityIndex(history.scoped, calendar) } }
    // Publish the filtered rows and their running balances together during edits and deletions.
    val matches by produceState<Pair<AccountHistory, ActivityResults>?>(null, index, query) {
        if (query.search.isNotEmpty() && query.search != value?.second?.query?.search) delay(120)
        value = withContext(Dispatchers.Default) { history to index.value.run(query) }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        Text(markedName(history.account.name, history.account.archived),
            Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        val results = matches
        if (results == null) CircularProgressIndicator()
        else ActivityList(results.first.scoped, results.second, state.saved, model, list, snackbar,
            back, controls, results.first)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountOverviewList(
    history: AccountHistory,
    accounts: AccountsViewModel,
    finance: FinanceViewModel,
    list: LazyListState,
    openHistory: () -> Unit,
) {
    val account = history.account
    val data = history.scoped
    val names = remember(data.accounts) { data.accounts.rows.associate { it.account.id to it.account } }
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    val colors = LocalFinanceColors.current
    LazyColumn(
        state = list, modifier = Modifier.fillMaxSize().testTag("account-details"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccountAvatar(iconFor(account.iconKey, account.type), account.colorArgb)
                Column(Modifier.weight(1f)) {
                    Text(account.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("detail-name"))
                    Text(markedName(stringResource(account.type.style().label), account.archived),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            BalancePanel(R.string.account_current, history.row.balance, "detail-balance") {
                BalanceLine(R.string.opening_amount, account.opening, "detail-opening")
                Text(stringResource(R.string.opening_date, account.openedOn.displayDate()),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!account.archived) {
                    for (kind in TransactionKind.entries) {
                        val label = when (kind) {
                            TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT, TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN -> continue
                            TransactionKind.INCOME -> R.string.account_add_income
                            TransactionKind.EXPENSE -> R.string.account_add_expense
                            TransactionKind.TRANSFER -> R.string.account_transfer
                        }
                        FilledTonalButton({ finance.startFor(account.id, kind) },
                            Modifier.testTag("quick-" + kind.name)) { Text(stringResource(label)) }
                    }
                    OutlinedButton({ accounts.edit(account) }, Modifier.testTag("detail-edit")) {
                        Text(stringResource(R.string.edit_account))
                    }
                }
                OutlinedButton({ accounts.confirmArchive(account) }, Modifier.testTag("detail-status")) {
                    Text(stringResource(if (account.archived) R.string.restore_account else R.string.archive_account))
                }
                TextButton({ accounts.confirmDelete(account) }, Modifier.testTag("detail-delete")) {
                    Text(stringResource(R.string.account_delete), color = MaterialTheme.colorScheme.error)
                }
            }
            if (account.archived) {
                Text(stringResource(R.string.account_archived_hint), style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            val surface = MaterialTheme.colorScheme.surfaceContainerLow
            Surface(shape = MaterialTheme.shapes.large, color = surface) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.tx_all_time), style = MaterialTheme.typography.titleSmall)
                    AmountLine(stringResource(R.string.income), history.income.displayAmount(), colors.income.onSurfaceOf(surface),
                        Modifier.testTag("detail-income"))
                    AmountLine(stringResource(R.string.expenses), history.expenses.displayAmount(), colors.expense.onSurfaceOf(surface),
                        Modifier.testTag("detail-expenses"))
                    HorizontalDivider()
                    AmountLine(stringResource(R.string.account_received), displayPoisha(history.incoming),
                        colors.transfer.onSurfaceOf(surface), Modifier.testTag("detail-in"))
                    AmountLine(stringResource(R.string.account_sent), displayPoisha(history.outgoing),
                        colors.transfer.onSurfaceOf(surface), Modifier.testTag("detail-out"))
                }
            }
        }
        account.notes?.let { notes ->
            item {
                Text(stringResource(R.string.account_notes_heading), style = MaterialTheme.typography.labelLarge)
                Text(notes, modifier = Modifier.testTag("detail-notes"))
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.recent_activity), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(openHistory, Modifier.testTag("account-history")) {
                    Text(stringResource(R.string.account_view_history))
                }
            }
        }
        if (data.history.isEmpty()) item {
            EmptyPanel(R.drawable.ic_activity, R.string.empty_activity)
        }
        items(data.history.take(3), key = { it.entry.id }) { posted ->
            HistoryRow(posted, names, posted.entry.categoryId?.let { categories[it] }, history = history,
                showBalance = true) { finance.open(posted) }
        }
    }
}
