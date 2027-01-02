package com.shawkikjoha.finora.ui

import com.shawkikjoha.finora.ui.theme.displayFormats
import com.shawkikjoha.finora.ui.theme.displayCurrency

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.data.ReminderStore
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.*
import com.shawkikjoha.finora.ui.transactions.displayDate
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private data class ReminderList(val rules: List<Reminder>, val sources: List<ReminderSource>)

private fun ZonedDateTime.label() = "${toLocalDate().displayDate()} · ${toLocalTime().format(displayFormats.time)}"

@Composable
internal fun RemindersScreen(app: FinoraApplication, store: DataStore<Preferences>, close: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val stream = remember(store, attempt) {
        combine(ReminderStore.observe(store), app.deposits.observe(), app.debts.observe(), app.goals.observe()) {
            rules, deposits, debts, goals -> ReminderList(rules, reminderSources(deposits, debts, goals))
        }.flowOn(Dispatchers.Default).catch { failed = true }
    }
    val state by stream.collectAsStateWithLifecycle(null)
    val clock = remember { flow { while (true) { emit(ZonedDateTime.now()); delay(10_000) } } }
    val now by clock.collectAsStateWithLifecycle(ZonedDateTime.now())
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Reminder?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun change(old: Reminder?, rule: Reminder?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                ReminderStore.change(store, old, rule)
                editing = null
                deleting = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                deleting = null
                error = "Could not save changes. Check the reminder and try again."
            } finally {
                busy = false
            }
        }
    }
    val data = state
    FeaturePage({ if (!busy) close() }, busy = busy) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Reminders", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(close, enabled = !busy) { Text("Close") }
            }
            NotificationControl(app.reminderAlarms)
            if (failed) {
                TextButton({ failed = false; attempt++ }) { Text("Could not load reminders. Retry") }
            } else if (data == null) CircularProgressIndicator()
            else {
                Button({ error = null; editing = "" }, Modifier.fillMaxWidth().testTag("new-reminder"), enabled = !busy) {
                    Text("Add reminder")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (data.rules.isEmpty()) Text("Add a payment or follow a due date from your records.")
                val rows = remember(data, now) {
                    data.rules.map { it to it.next(now, data.sources) }
                        .sortedWith(compareBy({ it.second == null }, { it.second }, { it.first.title }))
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows, key = { it.first.id }) { (rule, next) ->
                        val source = data.sources.find { it.link == rule.link }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(rule.title, style = MaterialTheme.typography.titleMedium)
                                Text(if (rule.link == null) "Payment · ${rule.cadence.label} · ${rule.time.format(displayFormats.time)}"
                                    else "${rule.link.kind.label} · ${source?.name?.displayCurrency() ?: "Source unavailable"} · ${rule.time.format(displayFormats.time)}")
                                Text(when {
                                    rule.paused -> "Paused"
                                    next != null -> "Next · ${next.label()}"
                                    else -> "No upcoming date"
                                }, color = MaterialTheme.colorScheme.primary)
                                Row {
                                    TextButton({ error = null; editing = rule.id }, enabled = !busy) { Text("Edit") }
                                    TextButton({ change(rule, rule.copy(paused = !rule.paused)) }, enabled = !busy) {
                                        Text(if (rule.paused) "Resume" else "Pause")
                                    }
                                    TextButton({ deleting = rule }, enabled = !busy) {
                                        Text("Delete", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        deleting?.let { rule ->
            AlertDialog(onDismissRequest = { if (!busy) deleting = null },
                title = { Text("Delete reminder?") }, text = { Text(rule.title) },
                confirmButton = { HoldToConfirm(enabled = !busy) { change(rule, null) } },
                dismissButton = { TextButton({ deleting = null }, enabled = !busy) { Text("Cancel") } })
        }
        val id = editing
        if (id != null && data != null && !failed) {
            val old = data.rules.find { it.id == id }
            if (id.isEmpty() || old != null) ReminderEditor(old, data.sources, now, busy, error,
                { editing = null; error = null }) { change(old, it) }
        }
    }
}

@Composable
private fun ReminderEditor(old: Reminder?, sources: List<ReminderSource>, now: ZonedDateTime,
                           busy: Boolean, error: String?, close: () -> Unit, save: (Reminder) -> Unit) {
    val id = rememberSaveable { old?.id ?: UUID.randomUUID().toString() }
    var title by rememberSaveable { mutableStateOf(old?.title.orEmpty()) }
    var day by rememberSaveable { mutableStateOf(old?.start ?: now.toLocalDate().plusDays(1)) }
    var time by rememberSaveable { mutableStateOf(old?.time ?: LocalTime.of(9, 0)) }
    var cadence by rememberSaveable { mutableStateOf(old?.cadence ?: Cadence.ONCE) }
    var kind by rememberSaveable { mutableStateOf(old?.link?.kind ?: ReminderKind.PAYMENT) }
    var sourceId by rememberSaveable { mutableStateOf(old?.link?.id) }
    var pickDay by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val payment = kind == ReminderKind.PAYMENT
    val choices = sources.filter { it.link.kind == kind }
    val selected = choices.find { it.link.id == sourceId }
    val draft = if (title.isNotBlank() && (payment || selected != null))
        Reminder(id, title.trim(), time, day.takeIf { payment }, if (payment) cadence else Cadence.ONCE,
            selected?.link, old?.paused == true) else null
    val next = draft?.copy(paused = false)?.next(now, sources)
    val dirty = if (old == null) title.isNotEmpty() || !payment || cadence != Cadence.ONCE else draft != old
    val back = { if (!busy) { if (dirty) discard = true else close() } }
    FeaturePage(back, leave = close, dirty = dirty, busy = busy) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (old == null) "New reminder" else "Edit reminder", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(title, { if (it.length <= 80 && it.none(Char::isISOControl)) title = it },
                Modifier.fillMaxWidth().testTag("reminder-title"), singleLine = true, label = { Text("Reminder name") })
            Choice("For", kind.label, ReminderKind.entries, { it.label }) {
                if (it != kind) sourceId = null
                kind = it
            }
            if (payment) {
                OutlinedButton({ pickDay = true }, Modifier.fillMaxWidth()) { Text("Start · ${day.displayDate()}") }
                Choice("Repeat", cadence.label, Cadence.entries, { it.label }) { cadence = it }
            } else if (choices.isEmpty()) Text("No active records with a matching date.")
            else Choice("Record", selected?.name?.displayCurrency() ?: "Choose a record", choices,
                { "${it.name.displayCurrency()} · ${it.dates.first().displayDate()}" }) { sourceId = it.link.id }
            OutlinedButton({ pickTime = true }, Modifier.fillMaxWidth()) { Text("Local time · ${time.format(displayFormats.time)}") }
            Text("Follows your device time zone (${now.zone}). Missed dates are skipped.")
            if (draft != null) Text(if (next == null) "No future date. Choose a later time or another record."
                else (if (draft.paused) "Next if resumed" else "Next") + " · ${next.label()}",
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button({ draft?.let(save) }, Modifier.fillMaxWidth().testTag("save-reminder"), enabled = !busy && next != null) {
                Text("Save reminder")
            }
            TextButton(back, Modifier.fillMaxWidth(), enabled = !busy) { Text("Cancel") }
        }
        if (pickDay) DayPicker(day, { pickDay = false }) { day = it; pickDay = false }
        if (pickTime) ReminderTime(time, { pickTime = false }) { time = it; pickTime = false }
        if (discard) DiscardDialog(close) { discard = false }
    }
}

@Composable
private fun <T> Choice(label: String, current: String, options: List<T>, name: (T) -> String, choose: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) { Text("$label · $current") }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(name(option)) }, onClick = { expanded = false; choose(option) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTime(value: LocalTime, close: () -> Unit, choose: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(value.hour, value.minute, is24Hour = displayFormats.use24)
    AlertDialog(onDismissRequest = close, title = { Text("Local time") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { TimePicker(state) } },
        confirmButton = { TextButton({ choose(LocalTime.of(state.hour, state.minute)) }) { Text("Set time") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}
