package com.shawkikjoha.finora.lock

import org.junit.Assert.*
import org.junit.Test

class SessionTest {
    @Test fun boundaryAndLateInteraction() {
        val session = Session()
        assertFalse(session.open)
        session.grant(100)
        session.touch(1000, 60)
        assertTrue(session.check(60999, 60))
        session.touch(61000, 60)
        assertFalse(session.open)
        session.grant(0)
        assertTrue(session.check(999999, 0))
        assertFalse(session.check(999999, 0, background = true))
    }

    @Test fun persistentDelayIsBoundedAndSurvivesReboot() {
        var tries = Attempts()
        repeat(4) { tries = tries.failed(500, 1) }
        assertEquals(0L, tries.remaining(500, 1))
        tries = tries.failed(500, 1)
        assertEquals(30000L, tries.remaining(500, 1))
        assertEquals(30000L, tries.remaining(0, 2))
        assertEquals(0L, tries.remaining(30500, 1))
        repeat(12) { tries = tries.failed(100, 2) }
        assertEquals(900000L, tries.remaining(100, 2))
        assertEquals(0L, Attempts().remaining(0, 3))
    }
}
