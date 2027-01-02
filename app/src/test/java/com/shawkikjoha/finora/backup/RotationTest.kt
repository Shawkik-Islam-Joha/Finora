package com.shawkikjoha.finora.backup

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class RotationTest {
    private val a = CopyRecord("a", "one", Fingerprint(1, "one"))
    private val b = CopyRecord("b", "two", Fingerprint(1, "two"))
    private val c = CopyRecord("c", "three", Fingerprint(1, "three"))
    private var journal = listOf(a, b)
    private val files = mutableSetOf(a, b)
    private val removed = mutableListOf<CopyRecord>()
    private fun rotation() = Rotation({ journal }, { journal = it }, files::contains) {
        removed.add(it)
        files.remove(it)
    }

    @Test fun verifiedReplacementRetiresOnlyOldest() {
        rotation().stage(journal, c) {
            assertTrue(removed.isEmpty())
            files.add(c)
        }
        assertEquals(listOf(b, c), journal)
        assertEquals(listOf(a), removed)
    }

    @Test fun failedWriteOrReadbackPreservesBothCopies() {
        for (failWrite in listOf(true, false)) {
            assertTrue(runCatching {
                rotation().stage(journal, c) { if (failWrite) throw java.io.IOException("disk full") }
            }.isFailure)
            assertEquals(listOf(a, b), rotation().recover())
            assertTrue(removed.isEmpty())
        }
    }

    @Test fun interruptedRotationAndExternalReplacement() {
        journal = listOf(a, b, c)
        files.add(c)
        assertEquals(listOf(b, c), rotation().recover())
        assertEquals(listOf(b, c), rotation().recover())
        assertEquals(listOf(a), removed)
        files.remove(b)
        val manual = b.copy(digest = Fingerprint(9, "different"))
        files.add(manual)
        assertEquals(listOf(c), rotation().recover())
        assertTrue(manual in files)
    }

    @Test fun skipOnlyWhenTheLatestVerifiedCopyStillMatches() {
        assertFalse(needsPublication(false, b, b.uri, "same", "same"))
        assertTrue(needsPublication(true, b, b.uri, "same", "same"))
        assertTrue(needsPublication(false, a, b.uri, "same", "same"))
        assertTrue(needsPublication(false, null, b.uri, "same", "same"))
        assertTrue(needsPublication(false, b, b.uri, "new", "old"))
    }

    @Test fun blockedDeletionRetriesBeforeAnotherWrite() {
        val blocked = Rotation({ journal }, { journal = it }, files::contains) { throw SecurityException() }
        assertTrue(runCatching { blocked.stage(journal, c) { files.add(c) } }.isFailure)
        assertEquals(listOf(a, b, c), journal)
        assertEquals(listOf(b, c), rotation().recover())
        assertEquals(listOf(a), removed)
    }

    @Test fun calendarIntervalsClampAtEndOfMonth() {
        val start = ZonedDateTime.parse("2028-01-31T09:30:00+06:00")
        assertEquals(start.plusDays(29).toInstant().toEpochMilli(), Interval.MONTHLY.after(start))
        assertEquals(start.plusDays(7).toInstant().toEpochMilli(), Interval.WEEKLY.after(start))
        assertEquals(start.plusDays(3).toInstant().toEpochMilli(), Interval.THREE.after(start))
        assertEquals(start.plusDays(1).toInstant().toEpochMilli(), Interval.DAILY.after(start))
    }
}
