package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.currencyStyle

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
import com.shawkikjoha.finora.data.repository.RoomInvestmentRepository
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.InvestmentAction.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch

internal enum class AssetMode(val title: String) {
    NEW("Add asset"), ADD("Add units"), VALUE("Update value"), SELL("Dispose units"),
    PAYOUT("Record dividend"), EDIT("Edit details"), REVERSE("Reverse last entry")
}

@Composable
internal fun InvestmentScreen(repo: RoomInvestmentRepository, transactions: TransactionRepository, close: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    val holdings by remember(repo) { repo.observe().catch { failed = true } }.collectAsStateWithLifecycle(null)
    val ledger by remember(transactions) { transactions.observeOverview().catch { failed = true } }.collectAsStateWithLifecycle(null)
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf<AssetMode?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val back = { if (selected == null) close() else { selected = null; saved = false } }
    fun open(next: AssetMode?) {
        if (!busy) { error = null; saved = false; mode = next }
    }
    FeaturePage(back, leave = close, busy = busy) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.assets_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(back) { Text(stringResource(if (selected == null) R.string.sv_close else R.string.goal_back)) }
                }
                val all = holdings
                val data = ledger
                if (failed) Text("Couldn’t load assets. Close and reopen to retry.")
                else if (all == null || data == null) CircularProgressIndicator()
                else {
                    val row = selected?.let { id -> all.find { it.id == id } }
                    if (saved) Text("Changes saved", color = MaterialTheme.colorScheme.primary)
                    key(row?.id) {
                        WealthList(R.string.wealth_asset_new,
                            "new-asset", row == null, { open(AssetMode.NEW) }) {
                            if (row == null) {
                                if (all.isEmpty()) item {
                                    Text("Track property, equipment and investments. Choose Opening for assets you already own.")
                                }
                                items(all, key = { it.id }) { asset ->
                                    Card(onClick = { selected = asset.id; saved = false }) { AssetHeader(asset) }
                                }
                            } else {
                                item { Card { AssetHeader(row, true) } }
                                item { AssetActions(row, ::open) }
                                item { Text("History", style = MaterialTheme.typography.titleMedium) }
                                items(row.entries.asReversed(), key = { it.id }) { entry ->
                                    val account = data.accounts.rows.find { it.account.id == entry.account }?.account?.name
                                    InvestmentHistory(row, entry, account)
                                }
                            }
                        }
                    }
                    mode?.let { action ->
                        if (row != null || action == AssetMode.NEW) key(action, selected) {
                            val original = remember { row }
                            InvestmentForm(action, original, data, repo, busy, error, { open(null) }) { operation ->
                                if (!busy) {
                                    busy = true
                                    scope.launch {
                                        try {
                                            operation()
                                            if (action == AssetMode.REVERSE && original?.entries?.size == 1) selected = null
                                            mode = null
                                            saved = true
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: LedgerViolation) {
                                            error = "Check the account · " + e.reason.name.lowercase().replace('_', ' ')
                                        } catch (_: ArithmeticException) {
                                            error = "The resulting balance or value is too large."
                                        } catch (_: Exception) {
                                            error = "Couldn’t save. Check the values or reopen the asset to refresh."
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
private fun AssetHeader(row: Investment, details: Boolean = false) {
    val info = row.info
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(info.name, style = MaterialTheme.typography.titleMedium)
        Text("${info.type.label} · ${row.position.units.plain()} ${info.unit} · ${info.ownership.plain()}% owned")
        if (row.position.units.signum() == 0) Text("Closed")
        else if (row.value == null) Text("No valuation yet", color = MaterialTheme.colorScheme.error)
        else {
            Text("Your value  ${row.value.displayAmount()}", style = MaterialTheme.typography.titleMedium)
            row.quote?.entry?.let { Text("${it.action.label} · ${it.day}", style = MaterialTheme.typography.bodySmall) }
        }
        if (details) {
            HorizontalDivider()
            Text("Remaining cost  ${row.position.basis.displayAmount()}")
            row.average?.let { Text("Average cost  ${currencyStyle.prefix}${it.plain()} / ${info.unit}") }
            Text("Realized gain or loss  ${row.realized.displayAmount()}")
            Text("Unrealized change  ${row.unrealized?.displayAmount() ?: "Unavailable"}")
            Text("Dividends received  ${row.dividends.displayAmount()}")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetActions(row: Investment, open: (AssetMode) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (row.position.units.signum() > 0) {
            Button({ open(AssetMode.VALUE) }) { Text("Update value") }
            for (mode in listOf(AssetMode.ADD, AssetMode.SELL, AssetMode.PAYOUT)) {
                OutlinedButton({ open(mode) }) { Text(mode.title) }
            }
        }
        TextButton({ open(AssetMode.EDIT) }) { Text("Edit details") }
        TextButton({ open(AssetMode.REVERSE) }) {
            Text(if (row.entries.size == 1) "Remove asset" else "Reverse last entry")
        }
    }
}

@Composable
private fun InvestmentHistory(row: Investment, entry: InvestmentEntry, account: String?) {
    Column(Modifier.fillMaxWidth().testTag("asset-entry-" + entry.id), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${entry.day} · ${entry.action.label}", style = MaterialTheme.typography.titleSmall)
        if (entry.action.valuation) {
            Text(entry.amount.displayAmount() + when {
                entry.action == UNIT -> " / ${row.info.unit}"
                entry.action.depreciates -> " · ${entry.rate.plain()}% annually"
                else -> " total"
            })
        } else if (entry.action != DIVIDEND) {
            Text("${entry.quantity.plain()} ${row.info.unit} · ${entry.amount.displayAmount()} · fees ${entry.fees.displayAmount()}")
        }
        if (account != null) Text("$account · ${entry.cash.displayAmount()}")
        row.disposals[entry.id]?.let { Text("Cost removed ${it.costBasis.displayAmount()} · realized ${it.realizedGain.displayAmount()}") }
        if (entry.notes.isNotBlank()) Text(entry.notes)
        HorizontalDivider()
    }
}
