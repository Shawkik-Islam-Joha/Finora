package com.shawkikjoha.finora.ui

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ReleaseInfoTest {
    private val stable = ReleaseInfo("1.0.0", 7, "com.shawkikjoha.finora", "Shawkik Islam Joha",
        ReleaseInfo.publicationDate(false, "2027-01-02"))

    @Test fun publishedBuildsUseCalendarDatesAndVersionChannels() {
        assertEquals(LocalDate.of(2027, 1, 2), stable.date)
        assertEquals("2 January 2027", stable.releaseDate)
        assertEquals("Stable", stable.channel)
        assertEquals("Prerelease", stable.copy(version = "1.1.0-rc.1").channel)
        assertEquals("Stable", stable.copy(version = "1.1.0+build-8").channel)
    }

    @Test fun debugAndUndatedBuildsNeverClaimPublication() {
        for (date in listOf(ReleaseInfo.publicationDate(true, "2027-01-02"),
            ReleaseInfo.publicationDate(false, ""))) {
            val development = stable.copy(date = date)
            assertEquals("Development", development.channel)
            assertEquals("Unreleased", development.releaseDate)
        }
    }
}
