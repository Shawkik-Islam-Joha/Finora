package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.domain.fraction
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// Presentation only: keep integer poisha for bounds and tick values, not Double money.
internal class PlotAxis(values: List<BigInteger?>) {
    private val zero = BigInteger.ZERO
    private val low = minOf(zero, values.filterNotNull().minOrNull() ?: zero)
    private val high = maxOf(zero, values.filterNotNull().maxOrNull() ?: zero)
    private val range = (high - low).max(BigInteger.ONE)
    private val raw = (range + BigInteger.valueOf(3)) / BigInteger.valueOf(4)
    private val magnitude = BigInteger.TEN.pow(raw.toString().length - 1)
    private val step = listOf(1, 2, 5, 10).map { magnitude * it.toBigInteger() }.first { it >= raw }
    private val bottom = low - low.mod(step)
    private val top = maxOf(step.takeIf { low == high } ?: zero, high + (-high).mod(step))
    val ticks = generateSequence(top) { (it - step).takeIf { tick -> tick >= bottom } }.toList()

    fun height(value: BigInteger): Float = (value - bottom).fraction(top - bottom)
}

internal fun axisAmount(poisha: BigInteger): String {
    val amount = BigDecimal(poisha, 2)
    val size = amount.abs()
    if (size >= BigDecimal.TEN.pow(12)) {
        return amount.round(java.math.MathContext(4, RoundingMode.HALF_UP)).stripTrailingZeros().toEngineeringString()
    }
    for ((power, suffix) in listOf(9 to "B", 6 to "M", 3 to "k")) {
        if (size >= BigDecimal.TEN.pow(power)) return amount.movePointLeft(power).stripTrailingZeros().toPlainString() + suffix
    }
    return amount.stripTrailingZeros().toPlainString()
}

internal fun chartIndex(x: Float, width: Float, count: Int): Int {
    require(count > 0)
    return if (width <= 0f) 0 else (x / width * count).toInt().coerceIn(0, count - 1)
}

internal fun chartDate(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("d MMM uuuu"))
