package com.shawkikjoha.finora.ui.accounts

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.repository.*
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.ui.theme.FinoraTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class MetalScreenTest {
    @get:Rule val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java).build()

    @After fun close() = db.close()

    @Test fun openingAndMatchingQuoteWithoutAnAccount() {
        val metals = RoomMetalRepository(db)
        val transactions = RoomTransactionRepository(db)
        compose.setContent { FinoraTheme { MetalScreen(metals, transactions) {} } }

        fun awaitText(value: String) {
            compose.waitUntil(15000) { compose.onAllNodesWithText(value, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        fun fill(tag: String, text: String) {
            compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(text)
        }
        fun save() {
            compose.onNodeWithText("Save").assertIsEnabled().performClick()
            compose.waitUntil(15000) { compose.onAllNodesWithText("Save").fetchSemanticsNodes().isEmpty() }
        }

        compose.waitUntil(15000) {
            compose.onAllNodesWithContentDescription("Add holding").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Add holding").assertIsDisplayed().assertHasClickAction().performClick()
        fill("Name", "Bangle")
        fill("Gross weight", "২")
        save()
        awaitText("No matching price")
        compose.onNodeWithText("Bangle").performClick()
        compose.onNodeWithText("Set price").performScrollTo().performClick()
        fill("Price (৳)", "150000")
        save()
        awaitText("৳3,00,000.00")
        runBlocking {
            assertEquals(Bdt(30000000), RoomWealthRepository(db).summary().pricedAssets)
            assertTrue(transactions.observeAll().first().isEmpty())
        }
    }
}
