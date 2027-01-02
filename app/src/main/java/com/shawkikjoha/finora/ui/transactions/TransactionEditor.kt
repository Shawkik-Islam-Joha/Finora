package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.ui.theme.displayFormats
import com.shawkikjoha.finora.ui.theme.baseCurrency
import com.shawkikjoha.finora.ui.components.ChoiceRows

import com.shawkikjoha.finora.ui.components.ChoiceLabel

import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.currencyStyle

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.ui.FeaturePage
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.DayPicker
import com.shawkikjoha.finora.ui.components.DiscardDialog
import com.shawkikjoha.finora.ui.theme.LocalFinanceColors
import com.shawkikjoha.finora.ui.theme.onSurfaceOf
import java.time.LocalTime

private enum class Picker { SOURCE, DESTINATION, CATEGORY, DATE, TIME }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransactionEditor(data: FinanceOverview, state: FinanceState, model: FinanceViewModel) {
    val draft = state.draft ?: return
    var bulk by rememberSaveable { mutableStateOf(false) }
    if (bulk) {
        BulkScreen { imported -> bulk = false; if (imported) model.dismiss() }
        return
    }
    val busy = state.saving
    val active = data.accounts.rows.filterNot { it.account.archived }
    val source = data.accounts.rows.firstOrNull { it.account.id == draft.source }
    val destinations = active.filterNot { it.account.id == draft.source }
    val target = data.accounts.rows.firstOrNull { it.account.id == draft.destination }
    val transfer = draft.kind == TransactionKind.TRANSFER
    val categoryKind = if (draft.kind == TransactionKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
    val categories = data.categories.filter { !it.archived && it.kind == categoryKind }
    val category = data.categories.firstOrNull { it.id == draft.category }
    val title = when {
        state.editing != null -> R.string.tx_edit
        state.selected != null -> R.string.tx_copy
        else -> R.string.tx_add
    }
    val time = draft.time
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val close: () -> Unit = {
        if (!busy) {
            if (draft == state.initial) model.dismiss() else discard = true
        }
    }
    val sourceLabel = if (transfer) R.string.tx_from else R.string.tx_account
    FeaturePage(close, leave = model::leaveEditor, dirty = draft != state.initial, busy = busy) {
        Surface(Modifier.fillMaxSize()) {
            val focus = LocalFocusManager.current
            val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            Column(Modifier.imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = close, enabled = !busy, modifier = Modifier.testTag("cancel-tx")) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    Button(onClick = {
                        focus.clearFocus(force = true)
                        keyboard?.hide()
                        model.submit()
                    }, enabled = !busy && !state.loadFailed,
                        modifier = Modifier.testTag("save-tx")) {
                        Text(stringResource(if (busy) R.string.account_saving else R.string.save_account))
                    }
                }
                LaunchedEffect(picker) { if (picker != null) focus.clearFocus() }
                val error = if (state.loadFailed) R.string.tx_load_failed else state.error
                error?.let {
                    Text(stringResource(it), Modifier.padding(horizontal = 20.dp).testTag("tx-error").semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error)
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                    if (title == R.string.tx_add && draft == state.initial) {
                        OutlinedButton({ bulk = true }, Modifier.fillMaxWidth().testTag("bulk-import")) { Text("Bulk import") }
                    }
                    ChoiceRows {
                        for (kind in listOf(TransactionKind.EXPENSE, TransactionKind.INCOME, TransactionKind.TRANSFER)) {
                            FilterChip(
                                selected = draft.kind == kind, label = { ChoiceLabel(stringResource(kind.label())) },
                                onClick = { model.change { it.selectKind(kind) } }, enabled = !busy,
                                modifier = Modifier.testTag("kind-" + kind.name),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = draft.amount, onValueChange = { value -> model.change { it.copy(amount = value) } },
                        modifier = Modifier.fillMaxWidth().testTag("tx-amount"),
                        label = { Text(stringResource(R.string.tx_amount).replace("BDT", baseCurrency.name)) },
                        prefix = { Text(currencyStyle.prefix) }, placeholder = { Text("0.00") },
                        singleLine = true, enabled = !busy, isError = error == R.string.tx_amount_error ||
                            (draft.amount.isNotEmpty() && (draft.parsedAmount() ?: Bdt.ZERO) <= Bdt.ZERO),
                        textStyle = MaterialTheme.typography.headlineSmall,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        supportingText = {
                            val amount = draft.parsedAmount()
                            if (amount != null && amount > Bdt.ZERO) {
                                Text(amount.displayAmount(), Modifier.testTag("formatted-amount"))
                            } else if (draft.amount.isNotEmpty() && error != R.string.tx_amount_error) Text(stringResource(R.string.tx_amount_error))
                        },
                    )
                    if (error == null) ProjectedBalances(data, draft, state.editing)
                    Selection(sourceLabel, source?.let { markedName(it.display(), it.account.archived) }, "tx-source", !busy) { picker = Picker.SOURCE }
                    if (transfer) {
                        if (active.size < 2) {
                            Text(stringResource(R.string.tx_need_two), color = MaterialTheme.colorScheme.error)
                        }
                        Selection(R.string.tx_to, target?.let { markedName(it.display(), it.account.archived) },
                            "tx-destination", !busy && active.size >= 2) { picker = Picker.DESTINATION }
                        Text(stringResource(R.string.tx_transfer_help), style = MaterialTheme.typography.bodySmall)
                    } else {
                        Selection(R.string.tx_category, category?.let { markedName(it.name, it.archived) } ?: stringResource(R.string.tx_none),
                            "tx-category", !busy) { picker = Picker.CATEGORY }
                    }
                    if (source?.account?.archived == true || target?.account?.archived == true || category?.archived == true) {
                        Text(stringResource(if (state.editing != null) R.string.tx_archived_edit else R.string.tx_archived_copy),
                            color = LocalFinanceColors.current.warning.onSurfaceOf(MaterialTheme.colorScheme.surface))
                    }
                    Selection(R.string.tx_date, draft.date.format(displayFormats.date),
                        "tx-date", !busy) { picker = Picker.DATE }
                    Selection(R.string.tx_time, time.format(displayFormats.time),
                        "tx-time", !busy) { picker = Picker.TIME }
                    OutlinedTextField(
                        value = draft.description,
                        onValueChange = { value -> model.change { it.copy(description = value) } },
                        label = { Text(stringResource(R.string.tx_note)) },
                        modifier = Modifier.fillMaxWidth().testTag("tx-note"),
                        minLines = 2, maxLines = 5, enabled = !busy,
                        supportingText = {
                            Text(stringResource(R.string.tx_counter, draft.description.length, PostedTransaction.DESCRIPTION_LIMIT))
                        },
                        isError = draft.description.length > PostedTransaction.DESCRIPTION_LIMIT,
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        when (picker) {
            Picker.SOURCE, Picker.DESTINATION -> {
                val from = picker == Picker.SOURCE
                val choices = if (from) active else destinations
                Choices(if (from) sourceLabel else R.string.tx_to, choices.map { it.account.id to it.display() },
                    { picker = null }) { id ->
                    model.change { if (from) it.selectSource(id) else it.copy(destination = id) }
                    picker = null
                }
            }
            Picker.CATEGORY -> EntryCategories(data.history, categories, categoryKind, { picker = null }) { id ->
                model.change { it.copy(category = id) }
                picker = null
            }
            Picker.DATE -> DayPicker(draft.date, { picker = null }) { selected ->
                model.change { it.copy(date = selected) }
                picker = null
            }
            Picker.TIME -> {
                val context = LocalContext.current
                DisposableEffect(context) {
                    val dialog = TimePickerDialog(context, { _, hour, minute ->
                        if (hour != time.hour || minute != time.minute) {
                            model.change { it.copy(time = LocalTime.of(hour, minute)) }
                        }
                        picker = null
                    }, time.hour, time.minute, displayFormats.use24)
                    dialog.setOnCancelListener { picker = null }
                    dialog.show()
                    onDispose { dialog.dismiss() }
                }
            }
            null -> Unit
        }
        if (discard) DiscardDialog(model::dismiss) { discard = false }
    }
}

private fun AccountBalance.display() = account.name + " · " + balance.displayAmount()

@Composable
internal fun Selection(label: Int, value: String?, tag: String, enabled: Boolean, choose: () -> Unit) {
    OutlinedCard(onClick = choose, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(label), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
                Text(value ?: stringResource(R.string.tx_choose))
            }
            Icon(painterResource(R.drawable.ic_category_next), null)
        }
    }
}

@Composable
internal fun Choices(label: Int, items: List<Pair<String, String>>, close: () -> Unit, choose: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = close, title = { Text(stringResource(label)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp).testTag("tx-options")) {
                items(items, key = { it.first }) { (id, name) ->
                    TextButton(onClick = { choose(id) }, modifier = Modifier.fillMaxWidth().testTag("option-" + id)) {
                        Text(name, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(android.R.string.cancel)) } },
    )
}
