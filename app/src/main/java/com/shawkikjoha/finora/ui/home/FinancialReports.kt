package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.ui.components.ChoiceRows

import com.shawkikjoha.finora.ui.components.ChoiceLabel

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.FeaturePage
import com.shawkikjoha.finora.ui.budgets.label
import com.shawkikjoha.finora.ui.components.DayPicker
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

internal enum class ReportSection(val title: String) {
    FUNDS("Cash flow & accounts"), CATEGORY("Income & expenses by category"), BUDGET("Budgets"),
    SAVINGS("Savings & goals"), DEBT("Debt & lending"), ASSETS("Investments & assets"), WORTH("Net worth")
}

private class ReportLoad(
    val data: FinancialReport? = null, val cycles: List<BudgetProgress> = emptyList(),
    val failed: Boolean = false,
)

@Composable
private fun <T> Choice(label: String, options: Map<T, String>, select: (T) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ show = true }) { Text(label); Spacer(Modifier.width(8.dp)); Text("▾") }
        DropdownMenu(expanded = show, onDismissRequest = { show = false }) {
            options.forEach { (key, value) ->
                DropdownMenuItem(text = { Text(value) }, onClick = { show = false; select(key) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinancialReports(today: LocalDate, zone: ZoneId, close: () -> Unit) {
    val repo = LocalWealth.current
    var range by rememberSaveable { mutableStateOf(StatementRange.MONTH) }
    var section by rememberSaveable { mutableStateOf(ReportSection.FUNDS) }
    var anchor by rememberSaveable { mutableStateOf<Long?>(null) }
    var from by rememberSaveable { mutableLongStateOf(today.withDayOfMonth(1).toEpochDay()) }
    var picker by rememberSaveable { mutableIntStateOf(0) }
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val period = range.period(anchor?.let(LocalDate::ofEpochDay) ?: today, today, LocalDate.ofEpochDay(from))
    val comparison = range.comparison(period)
    val budget = section == ReportSection.BUDGET
    val load = key(repo, comparison, zone, today, retry, budget) {
        remember {
            val source = repo.observeAnalytics(comparison)
            val reports = if (budget) {
                combine(source, repo.insightBudgets.timeline(zone, today)) { report, cycles ->
                    ReportLoad(report, cycles.values.filter {
                        it.plan.period.start < period.endExclusive && it.plan.period.endExclusive > period.start
                    }.reversed())
                }
            } else source.map { ReportLoad(it) }
            reports.flowOn(Dispatchers.Default).catch { emit(ReportLoad(failed = true)) }
        }.collectAsStateWithLifecycle(ReportLoad()).value
    }
    val report = load.data
    val book = report?.selected?.statements
    val filtered = section == ReportSection.FUNDS || section == ReportSection.CATEGORY
    val id = account?.takeIf { filtered && book?.labels?.containsKey(it) == true }
    FeaturePage(close) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Financial reports", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(close) { Text("Close") }
            }
            key(section, comparison, id) {
                var expanded by rememberSaveable { mutableStateOf<String?>(null) }
                val toggle: (String) -> Unit = { expanded = if (expanded == it) null else it }
                LazyColumn(Modifier.fillMaxSize().testTag(if (report == null) "report-loading" else "report-list"),
                    contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        ChoiceRows {
                            StatementRange.entries.forEach { option ->
                                FilterChip(range == option, {
                                    anchor = period.endExclusive.minusDays(1).takeUnless { it == today }?.toEpochDay()
                                    from = period.start.toEpochDay()
                                    range = option
                                }, { ChoiceLabel(when (option) {
                                    StatementRange.MONTH -> "Monthly"
                                    StatementRange.YEAR -> "Annual"
                                    StatementRange.CUSTOM -> "Custom"
                                }) }, Modifier.testTag("report-" + option.name))
                            }
                        }
                        val end = period.endExclusive.minusDays(1)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (range == StatementRange.CUSTOM) {
                                OutlinedButton({ picker = 1 }, Modifier.fillMaxWidth()) { Text("From " + chartDate(period.start)) }
                                OutlinedButton({ picker = 2 }, Modifier.fillMaxWidth()) { Text("To " + chartDate(end)) }
                            } else {
                                OutlinedButton({ picker = 2 }, Modifier.fillMaxWidth()) { Text(period.label()) }
                            }
                            if (end < today) TextButton({ anchor = null }) { Text(if (range == StatementRange.CUSTOM) "Through today" else "Current") }
                        }
                        Text("Compared with " + comparison.previous.label(), style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Choice(section.title, ReportSection.entries.associateWith { it.title }) { section = it }
                            if (book != null && filtered && book.labels.isNotEmpty()) {
                                Choice(book.labels[id] ?: "All accounts",
                                    mapOf<String?, String>(null to "All accounts") + book.labels) { account = it }
                            }
                        }
                    }
                    if (report == null) {
                        item {
                            if (load.failed) TextButton({ retry++ }) { Text("Could not load report. Retry") }
                            else CircularProgressIndicator()
                        }
                        return@LazyColumn
                    }
                    val current = report.selected
                    val old = report.previous
                    val funds = current.statements.individual[id] ?: current.statements.all
                    val prior = if (id == null) old.statements.all else old.statements.individual[id]
                    when (section) {
                        ReportSection.FUNDS -> fundsReport(funds, prior, expanded, toggle)
                        ReportSection.CATEGORY -> categoryReport(funds, prior, expanded, toggle)
                        ReportSection.BUDGET -> budgetReport(load.cycles, current, old, expanded, toggle)
                        else -> {
                            wealthResults(current, old, section)
                            val kinds = when (section) {
                                ReportSection.ASSETS -> listOf(TransactionKind.ASSET_BUY, TransactionKind.ASSET_SALE,
                                    TransactionKind.METAL_BUY, TransactionKind.METAL_SALE)
                                ReportSection.DEBT -> listOf(TransactionKind.LOAN_IN, TransactionKind.LOAN_OUT)
                                else -> emptyList()
                            }
                            for (kind in kinds) {
                                val rows = funds.byKind[kind].orEmpty()
                                if (rows.isNotEmpty()) entries(kind.name, kind.title(), rows, expanded, toggle)
                            }
                        }
                    }
                }
            }
        }
        if (picker != 0) {
            val last = period.endExclusive.minusDays(1)
            DayPicker(if (picker == 1) period.start else last, { picker = 0 }, latest = today) { day ->
                if (picker == 1) {
                    from = day.toEpochDay()
                    if (day > last) anchor = from
                } else {
                    anchor = day.toEpochDay()
                    from = minOf(from, day.toEpochDay())
                }
                picker = 0
            }
        }
    }
}

private fun TransactionKind.title() = name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

private fun LazyListScope.entries(
    key: String, title: String, lines: List<FundsLine>, expanded: String?, toggle: (String) -> Unit,
    previous: BigInteger? = null,
) {
    val open = key == expanded
    item {
        OutlinedCard(onClick = { toggle(key) }, enabled = lines.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().testTag("report-group-" + key)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Metric(title, lines.sumOf { it.row.amount }.money())
                if (previous != null) Metric("Previous", previous.money())
                Text(when {
                    lines.isEmpty() -> "No entries"
                    open -> "Hide entries"
                    lines.size == 1 -> "Show 1 entry"
                    else -> "Show " + lines.size + " entries"
                }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (open) items(lines, key = { it.entry.id }) { line ->
        val row = line.row
        val route = row.account + (line.destination?.let { " → " + it } ?: "")
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Metric(route, row.amount.money())
            Text(chartDate(row.date) + " · " + if (line.entry.kind.principal || line.destination != null)
                line.entry.kind.title() else row.category, style = MaterialTheme.typography.bodySmall)
            row.transaction.description?.takeIf { it.isNotBlank() }?.let { Text(it) }
        }
    }
}

private fun LazyListScope.fundsReport(
    funds: FundsStatement, prior: FundsStatement?, expanded: String?, toggle: (String) -> Unit,
) {
    item {
        AnalysisPanel("Cash flow") {
            Metric("Income", funds.income.money())
            Metric("Expenses", funds.expenses.money())
            Metric("Net cash flow", (funds.income - funds.expenses).money())
            if (prior == null) Text("Account opened this period.")
            else Metric("Previous net", (prior.income - prior.expenses).money())
        }
    }
    item {
        AnalysisPanel("Funds reconciliation") {
            Metric("Opening funds", funds.opening.money())
            Metric("New account balances", funds.introduced.money())
            Metric("Net cash flow", (funds.income - funds.expenses).money())
            Metric("Net principal", funds.principal.money())
            Metric("Net transfers", funds.transfers.money())
            HorizontalDivider()
            Metric("Closing funds", funds.closing.money())
            if (funds.difference.signum() != 0) Metric("Unreconciled difference", funds.difference.money())
            else Text("Balances reconcile", style = MaterialTheme.typography.labelLarge)
        }
    }
    if (funds.lines.isEmpty()) item { Text("No posted entries in this period.") }
    for (kind in TransactionKind.entries) {
        val lines = funds.byKind[kind].orEmpty()
        val previous = prior?.byKind?.get(kind).orEmpty()
        if (lines.isNotEmpty() || previous.isNotEmpty()) {
            entries(kind.name, kind.title(), lines, expanded, toggle, previous.sumOf { it.row.amount })
        }
    }
}

private fun LazyListScope.categoryReport(
    funds: FundsStatement, prior: FundsStatement?, expanded: String?, toggle: (String) -> Unit,
) {
    for (kind in listOf(TransactionKind.INCOME, TransactionKind.EXPENSE)) {
        val groups = funds.byKind[kind].orEmpty().groupBy { it.entry.categoryId }
        val old = prior?.byKind?.get(kind).orEmpty().groupBy { it.entry.categoryId }
        item { Text(kind.title(), style = MaterialTheme.typography.titleMedium) }
        if (groups.isEmpty() && old.isEmpty()) item { Text("No entries in either period.") }
        for (id in groups.keys + old.keys) {
            val rows = groups[id].orEmpty()
            val previous = old[id].orEmpty()
            val title = (rows.firstOrNull() ?: previous.first()).row.category
            entries(kind.name + ":" + id, title, rows, expanded, toggle, previous.sumOf { it.row.amount })
        }
    }
}

private fun LazyListScope.budgetReport(
    cycles: List<BudgetProgress>, current: FinancialPeriod, old: FinancialPeriod,
    expanded: String?, toggle: (String) -> Unit,
) {
    item {
        AnalysisPanel("Spending in selected dates") {
            Metric("Actual", current.spending.total.money())
            Metric("Previous", old.spending.total.money())
            Text("Each saved budget below shows its full cycle, including days outside your selection.")
        }
    }
    if (cycles.isEmpty()) item { Text("No saved budget overlaps these dates.") }
    items(cycles) { cycle ->
        AnalysisPanel(cycle.plan.period.label() + if (cycle.plan.archived) " · Archived" else "") {
            Metric("Base budget", cycle.base.money())
            Metric("Rollover", cycle.carry.money())
            Metric("Adjusted budget", cycle.adjusted.money())
            Metric("Cycle spending", cycle.analytics.totals.expenses.money())
            Metric("Remaining", cycle.remaining.money())
        }
    }
    entries("budget", "Selected expenses", current.statements.all.byKind[TransactionKind.EXPENSE].orEmpty(),
        expanded, toggle)
}
