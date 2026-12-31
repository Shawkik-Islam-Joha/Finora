package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.lifecycle.createSavedStateHandle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.home.HomeDashboard
import com.shawkikjoha.finora.ui.accounts.AccountHistory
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
    activityList: LazyListState,
    preferences: DataStore<Preferences>,
    home: Boolean,
    onActivity: () -> Unit,
    openAccount: (String) -> Unit,
    onAccounts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FinanceHost(repository, modifier) { data, state, model, snackbar ->
        if (home) HomeDashboard(data, state, model, preferences, onActivity, onAccounts, openAccount, snackbar)
        else if (state.results != null) ActivityList(data, state.results, state.saved, model, activityList, snackbar, onAccounts)
        else {
            LaunchedEffect(model) { model.requestActivity() }
            CircularProgressIndicator()
        }
    }
}

@Composable
internal fun FinanceHost(
    repository: TransactionRepository,
    modifier: Modifier,
    content: @Composable (FinanceOverview, FinanceState, FinanceViewModel, SnackbarHostState) -> Unit,
) {
    val model = viewModel<FinanceViewModel> { FinanceViewModel(repository, createSavedStateHandle()) }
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
            else -> content(data, state, model, snackbar)
        }
    }
    if (data != null && state.draft != null) {
        TransactionEditor(data, state, model)
    } else if (data != null && state.selected != null) {
        TransactionDetails(data, state, model)
    }
}

@Composable
internal fun SetupCard(empty: Boolean, onAccounts: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(if (empty) R.string.tx_setup else R.string.tx_restore))
            Button(onClick = onAccounts, modifier = Modifier.testTag("go-accounts")) {
                Text(stringResource(R.string.tx_open_accounts))
            }
        }
    }
}

internal fun TransactionKind.label() = when (this) {
    TransactionKind.INCOME -> R.string.income
    TransactionKind.EXPENSE -> R.string.tx_expense
    TransactionKind.METAL_BUY -> R.string.metal_buy
    TransactionKind.ASSET_BUY -> R.string.asset_buy
    TransactionKind.LOAN_OUT -> R.string.loan_out
    TransactionKind.LOAN_IN -> R.string.loan_in
    TransactionKind.METAL_SALE -> R.string.metal_sale
    TransactionKind.ASSET_SALE -> R.string.asset_sale
    TransactionKind.TRANSFER -> R.string.tx_transfer
}

@Composable
internal fun HistoryRow(
    posted: PostedTransaction,
    accounts: Map<String, Account>,
    category: Category?,
    grouped: Boolean = false,
    history: AccountHistory? = null,
    showBalance: Boolean = grouped,
    masked: Boolean = false,
    open: () -> Unit,
) {
    val entry = posted.entry
    val source = accounts.getValue(entry.accountId)
    val target = entry.destinationAccountId?.let { accounts.getValue(it) }
    val kind = stringResource(entry.kind.label())
    val incoming = entry.destinationAccountId == history?.account?.id
    val headline = if (target != null && history != null) {
        stringResource(if (incoming) R.string.account_transfer_in else R.string.account_transfer_out)
    } else category?.name ?: kind
    val route = if (target == null) source.name else stringResource(R.string.tx_route, source.name, target.name)
    val archived = source.archived || target?.archived == true || category?.archived == true
    val stamp = Instant.ofEpochMilli(entry.occurredAtMillis).atZone(ZoneId.systemDefault())
    val date = stamp.format(if (grouped) DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    val money = entry.amount.displayAmount()
    val amount = if (masked) stringResource(R.string.home_hidden) else when (entry.kind) {
        TransactionKind.INCOME, TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN -> "+$money"
        TransactionKind.EXPENSE, TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT -> "−$money"
        TransactionKind.TRANSFER -> when {
            history == null -> money
            incoming -> "+$money"
            else -> "−$money"
        }
    }
    val colors = MaterialTheme.colorScheme
    val accent = category?.colorArgb
    val fallback = when (entry.kind) {
        TransactionKind.INCOME -> R.drawable.ic_account_money
        TransactionKind.EXPENSE -> R.drawable.ic_account_wallet
        TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT, TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN, TransactionKind.TRANSFER -> R.drawable.ic_transfer
    }
    val palette = LocalFinanceColors.current
    val surface = colors.surfaceContainerLow
    val ink = when (entry.kind) {
        TransactionKind.INCOME -> palette.income
        TransactionKind.EXPENSE -> palette.expense
        TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT, TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN, TransactionKind.TRANSFER -> palette.transfer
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
                if (!masked) posted.description?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (history != null && showBalance) {
                    Text(stringResource(R.string.account_balance_after,
                        displayPoisha(history.balances.getValue(entry.id))),
                        style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("after-" + entry.id))
                }
                val details = listOfNotNull(date, if (category != null) kind else null,
                    if (archived) stringResource(R.string.archived_accounts) else null)
                Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = if (archived) palette.archived.onSurfaceOf(surface) else colors.onSurfaceVariant)
            }
        }
    }
}
