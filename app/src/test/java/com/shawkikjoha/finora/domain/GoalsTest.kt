package com.shawkikjoha.finora.domain

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class GoalsTest {
    private val today = LocalDate.of(2026, 12, 29)
    private val zone = ZoneId.of("Asia/Dhaka")
    private val goal = Goal("g", "Home", Bdt(10000000), today.plusMonths(10))
    private fun event(amount: Long, daysAgo: Long) = Contribution("$amount", "s", Bdt(amount),
        today.minusDays(daysAgo).atStartOfDay(zone).toInstant().toEpochMilli(), false, null)

    @Test fun tenMonthlyPaymentsCoverExactlyTheRemainingTarget() {
        val p = GoalRecord(goal, listOf(event(3500000, 1))).plan(today, zone)
        assertEquals(Bdt(6500000), p.remaining)
        assertEquals(Bdt(650000), p.monthly)
        assertNull(p.estimated)
        assertNull(p.shortfall)
    }

    @Test fun roundUpPartialPeriodsAndRespectMonthEnds() {
        val date = LocalDate.of(2028, 1, 31)
        val p = GoalRecord(goal.copy(target = Bdt(101), deadline = date.plusMonths(1)), emptyList()).plan(date, zone)
        assertEquals(Bdt(101), p.monthly)
        assertEquals(Bdt(21), p.weekly)
        assertEquals(Bdt(4), p.daily)
    }

    @Test fun estimateUsesNetPaceAfterSeedAndIncludesIdleDays() {
        val rows = listOf(event(1000, 10), event(350, 4), event(-50, 2))
        val p = GoalRecord(goal.copy(target = Bdt(1600), deadline = today.plusDays(5)), rows).plan(today, zone)
        assertEquals(today.plusDays(10), p.estimated)
        assertEquals(Bdt(150), p.shortfall)
        val open = GoalRecord(goal.copy(deadline = null), rows).plan(today, zone)
        assertNull(open.monthly)
        assertNull(open.shortfall)
        val paused = GoalRecord(goal.copy(status = GoalStatus.PAUSED), rows).plan(today, zone)
        assertNull(paused.estimated)
    }

    @Test fun pastDeadlinesAndSurplusNeverSuggestNegativePayments() {
        val old = goal.copy(deadline = today.minusDays(1))
        val past = GoalRecord(old, emptyList()).plan(today, zone)
        assertEquals(old.target, past.shortfall)
        assertNull(past.daily)
        val over = GoalRecord(goal, listOf(event(10000001, 0))).plan(today, zone)
        assertEquals(Bdt(1), over.extra)
        assertEquals(Bdt.ZERO, over.remaining)
        assertNull(over.monthly)
    }
}
