package com.shawkikjoha.finora.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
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
internal fun dashboardState(date: LocalDate?, history: Boolean, retry: Int = 0): DashboardState {
    val wealth = LocalWealth.current
    return key(date, history, retry) {
        val source = remember(wealth) {
            flow {
                while (true) {
                    emit(LocalDate.now())
                    delay(60_000)
                }
            }.distinctUntilChanged().flatMapLatest { wealth.observeDashboard(date, history) }
                .map { DashboardState(it) }.catch { emit(DashboardState(failed = true)) }
        }
        source.collectAsStateWithLifecycle(DashboardState()).value
    }
}

private val dateFormat = DateTimeFormatter.ofPattern("d MMM uuuu")
private fun LocalDate.label() = format(dateFormat)
private fun BigInteger.moneyText() = Bdt.formatPoisha(this)

@Composable
private fun Panel(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Line(label: String, amount: String, strong: Boolean = false) {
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
    Line("Active savings", data.point.ledger.savings.format())
    Line("Reserved for goals", data.reserved.moneyText())
    Line("Net saved this month", data.monthlyNet.moneyText(), true)
    target?.let {
        Line("Monthly target", it.format())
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
    Line(row.label, row.saved.moneyText() + " / " + row.target.format())
    WealthProgress(row.label, row.saved.toDouble() / row.target.poisha)
}

@Composable
private fun History(points: List<WealthPoint>) {
    val peak = points.mapNotNull { it.summary.netWide?.abs() }.maxOrNull() ?: BigInteger.ZERO
    val positive = MaterialTheme.colorScheme.primary
    val negative = MaterialTheme.colorScheme.error
    val track = MaterialTheme.colorScheme.outlineVariant
    for (point in points.asReversed()) {
        val value = point.summary.netWide
        Line(point.date.label(), value?.moneyText() ?: "Incomplete", point === points.last())
        if (value != null && peak.signum() > 0) {
            val ratio = (value.toDouble() / peak.toDouble()).toFloat()
            Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                val half = center.x - 3.dp.toPx()
                drawLine(track, center.copy(x = center.x - half), center.copy(x = center.x + half), 2.dp.toPx())
                if (ratio != 0f) drawLine(if (ratio < 0f) negative else positive,
                    center, center.copy(x = center.x + ratio * half), 5.dp.toPx(), StrokeCap.Round)
                drawLine(positive, Offset(center.x, 0f), Offset(center.x, size.height), 1.dp.toPx())
            }
        }
    }
    if (peak.signum() > 0) Text("Zero is in the center. Negative values extend left.",
        style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Due(row: WealthAgenda, today: LocalDate) {
    val prefix = if (row.date < today) "Past due · " else ""
    Line(prefix + row.date.label() + " · " + row.label, row.amount.format())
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
                Line("Receivable", data.point.summary.receivables.format())
                Line("Payable", data.point.summary.liabilities.format())
            }
            section == HomeSection.DEPOSITS -> {
                Line("Locked deposits", data.locked.moneyText())
                data.agenda.asSequence().filter { it.deposit }.take(3).toList().forEach { Due(it, data.point.date) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WealthDashboard(store: DataStore<Preferences>, modifier: Modifier) {
    val model = viewModel<HomeViewModel> { HomeViewModel(store) }
    val ui by model.state.collectAsStateWithLifecycle()
    val prefs = ui.settings
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val date = selected?.let(LocalDate::ofEpochDay)
    val state = if (prefs?.masked == false) dashboardState(date, true, retry) else DashboardState()
    if (picking) DayPicker(date ?: LocalDate.now(), { picking = false }, latest = LocalDate.now()) {
        selected = it.takeIf { day -> day < LocalDate.now() }?.toEpochDay()
        picking = false
    }
    LazyColumn(modifier.testTag("wealth-list"), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Net worth", Modifier.weight(1f).testTag("wealth-title").semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall)
                if (prefs != null) TextButton({ model.save(prefs.copy(masked = !prefs.masked)) },
                    modifier = Modifier.testTag("wealth-visibility"), enabled = !ui.saving) { Text(if (prefs.masked) "Show amounts" else "Hide amounts") }
            }
            if (ui.failed) TextButton({ model.load() }) { Text("Retry preferences") }
        }
        if (prefs == null) return@LazyColumn
        if (prefs.masked) {
            item { Text("Amounts are hidden on Home and Insights.") }
            return@LazyColumn
        }
        item {
            FlowRow {
                OutlinedButton({ picking = true }) { Text(date?.label() ?: "Choose past date") }
                if (date != null) TextButton({ selected = null }) { Text("Today") }
            }
        }
        val data = state.data
        if (data == null) {
            item {
                if (state.failed) TextButton({ retry++ }) { Text("Could not load wealth. Retry", Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                else CircularProgressIndicator()
            }
            return@LazyColumn
        }
        val point = data.point
        val totals = point.summary
        if (point.ledger.balances.isEmpty() && totals == WealthSummary(Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, Bdt.ZERO, emptySet())) {
            item { Text(if (date == null) "Add an account or holding to start tracking wealth." else "No balances on this date.") }
        }
        item {
            Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Worth(data)
                    HorizontalDivider()
                    Line("Total assets", totals.assetsWide?.moneyText() ?: "Incomplete", true)
                    Line("Less outstanding liabilities", totals.liabilities.format())
                }
            }
        }
        if (data.missing.size > 3 || data.staleMetals.size > 3) {
            items(data.missing) { Text("Missing price · " + it) }
            items(data.staleMetals) { Text("Stale price · " + it) }
        }
        item {
            Panel("Asset allocation") {
                Line("Total funds", totals.funds.format(), true)
                Line("Precious metals", point.metals.moneyText())
                Line("Other priced holdings", (totals.pricedAssets.poisha.toBigInteger() - point.metals).moneyText())
                Line("Money receivable", totals.receivables.format())
                if (data.missing.isNotEmpty()) Text("Only priced holdings are included above.")
                HorizontalDivider()
                Text("Funds breakdown", style = MaterialTheme.typography.titleSmall)
                Line("Available", point.ledger.available.format())
                Line("Regular savings", (point.ledger.savings.poisha.toBigInteger() - data.locked).moneyText())
                Line("Locked deposits", data.locked.moneyText())
                Line("Archived", point.ledger.archived.format())
                Text("Funds include these four balances once. Goal reservations stay inside savings.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Panel("Net worth history") {
                History(data.history + point)
                Text("Past dates use the current ledger with dated entries and valuations. Account groups reflect current settings.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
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
                Card(Modifier.fillMaxWidth().testTag("progress-" + goal.id)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { GoalLine(goal) }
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
            items(data.agenda, contentType = { "due" }) { Due(it, point.date) }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}
