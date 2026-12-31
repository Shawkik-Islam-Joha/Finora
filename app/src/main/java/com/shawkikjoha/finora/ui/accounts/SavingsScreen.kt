package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.displayPoisha

import com.shawkikjoha.finora.backup.editPortable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.shawkikjoha.finora.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.FeaturePage
import androidx.datastore.preferences.core.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.*
import com.shawkikjoha.finora.ui.transactions.FinanceHost
import java.math.BigInteger
import java.time.Instant
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@Composable
internal fun SavingsScreen(transactions: TransactionRepository, close: () -> Unit, edit: (Account) -> Unit,
    wealthOverride: WealthRepository? = null) {
    val app = LocalContext.current.applicationContext as FinoraApplication
    val wealth = wealthOverride ?: app.wealth
    val store = app.savingsStore
    var failed by remember { mutableStateOf(false) }
    val settings by remember(store) { store.data.catch { failed = true } }.collectAsStateWithLifecycle(null)
    var form by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    fun open(name: String?, id: String? = null) {
        if (!busy) {
            selected = id
            form = name
            error = false
        }
    }
    fun save(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
                form = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally {
                busy = false
            }
        }
    }
    FeaturePage(close, busy = busy) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(stringResource(R.string.sv_savings), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(close) { Text(stringResource(R.string.sv_close)) }
                }
                FinanceHost(transactions, Modifier.fillMaxSize()) { data, state, model, snackbar ->
                    if (failed) {
                        Text(stringResource(R.string.sv_load_error))
                        return@FinanceHost
                    }
                    val p = settings
                    val reservations = data.reservations
                    val calendar = state.calendar
                    val month = YearMonth.from(calendar.today)
                    val result by produceState<SavingsReport?>(null, data, reservations, calendar) {
                        value = withContext(Dispatchers.Default) {
                            data.savingsReport(reservations, month, calendar.zone)
                        }
                    }
                    val report = result
                    if (report == null || p == null) {
                        CircularProgressIndicator()
                        return@FinanceHost
                    }
                    val names = remember(data.accounts) { data.accounts.rows.associate { it.account.id to it.account.name } }
                    val date = remember(calendar) {
                        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(calendar.zone)
                    }
                    val target = p[monthlyTarget]?.let(::Bdt)
                    LaunchedEffect(state.saved) { if (state.saved != null) model.acknowledged() }
                    Column(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("savings-list"),
                            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            item {
                                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(stringResource(R.string.sv_total_savings))
                                        Text(displayPoisha(report.total), Modifier.testTag("savings-total"),
                                            style = MaterialTheme.typography.headlineMedium)
                                        Figure(stringResource(R.string.sv_regular_savings), report.regular)
                                        Figure(stringResource(R.string.sv_locked_deposits), report.locked)
                                        Figure(stringResource(R.string.sv_reserved_within_savings), report.reserved)
                                        HorizontalDivider()
                                        Figure(stringResource(R.string.sv_free_to_withdraw), report.free, true)
                                    }
                                }
                            }
                            item {
                                OutlinedCard {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = MaterialTheme.typography.titleMedium)
                                        Figure(stringResource(R.string.sv_deposits), report.deposits)
                                        Figure(stringResource(R.string.sv_withdrawals), report.withdrawals)
                                        Figure(stringResource(R.string.sv_net_movement), report.net, true)
                                        Text(stringResource(R.string.sv_growth) + (report.growth?.let { stringResource(R.string.sv_growth_percent, it) } ?: stringResource(R.string.sv_no_positive_opening_balance)))
                                        target?.let {
                                            Figure(stringResource(R.string.sv_monthly_net_target), it.poisha.toBigInteger())
                                            if (it.poisha > 0) com.shawkikjoha.finora.ui.components.WealthProgress(
                                                stringResource(R.string.sv_monthly_net_target), report.net.toDouble() / it.poisha)
                                            val left = it.poisha.toBigInteger() - report.net
                                            if (left.signum() > 0) Figure(stringResource(R.string.sv_still_needed), left) else Text(stringResource(R.string.sv_target_reached))
                                        }
                                        TextButton({ open("target") }) { Text(if (target == null) stringResource(R.string.sv_set_monthly_target) else stringResource(R.string.sv_edit_monthly_target)) }
                                        Button({ open("project") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.sv_project_savings)) }
                                    }
                                }
                            }
                            item { Text(stringResource(R.string.sv_savings_accounts), style = MaterialTheme.typography.titleLarge) }
                            items(report.accounts, key = { "row-" + it.account.id }) { row ->
                                val id = row.account.id
                                SavingsCard(row, reservations.filter { it.accountId == id }, p.profile(id),
                                    data.accounts.rows.count { !it.account.archived } > 1,
                                    { from, to -> model.startTransfer(from, to) },
                                    { open("profile", id) }, { edit(row.account) }, { open("release", id) })
                            }
                            item { Text(stringResource(R.string.sv_savings_history), style = MaterialTheme.typography.titleLarge) }
                            if (report.history.isEmpty()) item { Text(stringResource(R.string.sv_no_movements_yet)) }
                            items(report.history, key = { "entry-" + it.entry.id }) { posted ->
                                val entry = posted.entry
                                val from = names[entry.accountId].orEmpty()
                                val to = entry.destinationAccountId?.let { names[it] }
                                Card(onClick = { model.open(posted) }) {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        val label = when (entry.kind) {
                                            TransactionKind.INCOME -> stringResource(R.string.sv_income_account, from)
                                            TransactionKind.EXPENSE -> stringResource(R.string.sv_expense_account, from)
                                            TransactionKind.METAL_BUY -> "Metal purchase · $from"
                                            TransactionKind.ASSET_BUY -> "Asset purchase · $from"
                                            TransactionKind.LOAN_OUT -> "Loan principal out · $from"
                                            TransactionKind.LOAN_IN -> "Loan principal in · $from"
                                            TransactionKind.METAL_SALE -> "Metal sale · $from"
                                            TransactionKind.ASSET_SALE -> "Asset sale · $from"
                                            TransactionKind.TRANSFER -> "$from → $to"
                                        }
                                        Figure(label, entry.amount.poisha.toBigInteger(), true)
                                        Text(date.format(Instant.ofEpochMilli(entry.occurredAtMillis)), style = MaterialTheme.typography.bodySmall)
                                        posted.description?.let { Text(it) }
                                    }
                                }
                            }
                        }
                        SnackbarHost(snackbar)
                    }
                    val id = selected.orEmpty()
                    form?.let { mode ->
                        key(mode, id) {
                            SavingsForm(mode, target, p.profile(id), data.accounts.summary.savings,
                                reservations.filter { it.accountId == id }, busy, error, { open(null) },
                                { amount -> save { store.editPortable { if (amount == null) it.remove(monthlyTarget) else it[monthlyTarget] = amount.poisha } } },
                                { profile -> save { store.editPortable { profile.save(it, id) } } },
                                { request -> save { wealth.allocate(request) } })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Figure(label: String, amount: BigInteger, bold: Boolean = false) {
    AmountLine(label, displayPoisha(amount), LocalContentColor.current, emphasized = bold)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavingsCard(
    row: AccountBalance, holds: List<Reservation>, profile: SavingsProfile, canMove: Boolean,
    transfer: (String?, String?) -> Unit, settings: () -> Unit, edit: () -> Unit, release: () -> Unit,
) {
    val account = row.account
    val locked = account.type == AccountType.DEPOSIT
    OutlinedCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AccountAvatar(iconFor(account.iconKey, account.type), account.colorArgb)
            Figure(account.name, row.balance.poisha.toBigInteger(), true)
            val details = listOfNotNull(profile.nickname, profile.institution,
                profile.lastFour.takeIf { it.isNotBlank() }?.let { "•••• $it" },
                profile.rate.takeIf { it.isNotBlank() }?.let { stringResource(R.string.sv_profile_rate, it) }).filter { it.isNotBlank() }
            if (details.isNotEmpty()) Text(details.joinToString(" · "))
            if (locked) Text(stringResource(R.string.sv_locked_deposit_excluded_from_free))
            else Figure(stringResource(R.string.sv_free_to_withdraw), row.withdrawable(holds))
            holds.forEach { Figure(it.name, it.amount.poisha.toBigInteger()) }
            if (holds.isNotEmpty()) TextButton(release) { Text(stringResource(R.string.sv_release_goal_funds)) }
            if (canMove) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ transfer(null, account.id) }, Modifier.testTag("deposit-" + account.id)) { Text(stringResource(R.string.sv_deposit)) }
                    if (!locked) OutlinedButton({ transfer(account.id, null) }) { Text(stringResource(R.string.sv_withdraw)) }
                }
            } else Text(stringResource(R.string.sv_need_account))
            FlowRow {
                TextButton(settings) { Text(stringResource(R.string.sv_savings_details)) }
                TextButton(edit) { Text(stringResource(R.string.sv_edit_account)) }
            }
        }
    }
}
