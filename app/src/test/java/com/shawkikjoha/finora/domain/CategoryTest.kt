package com.shawkikjoha.finora.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class CategoryTest {
    private val category = Category("c", "  Food & dining  ", CategoryKind.EXPENSE, "food", 42)

    @Test fun trimsOnlyEdgesAndKeepsAppearance() {
        assertEquals(category.copy(name = "Food & dining"), category.normalized())
        val max = category.copy(name = "a".repeat(60))
        assertEquals(max, max.normalized())
    }

    @Test fun rejectsBlankControlCharactersAndLongNames() {
        for (name in listOf("   ", "A\nB", "a".repeat(61))) {
            try {
                category.copy(name = name).normalized()
                fail("Invalid category accepted")
            } catch (failure: CategoryException) {
                assertEquals(CategoryIssue.NAME, failure.issue)
            }
        }
    }
}
