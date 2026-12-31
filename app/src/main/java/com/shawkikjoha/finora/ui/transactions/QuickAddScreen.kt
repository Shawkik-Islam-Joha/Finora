package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.ui.components.ChoiceRows

import com.shawkikjoha.finora.ui.components.ChoiceLabel

import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.currencyStyle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.FeaturePage
import com.shawkikjoha.finora.ui.components.DiscardDialog
import com.shawkikjoha.finora.ui.components.HoldToConfirm

@Composable
internal fun QuickAddScreen(repository: TransactionRepository, store: DataStore<Preferences>, close: () -> Unit) {
    val model = viewModel<QuickAddModel> { QuickAddModel(repository, store) }
    val state by model.state.collectAsStateWithLifecycle()
    val data = state.data
    var removing by remember { mutableStateOf<QuickTemplate?>(null) }
    val host = remember { SnackbarHostState() }
    val notice = model.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            val result = host.showSnackbar(notice.text, if (notice.posted != null) "Undo" else null,
                duration = SnackbarDuration.Long)
            if (model.notice === notice) {
                model.notice = null
                if (result == SnackbarResult.ActionPerformed && notice.posted != null) model.undo(notice.posted)
            }
        }
    }
    val exit = { if (!model.busy) { model.editing = null; model.error = null; model.notice = null; close() } }
    FeaturePage(exit, busy = model.busy) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Quick Add", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(exit, enabled = !model.busy) { Text("Close") }
            }
            if (state.failed) TextButton(model::reload) { Text("Unable to load templates. Retry") }
            else if (data == null) CircularProgressIndicator()
            else {
                val accounts = data.accounts.rows.associate { it.account.id to it.account.name }
                val categories = data.categories.associate { it.id to it.name }
                val ready = accounts.isNotEmpty() && data.accounts.rows.any { !it.account.archived }
                FilledTonalButton({ model.error = null; model.editing = QuickTemplate() },
                    Modifier.fillMaxWidth().testTag("quick-new"), enabled = ready && !model.busy) {
                    Text("Create template")
                }
                if (!ready) Text("Add an active account in Accounts to get started.")
                model.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                LazyColumn(Modifier.weight(1f).testTag("quick-list"), contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { Text("Tap Record to add an entry now. Templates never run automatically.",
                        style = MaterialTheme.typography.bodyMedium) }
                    items(state.templates, key = { it.draft.id }) { template ->
                        val draft = template.draft
                        val valid = template.valid(data)
                        Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(template.name, style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(draft.kind.label()) + " · " + (draft.parsedAmount()?.displayAmount() ?: "Invalid amount"),
                                    style = MaterialTheme.typography.titleLarge)
                                Text((accounts[draft.source] ?: "Missing account") +
                                    (draft.destination?.let { " → " + (accounts[it] ?: "Missing account") } ?: ""))
                                categories[draft.category]?.let { Text(it) }
                                if (draft.description.isNotBlank()) Text(draft.description, style = MaterialTheme.typography.bodySmall)
                                if (!valid) Text("Edit this template to choose valid accounts and categories.",
                                    color = MaterialTheme.colorScheme.error)
                                Button({ model.post(template) }, Modifier.fillMaxWidth().testTag("quick-record-" + draft.id),
                                    enabled = valid && !model.busy) { Text("Record") }
                                Row {
                                    TextButton({ model.error = null; model.editing = template }, enabled = !model.busy) { Text("Edit") }
                                    TextButton({ removing = template }, enabled = !model.busy) {
                                        Text("Delete", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
                SnackbarHost(host)
                model.editing?.let { QuickEditor(it, model, data) }
                removing?.let { template ->
                    AlertDialog(onDismissRequest = { removing = null },
                        title = { Text("Delete " + template.name + "?") },
                        text = { Text("Previously recorded transactions will stay in Activity.") },
                        confirmButton = { HoldToConfirm(enabled = !model.busy) {
                            removing = null
                            model.save(template, delete = true)
                        } },
                        dismissButton = { TextButton({ removing = null }) { Text("Cancel") } })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickEditor(original: QuickTemplate, model: QuickAddModel, data: FinanceOverview) {
    var raw by rememberSaveable(original.draft.id) { mutableStateOf(original.encode()) }
    val template = remember(raw) { QuickTemplate.decode(raw) }
    val draft = template.draft
    fun change(next: TransactionDraft) { raw = template.copy(draft = next).encode() }
    val dirty = raw != original.encode()
    var discard by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableIntStateOf(0) }
    val leave = { model.editing = null; model.error = null }
    val cancel = { if (!model.busy) { if (dirty) discard = true else leave() } }
    val accounts = data.accounts.rows.filterNot { it.account.archived }.associate { it.account.id to it.account.name }
    val transfer = draft.kind == TransactionKind.TRANSFER
    val categoryKind = if (draft.kind == TransactionKind.EXPENSE) CategoryKind.EXPENSE else CategoryKind.INCOME
    val categories = data.categories.filter { !it.archived && it.kind == categoryKind }
    FeaturePage(cancel, leave = leave, dirty = dirty, busy = model.busy) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(cancel, enabled = !model.busy) { Text("Cancel") }
                Button({ model.save(template) }, Modifier.testTag("quick-save"),
                    enabled = !model.busy && template.valid(data)) { Text("Save template") }
            }
            model.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Quick Add", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(template.name, { raw = template.copy(name = it.take(60)).encode() },
                    Modifier.fillMaxWidth().testTag("quick-name"), singleLine = true, label = { Text("Template name") })
                ChoiceRows {
                    for (kind in listOf(TransactionKind.EXPENSE, TransactionKind.INCOME, TransactionKind.TRANSFER)) {
                        FilterChip(draft.kind == kind, { change(draft.selectKind(kind)) }, { ChoiceLabel(stringResource(kind.label())) }, Modifier)
                    }
                }
                OutlinedTextField(draft.amount, { change(draft.copy(amount = it)) }, Modifier.fillMaxWidth().testTag("quick-amount"),
                    label = { Text("Amount (${currencyStyle.mark})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = draft.amount.isNotEmpty() && (draft.parsedAmount() ?: Bdt.ZERO) <= Bdt.ZERO, singleLine = true)
                Selection(R.string.nav_accounts, accounts[draft.source], "quick-source", !model.busy) { picker = 1 }
                if (transfer) {
                    Selection(R.string.tx_to, accounts[draft.destination], "quick-destination", accounts.size >= 2) { picker = 2 }
                    if (accounts.size < 2) Text(stringResource(R.string.tx_need_two))
                } else {
                    Selection(R.string.tx_category, if (draft.category == null) stringResource(R.string.tx_none)
                        else categories.find { it.id == draft.category }?.name, "quick-category", !model.busy) { picker = 3 }
                }
                OutlinedTextField(draft.description, { change(draft.copy(description = it.take(PostedTransaction.DESCRIPTION_LIMIT))) },
                    Modifier.fillMaxWidth(), label = { Text("Note (optional)") })
            }
        }
        when (picker) {
            1, 2 -> Choices(if (picker == 1) R.string.nav_accounts else R.string.tx_to,
                accounts.filterKeys { picker == 1 || it != draft.source }.toList(), { picker = 0 }) {
                change(if (picker == 1) draft.selectSource(it) else draft.copy(destination = it))
                picker = 0
            }
            3 -> EntryCategories(data.history, categories, categoryKind, { picker = 0 }) {
                change(draft.copy(category = it))
                picker = 0
            }
        }
        if (discard) DiscardDialog(leave) { discard = false }
    }
}
