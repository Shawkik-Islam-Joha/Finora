package com.shawkikjoha.finora.domain

import java.math.BigDecimal
import java.math.RoundingMode.HALF_EVEN
import java.time.LocalDate

enum class WeightUnit(val label: String, factor: String) {
    BHORI("bhori", "11.664"), ANA("ana", "0.729"), RATI("rati", "0.1215"),
    POINT("point", "0.01215"), GRAM("g", "1"), KILOGRAM("kg", "1000"),
    TROY_OUNCE("oz t", "31.1034768");

    val grams = BigDecimal(factor)
    fun weight(value: BigDecimal): BigDecimal {
        require(value.signum() >= 0 && value.scale() in 0..10 && value.precision() - value.scale() <= 16)
        return value * grams
    }
}

fun metalNumber(text: String): BigDecimal? {
    val plain = text.trim().map { if (it in '০'..'৯') '0' + (it - '০') else it }.joinToString("")
    return if (Regex("""[0-9]{1,16}(?:\.[0-9]{1,10})?""").matches(plain)) plain.toBigDecimal() else null
}

fun BigDecimal.plain() = stripTrailingZeros().toPlainString()

data class MetalLot(
    val name: String, val metal: String, val form: String, val karats: BigDecimal,
    val gross: BigDecimal, val stones: BigDecimal, val unit: WeightUnit,
    val cost: Bdt, val making: Bdt, val extra: Bdt, val notes: String,
) {
    val net = unit.weight(gross) - unit.weight(stones)
    val basis = cost + making + extra
    init {
        require(listOf(name, metal, form).all { it.isNotBlank() && it.length <= 60 && it.none(Char::isISOControl) })
        require(notes.length <= 500 && net.signum() > 0)
        require(karats.signum() > 0 && karats <= BigDecimal(24) && karats.scale() in 0..10)
        require(listOf(cost, making, extra).all { it >= Bdt.ZERO })
    }
}

data class MetalRate(
    val id: String, val metal: String, val purity: String, val at: Long,
    val unit: WeightUnit, val price: Bdt, val deduction: BigDecimal,
) {
    init {
        require(id.isNotBlank() && price > Bdt.ZERO)
        require(deduction.signum() >= 0 && deduction <= BigDecimal(100) && deduction.scale() in 0..10)
    }

    // A quote already describes this purity. Divide only once, at the poisha boundary.
    fun value(grams: BigDecimal, resale: Boolean = false): Bdt {
        require(grams.signum() >= 0)
        val factor = if (resale) BigDecimal.ONE - deduction.movePointLeft(2) else BigDecimal.ONE
        return Bdt((grams * price.poisha.toBigDecimal() * factor).divide(unit.grams, 0, HALF_EVEN).longValueExact())
    }
}

enum class MetalAction { OPENING, GIFT, PURCHASE, SALE, LOSS, DAMAGE }

data class MetalStep(
    val id: String, val action: MetalAction, val day: LocalDate, val grams: BigDecimal,
    val amount: Bdt, val fees: Bdt, val account: String?,
) {
    val cash get() = when (action) {
        MetalAction.PURCHASE -> Bdt.ZERO - (amount + fees)
        MetalAction.SALE -> amount - fees
        else -> Bdt.ZERO
    }
}

data class MetalRecord(
    val id: String, val lot: MetalLot, val steps: List<MetalStep>, val rates: List<MetalRate>,
) {
    val rate get() = rates.firstOrNull()
    val position: Position
    val gains: Map<String, Bdt>
    init {
        val first = steps.first()
        var current = Position(first.grams, first.amount + first.fees)
        gains = steps.drop(1).associate { step ->
            val sale = current.sell(step.grams, step.amount, step.fees)
            current = sale.remaining
            step.id to sale.realizedGain
        }
        position = current
    }
}
