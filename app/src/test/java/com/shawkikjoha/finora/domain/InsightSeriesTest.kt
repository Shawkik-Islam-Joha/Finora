package com.shawkikjoha.finora.domain

import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class InsightSeriesTest {
    private val day = LocalDate.of(2024, 2, 29)
    private val zone = ZoneId.of("Asia/Dhaka")
    private fun entry(date: LocalDate, amount: Long, id: String? = null, kind: TransactionKind = TransactionKind.EXPENSE) =
        CashFlowRow(kind, amount, id, "a", date.atStartOfDay(zone).toInstant().toEpochMilli())

    @Test fun localCutoffAndCashFlow() {
        val rows = listOf(entry(day.minusDays(1), 1), entry(day, 25, "x"), entry(day, 50, kind = TransactionKind.INCOME),
            entry(day, 100, kind = TransactionKind.TRANSFER), entry(day.plusDays(1), 500), entry(day.minusMonths(6), 60))
        val series = InsightSeries.build(day, zone, rows, mapOf("x" to "Food"))
        assertEquals(6, series.flows.size)
        assertEquals(26.toBigInteger(), series.flows.sumOf { it.expenses })
        assertEquals(24.toBigInteger(), series.flows.last().net)
        assertEquals("Food", series.expenses.first().label)
        assertEquals(29, series.expenses.first().days.size)
        assertEquals(25.toBigInteger(), series.expenses.first().days.last())
        assertEquals("Uncategorized", series.expenses.last().label)
        assertEquals(50.toBigInteger(), series.income.single().total)
    }

    @Test fun stackedTotalsIncludeAllCategories() {
        val rows = (0..8).map { entry(day, Long.MAX_VALUE, it.toString()) } + entry(day.minusMonths(1), 99)
        val series = InsightSeries.build(day, zone, rows, emptyMap())
        assertEquals(4, series.leaders.size)
        assertEquals(Long.MAX_VALUE.toBigInteger() * 5.toBigInteger(), series.stacks.last().last())
        assertEquals(series.flows.map { it.expenses }, series.stacks.map { it.sumOf { value -> value } })
        assertEquals(emptyList<InsightCategory>(), InsightSeries.build(day, zone, emptyList(), emptyMap()).expenses)
    }

    @Test fun exactScaleAndMissingSamples() {
        val huge = BigInteger.TEN.pow(100)
        val scale = ChartScale(listOf(-huge, null, huge))
        assertEquals(0f, scale.height(-huge), 0f)
        assertEquals(.5f, scale.height(BigInteger.ZERO), 0f)
        assertEquals(1f, scale.height(huge), 0f)
        assertEquals(1f, huge.fraction(BigInteger.ONE), 0f)
        assertEquals(0f, huge.fraction(BigInteger.ZERO), 0f)
        assertEquals(0f, ChartScale(listOf(null)).height(BigInteger.ZERO), 0f)
    }
}
