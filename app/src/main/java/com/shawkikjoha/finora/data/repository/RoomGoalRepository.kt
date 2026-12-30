package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

internal fun GoalEntity.asGoal() = Goal(id, name, Bdt(targetMinor), targetDay?.let(LocalDate::ofEpochDay),
    goalType?.let(GoalType::valueOf) ?: GoalType.CUSTOM, priority?.let(Priority::valueOf) ?: Priority.NORMAL,
    status?.let(GoalStatus::valueOf) ?: GoalStatus.ACTIVE, archived, preferredAccountId, notes, iconKey, colorArgb)

private fun Goal.row() = GoalEntity(id, name, target.poisha, deadline?.toEpochDay(), archived,
    type.name, priority.name, status.name, preferred, notes, icon, color)

internal suspend fun FinoraDatabase.goalTotal(id: String): Bdt {
    val total = wealth().goalHistory(id).sumOf { it.deltaMinor.toBigInteger() }
    if (total.signum() < 0) throw LedgerViolation(LedgerError.RESERVED)
    if (total.bitLength() > 63) throw LedgerViolation(LedgerError.OVERFLOW)
    return Bdt(total.toLong())
}

class RoomGoalRepository(private val db: FinoraDatabase, private val clock: Clock? = null) : GoalRepository {
    private val dao = db.wealth()
    override fun observe() = db.invalidationTracker.createFlow("goals", "goal_allocations", "wealth_events", "wealth_links")
        .conflate().map {
            val (goals, rows) = db.withTransaction { dao.goals() to dao.contributions() }
            val events = rows.groupBy { it.goalId }
            goals.map { row ->
                GoalRecord(row.asGoal(), events[row.id].orEmpty().map {
                    Contribution(it.eventId, it.accountId, Bdt(it.deltaMinor), it.occurredAtMillis, it.transferred, it.peer)
                })
            }.sortedWith(compareBy({ it.goal.priority }, { it.goal.deadline ?: LocalDate.MAX }))
        }.flowOn(Dispatchers.Default)

    override suspend fun save(goal: Goal, original: Goal?, initial: SavingsAllocation?) {
        db.withTransaction {
            val current = dao.goal(goal.id)?.asGoal()
            if (current != original) throw LedgerViolation(LedgerError.ENTRY_CHANGED)
            if (goal.preferred != null && goal.preferred != original?.preferred) {
                val account = db.accounts().find(goal.preferred)
                require(account?.type == AccountType.SAVINGS && !account.isArchived)
            }
            if (original == null) {
                require(!goal.archived && goal.status == GoalStatus.ACTIVE)
                dao.addGoal(goal.row())
                if (initial != null) {
                    require(initial.goalId == goal.id && initial.delta > Bdt.ZERO)
                    RoomWealthRepository(db, clock).allocate(initial)
                }
            } else {
                require(initial == null)
                val balance = db.goalTotal(goal.id)
                if (goal.archived && balance != Bdt.ZERO) throw LedgerViolation(LedgerError.RESERVED)
                if (!goal.archived && goal.status == GoalStatus.COMPLETE) require(balance >= goal.target)
                check(dao.updateGoal(goal.row()) == 1)
            }
        }
    }

    override suspend fun move(id: String, goalId: String, accountId: String, amount: Bdt,
        otherGoal: String?, destination: String?) {
        require(amount > Bdt.ZERO && !(otherGoal != null && destination != null))
        require(otherGoal != goalId && destination != accountId)
        val local = clock ?: Clock.systemDefaultZone()
        db.withTransaction {
            RoomWealthRepository(db, local).allocate(SavingsAllocation(id, goalId, accountId, Bdt.ZERO - amount))
            if (otherGoal != null) {
                val next = requireNotNull(dao.goal(otherGoal)).asGoal()
                require(!next.archived && next.status == GoalStatus.ACTIVE)
                dao.allocate(AllocationEntity(id, otherGoal, accountId, amount.poisha))
                db.goalTotal(otherGoal)
            }
            if (destination != null) {
                RoomTransactionRepository(db, local).create(
                    LedgerEntry(id, accountId, TransactionKind.TRANSFER, amount, local.millis(), destination))
                dao.link(WealthLinkEntity(id, id, LinkRole.TRANSFER))
            }
        }
    }
}
