package com.shawkikjoha.finora.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BdtTest {
    @Test
    fun acceptsPlainTakaAndBengaliDigits() {
        assertEquals(Bdt(125_075), Bdt.parseOrNull(" ১২৫০.৭৫ "))
        assertEquals(Bdt(10), Bdt.parseOrNull("+0.1"))
        assertEquals(Bdt(-700), Bdt.parseOrNull("-7"))
        assertEquals(Bdt.ZERO, Bdt.parseOrNull("-0.00"))
    }

    @Test
    fun rejectsAmbiguityExcessPrecisionAndOutOfRangeInput() {
        for (text in listOf("", "-", ".", "1.", "0.001", "1.250", "1,250", "1e3", "৳1", "NaN",
            "92233720368547758.08", "-92233720368547758.09")) {
            assertNull(text, Bdt.parseOrNull(text))
        }
    }

    @Test
    fun formatsInBangladeshiGroupsAndRoundTripsBothLimits() {
        assertEquals("৳0.01", Bdt(1).format())
        assertEquals("৳999.00", Bdt(99_900).format())
        assertEquals("৳1,000.00", Bdt(100_000).format())
        assertEquals("-৳1,23,45,678.90", Bdt(-1_234_567_890).format())
        for (value in listOf(Long.MIN_VALUE, -1L, 0L, 1L, Long.MAX_VALUE)) {
            assertEquals(Bdt(value), Bdt.parseOrNull(Bdt(value).decimal()))
        }
    }

    @Test
    fun checkedArithmeticNeverWrapsOrDrifts() {
        assertEquals(Bdt(30), Bdt(10) + Bdt(20))
        assertEquals(Bdt(-10), Bdt(10) - Bdt(20))
        assertThrows(ArithmeticException::class.java) { Bdt(Long.MAX_VALUE) + Bdt(1) }
        assertThrows(ArithmeticException::class.java) { Bdt(Long.MIN_VALUE) - Bdt(1) }
    }
}
