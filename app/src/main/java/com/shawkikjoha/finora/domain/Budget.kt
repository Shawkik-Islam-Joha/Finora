package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow

data class ReportPeriod(val start: LocalDate, val endExclusive: LocalDate) {
    init { require(start < endExclusive) }
    val days get() = ChronoUnit.DAYS.between(start, endExclusive)
    fun previous() = ReportPeriod(start.minusDays(days), start)
    fun through(day: LocalDate): ReportPeriod {
        require(day >= start && day < endExclusive)
        return ReportPeriod(start, day.plusDays(1))
    }

    companion object {
        fun monthly(month: YearMonth, anchor: Int): ReportPeriod {
            require(anchor in 1..31)
            fun boundary(m: YearMonth) = m.atDay(minOf(anchor, m.lengthOfMonth()))
            return ReportPeriod(boundary(month), boundary(month.plusMonths(1)))
        }

        fun containing(day: LocalDate, anchor: Int): ReportPeriod {
            val month = YearMonth.from(day)
            val current = monthly(month, anchor)
            return if (day < current.start) monthly(month.minusMonths(1), anchor) else current
        }
    }
}

data class BudgetPlan(
    val month: YearMonth,
    val cycleDay: Int = 1,
    val fixed: Bdt? = null,
    val incomeBasisPoints: Int? = null,
    val plannedIncome: Bdt? = null,
    val template: Boolean = false,
    val archived: Boolean = false,
    val limits: Map<String, CategoryLimit> = emptyMap(),
    val rollover: RolloverRule = RolloverRule(),
) {
    init {
        require(cycleDay in 1..31)
        require((fixed != null) xor (incomeBasisPoints != null))
        require(limits.keys.none { it.isBlank() })
        require(limits.allocatedUnits() <= (fixed?.poisha ?: 10000L).toBigInteger())
        if (fixed != null) require(fixed > Bdt.ZERO)
        if (incomeBasisPoints != null) require(incomeBasisPoints in 1..10_000)
        if (plannedIncome != null) require(plannedIncome >= Bdt.ZERO)
    }

    val period get() = ReportPeriod.monthly(month, cycleDay)

    fun comparison(through: LocalDate? = null): ReportPeriod {
        val prior = ReportPeriod.monthly(month.minusMonths(1), cycleDay)
        if (through == null) return prior
        return prior.copy(endExclusive = prior.start.plusDays(minOf(period.through(through).days, prior.days)))
    }

    fun limit(income: BigInteger): BigInteger {
        require(income.signum() >= 0)
        return fixed?.poisha?.toBigInteger()
            ?: income * requireNotNull(incomeBasisPoints).toBigInteger() / 10_000.toBigInteger()
    }
}

data class CashFlowRow(val kind: TransactionKind, val amountMinor: Long, val categoryId: String?, val accountId: String,
                       val occurredAtMillis: Long = 0L)

data class FlowTotals(val income: BigInteger = BigInteger.ZERO, val expenses: BigInteger = BigInteger.ZERO) {
    val net get() = income - expenses
    internal fun add(row: CashFlowRow): FlowTotals {
        val amount = row.amountMinor.toBigInteger()
        return when (row.kind) {
            TransactionKind.INCOME -> copy(income = income + amount)
            TransactionKind.EXPENSE -> copy(expenses = expenses + amount)
            else -> this
        }
    }
}

data class PeriodAnalytics(
    val totals: FlowTotals,
    val categories: Map<String?, FlowTotals>,
    val accounts: Map<String, FlowTotals>,
) {
    companion object {
        fun aggregate(rows: Iterable<CashFlowRow>): PeriodAnalytics {
            var total = FlowTotals()
            val categories = mutableMapOf<String?, FlowTotals>()
            val accounts = mutableMapOf<String, FlowTotals>()
            for (row in rows) {
                if (row.kind != TransactionKind.INCOME && row.kind != TransactionKind.EXPENSE) continue
                require(row.amountMinor > 0)
                total = total.add(row)
                categories[row.categoryId] = (categories[row.categoryId] ?: FlowTotals()).add(row)
                accounts[row.accountId] = (accounts[row.accountId] ?: FlowTotals()).add(row)
            }
            return PeriodAnalytics(total, categories, accounts)
        }
    }
}

data class BudgetProgress(
    val plan: BudgetPlan, val analytics: PeriodAnalytics,
    val carry: BigInteger = BigInteger.ZERO, val adjacent: Boolean = false,
) {
    val base get() = plan.limit(analytics.totals.income)
    val adjusted get() = base + carry
    // A deficit beyond the base stays in the balance, but cannot create negative category limits.
    val limit get() = adjusted.max(BigInteger.ZERO)
    val remaining get() = adjusted - analytics.totals.expenses
    val plannedSavings get() = plan.plannedIncome?.poisha?.toBigInteger()?.let { it - plan.limit(it) }
    val usage get() = if (limit.signum() == 0) null else
        analytics.totals.expenses.toBigDecimal().movePointRight(2)
            .divide(limit.toBigDecimal(), 1, java.math.RoundingMode.HALF_UP)
}

interface BudgetRepository {
    fun expenseCategories(): Flow<List<Category>>
    fun plans(): Flow<List<BudgetPlan>>
    suspend fun save(plan: BudgetPlan)
    suspend fun saveMonth(plan: BudgetPlan, expected: BudgetPlan?, repeat: Boolean, today: LocalDate)
    suspend fun delete(plan: BudgetPlan)
    suspend fun setPaused(template: BudgetPlan, paused: Boolean, today: LocalDate)
    suspend fun advance(today: LocalDate)
    suspend fun materialize(month: YearMonth): BudgetPlan?
    fun analytics(period: ReportPeriod, zone: ZoneId): Flow<PeriodAnalytics>
    fun timeline(zone: ZoneId, today: LocalDate): Flow<Map<YearMonth, BudgetProgress>>
    fun progress(month: YearMonth, zone: ZoneId): Flow<BudgetProgress?>
}
