package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

// Convert only final, bounded drawing coordinates to floating point.
internal fun BigInteger.fraction(total: BigInteger): Float =
    if (total.signum() <= 0) 0f else coerceIn(BigInteger.ZERO, total).toBigDecimal()
        .divide(total.toBigDecimal(), 8, RoundingMode.HALF_UP).toFloat()

internal data class ChartScale(val values: List<BigInteger?>) {
    private val low = minOf(BigInteger.ZERO, values.filterNotNull().minOrNull() ?: BigInteger.ZERO)
    private val high = maxOf(BigInteger.ZERO, values.filterNotNull().maxOrNull() ?: BigInteger.ZERO)
    fun height(value: BigInteger) = (value - low).fraction(high - low)
}

internal data class InsightCategory(val id: String?, val label: String, val days: List<BigInteger>) {
    val total = days.sumOf { it }
}

// Inclusive local dates. Limit plot density and category storage for multi-year selections.
internal fun insightDates(start: LocalDate, end: LocalDate, maxPoints: Int): List<LocalDate> {
    val span = end.toEpochDay() - start.toEpochDay()
    require(span >= 0 && maxPoints >= 2)
    if (span == 0L) return listOf(start)
    val intervals = minOf(span, maxPoints - 1L)
    return (0L..intervals).map { start.plusDays(it * span / intervals) }
}

internal data class InsightSeries(
    val end: LocalDate, val months: List<YearMonth>, val flows: List<FlowTotals>,
    val monthlyExpenses: List<Map<String?, BigInteger>>,
    val expenses: List<InsightCategory>, val income: List<InsightCategory>, val names: Map<String, String>,
    val start: LocalDate = end.withDayOfMonth(1),
    val buckets: List<LocalDate> = emptyList(),
) {
    fun name(id: String?) = if (id == null) "Uncategorized" else names[id] ?: "Unknown category"

    // Use one ranking across all months so the same color always has the same meaning.
    val leaders = monthlyExpenses.flatMap { it.keys }.distinct()
        .sortedByDescending { id -> monthlyExpenses.sumOf { it[id] ?: BigInteger.ZERO } }.take(4)
    val stacks = monthlyExpenses.mapIndexed { index, month ->
        val top = leaders.map { month[it] ?: BigInteger.ZERO }
        top + (flows[index].expenses - top.sumOf { it })
    }

    companion object {
        fun build(end: LocalDate, zone: ZoneId, rows: List<CashFlowRow>, names: Map<String, String>,
                  start: LocalDate? = null): InsightSeries {
            val buckets = if (start == null) emptyList() else {
                val days = ReportPeriod(start, end.plusDays(1)).days
                val width = (days + 30) / 31
                (0L until days step width).map { start.plusDays(it) }
            }
            val count = if (start == null) 6 else buckets.size
            val months = (5L downTo 0L).map { YearMonth.from(end).minusMonths(it) }
            val totals = MutableList(count) { FlowTotals() }
            val monthly = List(count) { mutableMapOf<String?, BigInteger>() }
            val expense = mutableMapOf<String?, MutableList<BigInteger>>()
            val income = mutableMapOf<String?, MutableList<BigInteger>>()
            for (row in rows) {
                val spending = row.kind == TransactionKind.EXPENSE
                if (!spending && row.kind != TransactionKind.INCOME) continue
                val date = row.occurredAtMillis.localDay(zone)
                if (start != null && date < start) continue
                val index = if (start == null) months.indexOf(YearMonth.from(date))
                    else buckets.binarySearch(date).let { if (it >= 0) it else -it - 2 }
                if (index < 0 || date > end) continue
                totals[index] = totals[index].add(row)
                val id = row.categoryId
                val amount = row.amountMinor.toBigInteger()
                if (spending) monthly[index][id] = (monthly[index][id] ?: BigInteger.ZERO) + amount
                if (start != null || index == months.lastIndex) {
                    val days = (if (spending) expense else income).getOrPut(id) {
                        MutableList(if (start == null) end.dayOfMonth else count) { BigInteger.ZERO }
                    }
                    days[if (start == null) date.dayOfMonth - 1 else index] += amount
                }
            }
            fun ranked(groups: Map<String?, List<BigInteger>>) = groups.map { (id, days) ->
                InsightCategory(id, if (id == null) "Uncategorized" else names[id] ?: "Unknown category", days)
            }.sortedByDescending { it.total }
            return InsightSeries(end, months, totals, monthly, ranked(expense), ranked(income), names, start ?: end.withDayOfMonth(1), buckets)
        }
    }
}
