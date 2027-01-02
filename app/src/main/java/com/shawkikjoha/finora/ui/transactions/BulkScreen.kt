package com.shawkikjoha.finora.ui.transactions

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.lock.LocalLock
import com.shawkikjoha.finora.ui.FeaturePage
import com.shawkikjoha.finora.ui.accounts.FormChoice
import com.shawkikjoha.finora.ui.accounts.savingsStore
import com.shawkikjoha.finora.ui.components.HoldToConfirm
import com.shawkikjoha.finora.ui.home.homeStore
import com.shawkikjoha.finora.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal class BulkModel : ViewModel() {
    var plan by mutableStateOf<BulkPlan?>(null)
    var receipt by mutableStateOf<BulkUndo?>(null)
    var destination by mutableStateOf<Uri?>(null)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var export by mutableStateOf("")

    fun reset() {
        plan = null
        receipt = null
        destination = null
        message = null
        export = ""
    }

    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: CsvProblem) { message = "Row ${e.row} · ${e.detail}" }
            catch (_: StaleImport) { message = "Data changed. Import or undo stopped. Review the ledger." }
            catch (_: Exception) { message = "Operation stopped. Check the file format, folder access and storage space." }
            finally { busy = false }
        }
    }
}

@Composable
internal fun BulkScreen(close: (Boolean) -> Unit) {
    val app = LocalContext.current.applicationContext as FinoraApplication
    val generation by app.active.collectAsStateWithLifecycle()
    val db = app.database
    val model = viewModel<BulkModel>(key = "bulk-" + generation?.id)
    val lock = LocalLock.current
    val plan = model.plan
    val receipt = model.receipt
    val settings: BulkSettings = {
        mapOf("dashboard" to app.homeStore.data.first(), "savings" to app.savingsStore.data.first())
    }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var approved by remember(plan) { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(receipt) { if (receipt != null) list.scrollToItem(0) }
    val leave = { if (!model.busy) { model.reset(); close(receipt != null) } }
    fun launch(action: () -> Unit) {
        try { action() } catch (_: Exception) { model.message = "Unable to open Android Files." }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.work {
            model.reset()
            model.plan = withContext(Dispatchers.IO) {
                val file = checkNotNull(app.contentResolver.openInputStream(uri)).use { readBulk(it) }
                db.bulkPlan(file)
            }
        }
    }
    val output = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        if (uri != null && model.export.isNotEmpty()) model.work {
            val bytes = model.export.toByteArray()
            withContext(Dispatchers.IO) {
                NewDocument(app.contentResolver, uri).copyVerified(bytes.inputStream(), bytes.size.toLong(), coroutineContext.job)
            }
            model.message = "File saved."
        }
    }
    fun download(name: String, content: String) {
        model.export = content
        launch { output.launch(name) }
    }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        model.destination = it
    }
    fun update(review: BulkPlan, choices: Map<Ref,String> = review.selections, repeats: Set<Int> = review.repeats) {
        model.work { model.plan = withContext(Dispatchers.IO) { db.bulkPlan(review.file, choices, repeats) } }
    }
    FeaturePage(back = leave, busy = model.busy, secure = true) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Bulk import", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(leave, enabled = !model.busy) { Text(if (receipt == null) "Close" else "Done") }
            }
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            model.message?.let { Text(it) }
            LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 12.dp)) {
                if (receipt != null && plan != null) {
                    item {
                        Text("Imported ${plan.ledger.accepted} transactions · ${plan.accounts.size} new accounts · ${plan.categories.size} new categories")
                        Text("Recovery ZIP verified. Undo is available here until you leave or data changes.")
                        HoldToConfirm(enabled = !model.busy, label = "Hold to undo import") {
                            if (lock?.permitOperation() != false) model.work {
                                receipt.undo(settings)
                                model.reset()
                                model.message = "Import undone."
                            }
                        }
                    }
                    return@LazyColumn
                }
                item {
                    Text("Use UTF-8 CSV or a JSON array. Dates use YYYY-MM-DD. Enter positive amounts in ${baseCurrency.name} with up to two decimals. No conversion. Up to 2,000 rows and 2 MiB.")
                    Text("Use income or expense with an optional category. For transfer, fill to_account and leave category blank. Replace the sample rows before importing.")
                    TextButton({ download("Finora-template.csv", bulkCsv) }, enabled = !model.busy) { Text("Download CSV template") }
                    TextButton({ download("Finora-template.json", bulkJson) }, enabled = !model.busy) { Text("Download JSON template") }
                    Button({ launch { open.launch(arrayOf("*/*")) } }, Modifier.fillMaxWidth(), enabled = !model.busy) { Text("Choose CSV or JSON") }
                }
                if (plan == null) return@LazyColumn
                item {
                    Text("Review names", style = MaterialTheme.typography.titleMedium)
                    Text("Map each name or choose Create. New accounts start at zero on their first imported date.")
                }
                items(plan.mappings) { mapping ->
                    val ref = mapping.ref
                    Column {
                        mapping.warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        FormChoice((ref.kind?.let { it.name.lowercase() + " category" } ?: "Account") + " · " + ref.name,
                            mapping.options, mapping.selected, enabled = !model.busy) {
                            update(plan, plan.selections + (ref to it), emptySet())
                        }
                    }
                }
                if (plan.errors.isNotEmpty()) item {
                    Text("Resolve ${plan.errors.size} row errors by changing mappings or reloading a corrected file.")
                    OutlinedButton({ download("Finora-errors.csv", plan.report()) }, enabled = !model.busy) { Text("Save error report") }
                }
                items(plan.errors.toList()) { (line, reason) -> Text("Row $line · $reason", color = MaterialTheme.colorScheme.error) }
                if (plan.mappings.any { it.selected == null }) return@LazyColumn
                item {
                    Text("${plan.ledger.accepted} to import · ${plan.duplicates.size} possible duplicates")
                    if (plan.file.rows.isNotEmpty() && plan.duplicates.size == plan.file.rows.size) {
                        Text("Every row matches another entry. This file may already have been imported.")
                    }
                    Text("Duplicates are skipped by default. Check a repeat only if it is intentional.")
                }
                items(plan.file.rows) { row ->
                    Column {
                        Text("#${row.line} · ${row.date} · ${row.type.name.lowercase()} · ${row.amount.displayAmount()}")
                        Text(listOfNotNull(row.source.name, row.destination?.name, row.category?.name,
                            row.note.takeIf { it.isNotEmpty() }).joinToString(" · "))
                        if (row.line in plan.duplicates) Row {
                            Checkbox(row.line in plan.repeats, { checked ->
                                update(plan, repeats = if (checked) plan.repeats + row.line else plan.repeats - row.line)
                            }, enabled = !model.busy)
                            Text("Include this repeat")
                        }
                    }
                }
                if (!plan.ready) return@LazyColumn
                item {
                    val before = plan.ledger.before
                    val after = plan.ledger.after
                    Text("Batch totals", style = MaterialTheme.typography.titleMedium)
                    for (kind in listOf("INCOME", "EXPENSE", "TRANSFER")) {
                        val total = plan.ledger.rows.mapNotNull { it.posting?.entry }
                            .filter { it.kind.name == kind }.sumOf { it.amount.poisha.toBigInteger() }
                        Text(kind.lowercase().replaceFirstChar { it.uppercase() } + " · " + displayPoisha(total))
                    }
                    Text("Projected balances", style = MaterialTheme.typography.titleMedium)
                    for ((id, amount) in after.balances) {
                        if (before.balances[id] != amount || plan.accounts.any { it.id == id })
                            Text("${plan.ledger.names[id]} · ${before.balances.getValue(id).displayAmount()} → ${amount.displayAmount()}")
                    }
                    Text("Total · ${before.total.displayAmount()} → ${after.total.displayAmount()}")
                    Text("Create ${plan.accounts.size} accounts and ${plan.categories.size} categories. A verified encrypted recovery ZIP is required first.")
                    OutlinedButton({ launch { zip.launch("Finora-before-import.zip") } }, enabled = !model.busy) {
                        Text(if (model.destination == null) "Choose recovery ZIP location" else "Change ZIP location")
                    }
                    val uri = model.destination
                    if (uri != null) {
                        Text("Keep your passphrase separately. Finora cannot recover it.")
                        for (first in listOf(true, false)) {
                            OutlinedTextField(if (first) password else confirm, { if (first) password = it else confirm = it },
                                Modifier.fillMaxWidth(), singleLine = true, enabled = !model.busy,
                                label = { Text(if (first) "Passphrase (12+ characters)" else "Confirm passphrase") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                visualTransformation = PasswordVisualTransformation())
                        }
                        if (confirm.isNotEmpty() && confirm != password) {
                            Text("Passphrases do not match.", color = MaterialTheme.colorScheme.error)
                        }
                        Row {
                            Checkbox(approved, { approved = it }, enabled = !model.busy)
                            Text("I approve the reviewed transactions and new records.")
                        }
                        Button({
                            if (lock?.permitOperation() == false) return@Button
                            val secret = password.toCharArray()
                            password = ""
                            confirm = ""
                            model.destination = null
                            model.work {
                                try {
                                    model.receipt = withContext(Dispatchers.IO) {
                                        db.commitBulk(plan, settings) {
                                            check(app.database === db)
                                            createBackup(db, settings, app.cacheDir, secret, NewDocument(app.contentResolver, uri))
                                            withContext(Dispatchers.Main) { check(app.database === db && lock?.permitOperation() != false) }
                                        }
                                    }
                                } finally { secret.fill(Char.MIN_VALUE) }
                            }
                            scope.launch { list.scrollToItem(0) }
                        }, enabled = !model.busy && approved && password.trim().length >= 12 && password == confirm) {
                            Text("Back up and import ${plan.ledger.accepted}")
                        }
                    }
                }
            }
        }
    }
}
