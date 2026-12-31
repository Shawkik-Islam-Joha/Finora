package com.shawkikjoha.finora.domain

import com.shawkikjoha.finora.data.ReminderStore
import java.time.*
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class RemindersTest {
    private val day = LocalDate.of(2024, 1, 31)
    private val rule = Reminder(UUID.randomUUID().toString(), "Rent | ভাড়া", LocalTime.of(9, 0), day, Cadence.MONTHLY)
    private fun at(date: LocalDate) = date.atTime(rule.time).atZone(ZoneId.of("Asia/Dhaka"))

    @Test fun clampWithoutDrift() {
        val leap = day.plusMonths(1)
        assertEquals(at(leap), rule.next(at(day), emptyList()))
        assertEquals(at(day.plusMonths(2)), rule.next(at(leap), emptyList()))
        val annual = rule.copy(start = leap, cadence = Cadence.YEARLY)
        assertEquals(at(LocalDate.of(2025, 2, 28)), annual.next(at(leap), emptyList()))
        assertEquals(at(leap.plusYears(4)), annual.next(at(leap.plusYears(3)), emptyList()))
    }

    @Test fun missedAndPaused() {
        val late = at(day.plusWeeks(150)).plusSeconds(1)
        assertNull(rule.copy(cadence = Cadence.ONCE).next(late, emptyList()))
        assertNull(rule.copy(paused = true).next(late, emptyList()))
        assertEquals(at(day.plusWeeks(151)), rule.copy(cadence = Cadence.WEEKLY).next(late, emptyList()))
        assertEquals(at(day), rule.next(at(day).minusMinutes(1), emptyList()))
    }

    @Test fun travelGapAndOverlap() {
        val zone = ZoneId.of("America/New_York")
        val daily = rule.copy(cadence = Cadence.DAILY)
        val now = at(day).minusMinutes(1)
        val abroad = daily.next(now.withZoneSameInstant(zone), emptyList())!!
        assertEquals(rule.time, abroad.toLocalTime())
        assertNotEquals(daily.next(now, emptyList())!!.toInstant(), abroad.toInstant())
        val spring = LocalDate.of(2024, 3, 10).atStartOfDay(zone)
        val gap = daily.copy(time = LocalTime.of(2, 30))
        assertEquals(LocalTime.of(3, 30), gap.next(spring, emptyList())!!.toLocalTime())
        val fall = LocalDate.of(2024, 11, 3).atStartOfDay(zone)
        val fold = daily.copy(time = LocalTime.of(1, 30))
        assertEquals(fall.plusMinutes(90), fold.next(fall, emptyList()))
        assertEquals(fall.toLocalDate().plusDays(1), fold.next(fall.plusMinutes(95), emptyList())!!.toLocalDate())
    }

    @Test fun sourcesFollowEditsAndStopWhenUnavailable() {
        val money = Bdt(100)
        val terms = DepositTerms("plan", "a", "b", "Bank", day, day.plusYears(1), money, 31, 2)
        val plan = DepositRecord(terms, listOf(Installment("one", day, money, money, day),
            Installment("two", day.plusMonths(1), money, Bdt(10), day)), emptyList(), false)
        val debt = Debt(DebtTerms("loan", "Party", LoanDirection.LENT, money, money, day, day, null, false))
        val goal = Goal("goal", "Trip", money, day)
        fun sources(g: Goal) = reminderSources(listOf(plan), listOf(debt), listOf(GoalRecord(g, emptyList())))
        fun linked(kind: ReminderKind, id: String) = rule.copy(link = ReminderLink(kind, id), start = null, cadence = Cadence.ONCE)
        val now = at(day).minusHours(1)
        assertEquals(at(day.plusMonths(1)), linked(ReminderKind.DPS, "plan").next(now, sources(goal)))
        assertEquals(at(terms.maturity), linked(ReminderKind.MATURITY, "plan").next(now, sources(goal)))
        assertEquals(at(day), linked(ReminderKind.DEBT, "loan").next(now, sources(goal)))
        val deadline = linked(ReminderKind.GOAL, "goal")
        assertEquals(at(day.plusDays(1)), deadline.next(now, sources(goal.copy(deadline = day.plusDays(1)))))
        assertNull(deadline.next(now, sources(goal.copy(status = GoalStatus.COMPLETE))))
        assertNull(deadline.next(now, emptyList()))
        assertTrue(reminderSources(listOf(plan.copy(closed = true)), listOf(debt.copy(archived = true)),
            listOf(GoalRecord(goal.copy(archived = true), emptyList()))).isEmpty())
    }

    @Test fun portableValidation() {
        val linked = rule.copy(start = null, link = ReminderLink(ReminderKind.GOAL, "a|b"), cadence = Cadence.ONCE)
        for (value in listOf(rule, linked)) {
            val raw = ReminderStore.encode(value)
            assertEquals(value, ReminderStore.decode(setOf(raw)).single())
            assertTrue(runCatching { ReminderStore.decode(setOf(raw, raw + "2")) }.isFailure)
            assertTrue(runCatching { ReminderStore.decode(setOf(raw.replace("09:00", "25:00"))) }.isFailure)
        }
    }
}
