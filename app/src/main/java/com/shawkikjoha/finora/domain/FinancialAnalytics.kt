package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

internal enum class AnalysisRange { TODAY, WEEK, MONTH, YEAR, CUSTOM }
internal enum class Breakdown { CATEGORY, NOTE, ACCOUNT, DAY, WEEK, MONTH, YEAR, FREQUENCY, LARGEST, TOP_DAYS, WEEKEND }

internal data class Comparison(val selected: ReportPeriod, val previous: ReportPeriod, val weekStart: DayOfWeek)

internal fun AnalysisRange.compare(
    today: LocalDate, weekStart: DayOfWeek, elapsed: Boolean, custom: ReportPeriod? = null,
): Comparison {
    if (this == AnalysisRange.CUSTOM) {
        val range = requireNotNull(custom)
        require(range.endExclusive <= today.plusDays(1))
        return Comparison(range, range.previous(), weekStart)
    }
    val start = when (this) {
        AnalysisRange.WEEK -> today.with(TemporalAdjusters.previousOrSame(weekStart))
        AnalysisRange.MONTH -> today.withDayOfMonth(1)
        AnalysisRange.YEAR -> today.withDayOfYear(1)
        else -> today
    }
    val period = ReportPeriod(start, today.plusDays(1))
    val prior = when (this) {
        AnalysisRange.WEEK -> start.minusWeeks(1)
        AnalysisRange.MONTH -> start.minusMonths(1)
        AnalysisRange.YEAR -> start.minusYears(1)
        else -> start.minusDays(1)
    }
    val end = if (elapsed) minOf(start, prior.plusDays(period.days)) else start
    return Comparison(period, ReportPeriod(prior, end), weekStart)
}

internal fun BigInteger.rateOf(base: BigInteger): String? =
    if (base.signum() <= 0) null else toBigDecimal().movePointRight(2)
        .divide(base.toBigDecimal(), 1, RoundingMode.HALF_UP).toPlainString() + "%"

internal fun BigInteger.mean(count: Long): BigInteger? = if (count <= 0) null else
    toBigDecimal().divide(count.toBigDecimal(), 0, RoundingMode.HALF_UP).toBigIntegerExact()

internal data class AnalysisEntry(
    val transaction: PostedTransaction, val date: LocalDate, val account: String, val category: String,
) {
    val amount get() = transaction.entry.amount.poisha.toBigInteger()
    val weekend get() = date.dayOfWeek == DayOfWeek.FRIDAY || date.dayOfWeek == DayOfWeek.SATURDAY
}

internal data class AnalysisGroup(val label: String, val rows: List<AnalysisEntry>) {
    val total = rows.sumOf { it.amount }
}

internal class FlowAnalysis(val rows: List<AnalysisEntry>, val period: ReportPeriod) {
    val total = rows.sumOf { it.amount }
    val average = total.mean(rows.size.toLong())
    val daily = total.mean(period.days)
    val months = ChronoUnit.MONTHS.between(YearMonth.from(period.start),
        YearMonth.from(period.endExclusive.minusDays(1))) + 1
    private val byMonth = rows.groupBy { YearMonth.from(it.date) }.mapValues { it.value.sumOf { r -> r.amount } }
    val activeMonths get() = byMonth.size
    val highest = byMonth.maxByOrNull { it.value }?.toPair()
    val lowest = if (activeMonths.toLong() == months) byMonth.minByOrNull { it.value }?.toPair()
        else (0L..activeMonths.toLong()).map { YearMonth.from(period.start).plusMonths(it) }
            .first { it !in byMonth } to BigInteger.ZERO

    fun groups(by: Breakdown, weekStart: DayOfWeek): List<AnalysisGroup> {
        fun group(label: (AnalysisEntry) -> String) =
            rows.groupBy(label).map { AnalysisGroup(it.key, it.value) }
        return when (by) {
            Breakdown.CATEGORY -> rows.groupBy { it.transaction.entry.categoryId }.values
                .map { AnalysisGroup(it.first().category, it) }.sortedByDescending { it.total }
            Breakdown.ACCOUNT -> rows.groupBy { it.transaction.entry.accountId }.values
                .map { AnalysisGroup(it.first().account, it) }.sortedByDescending { it.total }
            Breakdown.NOTE -> group { it.transaction.description?.trim()?.takeIf(String::isNotEmpty) ?: "No note" }
                .sortedByDescending { it.total }
            Breakdown.DAY -> group { it.date.toString() }.sortedByDescending { it.label }
            Breakdown.WEEK -> group { it.date.with(TemporalAdjusters.previousOrSame(weekStart)).toString() }
                .sortedByDescending { it.label }
            Breakdown.MONTH -> group { YearMonth.from(it.date).toString() }.sortedByDescending { it.label }
            Breakdown.YEAR -> group { it.date.year.toString() }.sortedByDescending { it.label }
            Breakdown.FREQUENCY -> rows.groupBy { it.transaction.entry.categoryId }.values
                .map { AnalysisGroup(it.first().category, it) }.sortedByDescending { it.rows.size }
            Breakdown.LARGEST -> rows.sortedByDescending { it.amount }.take(10)
                .map { AnalysisGroup(it.date.toString() + " · " + it.category, listOf(it)) }
            Breakdown.TOP_DAYS -> group { it.date.toString() }.sortedByDescending { it.total }.take(10)
            Breakdown.WEEKEND -> listOf(
                AnalysisGroup("Weekdays · Sun–Thu", rows.filterNot { it.weekend }),
                AnalysisGroup("Weekend · Fri–Sat", rows.filter { it.weekend }),
            )
        }
    }
}

internal data class GoalTrend(val name: String, val before: BigInteger, val after: BigInteger, val target: Bdt)

internal data class FinancialPeriod(
    val period: ReportPeriod, val income: FlowAnalysis, val spending: FlowAnalysis,
    val opening: WealthPoint, val closing: WealthPoint, val netSaved: BigInteger,
    val dps: BigInteger, val repaid: BigInteger, val recovered: BigInteger, val goals: List<GoalTrend>,
    val statements: StatementBook,
    val debtService: BigInteger,
) {
    val net = income.total - spending.total
    val savingsRate = net.rateOf(income.total)
    val realized = closing.realized - opening.realized
    val dividends = closing.dividends - opening.dividends
    val change = closing.summary.netWide?.let { end -> opening.summary.netWide?.let { end - it } }
}

internal data class FinancialReport(val selected: FinancialPeriod, val previous: FinancialPeriod)

internal fun ReportPeriod.containsDate(day: LocalDate) = day >= start && day < endExclusive
internal fun Long.localDay(zone: ZoneId): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
