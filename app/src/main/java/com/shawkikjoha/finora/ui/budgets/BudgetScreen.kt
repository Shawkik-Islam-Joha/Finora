package com.shawkikjoha.finora.ui.budgets

import com.shawkikjoha.finora.ui.theme.displayFormats
import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.currencyStyle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.FeaturePage
import com.shawkikjoha.finora.ui.components.*
import com.shawkikjoha.finora.ui.home.HomePreferences
import com.shawkikjoha.finora.ui.home.homeStore
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

private fun YearMonth.label() = format(DateTimeFormatter.ofPattern("MMMM uuuu"))
internal fun ReportPeriod.label(): String {
    val format = displayFormats.date
    return start.format(format) + " – " + endExclusive.minusDays(1).format(format)
}

private enum class Action { ARCHIVE, RESTORE, DELETE, STOP }
private enum class Editor { NEW, COPY, EDIT }

@Composable
internal fun BudgetScreen(repo: BudgetRepository, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val masked by remember(context) {
        context.homeStore.data.map { HomePreferences.decode(it).masked }.catch { emit(true) }
    }.collectAsStateWithLifecycle(true)
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var editor by rememberSaveable { mutableStateOf<Editor?>(null) }
    var action by rememberSaveable { mutableStateOf<Action?>(null) }
    val scope = rememberCoroutineScope()
    val plans by remember(repo, retry) {
        repo.plans().onStart { repo.advance(LocalDate.now()) }.catch { failed = true }
    }.collectAsStateWithLifecycle(null)
    val categories by remember(repo, retry) {
        repo.expenseCategories().catch { failed = true }
    }.collectAsStateWithLifecycle(null)
    val choices = categories.orEmpty().associateBy { it.id }
    val rows = plans.orEmpty()
    val template = rows.find { it.template }
    val months = rows.filterNot { it.template }.associateBy { it.month }
    val calendar by remember {
        flow {
            while (true) {
                val zone = ZoneId.systemDefault()
                emit(zone to LocalDate.now(zone))
                kotlinx.coroutines.delay(60_000L)
            }
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(ZoneId.systemDefault() to LocalDate.now())
    val (zone, today) = calendar
    val timeline by remember(repo, retry, calendar, masked) {
        if (masked) flowOf(emptyMap<YearMonth, BudgetProgress>())
        else repo.timeline(zone, today).catch { failed = true }
    }.collectAsStateWithLifecycle(emptyMap())
    val month = selection?.let { YearMonth.parse(it) }
        ?: months.values.firstOrNull { today >= it.period.start && today < it.period.endExclusive }?.month
        ?: YearMonth.now()
    LaunchedEffect(plans, month) {
        if (plans != null && selection == null) selection = month.toString()
    }
    val plan = months[month]
    val previous = months[month.minusMonths(1)]

    fun submit(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                operation()
                editor = null
                action = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: IllegalArgumentException) {
                error = "This cycle overlaps another budget. Choose a different start day."
            } catch (_: Exception) {
                error = "Could not update the budget. Reopen it and try again."
            } finally {
                busy = false
            }
        }
    }

    val mode = editor
    if (mode != null && plans != null && categories != null && !failed && !masked) {
        BudgetEditor(month, if (mode == Editor.COPY) previous else plan, mode,
            template != null, choices, busy, error, close, { editor = null; error = null }) { value, repeat ->
            submit { repo.saveMonth(value, if (mode == Editor.EDIT) plan else null, repeat, LocalDate.now()) }
        }
        return
    }
    FeaturePage(close, busy = busy) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Monthly budgets", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(close, enabled = !busy) { Text("Close") }
            }
            when {
                failed -> TextButton({ failed = false; retry++ }) { Text("Could not load budgets. Retry") }
                plans == null || categories == null -> CircularProgressIndicator()
                masked -> Text("Amounts are hidden. Show amounts on Home or Insights to manage budgets.")
                else -> key(month, retry) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            IconButton({ selection = month.minusMonths(1).toString(); error = null },
                                Modifier.testTag("budget-prev"), enabled = !busy) {
                                Icon(painterResource(R.drawable.ic_category_back), "Previous month")
                            }
                            Text(month.label(), style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            IconButton({ selection = month.plusMonths(1).toString(); error = null },
                                Modifier.testTag("budget-next"), enabled = !busy) {
                                Icon(painterResource(R.drawable.ic_category_next), "Next month")
                            }
                        }
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        if (plan == null) {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("No budget starting this month", style = MaterialTheme.typography.titleMedium)
                                    Text("Set a fixed limit or use a share of recorded income.")
                                    Button({ editor = Editor.NEW }, Modifier.fillMaxWidth().testTag("budget-new"), enabled = !busy) {
                                        Text("Create budget")
                                    }
                                    if (previous != null) OutlinedButton({ editor = Editor.COPY },
                                        Modifier.fillMaxWidth().testTag("budget-copy"), enabled = !busy) {
                                        Text("Copy " + previous.month.label())
                                    }
                                }
                            }
                        } else {
                            val report = timeline[month]
                            if (plan.archived) Text("Archived budget", style = MaterialTheme.typography.titleMedium)
                            report?.takeIf { it.plan == plan }?.let { Summary(it) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!plan.archived) FilledTonalButton({ editor = Editor.EDIT },
                                    Modifier.weight(1f).testTag("budget-edit"), enabled = !busy) { Text("Edit") }
                                OutlinedButton({ action = if (plan.archived) Action.RESTORE else Action.ARCHIVE },
                                    Modifier.weight(1f), enabled = !busy) { Text(if (plan.archived) "Restore" else "Archive") }
                            }
                            report?.takeIf { it.plan == plan }?.let {
                                PaceCard(it, today)
                                CategorySummary(it, choices, repo, zone)
                            }
                            TextButton({ action = Action.DELETE }, enabled = !busy) {
                                Text("Delete budget", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        if (template != null) {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(if (template.archived) "Repeating paused" else "Repeats monthly",
                                        style = MaterialTheme.typography.titleMedium)
                                    Text(template.limitLabel() + " · Start day " + template.cycleDay)
                                    Text("Rollover · " + template.rollover.mode.title(), style = MaterialTheme.typography.bodySmall)
                                    Text(if (template.archived) "Resuming skips missed cycles."
                                        else "Next cycle starts " + template.period.start + ". Existing budgets take priority.",
                                        style = MaterialTheme.typography.bodyMedium)
                                    Row {
                                        TextButton({ submit { repo.setPaused(template, !template.archived, LocalDate.now()) } },
                                            enabled = !busy) { Text(if (template.archived) "Resume" else "Pause") }
                                        TextButton({ action = Action.STOP }, enabled = !busy) { Text("Stop repeating") }
                                    }
                                }
                            }
                        }
                        if (months.keys.any { it != month } || month != YearMonth.now()) {
                            var count by rememberSaveable { mutableIntStateOf(12) }
                            Text("Budget history", style = MaterialTheme.typography.titleMedium)
                            months.values.filter { it.month != month }.take(count).forEach { saved ->
                                OutlinedCard(onClick = { selection = saved.month.toString(); error = null }, enabled = !busy) {
                                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                        Text(saved.month.label() + if (saved.archived) " · Archived" else "")
                                        val past = timeline[saved.month]
                                        if (past != null && today >= saved.period.endExclusive) {
                                            AmountLine("Spent", displayPoisha(past.analytics.totals.expenses), LocalContentColor.current)
                                            AmountLine(if (past.remaining.signum() < 0) "Over budget" else "Unused",
                                                displayPoisha(past.remaining.abs()), LocalContentColor.current)
                                        } else Text(saved.limitLabel(), style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                            if (months.keys.count { it != month } > count) {
                                TextButton({ count += 12 }) { Text("Show older budgets") }
                            }
                            TextButton({ selection = YearMonth.now().toString() }, enabled = !busy) { Text("This month") }
                        }
                    }
                }
            }
        }
        action?.let { choice ->
            val target = if (choice == Action.STOP) template else plan
            if (target != null) AlertDialog(
                onDismissRequest = { if (!busy) action = null },
                title = { Text(when (choice) {
                    Action.STOP -> "Stop repeating?"
                    Action.DELETE -> "Delete " + month.label() + "?"
                    Action.RESTORE -> "Restore this budget?"
                    Action.ARCHIVE -> "Archive this budget?"
                }) },
                text = { Text(when (choice) {
                    Action.STOP -> "Saved months will stay in history."
                    Action.DELETE -> "This permanently removes this plan. Transactions and repeating settings stay unchanged."
                    else -> "This changes only this month’s budget. Transactions and repeating settings stay unchanged."
                }) },
                confirmButton = { com.shawkikjoha.finora.ui.components.FormConfirmation(
                    choice == Action.DELETE || choice == Action.STOP, textOnly = true, onClick = {
                    action = null
                    submit {
                        when (choice) {
                            Action.STOP, Action.DELETE -> repo.delete(target)
                            else -> repo.saveMonth(target.copy(archived = choice == Action.ARCHIVE), target, false, today)
                        }
                    }
                }, enabled = !busy) { Text("Confirm") } },
                dismissButton = { TextButton({ action = null }) { Text("Cancel") } },
            )
        }
    }
}

private fun BudgetPlan.limitLabel() = fixed?.displayAmount()
    ?: Bdt(requireNotNull(incomeBasisPoints).toLong()).decimal() + "% of income"

@Composable
private fun Summary(data: BudgetProgress) {
    val totals = data.analytics.totals
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    val over = data.remaining.signum() < 0
    Card(Modifier.fillMaxWidth().testTag("budget-summary"), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(data.plan.period.label(), style = MaterialTheme.typography.labelLarge)
            Text(if (over) "Over budget" else "Remaining", style = MaterialTheme.typography.titleMedium)
            MoneyText(displayPoisha(data.remaining.abs()), ink, MaterialTheme.typography.headlineMedium)
            val used = data.usage
            if (used != null) {
                Text(used.toPlainString() + "% used")
                WealthProgress("Budget used", used.toDouble() / 100, if (over) MaterialTheme.colorScheme.error else ink)
            } else Text(if (data.carry.signum() < 0) "The deficit uses all available funds."
                else "The percentage limit is zero.")
            AmountLine("Spent", displayPoisha(totals.expenses), ink)
            if (data.plan.rollover.mode == Rollover.RESET) AmountLine("Limit", displayPoisha(data.limit), ink)
            else {
                AmountLine("Base limit", displayPoisha(data.base), ink)
                AmountLine("Rollover", displayPoisha(data.carry), ink, Modifier.testTag("budget-carry"))
                AmountLine("Adjusted limit", displayPoisha(data.adjusted), ink, emphasized = true)
            }
            if (data.plan.fixed == null) Text(data.plan.limitLabel(), style = MaterialTheme.typography.bodySmall)
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AmountLine("Actual income", displayPoisha(totals.income), LocalContentColor.current)
            AmountLine("Planned income", data.plan.plannedIncome?.displayAmount() ?: "Not set", LocalContentColor.current)
            AmountLine("Planned savings", data.plannedSavings?.let { displayPoisha(it) } ?: "—", LocalContentColor.current)
            AmountLine("Net cash flow", displayPoisha(totals.net), LocalContentColor.current)
        }
    }
}

@Composable
private fun BudgetEditor(
    month: YearMonth, source: BudgetPlan?, mode: Editor, hasTemplate: Boolean,
    choices: Map<String, Category>, busy: Boolean, error: String?, leave: () -> Unit, cancel: () -> Unit,
    save: (BudgetPlan, Boolean) -> Unit,
) {
    var percentage by rememberSaveable { mutableStateOf(source?.incomeBasisPoints != null) }
    var fixed by rememberSaveable { mutableStateOf(source?.fixed?.decimal().orEmpty()) }
    var percent by rememberSaveable { mutableStateOf(source?.incomeBasisPoints?.let { Bdt(it.toLong()).decimal() }.orEmpty()) }
    var income by rememberSaveable { mutableStateOf(source?.plannedIncome?.decimal().orEmpty()) }
    var day by rememberSaveable { mutableStateOf((source?.cycleDay ?: 1).toString()) }
    var repeat by rememberSaveable { mutableStateOf(false) }
    var dirty by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val back: () -> Unit = { if (!busy) { if (dirty) discard = true else cancel() } }
    val dayNumber = day.toIntOrNull()?.takeIf { it in 1..31 }
    val amount = Bdt.parseOrNull(if (percentage) percent else fixed)
        ?.takeIf { it > Bdt.ZERO && (!percentage || it.poisha <= 10000) }
    val planned = Bdt.parseOrNull(income)?.takeIf { it >= Bdt.ZERO }
    val badIncome = income.isNotBlank() && planned == null
    var limits by rememberSaveable(stateSaver = limitSaver) {
        mutableStateOf(source?.limits.orEmpty().filterKeys { mode != Editor.COPY || choices[it]?.archived == false })
    }
    val capacity = if (percentage) 10000L else amount?.poisha ?: 0L
    val over = limits.allocatedUnits() > capacity.toBigInteger()
    var modeIn by rememberSaveable { mutableStateOf(source?.rollover?.mode ?: Rollover.RESET) }
    var capText by rememberSaveable { mutableStateOf(source?.rollover?.cap?.decimal().orEmpty()) }
    val capped = modeIn != Rollover.RESET && capText.isNotBlank()
    val cap = if (capped) Bdt.parseOrNull(capText)?.takeIf { it > Bdt.ZERO } else null
    val badCap = capped && cap == null
    val draft = if (badCap || amount == null || dayNumber == null || badIncome || over) null else BudgetPlan(
        month, dayNumber, if (percentage) null else amount, if (percentage) amount.poisha.toInt() else null, planned, limits = limits,
        rollover = RolloverRule(modeIn, cap),
    )
    FeaturePage(back, leave, dirty, busy) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(month.label(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(back, enabled = !busy) { Text("Cancel") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Spending limit", style = MaterialTheme.typography.titleMedium)
                Column {
                    listOf("Fixed amount", "Percentage of recorded income").forEachIndexed { i, title ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(percentage == (i == 1),
                            enabled = !busy && limits.isEmpty(), role = Role.RadioButton) { percentage = i == 1; dirty = true },
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(percentage == (i == 1), null, enabled = !busy && limits.isEmpty())
                            Text(title, Modifier.padding(start = 10.dp))
                        }
                    }
                }
                if (limits.isNotEmpty()) Text("Remove category limits before switching budget types.",
                    style = MaterialTheme.typography.bodySmall)
                val value = if (percentage) percent else fixed
                OutlinedTextField(value, {
                    if (percentage) percent = it else fixed = it
                    dirty = true
                }, Modifier.fillMaxWidth().testTag("budget-limit"), enabled = !busy,
                    label = { Text(if (percentage) "Percentage (%)" else "Limit (${currencyStyle.mark})") },
                    isError = value.isNotEmpty() && amount == null,
                    supportingText = { Text(if (percentage) "0.01–100%. The limit follows actual income."
                        else "Enter a positive amount with up to two decimal places.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(income, { income = it; dirty = true },
                    Modifier.fillMaxWidth().testTag("budget-income"), enabled = !busy,
                    label = { Text("Planned income (${currencyStyle.mark}, optional)") }, isError = badIncome,
                    supportingText = { Text(if (badIncome) "Enter zero or a positive amount." else "Used to estimate planned savings.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(day, { day = it; dirty = true },
                    Modifier.fillMaxWidth().testTag("budget-day"), enabled = !busy,
                    label = { Text("Cycle start day") }, isError = dayNumber == null,
                    supportingText = { Text(if (dayNumber == null) "Enter a day from 1 to 31."
                        else ReportPeriod.monthly(month, dayNumber).label()) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                if (draft != null && planned != null) {
                    val savings = planned.poisha.toBigInteger() - draft.limit(planned.poisha.toBigInteger())
                    AmountLine("Planned savings", displayPoisha(savings), LocalContentColor.current)
                }
                HorizontalDivider()
                LimitEditor(choices, limits, percentage, capacity, busy) {
                    limits = it
                    dirty = true
                }
                HorizontalDivider()
                RolloverEditor(modeIn, capText, badCap, !busy,
                    select = { modeIn = it; dirty = true },
                    change = { capText = it; dirty = true })
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("budget-repeat")
                    .toggleable(repeat, enabled = !busy, role = Role.Switch) { repeat = it; dirty = true },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (hasTemplate) "Replace repeating plan" else "Repeat monthly", Modifier.weight(1f))
                    Switch(repeat, null)
                }
                Text(if (repeat) "Apply to future cycles only. Saved months stay unchanged."
                    else "Save only this month. Repeating settings stay unchanged.",
                    style = MaterialTheme.typography.bodySmall)
            }
            if (over) Text("Reduce category limits to fit the budget.", color = MaterialTheme.colorScheme.error)
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            Button({ if (draft != null) save(draft, repeat) },
                Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("budget-save"),
                enabled = draft != null && !busy) {
                Text(if (mode == Editor.EDIT) "Save changes" else "Save budget")
            }
        }
        if (discard) DiscardDialog(cancel) { discard = false }
    }
}
