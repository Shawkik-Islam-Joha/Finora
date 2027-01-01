package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.displayFormats
import com.shawkikjoha.finora.ui.components.ChoiceLabel

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import com.shawkikjoha.finora.data.repository.RoomDebtRepository
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.LoanDirection.*
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch

internal enum class DebtMode(val label: String) {
    NEW("New record"), PAY("Record payment"), NEXT("Pay installment"), SETTLE("Settle early"),
    EDIT("Edit last payment"), WRITE_OFF("Write off"), NOTES("Edit notes"), REVERSE("Reverse last entry"), ARCHIVE("Archive"), RESTORE("Restore")
}

internal val LoanDirection.title get() = if (this == LENT) "Owed to me" else "I owe"

private fun List<Debt>.gross(direction: LoanDirection) = displayPoisha(
    filter { it.terms.direction == direction }.sumOf { it.remaining.poisha.toBigInteger() })

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DebtScreen(repo: RoomDebtRepository, transactions: TransactionRepository, initialId: String? = null, close: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(initialId) }
    var direction by rememberSaveable { mutableStateOf(LENT) }
    var archived by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf<DebtMode?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val back = { if (selected == null) close() else { selected = null; saved = false } }
    fun open(next: DebtMode?) {
        if (!busy) { mode = next; saved = false; error = null }
    }
    FeaturePage(back, leave = close, busy = busy) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.debts_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(back) { Text(if (selected == null) "Close" else "Back") }
                }
                val all = remember(repo) { repo.observe().catch { failed = true } }
                    .collectAsStateWithLifecycle(null).value
                // The debt list uses only loan records. Load account balances on demand.
                val needsLedger = selected != null || mode != null
                val data = if (all != null && needsLedger) {
                    remember(transactions) { transactions.observeOverview().catch { failed = true } }
                        .collectAsStateWithLifecycle(null).value
                } else null
                if (failed) Text("Couldn’t load debts. Close and reopen to retry.")
                else if (all == null || (needsLedger && data == null)) CircularProgressIndicator()
                else {
                    val row = all.find { it.terms.id == selected }
                    if (saved) Text("Changes saved", color = MaterialTheme.colorScheme.primary)
                    key(selected, direction, archived) {
                        val groups = remember(all) { all.groupBy { it.terms.party.trim().lowercase() }.toSortedMap() }
                        WealthList(if (direction == LENT) R.string.wealth_lend_new else R.string.wealth_borrow_new,
                            "new-debt", row == null && !archived, { open(DebtMode.NEW) },
                            modifier = Modifier.testTag("debt-list")) {
                            if (row == null) {
                                item {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        for (side in LoanDirection.entries) {
                                            FilterChip(direction == side, { direction = side; saved = false },
                                                { ChoiceLabel(side.title + " · " + all.gross(side)) }, Modifier.weight(1f).testTag(side.name))
                                        }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton({ archived = !archived; saved = false }) {
                                            Text(if (archived) "Show active" else "View archive")
                                        }
                                    }
                                }
                                if (all.none { it.archived == archived && it.terms.direction == direction }) item {
                                    Text(if (archived) "No archived records here." else "No records here yet. Add a new loan or an existing balance.")
                                }
                                groups.values.forEach { group ->
                                    val visible = group.filter { it.terms.direction == direction && it.archived == archived }
                                    if (visible.isNotEmpty()) {
                                        item {
                                            Text(group.first().terms.party, style = MaterialTheme.typography.titleMedium)
                                            Text("Owed to me ${group.gross(LENT)} · I owe ${group.gross(BORROWED)}",
                                                style = MaterialTheme.typography.bodySmall)
                                        }
                                        items(visible, key = { it.terms.id }) { loan ->
                                            Card(onClick = { selected = loan.terms.id; saved = false },
                                                modifier = Modifier.testTag("debt-" + loan.terms.id)) { DebtHeader(loan) }
                                        }
                                    }
                                }
                            } else {
                                val accounts = requireNotNull(data).accounts.rows
                                val t = row.terms
                                item { Card { DebtHeader(row, true) } }
                                item { DebtActions(row, ::open) }
                                item { Text("Actual history", style = MaterialTheme.typography.titleMedium) }
                                items(row.history.asReversed(), key = { it.id }) { p ->
                                    Text("${p.day.format(displayFormats.date)} · " + when {
                                        p.writeOff -> "Write-off"
                                        t.direction == LENT -> "Collection"
                                        else -> "Repayment"
                                    }, style = MaterialTheme.typography.titleSmall)
                                    Text("Principal ${p.principal.displayAmount()} · interest ${p.interest.displayAmount()} · fee ${p.fee.displayAmount()}")
                                    accounts.find { it.account.id == p.account }?.let {
                                        Text("${it.account.name} · ${p.cash(t.direction).displayAmount()}")
                                    }
                                    if (p.note.isNotBlank()) Text(p.note)
                                    HorizontalDivider()
                                }
                                item {
                                    Text("${t.issue} · " + if (t.funded) "Funds moved ${t.cash.displayAmount()}" else "Existing balance · no cash posted")
                                    accounts.find { it.account.id == t.account }?.let { Text("Linked account · ${it.account.name}") }
                                }
                                if (t.schedule.isNotEmpty()) {
                                    item { Text("Projected schedule · no automatic payments", style = MaterialTheme.typography.titleMedium) }
                                    items(row.dues) { d ->
                                        Text("#${d.number} · ${d.due.date.format(displayFormats.date)} · ${d.status(LocalDate.now())}",
                                            color = if (d.left > Bdt.ZERO && d.due.date < LocalDate.now()) MaterialTheme.colorScheme.error
                                                else MaterialTheme.colorScheme.onSurface)
                                        Text("Principal ${d.due.principal.displayAmount()} · interest ${d.due.interest.displayAmount()} · fee ${d.due.fee.displayAmount()}")
                                        if (d.left > Bdt.ZERO) Text("Remaining estimate ${d.total.displayAmount()}")
                                        HorizontalDivider()
                                    }
                                }
                            }
                        }
                    }
                    mode?.let { action ->
                        if (row != null || action == DebtMode.NEW) key(action, selected) {
                            val original = remember { row }
                            DebtForm(action, direction, original, requireNotNull(data), repo, busy, error, { open(null) }) { operation ->
                                if (!busy) {
                                    busy = true
                                    scope.launch {
                                        try {
                                            operation()
                                            if (action == DebtMode.ARCHIVE || action == DebtMode.RESTORE ||
                                                action == DebtMode.REVERSE && original?.history?.isEmpty() == true) selected = null
                                            mode = null
                                            saved = true
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: LedgerViolation) {
                                            error = "Couldn’t save · " + e.reason.name.lowercase().replace('_', ' ')
                                        } catch (_: ArithmeticException) {
                                            error = "The resulting balance is too large."
                                        } catch (_: Exception) {
                                            error = "Couldn’t save. Check the details or reopen the record to refresh."
                                        } finally { busy = false }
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
private fun DebtHeader(row: Debt, details: Boolean = false) {
    val t = row.terms
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (details) Text(t.party + " · " + t.direction.title, style = MaterialTheme.typography.titleMedium)
        Text("${t.method.label} · ${t.issue}")
        Text(if (row.remaining == Bdt.ZERO) "Settled" else "Outstanding ${row.remaining.displayAmount()}",
            style = MaterialTheme.typography.titleMedium)
        if (details) {
            Text("Original ${t.original.displayAmount()} · opening ${t.opening.displayAmount()}")
            if (t.schedule.isNotEmpty()) Text("${t.schedule.size} installments · ${t.frequency.label} · ${t.rate.plain()}% annually")
            if (t.notes.isNotBlank()) Text(t.notes)
        }
        if (row.remaining > Bdt.ZERO) {
            val pending = row.dues.filter { it.left > Bdt.ZERO }
            val today = LocalDate.now()
            val due = row.next?.due?.date ?: t.due
            Text(if (due == null) "No due date" else "Next due ${due.format(displayFormats.date)} · ${(row.next?.total ?: row.remaining).displayAmount()}")
            if (due != null && due < today) {
                val overdue = if (pending.isEmpty()) row.remaining.displayAmount() else displayPoisha(
                    pending.filter { it.due.date < today }.sumOf { it.total.poisha.toBigInteger() })
                Text("Overdue $overdue", color = MaterialTheme.colorScheme.error)
            }
            if (details && pending.isNotEmpty()) Text("Upcoming " + displayPoisha(
                pending.filter { it.due.date > today }.sumOf { it.total.poisha.toBigInteger() }))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DebtActions(row: Debt, open: (DebtMode) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (row.archived) Button({ open(DebtMode.RESTORE) }) { Text("Restore") }
        else {
            if (row.remaining > Bdt.ZERO) {
                Button({ open(DebtMode.PAY) }) { Text(if (row.terms.direction == LENT) "Collect" else "Repay") }
                if (row.next != null) OutlinedButton({ open(DebtMode.NEXT) }) {
                    Text(if (row.terms.direction == LENT) "Collect installment" else "Pay installment")
                }
                OutlinedButton({ open(DebtMode.SETTLE) }) { Text("Settle early") }
                TextButton({ open(DebtMode.WRITE_OFF) }) { Text("Write off") }
            } else Button({ open(DebtMode.ARCHIVE) }) { Text("Archive") }
            TextButton({ open(DebtMode.NOTES) }) { Text("Edit notes") }
            val last = row.history.lastOrNull()
            if (last?.account != null) {
                TextButton({ open(DebtMode.EDIT) }) { Text(DebtMode.EDIT.label) }
            }
            if (last?.writeOff == true || last?.account != null || last == null && row.managed) {
                TextButton({ open(DebtMode.REVERSE) }) { Text(if (last == null) "Remove record" else "Reverse last entry") }
            }
        }
    }
}
