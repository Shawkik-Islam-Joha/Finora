package com.shawkikjoha.finora.data.repository

import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.MetalAction.*
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RoomMetalTest {
    @Test fun sharedRatesAndReservedSavings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, FinoraDatabase::class.java).build()
        try {
            val day = LocalDate.now().minusDays(40)
            val repo = RoomMetalRepository(db)
            val wealth = RoomWealthRepository(db)
            val lot = MetalLot("Coin", "Silver", "Coin", 24.toBigDecimal(), BigDecimal.ONE,
                BigDecimal.ZERO, WeightUnit.GRAM, Bdt(2001), Bdt.ZERO, Bdt.ZERO, "")
            RoomAccountRepository(db).save(Account("s", "Savings", AccountType.SAVINGS, day, Bdt(5000)))
            db.wealth().addGoal(com.shawkikjoha.finora.data.local.entity.GoalEntity("g", "Goal", 3000))
            wealth.allocate(SavingsAllocation("fund", "g", "s", Bdt(3000)))
            try {
                repo.acquire("reserved", lot, day, PURCHASE, "s")
                fail("Spent reserved savings")
            } catch (e: LedgerViolation) { assertEquals(LedgerError.RESERVED, e.reason) }
            assertNull(db.wealth().event("reserved"))
            repo.acquire("one", lot, day, OPENING, null)
            repo.acquire("two", lot.copy(metal = "silver"), day, GIFT, null)
            repo.acquire("three", lot.copy(karats = 22.toBigDecimal()), day, GIFT, null)
            suspend fun firstLot() = repo.observe().first().single { it.id == "one" }
            repo.price(firstLot(), "first", day, WeightUnit.GRAM, Bdt(1000), 10.toBigDecimal())
            assertEquals(Bdt(1800), wealth.summary().pricedAssets)
            assertEquals(setOf("three"), wealth.summary().missingPrices)
            repo.price(firstLot(), "second", day.plusDays(2), WeightUnit.KILOGRAM, Bdt(2000000), BigDecimal.ZERO)
            assertEquals(Bdt(4000), wealth.summary().pricedAssets)
            repo.removePrice(firstLot())
            assertEquals(Bdt(1800), wealth.summary().pricedAssets)
            assertEquals(Bdt(5000), wealth.summary().funds)
            assertEquals(Bdt(3000), wealth.reserved("s"))
        } finally { db.close() }
    }

    @Test fun reconcileAndReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "metals-" + UUID.randomUUID()
        var db = FinoraDatabase.open(context, file)
        try {
            val day = LocalDate.now().minusDays(1)
            val repo = RoomMetalRepository(db)
            val ledger = RoomTransactionRepository(db)
            val wealth = RoomWealthRepository(db)
            val lot = MetalLot("Ring", "Gold", "Jewelry", 22.toBigDecimal(), 2.toBigDecimal(),
                BigDecimal.ZERO, WeightUnit.BHORI, Bdt(10000), Bdt(100), Bdt(10), "সোনা")
            RoomAccountRepository(db).save(Account("a", "Cash", AccountType.CASH, day, Bdt(20000)))
            suspend fun row() = repo.observe().first().single()
            suspend fun reject(block: suspend () -> Unit) {
                try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) { }
            }
            reject { repo.acquire("bad", lot, day, PURCHASE, "missing") }
            assertNull(db.wealth().event("bad"))
            repo.acquire("buy", lot, day, PURCHASE, "a")
            reject { repo.acquire("buy", lot, day, PURCHASE, "a") }
            reject { ledger.delete(ledger.find("buy")!!) }
            assertNull(wealth.summary().netWorth)
            repo.price(row(), "quote", day, WeightUnit.BHORI, Bdt(15000000), BigDecimal.ZERO)
            assertEquals(Bdt(30000000), wealth.summary().pricedAssets)
            val before = row()
            reject { repo.dispose(before, "bad", day, LOSS, 24.toBigDecimal(), Bdt.ZERO, Bdt.ZERO, null) }
            repo.dispose(before, "sale", day, SALE, WeightUnit.BHORI.grams, Bdt(6000), Bdt(50), "a")
            reject { repo.reverse(before) }
            val totals = ledger.observeOverview().first().accounts.summary
            assertEquals(Bdt(15840), totals.total)
            assertEquals(Bdt.ZERO, totals.income)
            assertEquals(Bdt.ZERO, totals.expenses)
            assertEquals(Bdt(5055), row().position.basis)
            repo.dispose(row(), "damage", day, DAMAGE, row().position.units, Bdt.ZERO, Bdt.ZERO, null)
            assertEquals(Bdt.ZERO, wealth.summary().pricedAssets)
            repo.reverse(row())
            repo.edit(row(), "Edited", lot.notes)
            db.close()
            db = FinoraDatabase.open(context, file)
            val reopened = RoomMetalRepository(db)
            val saved = reopened.observe().first().single()
            assertEquals("Edited", saved.lot.name)
            assertEquals(lot.notes, saved.lot.notes)
            assertEquals(Bdt(5055), saved.position.basis)
            reopened.reverse(saved)
            reopened.reverse(reopened.observe().first().single())
            assertTrue(reopened.observe().first().isEmpty())
            assertEquals(Bdt(20000), RoomWealthRepository(db).summary().funds)
        } finally {
            db.close()
            context.deleteDatabase(file)
        }
    }
}
