package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.ui.components.ChoiceRows

import com.shawkikjoha.finora.ui.components.ChoiceLabel

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import com.shawkikjoha.finora.ui.components.WealthProgress
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.data.repository.RoomWealthRepository
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.accounts.monthlyTarget
import com.shawkikjoha.finora.ui.accounts.savingsStore
import com.shawkikjoha.finora.ui.components.AmountLine
import com.shawkikjoha.finora.ui.components.DayPicker
import java.math.BigInteger
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

internal val LocalWealth = staticCompositionLocalOf<RoomWealthRepository> { error("Missing wealth repository") }

internal data class DashboardState(val data: WealthDashboardData? = null, val failed: Boolean = false)

@Composable
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun dashboardState(date: LocalDate?, history: Boolean, retry: Int = 0, start: LocalDate? = null): DashboardState {
    val wealth = LocalWealth.current
    return key(date, history, retry, start) {
        val source = remember(wealth) {
            flow {
                while (true) {
                    emit(LocalDate.now())
                    delay(60_000)
                }
            }.distinctUntilChanged().flatMapLatest { wealth.observeDashboard(date, history, start) }
                .map { DashboardState(it) }.catch { emit(DashboardState(failed = true)) }
        }
        source.collectAsStateWithLifecycle(DashboardState()).value
    }
}

private val dateFormat = DateTimeFormatter.ofPattern("d MMM uuuu")
private fun LocalDate.label() = format(dateFormat)
private fun BigInteger.moneyText() = displayPoisha(this)

@Composable
internal fun Panel(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
internal fun Line(label: String, amount: String, strong: Boolean = false) {
    AmountLine(label, amount, LocalContentColor.current, emphasized = strong)
}

@Composable
private fun Worth(data: WealthDashboardData) {
    val totals = data.point.summary
    Text(totals.netWide?.moneyText() ?: "Incomplete", Modifier.testTag("wealth-net"),
        style = MaterialTheme.typography.headlineMedium)
    if (data.staleMetals.isNotEmpty()) {
        Text("Metal prices over 30 days old · " + data.staleMetals.joinToString(limit = 3),
            color = MaterialTheme.colorScheme.error)
    }
    if (data.missing.isNotEmpty()) {
        Text("Missing prices · " + data.missing.joinToString(limit = 3), color = MaterialTheme.colorScheme.error)
    } else {
        Text("Estimate using the latest recorded prices through " + data.point.date.label(),
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Savings(data: WealthDashboardData) {
    val store = LocalContext.current.applicationContext.savingsStore
    val target by remember(store) {
        store.data.map { it[monthlyTarget]?.let(::Bdt) }.catch { emit(null) }
    }.collectAsStateWithLifecycle(null)
    Line("Active savings", data.point.ledger.savings.displayAmount())
    Line("Reserved for goals", data.reserved.moneyText())
    Line("Net saved this month", data.monthlyNet.moneyText(), true)
    target?.let {
        Line("Monthly target", it.displayAmount())
        if (it.poisha > 0) WealthProgress("Monthly savings", data.monthlyNet.toDouble() / it.poisha)
    }
}

@Composable
private fun Goals(data: WealthDashboardData) {
    if (data.goals.isEmpty()) Text("No goals to display")
    data.goals.take(3).forEach { GoalLine(it) }
    if (data.goals.size > 3) Text(stringResource(R.string.wealth_more, data.goals.size - 3))
}

@Composable
private fun GoalLine(row: GoalProgress) {
    Line(row.label, row.saved.moneyText() + " / " + row.target.displayAmount())
    WealthProgress(row.label, row.saved.toDouble() / row.target.poisha)
}

@Composable
private fun Allocation(data: WealthDashboardData) {
    val point = data.point
    val totals = point.summary
    val colors = MaterialTheme.colorScheme
    val palette = insightPalette()
    val parts = listOf(
        "Available" to point.ledger.available.poisha.toBigInteger(),
        "Regular savings" to point.ledger.savings.poisha.toBigInteger() - data.locked,
        "Locked deposits" to data.locked,
        "Archived" to point.ledger.archived.poisha.toBigInteger(),
        "Precious metals" to point.metals,
        "Other priced holdings" to totals.pricedAssets.poisha.toBigInteger() - point.metals,
        "Money receivable" to totals.receivables.poisha.toBigInteger(),
    ).withIndex().filter { it.value.second.signum() != 0 }
    val total = totals.assetsWide
    val chart = total != null && total.signum() > 0 && parts.all { it.value.second.signum() > 0 } &&
        parts.fold(BigInteger.ZERO) { sum, part -> sum + part.value.second } == total
    var chosen by rememberSaveable(point.date.toEpochDay()) { mutableIntStateOf(-1) }
    val active = parts.indexOfFirst { it.index == chosen }.takeIf { it >= 0 }
    ChartFrame("Asset allocation") { large ->
        if (chart && total != null) {
            InsightDonut(parts.map { it.value.first }, parts.map { it.value.second },
                parts.map { palette[it.index] }, active, { chosen = it?.let { i -> parts[i].index } ?: -1 },
                large, "Total assets")
        }
        parts.forEachIndexed { i, (index, entry) ->
            val (label, amount) = entry
            if (chart && total != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(active == i, onClick = { chosen = if (active == i) -1 else index }),
                    shape = MaterialTheme.shapes.medium,
                    color = if (active == i) colors.surfaceContainerHighest else Color.Transparent
                ) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ChartLegend(label + " · " + (amount.rateOf(total) ?: "—"), amount.moneyText(), palette[index])
                    }
                }
            } else Line(label, amount.moneyText())
        }
        if (parts.isNotEmpty()) HorizontalDivider()
        Line("Total funds", totals.funds.displayAmount(), true)
        Text(when {
            total == null -> "Missing prices. Only recorded balances and priced holdings are shown."
            !chart && parts.isNotEmpty() -> "Allocation chart requires positive, complete asset values."
            else -> "Funds include available, savings, deposits and archived balances. Goals stay within savings."
        }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun Due(row: WealthAgenda, today: LocalDate) {
    val prefix = if (row.date < today) "Past due · " else ""
    Line(prefix + row.date.label() + " · " + row.label, row.amount.displayAmount())
}

@Composable
internal fun WealthCard(section: HomeSection, state: DashboardState?, masked: Boolean) {
    Panel(stringResource(section.label()), Modifier.testTag("home-" + section.name)) {
        val data = state?.data
        when {
            masked -> Text(stringResource(R.string.home_hidden))
            state?.failed == true -> Text("Unable to load. Open Insights to retry.")
            data == null -> Text("Loading…")
            section == HomeSection.WEALTH -> Worth(data)
            section == HomeSection.SAVING -> Savings(data)
            section == HomeSection.GOALS -> Goals(data)
            section == HomeSection.DEBT -> {
                Line("Receivable", data.point.summary.receivables.displayAmount())
                Line("Payable", data.point.summary.liabilities.displayAmount())
            }
            section == HomeSection.DEPOSITS -> {
                Line("Locked deposits", data.locked.moneyText())
                data.agenda.asSequence().filter { it.deposit }.take(3).toList().forEach { Due(it, data.point.date) }
            }
        }
    }
}

private data class ChartLoad(val data: InsightSeries? = null, val failed: Boolean = false)
private data class CycleLoad(val cycles: List<BudgetProgress>? = null, val names: Map<String, String> = emptyMap(), val failed: Boolean = false)

private enum class InsightTab { Overview, Spending, Income, Budgets, Wealth, Reports }

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun WealthDashboard(store: DataStore<Preferences>, modifier: Modifier) {
    val model = viewModel<HomeViewModel> { HomeViewModel(store) }
    val ui by model.state.collectAsStateWithLifecycle()
    val prefs = ui.settings
    val repo = LocalWealth.current
    var tab by rememberSaveable { mutableStateOf(InsightTab.Overview) }
    var health by rememberSaveable { mutableStateOf(false) }
    var reports by rememberSaveable { mutableStateOf(false) }
    var analytics by rememberSaveable { mutableStateOf(false) }
    var budgets by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(AnalysisRange.MONTH) }
    var anchor by rememberSaveable { mutableStateOf<Long?>(null) }
    var customStart by rememberSaveable { mutableStateOf<Long?>(null) }
    var budgetDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val calendar by remember {
        flow {
            while (true) {
                val zone = java.time.ZoneId.systemDefault()
                emit(zone to LocalDate.now(zone))
                delay(60_000)
            }
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(java.time.ZoneId.systemDefault() to LocalDate.now())
    val (zone, today) = calendar
    val chosen = minOf(today, anchor?.let(LocalDate::ofEpochDay) ?: today)
    val weekStart = java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek
    val start = when (mode) {
        AnalysisRange.WEEK -> chosen.with(java.time.temporal.TemporalAdjusters.previousOrSame(weekStart))
        AnalysisRange.CUSTOM -> minOf(chosen, customStart?.let(LocalDate::ofEpochDay) ?: chosen)
        else -> chosen.withDayOfMonth(1)
    }
    val end = if (tab == InsightTab.Budgets) minOf(today, budgetDay?.let(LocalDate::ofEpochDay) ?: today)
        else minOf(today, when (mode) {
            AnalysisRange.WEEK -> start.plusDays(6)
            AnalysisRange.CUSTOM -> chosen
            else -> start.withDayOfMonth(start.lengthOfMonth())
        })
    val date = end.takeIf { it < today }
    val visible = prefs?.masked == false
    if (visible && health) {
        HealthScreen(ReportPeriod(start, end.plusDays(1)), today, zone) { health = false }
        return
    }
    if (visible && reports) {
        FinancialReports(today, zone) { reports = false }
        return
    }
    if (visible && analytics) {
        AdvancedAnalytics { analytics = false }
        return
    }
    if (visible && budgets) {
        com.shawkikjoha.finora.ui.budgets.BudgetScreen(repo.insightBudgets) { budgets = false }
        return
    }
    if (visible && picking) {
        if (tab == InsightTab.Budgets) DayPicker(end, { picking = false }, latest = today) {
            budgetDay = it.toEpochDay()
            picking = false
        } else InsightPeriodDialog(mode, start, end, today, { picking = false }) { period, first, last ->
            mode = period
            customStart = first.toEpochDay()
            anchor = last.takeUnless { it == today && period != AnalysisRange.CUSTOM }?.toEpochDay()
            picking = false
        }
    }
    val showWorth = tab == InsightTab.Wealth || tab == InsightTab.Overview
    val state = if (visible && showWorth) dashboardState(date, true, retry, start) else DashboardState()
    val charts = visible && tab in listOf(InsightTab.Overview, InsightTab.Spending, InsightTab.Income)
    val series = if (charts) key(repo, start, end, zone, retry) {
        remember { repo.charts(start, end, zone).map { ChartLoad(it) }.catch { emit(ChartLoad(failed = true)) } }
            .collectAsStateWithLifecycle(ChartLoad()).value
    } else ChartLoad()
    val rows = if (tab == InsightTab.Income) series.data?.income else series.data?.expenses
    var category by rememberSaveable(tab, start.toEpochDay(), end.toEpochDay()) { mutableStateOf<String?>(null) }
    fun categoryKey(row: InsightCategory) = row.id?.let { "id:$it" } ?: "uncategorized"
    val active = rows?.indexOfFirst { categoryKey(it) == category }?.takeIf { it >= 0 }
    val budgetState = if (visible && tab == InsightTab.Budgets) key(repo, calendar, retry) {
        remember {
            val source = repo.insightBudgets
            combine(source.timeline(zone, today), source.expenseCategories()) { timeline, categories ->
                CycleLoad(timeline.values.toList(), categories.associate { it.id to it.name })
            }.catch { emit(CycleLoad(failed = true)) }
        }.collectAsStateWithLifecycle(CycleLoad()).value
    } else CycleLoad()
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(tab, visible) { list.scrollToItem(0) }
    LazyColumn(modifier.testTag("wealth-list"), state = list, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (ui.failed) item { TextButton({ model.load() }) { Text("Retry preferences") } }
        if (prefs == null) return@LazyColumn
        if (prefs.masked) {
            item {
                Text("Amounts are hidden on Home and Insights.")
                TextButton({ model.save(prefs.copy(masked = false)) }, enabled = !ui.saving,
                    modifier = Modifier.semantics { contentDescription = "Show amounts" }) { Text("Show amounts") }
            }
            return@LazyColumn
        }
        stickyHeader {
            SecondaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp,
                containerColor = MaterialTheme.colorScheme.surface) {
                InsightTab.entries.forEach { option ->
                    Tab(selected = tab == option, onClick = { tab = option },
                        modifier = Modifier.testTag("insight-" + option.name),
                        text = { Text(option.name, maxLines = 1) })
                }
            }
        }
        if (tab == InsightTab.Reports) {
            item {
                Card(onClick = { reports = true }, modifier = Modifier.fillMaxWidth().testTag("financial-reports"),
                    shape = MaterialTheme.shapes.extraLarge) {
                    ListItem(headlineContent = { Text("Financial reports") },
                        supportingContent = { Text("Review monthly, annual or custom statements, budgets and wealth.") },
                        leadingContent = { Icon(painterResource(R.drawable.ic_account_calendar), null) },
                        trailingContent = { Icon(painterResource(R.drawable.ic_category_next), null) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.primaryContainer))
                }
            }
            item {
                Card(onClick = { analytics = true }, modifier = Modifier.fillMaxWidth().testTag("advanced-analytics"),
                    shape = MaterialTheme.shapes.extraLarge) {
                    ListItem(headlineContent = { Text("Advanced analytics") },
                        supportingContent = { Text("Compare periods and inspect the transactions behind each total.") },
                        trailingContent = { Icon(painterResource(R.drawable.ic_category_next), null) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer))
                }
            }
            return@LazyColumn
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton({ picking = true }, Modifier.fillMaxWidth().testTag("insight-date")) {
                    Icon(painterResource(R.drawable.ic_account_calendar), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (tab == InsightTab.Budgets) "Cycle containing " + end.label()
                        else mode.name.lowercase().replaceFirstChar { it.uppercase() } + " · " +
                            if (start == end) end.label() else start.label() + " – " + end.label())
                }
                if (date != null) TextButton({
                    if (tab == InsightTab.Budgets) budgetDay = null
                    else { anchor = null; if (mode == AnalysisRange.CUSTOM) mode = AnalysisRange.MONTH }
                }, Modifier.fillMaxWidth()) { Text(if (tab == InsightTab.Budgets) "Today" else "Current") }
            }
        }
        if (tab == InsightTab.Overview) item {
            FilledTonalButton({ health = true }, Modifier.fillMaxWidth().testTag("health-open")) {
                Text("Financial health & smart insights")
            }
        }
        if (tab == InsightTab.Budgets) {
            item { FilledTonalButton({ budgets = true }, Modifier.fillMaxWidth()) { Text("Manage budgets") } }
            val cycle = budgetState.cycles?.find { it.plan.period.containsDate(end) }
            when {
                budgetState.failed -> item { TextButton({ retry++ }) { Text("Could not load budgets. Retry") } }
                budgetState.cycles == null -> item { CircularProgressIndicator() }
                cycle == null -> item { Text("No budget for this date.") }
                else -> {
                    item {
                        Text("Full cycle · ${cycle.plan.period.start.label()} – ${cycle.plan.period.endExclusive.minusDays(1).label()}")
                        if (cycle.plan.archived) Text("Archived budget")
                        BudgetRing("Monthly budget", cycle.analytics.totals.expenses, cycle.limit, cycle.remaining) {
                            if (cycle.carry.signum() != 0) Line("Rollover", cycle.carry.moneyText())
                            val tracking = BudgetTracking(cycle, today)
                            if (cycle.plan.period.containsDate(today)) {
                                tracking.dailyAllowance?.let { Line("Daily allowance", it.moneyText()) }
                                tracking.projected?.let { Line("Projected spending", it.moneyText()) }
                                tracking.overage?.takeIf { it.signum() > 0 }?.let { Line("Projected overage", it.moneyText()) }
                            }
                        }
                    }
                    items(CategoryBreakdown(cycle).rows.filter { it.limit != null }) { row ->
                        val limit = requireNotNull(row.limit)
                        BudgetRing(budgetState.names[row.id] ?: "Unknown category", row.spent, limit, limit - row.spent)
                    }
                }
            }
            return@LazyColumn
        }
        val data = state.data
        if (showWorth && data == null) {
            item {
                if (state.failed) TextButton({ retry++ }) { Text("Could not load wealth. Retry") }
                else CircularProgressIndicator()
            }
        }
        if (data != null) {
            val totals = data.point.summary
            item {
                Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Net worth", style = MaterialTheme.typography.labelLarge)
                        Worth(data)
                        HorizontalDivider()
                        Line("Total assets", totals.assetsWide?.moneyText() ?: "Incomplete", true)
                        Line("Liabilities", totals.liabilities.displayAmount())
                    }
                }
            }
            if (data.point.ledger.balances.isEmpty() && totals == WealthSummary(Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, emptySet())) {
                item { Text(if (date == null) "Add an account or holding to start tracking wealth." else "No balances on this date.") }
            }
            if (data.missing.size > 3 || data.staleMetals.size > 3) {
                items(data.missing) { Text("Missing price · " + it) }
                items(data.staleMetals) { Text("Stale price · " + it) }
            }
        }
        if (charts) {
            val snapshot = series.data
            when {
                series.failed -> item { TextButton({ retry++ }) { Text("Could not load charts. Retry") } }
                snapshot == null -> item { CircularProgressIndicator() }
                tab == InsightTab.Overview -> item(key = "cash-flow") { MonthlyBars(snapshot, false) }
                else -> {
                    val income = tab == InsightTab.Income
                    val groups = rows.orEmpty()
                    item(key = "category-" + tab.name) {
                        CategoryChart(groups, income, active) { index ->
                            category = index?.let { categoryKey(groups[it]) }
                        }
                    }
                    if (groups.isNotEmpty()) item(key = "daily-" + tab.name) {
                        DailyChart(snapshot, income, active?.let { groups[it] })
                    }
                    item(key = "monthly-" + tab.name) { MonthlyBars(snapshot, stacked = !income, incomeOnly = income) }
                }
            }
        }
        if (data != null) item(key = "balance-history") { WealthLines(data.history + data.point) }
        if (data != null) item(key = "allocation") { Allocation(data) }
        if (tab != InsightTab.Wealth || data == null) return@LazyColumn
        val point = data.point
        item {
            Panel("Holding gains and losses") {
                Line("Realized", point.realized.moneyText())
                Line("Unrealized", point.unrealized?.moneyText() ?: "Incomplete")
                Line("Dividends", point.dividends.moneyText())
            }
        }
        if (date == null) {
            item { Panel("Savings progress") { Savings(data) } }
            item { Section("Financial goals") }
            if (data.goals.isEmpty()) item { Text("No goals to display") }
            items(data.goals, key = { "goal:" + it.id }, contentType = { "goal" }) { goal ->
                Card(Modifier.fillMaxWidth().testTag("progress-" + goal.id), shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { GoalLine(goal) }
                }
            }
            item {
                Panel("Installments and maturities") {
                    if (data.agenda.isEmpty()) Text("No upcoming payments or maturities")
                    else {
                        Text("Next unpaid installments and principal held at maturity. Projected interest is excluded from wealth.")
                    }
                }
            }
            items(data.agenda, contentType = { "due" }) { due ->
                Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.padding(16.dp)) { Due(due, point.date) }
                    }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InsightPeriodDialog(
    initial: AnalysisRange, first: LocalDate, last: LocalDate, today: LocalDate,
    close: () -> Unit, apply: (AnalysisRange, LocalDate, LocalDate) -> Unit,
) {
    var option by rememberSaveable { mutableStateOf(initial) }
    var from by rememberSaveable { mutableLongStateOf(first.toEpochDay()) }
    var to by rememberSaveable { mutableLongStateOf(last.toEpochDay()) }
    var picker by rememberSaveable { mutableIntStateOf(0) }
    val a = LocalDate.ofEpochDay(from)
    val b = LocalDate.ofEpochDay(to)
    if (picker != 0) {
        DayPicker(if (picker == 1) a else b, { picker = 0 }, latest = today) {
            if (picker == 1) { from = it.toEpochDay(); to = maxOf(from, to) }
            else { to = it.toEpochDay(); from = minOf(from, to) }
            picker = 0
        }
        return
    }
    AlertDialog(onDismissRequest = close, title = { Text("Insights period") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ChoiceRows {
                listOf(AnalysisRange.WEEK, AnalysisRange.MONTH, AnalysisRange.CUSTOM).forEach { range ->
                    FilterChip(option == range, { option = range },
                        { ChoiceLabel(range.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        Modifier.testTag("period-" + range.name))
                }
            }
            if (option == AnalysisRange.CUSTOM) {
                OutlinedButton({ picker = 1 }, Modifier.fillMaxWidth()) { Text("From " + a.label()) }
                OutlinedButton({ picker = 2 }, Modifier.fillMaxWidth()) { Text("To " + b.label()) }
            } else {
                OutlinedButton({ picker = 2 }, Modifier.fillMaxWidth()) {
                    Text((if (option == AnalysisRange.WEEK) "Week of " else "Month of ") + b.label())
                }
                TextButton({ to = today.toEpochDay() }) {
                    Text(if (option == AnalysisRange.WEEK) "This week" else "This month")
                }
            }
        }
    }, confirmButton = {
        TextButton({ apply(option, a, b) }, Modifier.testTag("period-apply")) { Text("Apply") }
    }, dismissButton = { TextButton(close) { Text("Cancel") } })
}
