package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class Rollover { RESET, SURPLUS, DEFICIT, BOTH }

data class RolloverRule(val mode: Rollover = Rollover.RESET, val cap: Bdt? = null) {
    init { require(cap == null || (mode != Rollover.RESET && cap > Bdt.ZERO)) }

    fun apply(balance: BigInteger): BigInteger {
        val allowed = when (mode) {
            Rollover.RESET -> BigInteger.ZERO
            Rollover.SURPLUS -> balance.max(BigInteger.ZERO)
            Rollover.DEFICIT -> balance.min(BigInteger.ZERO)
            Rollover.BOTH -> balance
        }
        val bound = cap?.poisha?.toBigInteger() ?: return allowed
        return allowed.coerceIn(-bound, bound)
    }
}

/** One ordered ledger pass. The receiving cycle owns the rule. Never persist computed carry. */
internal fun budgetTimeline(
    plans: List<BudgetPlan>, rows: List<CashFlowRow>, zone: ZoneId, today: LocalDate,
): Map<YearMonth, BudgetProgress> {
    val result = linkedMapOf<YearMonth, BudgetProgress>()
    var cursor = 0
    fun boundary(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
    for (plan in plans) {
        val period = plan.period
        val start = boundary(period.start)
        val end = boundary(period.endExclusive)
        while (cursor < rows.size && rows[cursor].occurredAtMillis < start) cursor++
        val first = cursor
        while (cursor < rows.size && rows[cursor].occurredAtMillis < end) cursor++
        val analytics = PeriodAnalytics.aggregate(rows.subList(first, cursor))
        val previous = result[plan.month.minusMonths(1)]
        val adjacent = previous != null && previous.plan.period.endExclusive == period.start
        val carry = if (adjacent && period.start <= today)
            plan.rollover.apply(requireNotNull(previous).remaining) else BigInteger.ZERO
        result[plan.month] = BudgetProgress(plan, analytics, carry, adjacent)
    }
    return result
}

/** Calendar days, inclusive of today. Forecast once from the exact spend, never from a rounded average. */
class BudgetTracking(progress: BudgetProgress, today: LocalDate) {
    private val period = progress.plan.period
    private val spent = progress.analytics.totals.expenses
    val days = period.days
    val elapsed = ChronoUnit.DAYS.between(period.start, today.plusDays(1)).coerceIn(0L, days)
    val left = ChronoUnit.DAYS.between(today, period.endExclusive).coerceIn(0L, days)
    val dailyAllowance = if (left == 0L || elapsed == 0L) null
        else progress.remaining.max(BigInteger.ZERO) / left.toBigInteger()
    private fun estimate(count: Long): BigInteger? = if (elapsed == 0L) null else
        (spent * count.toBigInteger() + (elapsed / 2).toBigInteger()) / elapsed.toBigInteger()
    val average = estimate(1)
    val projected = estimate(days)
    val overage = projected?.let { (it - progress.adjusted).max(BigInteger.ZERO) }
    val abovePace = spent * days.toBigInteger() > progress.adjusted * elapsed.toBigInteger()
}
