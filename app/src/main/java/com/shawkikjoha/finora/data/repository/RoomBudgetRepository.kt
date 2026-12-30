package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

private const val TEMPLATE = "monthly-template"

private fun BudgetWithLimits.plan() = with(budget) { BudgetPlan(
    YearMonth.from(LocalDate.ofEpochDay(monthDay)), cycleDay, fixedMinor?.let(::Bdt),
    incomeBasisPoints, plannedIncomeMinor?.let(::Bdt), template, archived,
    limits.associate { it.categoryId to CategoryLimit(it.units, it.caution, it.near) },
    RolloverRule(rolloverMode?.let { Rollover.valueOf(it) } ?: Rollover.RESET, rolloverCapMinor?.let(::Bdt)),
) }

class RoomBudgetRepository(private val db: FinoraDatabase) : BudgetRepository {
    private val dao = db.budgets()

    override fun expenseCategories() = RoomCategoryRepository(db).observe()
        .map { rows -> rows.filter { it.kind == CategoryKind.EXPENSE } }.distinctUntilChanged()

    override fun plans() = dao.observe().map { rows -> rows.map { it.plan() } }.distinctUntilChanged()

    override suspend fun save(plan: BudgetPlan) = db.withTransaction { write(plan) }

    private fun nextCycle(day: LocalDate, anchor: Int) =
        YearMonth.from(ReportPeriod.containing(day, anchor).endExclusive)

    override suspend fun saveMonth(plan: BudgetPlan, expected: BudgetPlan?, repeat: Boolean, today: LocalDate) =
        db.withTransaction {
            require(!plan.template)
            check(dao.find(plan.month.toString())?.plan() == expected)
            write(plan)
            if (repeat) {
                val next = maxOf(plan.month.plusMonths(1), nextCycle(today, plan.cycleDay))
                write(plan.activeCopy(next).copy(template = true, archived = false))
            }
        }

    override suspend fun delete(plan: BudgetPlan) = db.withTransaction {
        val key = if (plan.template) TEMPLATE else plan.month.toString()
        check(dao.find(key)?.plan() == plan)
        check(dao.delete(key) == 1)
    }

    override suspend fun setPaused(template: BudgetPlan, paused: Boolean, today: LocalDate) = db.withTransaction {
        check(template.template && dao.find(TEMPLATE)?.plan() == template)
        val next = if (paused) template.month else maxOf(template.month, nextCycle(today, template.cycleDay))
        write(template.copy(month = next, archived = paused))
    }

    // A template's month is its next unprocessed cycle. Advancing it atomically
    // prevents deleted history from reappearing on the next app launch.
    override suspend fun advance(today: LocalDate) = db.withTransaction {
        val source = dao.find(TEMPLATE)?.plan() ?: return@withTransaction
        if (source.archived || source.period.start > today) return@withTransaction
        var month = source.month
        val next = nextCycle(today, source.cycleDay)
        while (month < next) {
            val plan = source.activeCopy(month)
            if (dao.find(month.toString()) == null && fits(plan)) write(plan)
            month = month.plusMonths(1)
        }
        write(source.copy(month = next))
    }

    private suspend fun fits(plan: BudgetPlan): Boolean {
        val before = dao.find(plan.month.minusMonths(1).toString())?.plan()
        val after = dao.find(plan.month.plusMonths(1).toString())?.plan()
        return (before == null || before.period.endExclusive <= plan.period.start) &&
            (after == null || plan.period.endExclusive <= after.period.start)
    }

    private suspend fun write(plan: BudgetPlan) {
        require(plan.template || fits(plan)) { "Overlapping budget cycles" }
        val id = if (plan.template) TEMPLATE else plan.month.toString()
        val existing = dao.find(id)?.plan()?.limits.orEmpty()
        if (existing != plan.limits) {
            val categories = db.categories().all().associateBy { it.id }
            for ((key, limit) in plan.limits) {
                val category = categories[key]
                check(category != null && category.kind == CategoryKind.EXPENSE)
                check(!category.isArchived || existing[key] == limit)
            }
        }
        dao.save(BudgetEntity(
            id,
            plan.month.atDay(1).toEpochDay(), plan.cycleDay, plan.fixed?.poisha, plan.incomeBasisPoints,
            plan.plannedIncome?.poisha, plan.template, plan.archived,
            plan.rollover.mode.name, plan.rollover.cap?.poisha,
        ))
        if (existing != plan.limits) {
            dao.clearLimits(id)
            dao.insertLimits(plan.limits.map { (key, limit) ->
                CategoryLimitEntity(id, key, limit.units, limit.caution, limit.near)
            })
        }
    }

    private suspend fun BudgetPlan.activeCopy(month: YearMonth): BudgetPlan {
        val active = db.categories().all().filterNot { it.isArchived }.map { it.id }.toSet()
        return copy(month = month, template = false, limits = limits.filterKeys { it in active })
    }

    override suspend fun materialize(month: YearMonth): BudgetPlan? = db.withTransaction {
        dao.find(month.toString())?.let { return@withTransaction it.plan() }
        val source = dao.find(TEMPLATE)?.plan() ?: return@withTransaction null
        if (source.archived || month < source.month) return@withTransaction null
        val copy = source.activeCopy(month)
        write(copy)
        copy
    }

    override fun analytics(period: ReportPeriod, zone: ZoneId): Flow<PeriodAnalytics> {
        fun millis(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.cashFlow(millis(period.start), millis(period.endExclusive))
            .map { PeriodAnalytics.aggregate(it) }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }

    override fun timeline(zone: ZoneId, today: LocalDate) = timelineThrough(zone, today, null)

    // Historical health checks must never include postings after the selected day.
    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun timelineThrough(zone: ZoneId, today: LocalDate, through: LocalDate?): Flow<Map<YearMonth, BudgetProgress>> =
        plans().map { list -> list.filterNot { it.template || (through != null && it.period.start > through) }.sortedBy { it.month } }
            .distinctUntilChanged().flatMapLatest { cycles ->
                if (cycles.isEmpty()) return@flatMapLatest flowOf(emptyMap<YearMonth, BudgetProgress>())
                fun millis(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
                val end = cycles.last().period.endExclusive
                dao.cashFlow(millis(cycles.first().period.start), millis(through?.plusDays(1)?.let { minOf(it, end) } ?: end))
                    .map { rows -> budgetTimeline(cycles, rows, zone, today) }
            }.distinctUntilChanged().flowOn(Dispatchers.Default)

    override fun progress(month: YearMonth, zone: ZoneId): Flow<BudgetProgress?> =
        timeline(zone, LocalDate.now(zone)).map { it[month] }.distinctUntilChanged()
}
