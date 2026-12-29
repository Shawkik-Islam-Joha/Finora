package com.shawkikjoha.finora.ui.accounts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    val holds by remember(wealth) { wealth.reservations().catch { failed = true } }.collectAsStateWithLifecycle(null)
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
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Savings", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(close) { Text("Close") }
                }
                FinanceHost(transactions, Modifier.fillMaxSize()) { data, state, model, snackbar ->
                    if (failed) {
                        Text("Couldn’t load savings. Close and reopen to retry.")
                        return@FinanceHost
                    }
                    val p = settings
                    val reservations = holds
                    val calendar = state.calendar
                    val month = YearMonth.from(calendar.today)
                    val result by produceState<SavingsReport?>(null, data, reservations, calendar) {
                        if (reservations != null) value = withContext(Dispatchers.Default) {
                            data.savingsReport(reservations, month, calendar.zone)
                        }
                    }
                    val report = result
                    if (report == null || p == null || reservations == null) {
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
                                        Text("Total savings")
                                        Text(Bdt.formatPoisha(report.total), Modifier.testTag("savings-total"),
                                            style = MaterialTheme.typography.headlineMedium)
                                        Figure("Regular savings", report.regular)
                                        Figure("Locked deposits", report.locked)
                                        Figure("Reserved within savings", report.reserved)
                                        HorizontalDivider()
                                        Figure("Free to withdraw", report.free, true)
                                    }
                                }
                            }
                            item {
                                OutlinedCard {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = MaterialTheme.typography.titleMedium)
                                        Figure("Deposits", report.deposits)
                                        Figure("Withdrawals", report.withdrawals)
                                        Figure("Net movement", report.net, true)
                                        Text("Growth · " + (report.growth?.let { "$it% of opening savings" } ?: "No positive opening balance"))
                                        target?.let {
                                            Figure("Monthly net target", it.poisha.toBigInteger())
                                            val left = it.poisha.toBigInteger() - report.net
                                            if (left.signum() > 0) Figure("Still needed", left) else Text("Target reached")
                                        }
                                        TextButton({ open("target") }) { Text(if (target == null) "Set monthly target" else "Edit monthly target") }
                                        Button({ open("project") }, Modifier.fillMaxWidth()) { Text("Project savings") }
                                    }
                                }
                            }
                            item { Text("Savings accounts", style = MaterialTheme.typography.titleLarge) }
                            items(report.accounts, key = { "row-" + it.account.id }) { row ->
                                val id = row.account.id
                                SavingsCard(row, reservations.filter { it.accountId == id }, p.profile(id),
                                    data.accounts.rows.count { !it.account.archived } > 1,
                                    { from, to -> model.startTransfer(from, to) },
                                    { open("profile", id) }, { edit(row.account) }, { open("release", id) })
                            }
                            item { Text("Savings history", style = MaterialTheme.typography.titleLarge) }
                            if (report.history.isEmpty()) item { Text("No movements yet") }
                            items(report.history, key = { "entry-" + it.entry.id }) { posted ->
                                val entry = posted.entry
                                val from = names[entry.accountId].orEmpty()
                                val to = entry.destinationAccountId?.let { names[it] }
                                Card(onClick = { model.open(posted) }) {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        val label = when (entry.kind) {
                                            TransactionKind.INCOME -> "Income · $from"
                                            TransactionKind.EXPENSE -> "Expense · $from"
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
                                { amount -> save { store.edit { if (amount == null) it.remove(monthlyTarget) else it[monthlyTarget] = amount.poisha } } },
                                { profile -> save { store.edit { profile.save(it, id) } } },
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
    AmountLine(label, Bdt.formatPoisha(amount), LocalContentColor.current, emphasized = bold)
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
                profile.rate.takeIf { it.isNotBlank() }?.let { "$it% per year" }).filter { it.isNotBlank() }
            if (details.isNotEmpty()) Text(details.joinToString(" · "))
            if (locked) Text("Locked deposit · excluded from free savings")
            else Figure("Free to withdraw", row.withdrawable(holds))
            holds.forEach { Figure(it.name, it.amount.poisha.toBigInteger()) }
            if (holds.isNotEmpty()) TextButton(release) { Text("Release goal funds") }
            if (canMove) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ transfer(null, account.id) }, Modifier.testTag("deposit-" + account.id)) { Text("Deposit") }
                    if (!locked) OutlinedButton({ transfer(account.id, null) }) { Text("Withdraw") }
                }
            } else Text("Add another account to move money.")
            FlowRow {
                TextButton(settings) { Text("Savings details") }
                TextButton(edit) { Text("Edit account") }
            }
        }
    }
}
