package com.shawkikjoha.finora.ui.accounts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.AccountIssue
import com.shawkikjoha.finora.domain.AccountType
import com.shawkikjoha.finora.domain.Bdt
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountEditor(
    draft: AccountDraft,
    issue: AccountIssue?,
    busy: Boolean,
    change: (AccountDraft) -> Unit,
    dismiss: () -> Unit,
    save: () -> Unit,
) {
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val initial = remember(draft.id) { AccountDraft(draft.original, id = draft.id) }
    val close = {
        if (!busy) {
            if (draft == initial) dismiss() else discard = true
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = close, enabled = !busy) { Text(stringResource(android.R.string.cancel)) }
                    Button(onClick = save, enabled = !busy, modifier = Modifier.testTag("save-account")) {
                        Text(stringResource(if (busy) R.string.account_saving else R.string.save_account))
                    }
                }
                issue?.let {
                    Text(stringResource(it.message()), color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).testTag("account-error"))
                }
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AccountAvatar(iconFor(draft.icon, draft.type), draft.color)
                        Text(stringResource(if (draft.original == null) R.string.add_account else R.string.edit_account),
                            style = MaterialTheme.typography.headlineSmall)
                    }
                    OutlinedTextField(
                        value = draft.name, onValueChange = { change(draft.copy(name = it)) },
                        modifier = Modifier.fillMaxWidth().testTag("account-name"),
                        label = { Text(stringResource(R.string.account_name)) },
                        isError = issue == AccountIssue.NAME || issue == AccountIssue.DUPLICATE_NAME,
                        singleLine = true, enabled = !busy,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                    Column {
                        Text(stringResource(R.string.account_type), style = MaterialTheme.typography.titleSmall)
                        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AccountType.entries.forEach { type ->
                                FilterChip(
                                    selected = draft.type == type,
                                    onClick = { change(draft.copy(type = type)) },
                                    label = { Text(stringResource(type.style().label)) },
                                    enabled = !busy, modifier = Modifier.testTag("type-" + type.name),
                                )
                            }
                        }
                    }
                    val opening = Bdt.parseOrNull(draft.amount)
                    OutlinedTextField(
                        value = draft.amount, onValueChange = { change(draft.copy(amount = it)) },
                        modifier = Modifier.fillMaxWidth().testTag("opening-amount"),
                        label = { Text(stringResource(R.string.opening_amount)) },
                        placeholder = { Text("0.00") }, prefix = { Text("৳ ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true, enabled = !busy,
                        isError = issue == AccountIssue.AMOUNT || issue == AccountIssue.OVERFLOW,
                        trailingIcon = {
                            val label = stringResource(R.string.toggle_sign)
                            IconButton(
                                onClick = {
                                    val text = draft.amount.trim()
                                    val signed = if (text.startsWith("-")) text.drop(1) else "-" + text.removePrefix("+")
                                    change(draft.copy(amount = signed))
                                },
                                enabled = !busy, modifier = Modifier.semantics { contentDescription = label },
                            ) { Text("±", style = MaterialTheme.typography.titleLarge) }
                        },
                        supportingText = {
                            val note = when {
                                opening != null && opening < Bdt.ZERO -> R.string.negative_balance
                                draft.original != null -> R.string.opening_edit_hint
                                else -> R.string.opening_hint
                            }
                            Text(stringResource(note))
                        },
                    )
                    OutlinedButton(
                        onClick = { pickingDate = true }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth().testTag("opening-date"),
                    ) {
                        Icon(painterResource(R.drawable.ic_account_calendar), null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.opening_date,
                            draft.openedOn.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))))
                    }
                    Appearance(draft, change)
                    OutlinedTextField(
                        value = draft.notes, onValueChange = { change(draft.copy(notes = it)) },
                        modifier = Modifier.fillMaxWidth().testTag("account-notes"),
                        label = { Text(stringResource(R.string.account_notes)) },
                        minLines = 2, maxLines = 5, enabled = !busy, isError = issue == AccountIssue.NOTES,
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        if (pickingDate) OpeningDatePicker(draft.openedOn, { pickingDate = false }) {
            change(draft.copy(openedOn = it))
            pickingDate = false
        }
        if (discard) AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(stringResource(R.string.discard_title)) },
            confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.discard)) } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text(stringResource(R.string.keep_editing)) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Appearance(draft: AccountDraft, change: (AccountDraft) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.account_icon), style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AccountStyle.entries.forEach { style ->
                val selected = iconFor(draft.icon, draft.type) == style
                val label = stringResource(R.string.icon_description, stringResource(style.label))
                Box(
                    Modifier.size(48.dp).testTag("icon-" + style.key)
                        .selectable(selected, role = Role.RadioButton) {
                            change(draft.copy(icon = if (style == draft.type.style()) null else style.key))
                        }.semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(shape = CircleShape, color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer) {
                        Icon(painterResource(style.icon), null, Modifier.padding(9.dp))
                    }
                }
            }
        }
        Text(stringResource(R.string.account_color), style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            accents.forEach { (argb, labelId) ->
                val selected = argb == draft.color
                val label = stringResource(labelId)
                Box(
                    Modifier.size(48.dp).selectable(selected, role = Role.RadioButton) {
                        change(draft.copy(color = argb))
                    }.semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.size(38.dp), shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        color = argb?.let { Color(it) } ?: MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (argb == null) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                    ) {
                        if (selected) Icon(painterResource(R.drawable.ic_account_check), null, Modifier.padding(7.dp))
                    }
                }
            }
        }
    }
}

// Material date picker uses UTC midnight, independent of the phone's zone.
private const val MILLIS_PER_DAY = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpeningDatePicker(date: LocalDate, close: () -> Unit, choose: (LocalDate) -> Unit) {
    val picker = rememberDatePickerState(initialSelectedDateMillis = date.toEpochDay() * MILLIS_PER_DAY)
    val selection = picker.selectedDateMillis
    DatePickerDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton(
                onClick = { selection?.let { choose(LocalDate.ofEpochDay(it / MILLIS_PER_DAY)) } },
                enabled = selection != null,
            ) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(android.R.string.cancel)) } },
    ) { DatePicker(state = picker) }
}
