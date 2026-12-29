package com.shawkikjoha.finora.ui.home

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.domain.Category
import com.shawkikjoha.finora.ui.categories.symbol
import com.shawkikjoha.finora.ui.components.AmountLine
import com.shawkikjoha.finora.ui.theme.LocalFinanceColors
import com.shawkikjoha.finora.ui.theme.onSurfaceOf
import com.shawkikjoha.finora.ui.transactions.displayDate
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportCard(
    section: HomeSection,
    report: DashboardReport,
    categories: Map<String, Category>,
    masked: Boolean,
    select: (Selection) -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(color = surface, shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().testTag("home-" + section.name)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(section.label()), Modifier.padding(top = 12.dp, end = 6.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
                PeriodSelector(report.selection, "home-period-" + section.name, select)
            }
            if (masked) {
                Text(stringResource(R.string.home_hidden_detail), style = MaterialTheme.typography.bodyMedium)
            } else when (section) {
                HomeSection.FLOW -> FlowSummary(report.flow, surface)
                HomeSection.SPENDING -> {
                    Spending(report, categories, surface)
                    val prior = report.previous
                    val dates = report.window.previous
                    if (prior != null && dates != null) {
                        HorizontalDivider()
                        Text(stringResource(R.string.home_previous, rangeLabel(dates.start, dates.endInclusive)),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Difference(R.string.income, report.flow.income, prior.income)
                        Difference(R.string.expenses, report.flow.expenses, prior.expenses)
                    }
                }
                HomeSection.CHART -> DailyChart(report.daily)
                else -> Unit
            }
        }
    }
}

@Composable
private fun rangeLabel(start: LocalDate, end: LocalDate) =
    if (start == end) start.displayDate() else stringResource(R.string.home_range, start.displayDate(), end.displayDate())

@Composable
private fun percent(value: BigDecimal): String =
    stringResource(R.string.home_percent, value.stripTrailingZeros().toPlainString())

@Composable
private fun FlowSummary(flow: CashFlow, surface: Color) {
    val palette = LocalFinanceColors.current
    val income = palette.income.onSurfaceOf(surface)
    val expense = palette.expense.onSurfaceOf(surface)
    AmountLine(stringResource(R.string.income), flow.income.format(), income, Modifier.testTag("home-income"))
    AmountLine(stringResource(R.string.expenses), flow.expenses.format(), expense, Modifier.testTag("home-expenses"))
    HorizontalDivider()
    AmountLine(stringResource(R.string.activity_net), flow.net.format(),
        when {
            flow.net > Bdt.ZERO -> income
            flow.net < Bdt.ZERO -> expense
            else -> LocalContentColor.current
        }, Modifier.testTag("home-net"), emphasized = true)
    val ratio = flow.ratio
    AmountLine(stringResource(R.string.home_ratio), ratio?.let { percent(it) } ?: stringResource(R.string.home_no_ratio),
        LocalContentColor.current, Modifier.testTag("home-ratio"))
    Text(stringResource(if (ratio == null) R.string.home_no_income else R.string.home_ratio_note),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Difference(label: Int, current: Bdt, prior: Bdt) {
    val change = when {
        current > prior -> stringResource(R.string.home_more, (current - prior).format())
        current < prior -> stringResource(R.string.home_less, (prior - current).format())
        else -> stringResource(R.string.home_same)
    }
    AmountLine(stringResource(label), change, LocalContentColor.current)
}

@Composable
private fun Spending(report: DashboardReport, categories: Map<String, Category>, surface: Color) {
    if (report.spending.isEmpty()) {
        Text(stringResource(R.string.home_empty_spending))
        return
    }
    val total = report.flow.expenses
    for (item in report.spending) {
        val category = item.categoryId?.let { categories[it] }
        val name = category?.name ?: stringResource(if (item.remainder) R.string.home_other else R.string.tx_none)
        val ink = category?.colorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
        val share = requireNotNull(percentage(item.amount, total))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(category?.symbol()?.icon ?: R.drawable.ic_category_tag), null,
                    Modifier.size(18.dp), tint = ink.onSurfaceOf(surface))
                Column(Modifier.weight(1f)) {
                    AmountLine(name, stringResource(R.string.home_category_amount, item.amount.format(), percent(share)),
                        LocalContentColor.current)
                }
            }
            val fraction = (item.amount.poisha.toDouble() / total.poisha).toFloat()
            val shape = RoundedCornerShape(50)
            Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, shape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(ink.onSurfaceOf(surface), shape))
            }
        }
    }
}

@Composable
private fun DailyChart(days: Map<LocalDate, Bdt>) {
    val total = days.values.fold(Bdt.ZERO, Bdt::plus)
    val peak = days.values.maxOrNull() ?: Bdt.ZERO
    Text(rangeLabel(days.keys.first(), days.keys.last()), style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (peak == Bdt.ZERO) {
        Text(stringResource(R.string.home_empty_spending))
        return
    }
    Text(stringResource(R.string.home_chart_total, total.format()), style = MaterialTheme.typography.titleLarge)
    var selected by remember(days) { mutableStateOf<LocalDate?>(null) }
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(6.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("home-bars")) {
        val width = maxOf(maxWidth / days.size, 48.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            for ((date, amount) in days) {
                val description = stringResource(R.string.home_bar, date.displayDate(), amount.format())
                val ratio = (amount.poisha.toDouble() / peak.poisha).toFloat()
                Column(Modifier.width(width).testTag("bar-" + date.toEpochDay()).toggleable(value = selected == date, role = Role.Button) {
                    selected = if (selected == date) null else date
                }.semantics { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.height(96.dp).width(26.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, shape),
                        contentAlignment = Alignment.BottomCenter) {
                        if (ratio > 0f) Box(Modifier.fillMaxWidth().fillMaxHeight(ratio)
                            .background(if (selected == date) MaterialTheme.colorScheme.tertiary else primary, shape))
                    }
                    Text(date.format(DateTimeFormatter.ofPattern("EEE")), Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelSmall)
                    Text(date.dayOfMonth.toString(), Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    selected?.let { date ->
        Text(stringResource(R.string.home_bar, date.displayDate(), days.getValue(date).format()),
            Modifier.testTag("home-day-detail"), style = MaterialTheme.typography.titleSmall)
    }
}
