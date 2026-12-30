package com.shawkikjoha.finora.domain

import com.shawkikjoha.finora.ui.home.PlotAxis
import com.shawkikjoha.finora.ui.home.axisAmount
import com.shawkikjoha.finora.ui.home.chartIndex
import com.shawkikjoha.finora.ui.home.chartDate
import java.math.BigInteger
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ChartPresentationTest {
    @Test fun positiveAndSignedAxesIncludeZeroAndAllValues() {
        val axis = PlotAxis(listOf(3050025.toBigInteger(), 105350.toBigInteger(), null))
        assertEquals(BigInteger.ZERO, axis.ticks.last())
        assertEquals(0f, axis.height(BigInteger.ZERO), 0f)
        assertTrue(axis.ticks.first() >= 3050025.toBigInteger())
        assertTrue(axis.height(3050025.toBigInteger()) > axis.height(105350.toBigInteger()))
        val signed = PlotAxis(listOf((-250000).toBigInteger(), null, 500000.toBigInteger()))
        assertTrue(signed.ticks.contains(BigInteger.ZERO))
        assertTrue(signed.height(BigInteger.ZERO) in 0.01f..0.99f)
        assertTrue(signed.height((-250000).toBigInteger()) < signed.height(BigInteger.ZERO))
        assertTrue(signed.height(500000.toBigInteger()) > signed.height(BigInteger.ZERO))
    }

    @Test fun missingZeroTinyAndVeryWideAxesRemainBounded() {
        val zero = PlotAxis(listOf(null, BigInteger.ZERO))
        assertTrue(zero.ticks.first() > zero.ticks.last())
        val tiny = PlotAxis(listOf(BigInteger.ONE))
        assertTrue(tiny.height(BigInteger.ONE) > 0f)
        val huge = BigInteger.TEN.pow(100)
        val axis = PlotAxis(listOf(-huge, huge))
        assertTrue(axis.height(-huge) in 0f..1f)
        assertTrue(axis.height(huge) in 0f..1f)
        assertTrue(axis.ticks.size <= 7)
        assertEquals(axis.ticks.size, axis.ticks.map(::axisAmount).distinct().size)
        assertEquals("1.5k", axisAmount(150000.toBigInteger()))
        assertEquals("-0.01", axisAmount((-1).toBigInteger()))
    }

    @Test fun chartTouchUsesPlotBoundsAndDateIsReadable() {
        assertEquals(0, chartIndex(-10f, 300f, 6))
        assertEquals(2, chartIndex(125f, 300f, 6))
        assertEquals(5, chartIndex(300f, 300f, 6))
        assertEquals(5, chartIndex(500f, 300f, 6))
        assertEquals(0, chartIndex(0f, 0f, 6))
        assertEquals("8 Feb 2024", chartDate(LocalDate.of(2024, 2, 8)))
    }
}
