package com.shawkikjoha.finora.ui

import com.shawkikjoha.finora.ui.components.ChoiceRows

import com.shawkikjoha.finora.ui.components.ChoiceLabel

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.data.local.entity.AccountEntity
import com.shawkikjoha.finora.lock.LocalLock
import com.shawkikjoha.finora.ui.components.DayPicker
import com.shawkikjoha.finora.ui.transactions.displayDate
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch

private enum class Range(val label: String) { ALL("All time"), MONTH("This month"), CUSTOM("Custom") }
private data class Request(val filter: CsvFilter, val count: Long)

internal class CsvExportModel : ViewModel() {
    private var request: Request? = null
    private var work: Job? = null
    var destination by mutableStateOf<Uri?>(null)
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    fun prepare(filter: CsvFilter, count: Long) {
        message = null
        request = Request(filter, count)
    }

    fun start(app: FinoraApplication, uri: Uri) {
        destination = null
        val selection = request
        request = null
        if (selection == null) {
            message = "Select your filters again before exporting."
            return
        }
        busy = true
        work = viewModelScope.launch {
            try {
                val rows = exportCsv(app.database, selection.filter, selection.count, app.cacheDir,
                    NewDocument(app.contentResolver, uri))
                message = if (rows == 0L) "Saved a CSV with just the header." else "Saved and verified ${rowLabel(rows)}."
            } catch (e: CancellationException) {
                message = "Export cancelled. Discard any incomplete new file."
                throw e
            } catch (_: ChangedCsvCount) {
                message = "The number of transactions changed. Check the count and export again."
            } catch (_: Exception) {
                message = "Could not verify the export. Check storage and choose a new file. Delete any incomplete copy."
            } finally {
                busy = false
            }
        }
    }

    fun cancel() { work?.cancel() }
}

private fun rowLabel(count: Long) = if (count == 1L) "1 transaction" else "$count transactions"
private fun AccountEntity.label() = if (isArchived) "$name (archived)" else name

@Composable
internal fun CsvExportScreen(app: FinoraApplication, close: () -> Unit) {
    val model = viewModel<CsvExportModel>()
    val lock = LocalLock.current
    val today = LocalDate.now()
    var range by rememberSaveable { mutableStateOf(Range.ALL) }
    var start by rememberSaveable { mutableStateOf(today.withDayOfMonth(1)) }
    var end by rememberSaveable { mutableStateOf(today) }
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var pickStart by remember { mutableStateOf<Boolean?>(null) }
    val db = app.database
    val accounts by remember(db) { db.accounts().observe(includeArchived = true) }.collectAsState(emptyList())
    val filter = when (range) {
        Range.ALL -> CsvFilter(account = account)
        Range.MONTH -> CsvFilter(today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth()), account)
        Range.CUSTOM -> if (start <= end) CsvFilter(start, end, account) else null
    }
    val count by produceState<Long?>(null, filter, db) {
        value = null
        if (filter != null) db.csvCount(filter).catch { value = -1L }.collect { value = it }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        if (it == null) model.message = "Export cancelled." else model.destination = it
    }
    LaunchedEffect(model.destination, lock?.allowed) {
        val destination = model.destination
        if (destination != null && lock?.permitOperation() != false) model.start(app, destination)
    }
    val leave = { if (!model.busy) { model.message = null; close() } }
    FeaturePage(back = leave, busy = model.busy) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Export CSV", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton(leave, enabled = !model.busy) { Text("Close") }
            }
            Text("Anyone with the file can read your transactions and notes. CSV is unencrypted and cannot restore Finora. Use Backup for a full encrypted copy.")
            if (model.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Writing and verifying transactions…")
                OutlinedButton(model::cancel) { Text("Cancel") }
            } else {
                Text("Date range", style = MaterialTheme.typography.titleMedium)
                ChoiceRows {
                    Range.entries.forEach { option ->
                        FilterChip(range == option, { range = option; model.message = null },
                            label = { ChoiceLabel(option.label) }, modifier = Modifier)
                    }
                }
                if (range == Range.CUSTOM) {
                    OutlinedButton({ pickStart = true }, Modifier.fillMaxWidth()) { Text("From  " + start.displayDate()) }
                    OutlinedButton({ pickStart = false }, Modifier.fillMaxWidth()) { Text("Through  " + end.displayDate()) }
                }
                Text("Account", style = MaterialTheme.typography.titleMedium)
                Box {
                    OutlinedButton({ menu = true }, Modifier.fillMaxWidth().testTag("csv-account")) {
                        Text(if (account == null) "All accounts" else accounts.find { it.id == account }?.label() ?: "Unavailable account")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("All accounts") }, onClick = {
                            menu = false; account = null; model.message = null
                        })
                        accounts.forEach { item ->
                            DropdownMenuItem(text = { Text(item.label()) }, onClick = {
                                menu = false; account = item.id; model.message = null
                            })
                        }
                    }
                }
                val rows = count
                Text(when {
                    filter == null -> "End date must be on or after the start date."
                    rows == null -> "Counting transactions…"
                    rows < 0 -> "Could not count transactions."
                    rows == 0L -> "No transactions. Only column headers will be saved."
                    else -> rowLabel(rows)
                }, Modifier.testTag("csv-count"), style = MaterialTheme.typography.titleMedium)
                Text("Includes incoming and outgoing transfers, each listed once.", style = MaterialTheme.typography.bodySmall)
                model.message?.let { Text(it, Modifier.testTag("csv-status")) }
                Button(onClick = {
                    if (filter != null && rows != null && lock?.permitOperation() != false) {
                        model.prepare(filter, rows)
                        try { picker.launch("Finora-transactions-$today.csv") }
                        catch (_: ActivityNotFoundException) { model.message = "No file picker is available." }
                    }
                }, enabled = filter != null && rows != null && rows >= 0 &&
                    (account == null || accounts.any { it.id == account }),
                    modifier = Modifier.fillMaxWidth().testTag("csv-save")) { Text("Choose where to save") }
            }
        }
    }
    pickStart?.let { first ->
        DayPicker(if (first) start else end, { pickStart = null }) {
            if (first) start = it else end = it
            model.message = null
            pickStart = null
        }
    }
}
