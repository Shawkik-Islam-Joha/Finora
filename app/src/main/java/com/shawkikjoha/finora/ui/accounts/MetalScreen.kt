package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.displayFormats
import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.FeaturePage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.data.repository.RoomMetalRepository
import com.shawkikjoha.finora.domain.*
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch

internal fun MetalRate.date() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
internal fun MetalScreen(repo: RoomMetalRepository, transactions: TransactionRepository, close: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    val records by remember(repo) { repo.observe().catch { failed = true } }.collectAsStateWithLifecycle(null)
    val ledger by remember(transactions) { transactions.observeOverview().catch { failed = true } }.collectAsStateWithLifecycle(null)
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val back = { if (selected == null) close() else selected = null }
    fun open(action: String?) {
        if (!busy) { mode = action; error = null; message = null }
    }
    FeaturePage(back, leave = close, busy = busy) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.metals_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton({ back() }) { Text(stringResource(if (selected == null) R.string.sv_close else R.string.goal_back)) }
                }
                val all = records
                val data = ledger
                if (failed) Text("Couldn’t load holdings. Close and reopen to retry.")
                else if (all == null || data == null) CircularProgressIndicator()
                else {
                    val current = selected?.let { id -> all.find { it.id == id } }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    key(current?.id) {
                        WealthList(R.string.wealth_metal_new,
                            "new-metal", current == null, { open("Add holding") }) {
                            if (current == null) {
                                if (all.isEmpty()) item { Text("Record jewelry, bars or coins. Opening holdings and gifts leave cash unchanged.") }
                                items(all, key = { it.id }) { row ->
                                    Card(onClick = { selected = row.id; message = null }) { MetalHeader(row) }
                                }
                            } else {
                                item { Card { MetalHeader(current) } }
                                item { MetalActions(current, ::open) }
                                item { Text("History", style = MaterialTheme.typography.titleMedium) }
                                items(current.steps.asReversed(), key = { it.id }) { step ->
                                    val account = data.accounts.rows.find { it.account.id == step.account }?.account
                                    Text("${step.day} · ${step.action.name.lowercase()} · ${step.grams.plain()} g")
                                    if (account != null) Text("${account.name} · ${step.cash.displayAmount()}")
                                    current.gains[step.id]?.let { Text("Realized change  ${it.displayAmount()} · fees ${step.fees.displayAmount()}") }
                                }
                                if (current.rates.isNotEmpty()) item { Text("Price history", style = MaterialTheme.typography.titleMedium) }
                                items(current.rates) { Text("${it.date().format(displayFormats.date)} · ${it.price.displayAmount()} / ${it.unit.label} · ${it.deduction.plain()}% off") }
                            }
                        }
                    }
                    mode?.let { action ->
                        if (current != null || action == "Add holding") key(action, selected) {
                            val original = remember { current }
                            MetalForm(action, original, data, repo, busy, error, { open(null) }) { operation ->
                                if (!busy) {
                                    busy = true
                                    scope.launch {
                                        try {
                                            operation()
                                            mode = null
                                            if (action == "Reverse" && original?.steps?.size == 1) selected = null
                                            message = "Changes saved"
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: LedgerViolation) {
                                            error = "Check the account and available funds · ${e.reason.name.lowercase().replace('_', ' ')}"
                                        } catch (_: ArithmeticException) {
                                            error = "The resulting amount is too large. Reduce the price or weight."
                                        } catch (_: Exception) {
                                            error = "Couldn’t save. Check the values or reopen the holding to refresh."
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
private fun MetalHeader(row: MetalRecord) {
    val grams = row.position.units
    val rate = row.rate
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(row.lot.name, style = MaterialTheme.typography.titleMedium)
        Text("${row.lot.form} · ${row.lot.metal} · ${row.lot.karats.plain()}K")
        Text("${grams.plain()} g remaining · basis ${row.position.basis.displayAmount()}")
        if (grams.signum() == 0) Text("Closed")
        else if (rate == null) Text("No matching price", color = MaterialTheme.colorScheme.error)
        else {
            val stale = rate.date() < LocalDate.now().minusDays(30)
            Text("Price from ${rate.date().format(displayFormats.date)}" + if (stale) " · stale" else "",
                color = if (stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            val gross = runCatching { rate.value(grams) }.getOrNull()
            if (gross == null) Text("Value exceeds supported amount")
            else {
                Text("Market value  ${gross.displayAmount()}", style = MaterialTheme.typography.titleMedium)
                val resale = rate.value(grams, true)
                if (rate.deduction.signum() > 0) Text("Resale  ${resale.displayAmount()} after ${rate.deduction.plain()}%")
                Text("Unrealized change  ${(resale - row.position.basis).displayAmount()}")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetalActions(row: MetalRecord, open: (String) -> Unit) {
    val lot = row.lot
    Text("Original gross ${lot.gross.plain()} · stones ${lot.stones.plain()} ${lot.unit.label} · net ${lot.net.plain()} g")
    Text("Cost ${lot.cost.displayAmount()} · making ${lot.making.displayAmount()} · other ${lot.extra.displayAmount()}")
    if (lot.notes.isNotBlank()) Text(lot.notes)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (row.position.units.signum() > 0) {
            Button({ open("Price") }) { Text("Set price") }
            FilledTonalButton({ open("Disposal") }) { Text("Sell or record loss") }
        }
        TextButton({ open("Edit") }) { Text("Edit details") }
        TextButton({ open("Reverse") }) { Text(if (row.steps.size == 1) "Remove holding" else "Reverse last entry") }
        if (row.rate != null) TextButton({ open("Remove price") }) { Text("Remove latest price") }
    }
}
