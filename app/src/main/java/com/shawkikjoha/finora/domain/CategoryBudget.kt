package com.shawkikjoha.finora.domain

import java.math.BigInteger

enum class LimitStatus { HEALTHY, CAUTION, NEAR, REACHED, OVER, NO_INCOME }

/** Units are poisha for a fixed budget or basis points of an income-based budget. */
data class CategoryLimit(val units: Long, val caution: Int = 70, val near: Int = 90) {
    init {
        require(units > 0 && caution in 1..98 && near in (caution + 1)..99)
    }

    fun amount(budget: BigInteger, relative: Boolean): BigInteger =
        if (relative) budget * units.toBigInteger() / 10000.toBigInteger() else units.toBigInteger()

    fun status(limit: BigInteger, spent: BigInteger): LimitStatus = when {
        spent > limit -> LimitStatus.OVER
        limit.signum() == 0 -> LimitStatus.NO_INCOME
        spent == limit -> LimitStatus.REACHED
        spent * 100.toBigInteger() >= limit * near.toBigInteger() -> LimitStatus.NEAR
        spent * 100.toBigInteger() >= limit * caution.toBigInteger() -> LimitStatus.CAUTION
        else -> LimitStatus.HEALTHY
    }
}

fun Map<String, CategoryLimit>.allocatedUnits(): BigInteger =
    values.fold(BigInteger.ZERO) { sum, item -> sum + item.units.toBigInteger() }

data class CategorySpending(val id: String?, val spent: BigInteger, val limit: BigInteger?, val status: LimitStatus?)

class CategoryBreakdown(progress: BudgetProgress) {
    private val limits = progress.plan.limits
    private val expenses = progress.analytics.categories.filterValues { it.expenses.signum() > 0 }
    val rows = (limits.keys + expenses.keys).map { id ->
        val spent = expenses[id]?.expenses ?: BigInteger.ZERO
        val rule = id?.let { limits[it] }
        val amount = rule?.amount(progress.limit, progress.plan.fixed == null)
        CategorySpending(id, spent, amount, if (amount == null) null else rule.status(amount, spent))
    }.sortedByDescending { it.spent }
    val unallocated = rows.fold(progress.limit) { sum, row -> sum - (row.limit ?: BigInteger.ZERO) }
    val unbudgeted = rows.filter { it.limit == null }.fold(BigInteger.ZERO) { sum, row -> sum + row.spent }
}
