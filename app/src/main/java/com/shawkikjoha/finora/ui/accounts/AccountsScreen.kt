package com.shawkikjoha.finora.ui.accounts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.AccountBalance
import com.shawkikjoha.finora.domain.AccountOverview
import com.shawkikjoha.finora.domain.AccountRepository
import com.shawkikjoha.finora.domain.Bdt

@Composable
internal fun AccountsRoute(repository: AccountRepository, modifier: Modifier = Modifier) {
    val model = viewModel<AccountsViewModel> { AccountsViewModel(repository) }
    val state by model.state.collectAsStateWithLifecycle()
    val data = state.overview
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            state.loadFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.account_load_failed))
                TextButton(onClick = model::load) { Text(stringResource(R.string.retry_load)) }
            }
            data == null -> CircularProgressIndicator()
            data.rows.isEmpty() -> EmptyAccounts { model.edit(null) }
            else -> {
                val rows = data.rows.filter { it.account.archived == state.archived }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { Overview(data) }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !state.archived, onClick = { model.showArchived(false) },
                                label = { Text(stringResource(R.string.active_accounts)) },
                            )
                            FilterChip(
                                selected = state.archived, onClick = { model.showArchived(true) },
                                label = { Text(stringResource(R.string.archived_accounts)) },
                                modifier = Modifier.testTag("archived-filter"),
                            )
                        }
                    }
                    if (rows.isEmpty()) item {
                        Text(stringResource(if (state.archived) R.string.no_archived else R.string.no_active))
                    }
                    items(rows, key = { it.account.id }) { row ->
                        AccountCard(row, onArchive = { model.confirmArchive(row.account) }) {
                            if (row.account.archived) model.confirmArchive(row.account)
                            else model.edit(row.account)
                        }
                    }
                }
                ExtendedFloatingActionButton(
                    onClick = { model.edit(null) },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                    icon = { Icon(painterResource(R.drawable.ic_account_plus), null) },
                    text = { Text(stringResource(R.string.add_account)) },
                )
            }
        }
    }

    state.editor?.let {
        AccountEditor(it, state.issue, state.saving, model::change, model::dismiss, model::submit)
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
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.total_funds), style = MaterialTheme.typography.labelLarge)
            Text(summary.total.format(), style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("account-total"))
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = LocalContentColor.current.copy(alpha = .2f))
            SummaryLine(R.string.available_balance, summary.available)
            SummaryLine(R.string.savings, summary.savings)
            if (data.rows.any { it.account.archived }) SummaryLine(R.string.archived_accounts, summary.archived)
        }
    }
}

@Composable
private fun SummaryLine(label: Int, amount: Bdt) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(amount.format(), modifier = Modifier.weight(1.25f), textAlign = TextAlign.End,
            style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun AccountCard(row: AccountBalance, onArchive: () -> Unit, onAction: () -> Unit) {
    val account = row.account
    Card(
        onClick = onAction, modifier = Modifier.fillMaxWidth().testTag("account-" + account.id),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccountAvatar(iconFor(account.iconKey, account.type), account.colorArgb)
                Column(Modifier.weight(1f)) {
                    Text(account.name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(account.type.style().label), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(stringResource(if (account.archived) R.string.restore_account else R.string.edit_short),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Text(row.balance.format(), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium)
            if (row.balance < Bdt.ZERO) {
                Text(stringResource(R.string.negative_balance), color = MaterialTheme.colorScheme.error)
            }
            if (!account.archived) {
                TextButton(onClick = onArchive, modifier = Modifier.testTag("archive-" + account.id)) {
                    Text(stringResource(R.string.archive_account))
                }
            }
        }
    }
}
