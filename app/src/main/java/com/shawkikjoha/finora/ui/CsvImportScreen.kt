package com.shawkikjoha.finora.ui

import com.shawkikjoha.finora.ui.components.ChoiceRows

import com.shawkikjoha.finora.ui.components.ChoiceLabel

import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.displayCurrency

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.lock.LocalLock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.*

internal class CsvImportModel : ViewModel() {
    var selected by mutableStateOf<Uri?>(null)
    var preview by mutableStateOf<ImportPlan?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    var working by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    private var task: Job? = null

    fun clear() {
        preview = null
        message = null
        selected = null
    }

    fun inspect(app: FinoraApplication, uri: Uri) {
        if (working) return
        clear()
        working = true
        task = viewModelScope.launch {
            try {
                preview = withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    val records = checkNotNull(app.contentResolver.openInputStream(uri)).use { readCsv(it) }
                    app.database.previewImport(records)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CsvProblem) {
                message = "Row ${e.row} · ${e.detail}"
            } catch (_: Exception) {
                message = "Cannot read this file. Select a UTF-8 Finora CSV."
            } finally { working = false }
        }
    }

    fun cancel() { if (!saving) task?.cancel() }

    fun save(app: FinoraApplication, plan: ImportPlan) {
        if (working || plan !== preview || plan.accepted == 0) return
        working = true
        saving = true
        task = viewModelScope.launch {
            try {
                app.database.applyImport(plan)
                preview = null
                message = "Imported ${plan.accepted} · Skipped ${plan.skipped} · Rejected ${plan.rejected}"
            } catch (e: CancellationException) {
                throw e
            } catch (_: StaleImport) {
                preview = null
                message = "The ledger changed. No rows were imported. Select the file again to review it."
            } catch (_: Exception) {
                message = "Import failed. No rows were saved."
            } finally {
                saving = false
                working = false
            }
        }
    }
}

@Composable
internal fun CsvImportScreen(app: FinoraApplication, close: () -> Unit) {
    val lock = LocalLock.current
    val model = viewModel<CsvImportModel>()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { model.selected = it }
    LaunchedEffect(model.selected, lock?.allowed) {
        val uri = model.selected
        if (uri != null && lock?.permitOperation() != false) model.inspect(app, uri)
    }
    val leave = { if (!model.working) { model.clear(); close() } }
    val plan = model.preview
    var confirm by remember(plan) { mutableStateOf(false) }
    FeaturePage(back = leave, busy = model.working) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Import CSV", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton(leave, enabled = !model.working) { Text(if (plan == null) "Close" else "Cancel") }
            }
            model.message?.let { Text(it, Modifier.testTag("import-status")) }
            when {
                model.working -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if (model.saving) "Saving transactions…" else "Checking rows and balances…")
                    if (!model.saving) TextButton(model::cancel) { Text("Cancel") }
                }
                plan == null -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { Text("Choose a Finora transaction CSV. Review the matches and balance changes before saving.") }
                    item { Text("Accounts and categories must already exist. Use encrypted restore for linked records and full backups.") }
                    item {
                        Button(onClick = {
                            try {
                                // Providers may assign a device-specific MIME type to our own .csv export.
                                // Validate the selected stream with readCsv before showing any changes.
                                picker.launch(arrayOf("*/*"))
                            } catch (_: ActivityNotFoundException) { model.message = "No file picker is available." }
                        }, modifier = Modifier.fillMaxWidth().testTag("csv-choose")) { Text("Choose CSV") }
                    }
                }
                else -> {
                    ImportReview(plan, Modifier.weight(1f))
                    Button({ confirm = true }, Modifier.fillMaxWidth().testTag("review-import"),
                        enabled = plan.accepted > 0) { Text("Import ${plan.accepted} transactions") }
                }
            }
        }
        if (confirm && plan != null) AlertDialog(onDismissRequest = { confirm = false },
            title = { Text("Save ${plan.accepted} transactions?") },
            text = {
                Text("Total funds will change from ${plan.before.total.displayAmount()} to ${plan.after.total.displayAmount()}. " +
                    "${plan.skipped} skipped and ${plan.rejected} rejected rows will stay out." +
                    if (plan.similar > 0) " Includes ${plan.similar} matching purchases or payments with different IDs." else "")
            },
            confirmButton = {
                Button({
                    confirm = false
                    if (lock?.permitOperation() != false) model.save(app, plan)
                }, Modifier.testTag("confirm-import")) { Text("Confirm import") }
            }, dismissButton = { TextButton({ confirm = false }) { Text("Review again") } })
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ImportReview(plan: ImportPlan, modifier: Modifier) {
    var tab by remember(plan) { mutableIntStateOf(0) }
    val rows = remember(plan, tab) {
        when (tab) {
            1 -> plan.rows.filter { it.decision == Decision.REJECT }
            2 -> plan.rows.filter { it.decision == Decision.SKIP }
            3 -> plan.rows.filter { it.similar }
            else -> plan.rows
        }
    }
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${plan.accepted} accepted · ${plan.skipped} skipped · ${plan.rejected} rejected")
                    Text("Change in funds  ${plan.delta.displayCurrency()}", style = MaterialTheme.typography.titleMedium)
                    plan.after.balances.forEach { (id, balance) ->
                        val old = plan.before.balances.getValue(id)
                        if (old != balance) Text("${plan.names[id]}  ${old.displayAmount()} → ${balance.displayAmount()}")
                    }
                    if (plan.similar > 0) Text("Review ${plan.similar} identical postings with distinct IDs. They will be included.")
                }
            }
        }
        item { Text("Matches use IDs first, then unique names when IDs are blank. Dates shown in ${plan.zone.id}.",
            style = MaterialTheme.typography.bodySmall) }
        item {
            ChoiceRows {
                listOf("All", "Rejected", "Skipped", "Similar").forEachIndexed { i, label ->
                    FilterChip(tab == i, { tab = i }, { ChoiceLabel(label) }, Modifier)
                }
            }
        }
        if (rows.isEmpty()) item { Text("No rows to show.") }
        items(rows, key = { it.line }) { row -> ImportRow(row, plan.zone) }
    }
}

@Composable
private fun ImportRow(row: ReviewRow, zone: ZoneId) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val status = when (row.decision) {
                Decision.ACCEPT -> if (row.similar) "Accepted · Similar posting" else "Accepted"
                Decision.SKIP -> "Skipped"
                Decision.REJECT -> "Rejected"
            }
            Text("Row ${row.line} · $status", style = MaterialTheme.typography.labelLarge,
                color = if (row.decision == Decision.REJECT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Text(row.detail)
            row.posting?.let { posting ->
                val e = posting.entry
                val date = Instant.ofEpochMilli(e.occurredAtMillis).atZone(zone)
                Text(date.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)) +
                    " · ${e.kind.name.lowercase()} · ${e.amount.displayAmount()}")
                posting.note?.let { Text(it) }
                Text("ID  ${e.id}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
