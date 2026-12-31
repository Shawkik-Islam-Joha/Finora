package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.displayAmount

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
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.AmountLine
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch

internal enum class GoalAction { NEW, EDIT, ADD, RELEASE, WITHDRAW, MOVE, ARCHIVE, RESTORE, PAUSE, RESUME, COMPLETE, REOPEN }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GoalScreen(goals: GoalRepository, wealth: WealthRepository, transactions: TransactionRepository, initialId: String? = null, close: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    var archived by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(initialId) }
    var form by rememberSaveable { mutableStateOf<GoalAction?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val back = { if (selected != null) selected = null else close() }
    FeaturePage(back, leave = close, busy = busy) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.financial_goals), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton({ back() }) { Text(stringResource(if (selected == null) R.string.sv_close else R.string.goal_back)) }
                }
                val all = remember(goals) { goals.observe().catch { failed = true } }
                    .collectAsStateWithLifecycle(null).value
                // Listing goals needs only the goal records. Avoid reading the entire
                // transaction history until a detail page or form needs balances.
                val needsLedger = selected != null || form != null
                val data = if (all != null && needsLedger) {
                    remember(transactions) { transactions.observeOverview().catch { failed = true } }
                        .collectAsStateWithLifecycle(null).value
                } else null
                if (failed) Text(stringResource(R.string.sv_load_error))
                else if (all == null || (needsLedger && data == null)) CircularProgressIndicator()
                else {
                    val row = selected?.let { id -> all.find { it.goal.id == id } }
                    val zone = ZoneId.systemDefault()
                    val today = LocalDate.now(zone)
                    val launch: (GoalAction) -> Unit = { error = false; form = it }
                    if (row == null) {
                        val visible = remember(all, archived) { all.filter { it.goal.archived == archived } }
                        WealthList(R.string.goal_new, "new-goal", !archived, { launch(GoalAction.NEW) }) {
                            item {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(!archived, { archived = false }, { Text(stringResource(R.string.active_accounts), Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }, Modifier.weight(1f))
                                    FilterChip(archived, { archived = true }, { Text(stringResource(R.string.archived_accounts), Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }, Modifier.weight(1f))
                                }
                            }
                            if (visible.isEmpty()) item { Text(stringResource(if (archived) R.string.goal_no_archive else R.string.goal_empty)) }
                            items(visible, key = { it.goal.id }) { record ->
                                Card(onClick = { selected = record.goal.id }) { GoalHeader(record) }
                            }
                        }
                    } else GoalDetails(row, requireNotNull(data), today, zone, launch)
                    form?.let { action ->
                        if (action == GoalAction.NEW || row != null) key(action, selected) {
                            GoalForm(action, row, all, requireNotNull(data), goals, wealth, busy, error,
                                { if (!busy) form = null }) { operation ->
                                if (!busy) {
                                    busy = true
                                    scope.launch {
                                        try {
                                            operation()
                                            form = null
                                            if (action == GoalAction.ARCHIVE || action == GoalAction.RESTORE) selected = null
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            error = true
                                        } finally {
                                            busy = false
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
}

@Composable
private fun GoalHeader(record: GoalRecord) {
    val goal = record.goal
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AccountAvatar(iconFor(goal.icon, AccountType.SAVINGS), goal.color)
            Column {
                Text(goal.name, style = MaterialTheme.typography.titleLarge)
                Text(listOf(goal.type.label(), goal.priority.label(), goal.status.label()).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        com.shawkikjoha.finora.ui.components.WealthProgress(goal.name, record.saved.poisha.toDouble() / goal.target.poisha)
        AmountLine(record.saved.displayAmount(), stringResource(R.string.goal_of, goal.target.displayAmount()), LocalContentColor.current, emphasized = true)
        Text(goal.deadline?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) ?: stringResource(R.string.goal_no_date))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalDetails(record: GoalRecord, data: FinanceOverview, today: LocalDate, zone: ZoneId, open: (GoalAction) -> Unit) {
    val goal = record.goal
    val plan by produceState<GoalPlan?>(null, record, today, zone) {
        value = withContext(Dispatchers.Default) { record.plan(today, zone) }
    }
    val names = remember(data.accounts) { data.accounts.rows.associate { it.account.id to it.account.name } }
    val stamp = remember(zone) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(zone) }
    LazyColumn(Modifier.testTag("goal-details"), verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp)) {
        item { Card { GoalHeader(record) } }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val actions = buildList {
                    if (goal.archived) add(GoalAction.RESTORE)
                    else {
                        if (goal.status == GoalStatus.ACTIVE) add(GoalAction.ADD)
                        if (record.saved > Bdt.ZERO) addAll(listOf(GoalAction.RELEASE, GoalAction.WITHDRAW, GoalAction.MOVE))
                        if (goal.status == GoalStatus.COMPLETE) add(GoalAction.REOPEN)
                        else {
                            add(GoalAction.EDIT)
                            if (record.saved >= goal.target) add(GoalAction.COMPLETE)
                            add(if (goal.status == GoalStatus.ACTIVE) GoalAction.PAUSE else GoalAction.RESUME)
                        }
                        if (record.saved == Bdt.ZERO) add(GoalAction.ARCHIVE)
                    }
                }
                actions.forEach { action ->
                    FilledTonalButton({ open(action) }, Modifier.testTag("goal-" + action.name)) { Text(action.label()) }
                }
            }
        }
        item {
            plan?.let { p ->
                OutlinedCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GoalLine(R.string.goal_remaining, p.remaining)
                        if (p.extra > Bdt.ZERO) GoalLine(R.string.goal_extra, p.extra)
                        when {
                            p.remaining == Bdt.ZERO -> Text(stringResource(R.string.goal_reached))
                            goal.archived -> Unit
                            goal.status == GoalStatus.PAUSED -> Text(stringResource(R.string.goal_paused))
                            else -> {
                                if (goal.deadline != null && goal.deadline <= today) {
                                    Text(stringResource(if (goal.deadline == today) R.string.goal_today else R.string.goal_overdue))
                                }
                                p.daily?.let { GoalLine(R.string.goal_daily, it) }
                                p.weekly?.let { GoalLine(R.string.goal_weekly, it) }
                                p.monthly?.let { GoalLine(R.string.goal_monthly, it) }
                                p.shortfall?.let { GoalLine(R.string.goal_shortfall, it) }
                                Text(if (p.estimated == null) stringResource(R.string.goal_no_pace)
                                    else stringResource(R.string.goal_estimate, p.estimated.toString()))
                            }
                        }
                    }
                }
            }
        }
        item {
            goal.notes?.let { Text(it) }
            goal.preferred?.let { Text(stringResource(R.string.goal_preferred, names[it].orEmpty())) }
            record.balances.forEach { (id, amount) -> AmountLine(names[id].orEmpty(), amount.displayAmount(), LocalContentColor.current) }
            if (record.saved > Bdt.ZERO) Text(stringResource(R.string.goal_archive_hint), style = MaterialTheme.typography.bodySmall)
        }
        item { Text(stringResource(R.string.goal_history), style = MaterialTheme.typography.titleMedium) }
        if (record.history.isEmpty()) item { Text(stringResource(R.string.goal_no_history)) }
        items(record.history, key = { it.eventId }) { event ->
            Column {
                AmountLine(names[event.accountId].orEmpty(), (if (event.delta > Bdt.ZERO) "+" else "") + event.delta.displayAmount(), LocalContentColor.current)
                val kind = when {
                    event.peer != null -> stringResource(R.string.goal_peer, event.peer)
                    event.transfer -> stringResource(R.string.goal_transfer)
                    else -> stringResource(R.string.goal_reservation)
                }
                Text(kind + " · " + stamp.format(Instant.ofEpochMilli(event.millis)), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun GoalLine(label: Int, amount: Bdt) = AmountLine(stringResource(label), amount.displayAmount(), LocalContentColor.current)
