package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow

enum class GoalType { EMERGENCY, SINKING, CUSTOM }
enum class Priority { HIGH, NORMAL, LOW }
enum class GoalStatus { ACTIVE, PAUSED, COMPLETE }

data class Goal(
    val id: String, val name: String, val target: Bdt,
    val deadline: LocalDate? = null, val type: GoalType = GoalType.CUSTOM,
    val priority: Priority = Priority.NORMAL, val status: GoalStatus = GoalStatus.ACTIVE,
    val archived: Boolean = false, val preferred: String? = null, val notes: String? = null,
    val icon: String? = null, val color: Int? = null,
) {
    init {
        require(id.isNotBlank() && name.isNotBlank() && name.length <= 60 && target > Bdt.ZERO)
        require((notes?.length ?: 0) <= 500)
    }
}

data class Contribution(
    val eventId: String, val accountId: String, val delta: Bdt, val millis: Long,
    val transfer: Boolean, val peer: String?,
)

data class GoalRecord(val goal: Goal, val history: List<Contribution>) {
    val balances = history.groupBy { it.accountId }.mapValues { (_, rows) ->
        rows.sumOf { it.delta.poisha.toBigInteger() }.moneyAmount()
    }.filterValues { it > Bdt.ZERO }
    val saved = balances.values.sumOf { it.poisha.toBigInteger() }.moneyAmount()
}

private fun BigInteger.moneyAmount(): Bdt {
    if (signum() < 0) throw LedgerViolation(LedgerError.RESERVED)
    if (bitLength() > 63) throw LedgerViolation(LedgerError.OVERFLOW)
    return Bdt(toLong())
}

interface GoalRepository {
    fun observe(): Flow<List<GoalRecord>>
    suspend fun save(goal: Goal, original: Goal? = null, initial: SavingsAllocation? = null)
    suspend fun move(id: String, goalId: String, accountId: String, amount: Bdt,
        otherGoal: String? = null, destination: String? = null)
}

data class GoalPlan(
    val remaining: Bdt, val extra: Bdt, val daily: Bdt?, val weekly: Bdt?, val monthly: Bdt?,
    val estimated: LocalDate?, val shortfall: Bdt?,
)

// Payments are due at the end of each period, with one last payment for a partial period.
fun GoalRecord.plan(today: LocalDate, zone: ZoneId): GoalPlan {
    val gap = goal.target - saved
    val left = maxOf(gap, Bdt.ZERO)
    val extra = maxOf(Bdt.ZERO - gap, Bdt.ZERO)
    val due = goal.deadline
    val days = due?.let { ChronoUnit.DAYS.between(today, it) } ?: 0L
    fun payment(count: Long): Bdt? = if (days <= 0 || left == Bdt.ZERO) null
        else Bdt(1 + (left.poisha - 1) / count.coerceAtLeast(1))
    val months = if (due != null && days > 0) {
        val n = ChronoUnit.MONTHS.between(today.withDayOfMonth(1), due.withDayOfMonth(1))
        n + if (today.plusMonths(n) < due) 1 else 0
    } else 0
    // Exclude the first day's seed. Use net changes since then, including withdrawals
    // and idle days. A single deposit is not evidence of a recurring contribution.
    val dailyTotals = history.groupBy { Instant.ofEpochMilli(it.millis).atZone(zone).toLocalDate() }
    val first = dailyTotals.keys.minOrNull()
    val elapsed = first?.let { ChronoUnit.DAYS.between(it, today) } ?: 0
    val net = saved.poisha.toBigInteger() - dailyTotals[first].orEmpty().sumOf { it.delta.poisha.toBigInteger() }
    var estimate: LocalDate? = null
    var shortfall = if (due != null && days <= 0 || left == Bdt.ZERO) left else null
    if (elapsed > 0 && net.signum() > 0 && left > Bdt.ZERO && goal.status == GoalStatus.ACTIVE && !goal.archived) {
        val wait = (left.poisha.toBigInteger() * elapsed.toBigInteger() + net - BigInteger.ONE) / net
        if (wait <= ChronoUnit.DAYS.between(today, LocalDate.MAX).toBigInteger()) estimate = today.plusDays(wait.toLong())
        if (days > 0) shortfall = (left.poisha.toBigInteger() - net * days.toBigInteger() / elapsed.toBigInteger())
            .max(BigInteger.ZERO).moneyAmount()
    }
    return GoalPlan(left, extra, payment(days), payment((days + 6) / 7), payment(months), estimate, shortfall)
}
