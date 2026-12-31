package com.shawkikjoha.finora.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class SectionOrderTest {
    @Test fun arbitraryDistancesAndWrappedRows() {
        val heights = listOf(48, 96, 48, 64)
        assertEquals(0, dropIndex(0, 47f, heights))
        assertEquals(1, dropIndex(0, 49f, heights))
        assertEquals(2, dropIndex(0, 122f, heights))
        assertEquals(3, dropIndex(0, 800f, heights))
        assertEquals(1, dropIndex(3, -100f, heights))
        assertEquals(0, dropIndex(3, -800f, heights))
    }
}
