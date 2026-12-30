package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.domain.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal enum class HomeSection { QUICK, FLOW, SPENDING, CHART, ACCOUNTS, RECENT, SAVING, GOALS, DEPOSITS, DEBT, WEALTH,
    BUDGET, ALLOWANCE, WARNINGS, FORECAST, COMPARISON, HEALTH, INSIGHTS, RATE }

internal val wealthSections = setOf(HomeSection.SAVING, HomeSection.GOALS, HomeSection.DEPOSITS,
    HomeSection.DEBT, HomeSection.WEALTH)
internal val planSections = setOf(HomeSection.BUDGET, HomeSection.ALLOWANCE, HomeSection.WARNINGS, HomeSection.FORECAST)
internal val analysisSections = setOf(HomeSection.HEALTH, HomeSection.INSIGHTS, HomeSection.RATE, HomeSection.COMPARISON)
internal val optionalSections = wealthSections + planSections + analysisSections
internal enum class Period { MONTH, LAST_MONTH, YEAR, ALL, CUSTOM }

internal data class Selection(val period: Period = Period.MONTH, val month: YearMonth? = null) {
    fun window(today: LocalDate): Window {
        val current = YearMonth.from(today)
        return when (period) {
            Period.ALL -> Window(null, today, null)
            Period.YEAR -> Window(today.withDayOfYear(1)..today, today,
                today.minusYears(1).withDayOfYear(1)..today.minusYears(1))
            else -> {
                val chosen = when (period) {
                    Period.LAST_MONTH -> current.minusMonths(1)
                    Period.CUSTOM -> month?.coerceAtMost(current) ?: current
                    else -> current
                }
                val previous = chosen.minusMonths(1)
                val end = minOf(chosen.atEndOfMonth(), today)
                // For partial months compare through the same day, capped at the previous month end.
                val priorEnd = if (end == chosen.atEndOfMonth()) previous.atEndOfMonth() else end.minusMonths(1)
                Window(chosen.atDay(1)..end, end, previous.atDay(1)..priorEnd)
            }
        }
    }
}

internal data class Window(
    val dates: ClosedRange<LocalDate>?,
    val end: LocalDate,
    val previous: ClosedRange<LocalDate>?,
)

internal data class HomeSettings(
    val order: List<HomeSection> = HomeSection.entries.toList(),
    val disabled: Set<HomeSection> = optionalSections,
    val recent: Int = 5,
    val default: Selection = Selection(),
    val masked: Boolean = false,
) {
    fun move(section: HomeSection, by: Int): HomeSettings {
        val from = order.indexOf(section)
        val to = from + by
        if (from < 0 || to !in order.indices) return this
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }
}

internal class CashFlow {
    var income = Bdt.ZERO
        private set
    var expenses = Bdt.ZERO
        private set
    val net get() = income - expenses
    val ratio get() = percentage(net, income)

    fun include(entry: LedgerEntry) {
        when (entry.kind) {
            TransactionKind.INCOME -> income += entry.amount
            TransactionKind.EXPENSE -> expenses += entry.amount
            TransactionKind.METAL_BUY, TransactionKind.ASSET_BUY, TransactionKind.LOAN_OUT, TransactionKind.METAL_SALE, TransactionKind.ASSET_SALE, TransactionKind.LOAN_IN, TransactionKind.TRANSFER -> Unit
        }
    }
}

internal fun percentage(value: Bdt, total: Bdt): BigDecimal? {
    if (total == Bdt.ZERO) return null
    return BigDecimal.valueOf(value.poisha).movePointRight(2)
        .divide(BigDecimal.valueOf(total.poisha), 1, RoundingMode.HALF_UP)
}

internal data class SpendShare(val categoryId: String?, val amount: Bdt, val remainder: Boolean = false)

internal class DashboardReport(
    val overview: FinanceOverview,
    val selection: Selection,
    today: LocalDate,
    zone: ZoneId,
) {
    val window = selection.window(today)
    val flow = CashFlow()
    val previous = window.previous?.let { CashFlow() }
    val spending: List<SpendShare>
    val daily: Map<LocalDate, Bdt>

    init {
        val totals = mutableMapOf<String?, Bdt>()
        val days = (6L downTo 0L).map { window.end.minusDays(it) }
            .filter { window.dates == null || it in window.dates }
            .associateWith { Bdt.ZERO }.toMutableMap()
        for (posted in overview.history) {
            val entry = posted.entry
            if (entry.kind.principal || entry.kind == TransactionKind.TRANSFER) continue
            val date = Instant.ofEpochMilli(entry.occurredAtMillis).atZone(zone).toLocalDate()
            if (window.previous != null && date in window.previous) previous?.include(entry)
            if (window.dates != null && date !in window.dates) continue
            flow.include(entry)
            if (entry.kind == TransactionKind.EXPENSE) {
                totals[entry.categoryId] = (totals[entry.categoryId] ?: Bdt.ZERO) + entry.amount
                days[date]?.let { days[date] = it + entry.amount }
            }
        }
        daily = days
        val ranked = totals.map { SpendShare(it.key, it.value) }
            .sortedWith(compareByDescending<SpendShare> { it.amount }.thenBy { it.categoryId })
        spending = if (ranked.size <= 5) ranked else ranked.take(5) +
            SpendShare(null, ranked.drop(5).fold(Bdt.ZERO) { sum, row -> sum + row.amount }, remainder = true)
    }
}
