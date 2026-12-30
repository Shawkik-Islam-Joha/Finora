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

internal data class InsightSeries(
    val end: LocalDate, val months: List<YearMonth>, val flows: List<FlowTotals>,
    val monthlyExpenses: List<Map<String?, BigInteger>>,
    val expenses: List<InsightCategory>, val income: List<InsightCategory>, val names: Map<String, String>,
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
        fun build(end: LocalDate, zone: ZoneId, rows: List<CashFlowRow>, names: Map<String, String>): InsightSeries {
            val months = (5L downTo 0L).map { YearMonth.from(end).minusMonths(it) }
            val totals = MutableList(6) { FlowTotals() }
            val monthly = List(6) { mutableMapOf<String?, BigInteger>() }
            val expense = mutableMapOf<String?, MutableList<BigInteger>>()
            val income = mutableMapOf<String?, MutableList<BigInteger>>()
            for (row in rows) {
                val spending = row.kind == TransactionKind.EXPENSE
                if (!spending && row.kind != TransactionKind.INCOME) continue
                val date = row.occurredAtMillis.localDay(zone)
                val index = months.indexOf(YearMonth.from(date))
                if (index < 0 || date > end) continue
                totals[index] = totals[index].add(row)
                val id = row.categoryId
                val amount = row.amountMinor.toBigInteger()
                if (spending) monthly[index][id] = (monthly[index][id] ?: BigInteger.ZERO) + amount
                if (index == months.lastIndex) {
                    val days = (if (spending) expense else income).getOrPut(id) {
                        MutableList(end.dayOfMonth) { BigInteger.ZERO }
                    }
                    days[date.dayOfMonth - 1] += amount
                }
            }
            fun ranked(groups: Map<String?, List<BigInteger>>) = groups.map { (id, days) ->
                InsightCategory(id, if (id == null) "Uncategorized" else names[id] ?: "Unknown category", days)
            }.sortedByDescending { it.total }
            return InsightSeries(end, months, totals, monthly, ranked(expense), ranked(income), names)
        }
    }
}
