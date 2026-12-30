package com.shawkikjoha.finora.domain

import java.math.BigDecimal
import java.math.RoundingMode.HALF_EVEN
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class AssetClass(val label: String) {
    PROPERTY("Property"), VEHICLE("Vehicle"), ELECTRONICS("Electronics"), BUSINESS("Business asset"),
    COLLECTIBLE("Collectible"), SHARES("Shares"), FUND("Mutual fund"), BOND("Bond"), CUSTOM("Custom")
}

enum class InvestmentAction(val label: String) {
    OPENING("Opening"), GIFT("Gift"), PURCHASE("Purchase"), SALE("Sale"), LOSS("Write-off"),
    DIVIDEND("Dividend"), TOTAL("Manual total"), UNIT("Unit price"),
    STRAIGHT("Straight-line"), DECLINING("Declining balance");

    val acquisition get() = this == OPENING || this == GIFT || this == PURCHASE
    val disposal get() = this == SALE || this == LOSS
    val valuation get() = !acquisition && !disposal && this != DIVIDEND
    val depreciates get() = this == STRAIGHT || this == DECLINING
    val posts get() = this == PURCHASE || this == SALE || this == DIVIDEND
}

data class AssetInfo(val name: String, val type: AssetClass, val unit: String, val ownership: BigDecimal) {
    init {
        require(listOf(name, unit).all { it.isNotBlank() && it.length <= 60 && it.none(Char::isISOControl) })
        require(ownership.signum() > 0 && ownership <= BigDecimal(100) && ownership.scale() in 0..10)
    }
}

data class InvestmentEntry(
    val id: String, val day: LocalDate, val action: InvestmentAction,
    val quantity: BigDecimal = BigDecimal.ZERO, val amount: Bdt = Bdt.ZERO,
    val fees: Bdt = Bdt.ZERO, val rate: BigDecimal = BigDecimal.ZERO,
    val account: String? = null, val notes: String = "",
) {
    init {
        require(id.isNotBlank() && notes.length <= 500)
        require(quantity.scale() in 0..10 && quantity.precision() - quantity.scale() <= 16)
        require(if (action.acquisition || action.disposal) quantity.signum() > 0 else quantity.signum() == 0)
        require(amount >= Bdt.ZERO && fees >= Bdt.ZERO)
        require(action.posts == (account != null) && account?.isBlank() != true)
        require(rate.scale() in 0..10 && rate.signum() >= 0 && rate <= BigDecimal(100))
        require(action.depreciates || rate.signum() == 0)
        require(action.acquisition || action == InvestmentAction.SALE || fees == Bdt.ZERO)
        require(action != InvestmentAction.LOSS || amount == Bdt.ZERO)
        if (action.posts) require(amount > Bdt.ZERO && (action != InvestmentAction.SALE || amount > fees))
    }

    val cash get() = when (action) {
        InvestmentAction.PURCHASE -> Bdt.ZERO - (amount + fees)
        InvestmentAction.SALE -> amount - fees
        InvestmentAction.DIVIDEND -> amount
        else -> Bdt.ZERO
    }
}

/** Quotes describe 100% ownership. Cost, fees, dividends and proceeds are actual personal amounts. */
data class AssetQuote(val entry: InvestmentEntry, val referenceUnits: BigDecimal) {
    init { require(entry.action.valuation && referenceUnits.signum() > 0) }

    fun value(units: BigDecimal, ownership: BigDecimal, today: LocalDate): Bdt {
        require(today >= entry.day && units.signum() >= 0)
        var numerator = entry.amount.poisha.toBigDecimal() * units * ownership.movePointLeft(2)
        var denominator = if (entry.action == InvestmentAction.UNIT) BigDecimal.ONE else referenceUnits
        if (entry.action.depreciates) {
            val start = entry.day
            val span = ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(today))
            val months = if (start.plusMonths(span) > today) span - 1 else span
            val annual = entry.rate.movePointLeft(2)
            val year = BigDecimal(12)
            val declining = entry.action == InvestmentAction.DECLINING
            if (declining) numerator *= (BigDecimal.ONE - annual).pow(Math.toIntExact(months / 12))
            val elapsed = if (declining) months % 12 else months
            numerator *= (year - annual * elapsed.toBigDecimal()).max(BigDecimal.ZERO)
            denominator *= year
        }
        return Bdt(numerator.divide(denominator, 0, HALF_EVEN).longValueExact())
    }
}

data class Investment(
    val info: AssetInfo, val entries: List<InvestmentEntry>, val today: LocalDate,
) {
    val id = entries.first().id
    val position: Position
    val quote: AssetQuote?
    val value: Bdt?
    val realized: Bdt
    val dividends: Bdt
    val disposals: Map<String, Disposal>
    val unrealized get() = value?.minus(position.basis)
    val average get() = if (position.units.signum() == 0) null else
        position.basis.poisha.toBigDecimal().movePointLeft(2).divide(position.units, 8, HALF_EVEN)

    init {
        require(entries.first().action.acquisition)
        var current = Position(BigDecimal.ZERO, Bdt.ZERO)
        var latest: AssetQuote? = null
        var paid = Bdt.ZERO
        val sold = mutableMapOf<String, Disposal>()
        var previous = entries.first().day
        for ((index, e) in entries.withIndex()) {
            require(e.day in previous..today && (index == 0 || current.units.signum() > 0))
            previous = e.day
            when {
                e.action.acquisition -> {
                    require(index == 0 || e.action != InvestmentAction.OPENING)
                    current = current.buy(e.quantity, e.amount, e.fees)
                }
                e.action.disposal -> {
                    val sale = current.sell(e.quantity, e.amount, e.fees)
                    sold[e.id] = sale
                    current = sale.remaining
                }
                e.action.valuation -> latest = AssetQuote(e, current.units)
                else -> paid += e.amount
            }
        }
        position = current
        quote = latest
        disposals = sold
        val gain = sold.values.sumOf { it.realizedGain.poisha.toBigInteger() }
        if (gain.bitLength() > 63) throw ArithmeticException("Realized return overflow")
        realized = Bdt(gain.toLong())
        dividends = paid
        value = if (current.units.signum() == 0) Bdt.ZERO else latest?.value(current.units, info.ownership, today)
    }
}
