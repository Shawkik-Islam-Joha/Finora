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

class InvestmentScreenTest {
    @get:Rule val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FinoraDatabase::class.java).build()

    @After fun close() = db.close()

    @Test fun ownershipOnOpeningAndManualQuote() {
        val assets = RoomInvestmentRepository(db)
        val transactions = RoomTransactionRepository(db)
        compose.setContent { FinoraTheme { InvestmentScreen(assets, transactions) {} } }
        fun awaitText(value: String) {
            compose.waitUntil(15000) { compose.onAllNodesWithText(value, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        fun fill(tag: String, value: String) {
            compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
        }
        fun save() {
            compose.waitUntil(15000) { compose.onAllNodes(hasTestTag("save-investment") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("save-investment").assertIsEnabled().performClick()
            compose.waitUntil(15000) { compose.onAllNodesWithTag("save-investment").fetchSemanticsNodes().isEmpty() }
        }
        compose.waitUntil(15000) {
            compose.onAllNodesWithContentDescription("Add asset").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Add asset").assertIsDisplayed().assertHasClickAction().performClick()
        fill("Asset name", "Office")
        fill("Ownership (%)", "২৫")
        save()
        awaitText("No valuation yet")
        compose.onNodeWithText("Office").performClick()
        compose.onNodeWithText("Update value").performScrollTo().performClick()
        fill("Current total (৳)", "40000")
        save()
        awaitText("৳10,000.00")
        runBlocking {
            assertEquals(Bdt(1000000), RoomWealthRepository(db).summary().pricedAssets)
            assertTrue(transactions.observeAll().first().isEmpty())
        }
    }
}
