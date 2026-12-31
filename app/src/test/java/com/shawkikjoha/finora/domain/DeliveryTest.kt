package com.shawkikjoha.finora.domain

import com.shawkikjoha.finora.reminders.*
import java.time.*
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class DeliveryTest {
    private val day = LocalDate.of(2027, 1, 1)
    private val rule = Reminder(UUID.randomUUID().toString(), "Private", LocalTime.NOON, day, Cadence.DAILY)
    private val now = day.atTime(rule.time).atZone(ZoneId.of("Asia/Dhaka"))
    private val before = rule.plan(null, emptyList(), now.minusMinutes(1))
    private val posted = rule.plan(before, emptyList(), now)

    @Test fun repeatedWakeAndClockRollbackCannotReplay() {
        assertTrue(posted.token.isNotEmpty())
        assertEquals(posted, Delivery.read(posted.encode()))
        assertEquals(posted, rule.plan(posted, emptyList(), now.plusMinutes(2)))
        val dismissed = rule.plan(posted, emptyList(), now, Command.DISMISS)
        assertEquals("", dismissed.token)
        assertEquals(dismissed, rule.plan(dismissed, emptyList(), now.minusMinutes(1), Command.RESET_CLOCK))
        assertEquals(dismissed, rule.plan(dismissed, emptyList(), now))
        assertEquals(now.plusDays(1).toInstant().toEpochMilli(), dismissed.due)
    }

    @Test fun snoozeHasIndependentDeadlineAndNewToken() {
        val snooze = rule.plan(posted, emptyList(), now, Command.SNOOZE)
        assertEquals("", snooze.token)
        assertEquals(now.plusMinutes(15).toInstant().toEpochMilli(), snooze.wake)
        assertEquals(snooze, rule.plan(snooze, emptyList(), now.plusMinutes(14)))
        val later = rule.plan(snooze, emptyList(), now.plusMinutes(16))
        assertNotEquals(posted.token, later.token)
        assertTrue(later.token.isNotEmpty())
        assertEquals(posted.due, later.wake)
        assertNull(rule.copy(paused = true).plan(snooze, emptyList(), now).wake)
        assertEquals(0L, rule.copy(title = "Changed").plan(snooze, emptyList(), now).snooze)
    }

    @Test fun restoreRebootAndTravelRecomputeFutureDates() {
        assertEquals("", rule.plan(null, emptyList(), now).token)
        assertEquals("", rule.plan(before, emptyList(), now, Command.RESET_CLOCK).token)
        val abroad = now.withZoneSameInstant(ZoneId.of("Europe/London"))
        assertEquals(day.atTime(LocalTime.NOON).atZone(abroad.zone).toInstant().toEpochMilli(),
            rule.plan(before, emptyList(), abroad, Command.RESET_CLOCK).due)
        assertEquals("", rule.plan(before, emptyList(), now.plusDays(1)).token)
    }

    @Test fun editsAndCompletedSourcesInvalidateOldWork() {
        val link = ReminderLink(ReminderKind.DEBT, "loan")
        val linked = rule.copy(link = link, start = null, cadence = Cadence.ONCE)
        val sources = listOf(ReminderSource(link, "Name", listOf(day)))
        val ready = linked.plan(null, sources, now.minusHours(1))
        val delivered = linked.plan(ready, sources, now)
        assertTrue(delivered.token.isNotEmpty())
        assertNull(delivered.wake)
        assertEquals("", linked.plan(ready, emptyList(), now).token)
        assertEquals("", linked.plan(delivered, emptyList(), now).token)
        val moved = linked.plan(ready, listOf(sources.single().copy(dates = listOf(day.plusDays(1)))), now)
        assertEquals("", moved.token)
        assertEquals(now.plusDays(1).toInstant().toEpochMilli(), moved.wake)
    }
}
