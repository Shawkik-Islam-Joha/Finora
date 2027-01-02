package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.displayFormats
import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.FeaturePage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.AmountLine
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DepositScreen(repo: DepositRepository, transactions: TransactionRepository, initialId: String? = null, close: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(initialId) }
    var mode by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val back = { if (selected == null) close() else selected = null }
    fun open(value: String?) {
        if (!busy) { error = false; mode = value }
    }
    FeaturePage(back, leave = close, busy = busy) {
        val overview by remember(repo) {
            repo.observeOverview().catch { failed = true }
        }.collectAsStateWithLifecycle(null)
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.deposits_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton({ back() }) { Text(stringResource(if (selected == null) R.string.sv_close else R.string.goal_back)) }
                }
                val all = overview?.records
                val list = overview?.accounts
                if (failed) Text("Couldn’t load deposits. Close and reopen to retry.")
                else if (all == null || list == null) CircularProgressIndicator()
                else {
                    val record = all.find { it.terms.id == selected }
                    val rows = list.filterNot { it.archived }
                    val names = list.associate { it.id to it.name }
                    val occupied = remember(all) { all.filterNot { it.closed }.mapTo(hashSetOf()) { it.terms.account } }
                    val free = rows.filter { it.type == AccountType.DEPOSIT && it.id !in occupied }
                    if (record == null) {
                        val ready = free.isNotEmpty() && rows.any { it.type != AccountType.DEPOSIT }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                            item {
                                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button({ open("DPS") }, Modifier.testTag("new-dps").weight(1f).fillMaxHeight(), enabled = ready) { Text("New DPS") }
                                    Button({ open("FDR") }, Modifier.weight(1f).fillMaxHeight(), enabled = ready) { Text("New FDR") }
                                }
                                if (!ready) Text("Add an unused Deposit account and a separate payment account in Accounts.",
                                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                            if (all.isEmpty()) item { Text("Track monthly installments or a fixed deposit. Only recorded payments change your balances.") }
                            items(all, key = { it.terms.id }) { row ->
                                Card(onClick = { selected = row.terms.id }) { DepositHeader(row, names) }
                            }
                        }
                    } else key(record.terms.id) {
                        DepositDetails(record, names, all, { selected = it }, ::open)
                    }
                    mode?.let { action ->
                        key(action, selected) {
                            // Only an open form needs balances and candidate transfer links.
                            val ledger by remember(transactions) {
                                transactions.observeOverview().catch { failed = true }
                            }.collectAsStateWithLifecycle(null)
                            val data = ledger
                            if (data == null) {
                                CircularProgressIndicator()
                            } else {
                                val available = data.accounts.rows.filter {
                                    !it.account.archived && it.account.type == AccountType.DEPOSIT && it.account.id !in occupied
                                }
                                DepositForm(action, record, data, available, repo, busy, error, { open(null) }) { operation ->
                                    if (!busy) {
                                        busy = true
                                        scope.launch {
                                            try {
                                                operation()
                                                mode = null
                                                if (action == "Renew") selected = null
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (_: Exception) { error = true }
                                            finally { busy = false }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DepositHeader(record: DepositRecord, names: Map<String, String>) {
    val t = record.terms
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text((if (t.dps) "DPS" else "FDR") + " · " + t.bank, style = MaterialTheme.typography.titleLarge)
        Text(names[t.account].orEmpty() + " · " + if (record.closed) "Closed" else "Matures " + t.maturity.format(displayFormats.date))
        AmountLine("Principal held", record.outstanding.displayAmount(), LocalContentColor.current, emphasized = true)
        if (t.dps) {
            com.shawkikjoha.finora.ui.components.WealthProgress(t.bank, record.paid.poisha.toDouble() / t.total.poisha)
            AmountLine("Paid", record.paid.displayAmount(), LocalContentColor.current)
            if (!record.closed) AmountLine("Remaining", (t.total - record.paid).displayAmount(), LocalContentColor.current)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DepositDetails(record: DepositRecord, names: Map<String, String>, all: List<DepositRecord>,
    navigate: (String) -> Unit, open: (String) -> Unit) {
    val t = record.terms
    val today = LocalDate.now()
    val estimate by produceState<String?>(null, t) {
        value = withContext(Dispatchers.Default) {
            try { t.estimatedProceeds().displayAmount() } catch (_: ArithmeticException) { "Outside supported range" }
        }
    }
    LazyColumn(Modifier.testTag("deposit-details"), verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp)) {
        item { Card { DepositHeader(record, names) } }
        if (!record.closed) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (record.paid < t.total) Button({ open("Payment") }) { Text(if (t.dps) "Pay installments" else "Fund receipt") }
                if (record.outstanding > Bdt.ZERO) {
                    FilledTonalButton({ open("Interest") }) { Text("Record interest") }
                    FilledTonalButton({ open("Settlement") }) { Text("Partial settlement") }
                    FilledTonalButton({ open("Renew") }) { Text("Renew") }
                }
                OutlinedButton({ open("Close") }) { Text(if (today < t.maturity) "Close early" else "Settle and close") }
            }
        }
        item {
            OutlinedCard {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Contract", style = MaterialTheme.typography.titleMedium)
                    Text(t.start.format(displayFormats.date) + " → " + t.maturity.format(displayFormats.date))
                    Text("Payment account · " + names[t.payment].orEmpty())
                    if (t.dps) Text(t.principal.displayAmount() + " × " + t.months + " · Due day " + t.dueDay)
                    else Text("Original principal · " + t.principal.displayAmount())
                    Text(t.rate + "% per year · " + if (t.compounds == 0) "Simple" else "Compound every " + t.compounds + " months")
                    Text(if (t.frequency == 0) "Payout at maturity" else "Payout every " + t.frequency + " months")
                    Text(if (t.renew) "Renewal preferred" else "Review at maturity")
                    t.quote?.let { AmountLine("Gross quote", it.displayAmount(), LocalContentColor.current) }
                    AmountLine("Tax and fees", displayPoisha(t.tax.poisha.toBigInteger() + t.fees.poisha.toBigInteger()), LocalContentColor.current)
                    AmountLine("Adjustment", t.adjustment.displayAmount(), LocalContentColor.current)
                    AmountLine("Estimated net proceeds", estimate ?: "…", LocalContentColor.current, emphasized = true)
                    Text("Original full-term estimate, including all scheduled payments. Actual payouts and early settlement can differ.",
                        style = MaterialTheme.typography.bodySmall)
                    AmountLine("Interest received", displayPoisha(record.interest), LocalContentColor.current)
                    if (t.notes.isNotBlank()) Text(t.notes)
                    t.previous?.let { TextButton({ navigate(it) }) { Text("Previous contract") } }
                    all.find { it.terms.previous == t.id }?.let { next ->
                        TextButton({ navigate(next.terms.id) }) { Text("Renewed contract") }
                    }
                }
            }
        }
        item { Text("Payment history", style = MaterialTheme.typography.titleMedium) }
        if (record.history.isEmpty()) item { Text("No payments recorded") }
        items(record.history, key = { "event-" + it.id }) { e ->
            Column {
                AmountLine(e.operation.label(), e.amount.displayAmount(), LocalContentColor.current)
                Text(e.date.format(displayFormats.date) + if (e.fee > Bdt.ZERO) " · Charges " + e.fee.displayAmount() else "")
                if (e.reversed) Text("Reversed")
                else if (!record.closed && e.operation !in listOf(DepositOperation.ROLLOVER, DepositOperation.RENEW, DepositOperation.CLOSE)) {
                    TextButton({ open("Reverse-" + e.id) }) { Text("Reverse entry") }
                }
            }
        }
        if (t.dps) {
            item { Text("Installment calendar", style = MaterialTheme.typography.titleMedium) }
            items(record.schedule, key = { it.id }) { due ->
                val status = if (record.closed && due.paid < due.amount) "Closed" else due.status(today).name.lowercase().replaceFirstChar { it.uppercase() }
                AmountLine(due.due.toString() + " · " + status, due.paid.displayAmount() + " / " + due.amount.displayAmount(), LocalContentColor.current)
            }
        }
    }
}

internal fun DepositOperation.label() = when (this) {
    DepositOperation.PAY -> "Transfer"
    DepositOperation.LINK -> "Linked transfer"
    DepositOperation.IMPORT -> "Opening balance"
    DepositOperation.SETTLE -> "Settlement"
    DepositOperation.INTEREST -> "Interest"
    DepositOperation.CLOSE -> "Closure"
    DepositOperation.RENEW -> "Renewed"
    DepositOperation.ROLLOVER -> "Carried forward"
}
