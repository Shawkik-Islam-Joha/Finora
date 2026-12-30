package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.BudgetEntity
import com.shawkikjoha.finora.domain.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

private const val TEMPLATE = "monthly-template"

private fun BudgetEntity.plan() = BudgetPlan(
    YearMonth.from(LocalDate.ofEpochDay(monthDay)), cycleDay, fixedMinor?.let(::Bdt),
    incomeBasisPoints, plannedIncomeMinor?.let(::Bdt), template, archived,
)

class RoomBudgetRepository(private val db: FinoraDatabase) : BudgetRepository {
    private val dao = db.budgets()

    override fun plans() = dao.observe().map { rows -> rows.map { it.plan() } }.distinctUntilChanged()

    override suspend fun save(plan: BudgetPlan) = db.withTransaction { write(plan) }

    private suspend fun write(plan: BudgetPlan) {
        if (!plan.template) {
            val before = dao.find(plan.month.minusMonths(1).toString())?.plan()
            val after = dao.find(plan.month.plusMonths(1).toString())?.plan()
            require(before == null || before.period.endExclusive <= plan.period.start) { "Overlaps previous cycle" }
            require(after == null || plan.period.endExclusive <= after.period.start) { "Overlaps next cycle" }
        }
        dao.save(BudgetEntity(
            if (plan.template) TEMPLATE else plan.month.toString(),
            plan.month.atDay(1).toEpochDay(), plan.cycleDay, plan.fixed?.poisha, plan.incomeBasisPoints,
            plan.plannedIncome?.poisha, plan.template, plan.archived,
        ))
    }

    override suspend fun materialize(month: YearMonth): BudgetPlan? = db.withTransaction {
        dao.find(month.toString())?.let { return@withTransaction it.plan() }
        val source = dao.find(TEMPLATE)?.plan() ?: return@withTransaction null
        if (source.archived || month < source.month) return@withTransaction null
        val copy = source.copy(month = month, template = false)
        write(copy)
        copy
    }

    override fun analytics(period: ReportPeriod, zone: ZoneId): Flow<PeriodAnalytics> {
        fun millis(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.cashFlow(millis(period.start), millis(period.endExclusive))
            .map { PeriodAnalytics.aggregate(it) }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun progress(month: YearMonth, zone: ZoneId): Flow<BudgetProgress?> =
        dao.observeOne(month.toString()).distinctUntilChanged().flatMapLatest { row ->
            if (row == null) flowOf(null)
            else {
                val plan = row.plan()
                analytics(plan.period, zone).map { BudgetProgress(plan, it) }
            }
        }
}
