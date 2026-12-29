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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.AccountBalance
import com.shawkikjoha.finora.domain.AccountOverview
import com.shawkikjoha.finora.domain.AccountRepository
import com.shawkikjoha.finora.domain.AccountType
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.ui.components.*
import com.shawkikjoha.finora.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountsRoute(repository: AccountRepository, modifier: Modifier = Modifier) {
    val model = viewModel<AccountsViewModel> { AccountsViewModel(repository) }
    val state by model.state.collectAsStateWithLifecycle()
    val data = state.overview
    val snackbar = rememberSaveFeedback(model.feedback)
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
                ActionList(R.string.add_account, "add-account", true, { model.edit(null) }, snackbar) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item { Overview(data) }
                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            EmptyPanel(R.drawable.ic_account_wallet,
                                if (state.archived) R.string.no_archived else R.string.no_active)
                        }
                        items(rows, key = { it.account.id }) { row ->
                            AccountCard(row, { model.confirmArchive(row.account) }, { model.edit(row.account) })
                        }
                    }
                }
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
private fun AccountCard(row: AccountBalance, changeStatus: () -> Unit, edit: () -> Unit) {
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
    // Until account details arrive, archived cards open the menu, never a restore dialog.
    Card(
        onClick = { if (account.archived) expanded = true else edit() },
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
