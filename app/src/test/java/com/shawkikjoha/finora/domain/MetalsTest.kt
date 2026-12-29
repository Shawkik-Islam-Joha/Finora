package com.shawkikjoha.finora.domain

import com.shawkikjoha.finora.domain.WeightUnit.*
import org.junit.Assert.*
import org.junit.Test

class MetalsTest {
    @Test fun exactUnitsAndLocalDigits() {
        listOf(BHORI to "1", ANA to "16", RATI to "96", POINT to "960", GRAM to "11.664",
            KILOGRAM to "0.011664").forEach { (unit, value) ->
            assertEquals("11.664", unit.weight(value.toBigDecimal()).plain())
        }
        assertEquals("31.1034768", TROY_OUNCE.weight(metalNumber("১.০")!!).plain())
        listOf("-1", "1e8", "NaN", "1,2", "1.00000000001").forEach { assertNull(metalNumber(it)) }
    }

    @Test fun quoteIsAlreadyPuritySpecific() {
        val rate = MetalRate("r", "gold", "22", 0, BHORI, Bdt(15000000), "7.5".toBigDecimal())
        val grams = BHORI.weight(2.toBigDecimal())
        assertEquals(Bdt(30000000), rate.value(grams))
        assertEquals(Bdt(27750000), rate.value(grams, true))
        assertEquals(Bdt(15625), rate.value(POINT.grams))
        assertThrows(ArithmeticException::class.java) { rate.copy(price = Bdt(Long.MAX_VALUE)).value(grams) }
        assertThrows(IllegalArgumentException::class.java) { rate.copy(deduction = 101.toBigDecimal()) }
    }

    @Test fun stonesAndFeesAndFinalRemainder() {
        val lot = MetalLot("Ring", "gold", "Jewelry", 22.toBigDecimal(), 4.toBigDecimal(),
            1.toBigDecimal(), GRAM, Bdt(90), Bdt(10), Bdt(1), "")
        assertThrows(IllegalArgumentException::class.java) { lot.copy(stones = lot.gross) }
        assertThrows(IllegalArgumentException::class.java) { lot.copy(karats = 25.toBigDecimal()) }
        val position = Position(lot.net, lot.basis)
        assertThrows(IllegalArgumentException::class.java) { position.sell(lot.gross, Bdt.ZERO) }
        val sale = position.sell(GRAM.grams, Bdt(50), Bdt(1))
        assertEquals(Bdt(15), sale.realizedGain)
        assertEquals(Bdt(67), sale.remaining.basis)
        assertEquals(Bdt.ZERO, sale.remaining.sell(sale.remaining.units, Bdt.ZERO).remaining.basis)
    }
}
