package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.ui.components.ChoiceRows
import com.shawkikjoha.finora.ui.components.ChoiceChip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.FeaturePage
import com.shawkikjoha.finora.ui.budgets.label
import com.shawkikjoha.finora.ui.components.AmountLine
import com.shawkikjoha.finora.ui.components.DayPicker
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

private enum class SectionChoice(val title: String) { SPENDING("Spending"), INCOME("Income"), WEALTH("Wealth") }
internal fun BigInteger?.money() = this?.let { displayPoisha(it) } ?: "Incomplete"
private fun BigInteger.growth(old: BigInteger) = (this - old).rateOf(old)?.let {
    if (this > old) "+$it" else it
} ?: "No positive baseline"

@Composable
internal fun Metric(name: String, value: String) {
    AmountLine(name, value, LocalContentColor.current)
}

@Composable
internal fun AnalysisPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

private data class Result(val report: FinancialReport? = null, val failed: Boolean = false)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdvancedAnalytics(close: () -> Unit) {
    val repo = LocalWealth.current
    val calendar by remember {
        flow {
            while (true) {
                val zone = ZoneId.systemDefault()
                emit(zone to LocalDate.now(zone))
                delay(60000L)
            }
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(ZoneId.systemDefault() to LocalDate.now())
    val today = calendar.second
    val weekStart = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    var range by rememberSaveable { mutableStateOf(AnalysisRange.MONTH) }
    var section by rememberSaveable { mutableStateOf(SectionChoice.SPENDING) }
    var elapsed by rememberSaveable { mutableStateOf(true) }
    var start by rememberSaveable { mutableLongStateOf(today.withDayOfMonth(1).toEpochDay()) }
    var end by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var picker by rememberSaveable { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    var breakdown by rememberSaveable { mutableStateOf(Breakdown.CATEGORY) }
    val first = minOf(today, LocalDate.ofEpochDay(start))
    val last = minOf(today, LocalDate.ofEpochDay(end))
    val comparison = range.compare(today, weekStart, elapsed, ReportPeriod(first, last.plusDays(1)))
    val state by remember(repo, comparison, retry, calendar) {
        repo.observeAnalytics(comparison).map { Result(it) }
            .onStart { emit(Result()) }.catch { emit(Result(failed = true)) }
    }.collectAsStateWithLifecycle(Result())
    var details by remember { mutableStateOf<AnalysisGroup?>(null) }
    val report = state.report?.takeIf { it.selected.period == comparison.selected && it.previous.period == comparison.previous }
    val activeFlow = when (section) {
        SectionChoice.INCOME -> report?.selected?.income
        SectionChoice.SPENDING -> report?.selected?.spending
        SectionChoice.WEALTH -> null
    }
    val buckets = key(activeFlow, breakdown) {
        produceState(initialValue = emptyList<AnalysisGroup>()) {
            if (activeFlow != null) value = withContext(Dispatchers.Default) {
                activeFlow.groups(breakdown, comparison.weekStart)
            }
        }.value
    }
    LaunchedEffect(report) { details = null }
    val list = rememberLazyListState()
    val back: () -> Unit = { if (details != null) details = null else close() }
    FeaturePage(back, leave = close) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (details == null) "Advanced analytics" else "Transactions",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(back) { Text(if (details == null) "Close" else "Back") }
            }
            val group = details
            if (group != null) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                    item {
                        Text(comparison.selected.label())
                        Metric(group.label, group.total.money())
                    }
                    items(group.rows, key = { it.transaction.entry.id }) { row ->
                        AnalysisPanel(row.category) {
                            Metric(row.account, row.amount.money())
                            Text(chartDate(row.date), style = MaterialTheme.typography.bodySmall)
                            row.transaction.description?.takeIf { it.isNotBlank() }?.let { Text(it) }
                        }
                    }
                }
            } else LazyColumn(Modifier.testTag(if (buckets.isNotEmpty()) "analytics-groups" else "analytics-list"), state = list,
                verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                item {
                    ChoiceRows {
                        AnalysisRange.entries.forEach { option ->
                            ChoiceChip(option.name.lowercase().replaceFirstChar { it.uppercase() }, range == option,
                                Modifier.testTag("analytics-" + option.name)) { range = option }
                        }
                    }
                    if (range == AnalysisRange.CUSTOM) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ picker = 1 }, Modifier.fillMaxWidth()) { Text("From ${chartDate(first)}") }
                            OutlinedButton({ picker = 2 }, Modifier.fillMaxWidth()) { Text("To ${chartDate(last)}") }
                        }
                    } else if (range != AnalysisRange.TODAY) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Compare equal elapsed days", Modifier.weight(1f))
                            Switch(elapsed, { elapsed = it }, Modifier.testTag("analytics-elapsed"))
                        }
                    }
                    Text(comparison.selected.label(), style = MaterialTheme.typography.titleSmall)
                    Text("vs " + comparison.previous.label(), style = MaterialTheme.typography.bodySmall)
                    ChoiceRows {
                        SectionChoice.entries.forEach { option ->
                            ChoiceChip(option.title, section == option, Modifier.testTag("analytics-" + option.name)) {
                                section = option
                            }
                        }
                    }
                }
                if (report == null) {
                    item {
                        if (state.failed) TextButton({ retry++ }) { Text("Could not calculate analytics. Retry") }
                        else CircularProgressIndicator()
                    }
                    return@LazyColumn
                }
                val current = report.selected
                val old = report.previous
                if (section == SectionChoice.WEALTH) {
                    wealthResults(current, old)
                } else {
                    val income = section == SectionChoice.INCOME
                    val flow = if (income) current.income else current.spending
                    val prior = if (income) old.income else old.spending
                    item {
                        AnalysisPanel(section.title + " · " + flow.rows.size + " entries") {
                            AmountLine("Total", flow.total.money(), LocalContentColor.current,
                                Modifier.testTag("analytics-total"), emphasized = true)
                            Metric("Previous", prior.total.money())
                            Metric("Change", (flow.total - prior.total).money())
                            Metric("Growth", flow.total.growth(prior.total))
                            Metric("Daily average", flow.daily.money())
                            Metric("Per entry", flow.average?.money() ?: "—")
                            Metric("Months with entries", "${flow.activeMonths} of ${flow.months}")
                            if (flow.months > 1 && flow.rows.isNotEmpty()) {
                                Metric("Monthly average", flow.total.mean(flow.months).money())
                                flow.highest?.let { Metric("Highest · " + it.first, it.second.money()) }
                                flow.lowest?.let { Metric("Lowest · " + it.first, it.second.money()) }
                                Text("Includes partial months and months with no entries.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (flow.rows.isEmpty()) {
                        item { Text("No recorded " + section.title.lowercase() + " in this period.") }
                        return@LazyColumn
                    }
                    item {
                        var choosing by rememberSaveable { mutableStateOf(false) }
                        fun label(option: Breakdown) = when (option) {
                            Breakdown.NOTE -> if (income) "Source by note" else "Note"
                            Breakdown.WEEKEND -> "Weekday vs weekend"
                            Breakdown.FREQUENCY -> "Most frequent"
                            Breakdown.TOP_DAYS -> "Top days"
                            Breakdown.LARGEST -> "Largest entries"
                            else -> option.name.lowercase().replaceFirstChar { it.uppercase() }
                        }
                        OutlinedButton({ choosing = true }, Modifier.fillMaxWidth().testTag("analytics-breakdown")) {
                            Text("Breakdown · " + label(breakdown), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Icon(painterResource(R.drawable.ic_activity_expand), null)
                        }
                        if (choosing) AlertDialog(onDismissRequest = { choosing = false },
                            title = { Text("Breakdown") },
                            text = {
                                Column(Modifier.verticalScroll(rememberScrollState())) {
                                    Breakdown.entries.forEach { option ->
                                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                            .selectable(option == breakdown, role = Role.RadioButton) {
                                                breakdown = option
                                                choosing = false
                                            }, verticalAlignment = Alignment.CenterVertically) {
                                            RadioButton(option == breakdown, null)
                                            Text(label(option), Modifier.padding(start = 12.dp))
                                        }
                                    }
                                }
                            }, confirmButton = { TextButton({ choosing = false }) { Text("Cancel") } })
                        Text(when (breakdown) {
                            Breakdown.NOTE -> "Grouped by exact transaction note. Select a row for details."
                            Breakdown.WEEK -> "Week starting · only dates in the selected range count"
                            Breakdown.FREQUENCY -> "Ranked by number of entries per category"
                            else -> "Select a row to see its transactions."
                        }, style = MaterialTheme.typography.bodySmall)
                    }
                    items(buckets) { bucket ->
                        OutlinedCard(modifier = Modifier.testTag("analytics-group"), onClick = { details = bucket }, enabled = bucket.rows.isNotEmpty()) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Metric(bucket.label, bucket.total.money())
                                Text("${bucket.rows.size} entries · ${bucket.total.rateOf(flow.total)}",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        if (picker != 0) DayPicker(if (picker == 1) first else last, { picker = 0 }, latest = today) {
            if (picker == 1) {
                start = it.toEpochDay()
                end = maxOf(end, start)
            } else {
                end = it.toEpochDay()
                start = minOf(start, end)
            }
            picker = 0
        }
    }
}

internal fun androidx.compose.foundation.lazy.LazyListScope.wealthResults(
    current: FinancialPeriod, old: FinancialPeriod, section: ReportSection? = null,
) {
    val start = current.opening
    val end = current.closing
    val a = start.summary
    val b = end.summary
    if (section == null || section == ReportSection.SAVINGS) item {
        AnalysisPanel("Savings and cash flow") {
            Metric("Net cash flow", current.net.money())
            Metric("Savings rate", current.savingsRate ?: "No income")
            Metric("Previous rate", old.savingsRate ?: "No income")
            Metric("Net saved", current.netSaved.money())
            Metric("Previous net saved", old.netSaved.money())
            Metric("DPS contributions", current.dps.money())
            Metric("Previous contributions", old.dps.money())
            Text("Rate uses income less expenses as a share of income. Net saved tracks movements into and out of active savings and deposits.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if (section == null || section == ReportSection.WORTH) item {
        AnalysisPanel("Net worth") {
            Metric("Opening", a.netWide.money())
            Metric("Closing", b.netWide.money())
            Metric("Change", current.change.money())
            Metric("Previous change", old.change.money())
            val opening = a.netWide
            val closing = b.netWide
            if (opening != null && closing != null) Metric("Growth", closing.growth(opening))
            else Text("Missing prices prevent a complete valuation.")
            if (start.staleMetalIds.isNotEmpty() || end.staleMetalIds.isNotEmpty()) Text("Some metal prices are over 30 days old.")
            Text("Reconstructed from the current ledger and recorded valuations.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (section == null || section == ReportSection.ASSETS) item {
        AnalysisPanel("Asset allocation · opening → closing") {
            fun share(value: BigInteger, total: BigInteger?): String =
                if (value.signum() < 0 || total == null) "—" else value.rateOf(total) ?: "—"
            @Composable fun position(name: String, first: BigInteger, last: BigInteger) {
                Metric(name, (last - first).money())
                Text(share(first, a.assetsWide) + " → " + share(last, b.assetsWide), style = MaterialTheme.typography.bodySmall)
            }
            if (a.funds < Bdt.ZERO || b.funds < Bdt.ZERO || a.assetsWide == null || b.assetsWide == null) {
                Text("Allocation shares unavailable with negative funds or missing prices.")
                Metric("Change in funds", (b.funds.poisha.toBigInteger() - a.funds.poisha.toBigInteger()).money())
            } else {
                position("Funds", a.funds.poisha.toBigInteger(), b.funds.poisha.toBigInteger())
                position("Precious metals", start.metals, end.metals)
                position("Other holdings", a.pricedAssets.poisha.toBigInteger() - start.metals,
                    b.pricedAssets.poisha.toBigInteger() - end.metals)
                position("Receivables", a.receivables.poisha.toBigInteger(), b.receivables.poisha.toBigInteger())
            }
            Text("Amounts show changes. Shares use total assets.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (section == null || section == ReportSection.ASSETS) item {
        AnalysisPanel("Investment performance") {
            Metric("Realized gain or loss", current.realized.money())
            Metric("Previous realized", old.realized.money())
            Metric("Unrealized at start", start.unrealized.money())
            Metric("Unrealized at end", end.unrealized.money())
            Metric("Dividends", current.dividends.money())
            Metric("Previous dividends", old.dividends.money())
        }
    }
    if (section == null || section == ReportSection.DEBT) item {
        AnalysisPanel("Debt and lending") {
            Metric("Opening debt", a.liabilities.displayAmount())
            Metric("Closing debt", b.liabilities.displayAmount())
            Metric("Debt change", (b.liabilities.poisha.toBigInteger() - a.liabilities.poisha.toBigInteger()).money())
            Metric("Principal repaid", current.repaid.money())
            Metric("Previously repaid", old.repaid.money())
            Metric("Principal collected", current.recovered.money())
            Metric("Previously collected", old.recovered.money())
            Metric("Still receivable", b.receivables.displayAmount())
            Text("Principal payments exclude interest, fees and write-offs.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (section != null && section != ReportSection.SAVINGS) return
    item { Text("Goal progress", style = MaterialTheme.typography.titleMedium) }
    if (current.goals.isEmpty()) item { Text("No goal balances at either boundary.") }
    items(current.goals) { goal ->
        AnalysisPanel(goal.name) {
            Metric("Opening", goal.before.money())
            Metric("Closing", goal.after.money())
            Metric("Current target", goal.target.displayAmount())
            Metric("Progress", goal.before.rateOf(goal.target.poisha.toBigInteger()) + " → " +
                goal.after.rateOf(goal.target.poisha.toBigInteger()))
        }
    }
}
