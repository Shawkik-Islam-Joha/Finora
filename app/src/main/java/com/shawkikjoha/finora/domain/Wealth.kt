package com.shawkikjoha.finora.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

enum class LoanDirection { LENT, BORROWED }

private fun BigInteger.money(): Bdt {
    if (bitLength() > 63) throw ArithmeticException("BDT overflow")
    return Bdt(toLong())
}

private fun BigDecimal.roundMoney() = Bdt(setScale(0, RoundingMode.HALF_EVEN).longValueExact())
private fun Iterable<Bdt>.sumWide() = fold(BigInteger.ZERO) { sum, amount -> sum + amount.poisha.toBigInteger() }

/** Locked and reserved balances are disjoint subsets of the same savings balance. */
fun availableSavings(balance: Bdt, locked: Bdt, reserved: Bdt): Bdt {
    require(locked >= Bdt.ZERO && reserved >= Bdt.ZERO)
    val free = balance - locked - reserved
    require(free >= Bdt.ZERO)
    return free
}

/** Nominal annual percentage, complete months. Null frequency means simple interest. */
fun estimatedMaturity(principal: Bdt, annualPercent: BigDecimal, months: Int, compoundsPerYear: Int? = null): Bdt {
    require(principal >= Bdt.ZERO && months in 0..1200)
    require(annualPercent.signum() >= 0 && annualPercent.scale() in 0..12 && annualPercent.precision() - annualPercent.scale() <= 8)
    val amount = principal.poisha.toBigDecimal()
    val denominator: BigDecimal
    val numerator: BigDecimal
    if (compoundsPerYear == null) {
        denominator = BigDecimal(1200)
        numerator = denominator + annualPercent * BigDecimal(months)
    } else {
        require(compoundsPerYear in listOf(1, 2, 4, 6, 12))
        val period = 12 / compoundsPerYear
        require(months % period == 0)
        val base = BigDecimal(100 * compoundsPerYear)
        numerator = (base + annualPercent).pow(months / period)
        denominator = base.pow(months / period)
    }
    return Bdt((amount * numerator).divide(denominator, 0, RoundingMode.HALF_EVEN).longValueExact())
}

data class Position(val units: BigDecimal, val basis: Bdt) {
    init {
        require(units.signum() >= 0 && units.scale() in 0..18 && units.precision() <= 38)
        require(basis >= Bdt.ZERO && (units.signum() > 0 || basis == Bdt.ZERO))
    }

    fun buy(quantity: BigDecimal, cost: Bdt, fees: Bdt = Bdt.ZERO): Position {
        require(quantity.scale() in 0..18 && quantity.precision() <= 38)
        require(quantity.signum() > 0 && cost >= Bdt.ZERO && fees >= Bdt.ZERO)
        return Position(units + quantity, basis + cost + fees)
    }

    fun value(unitPrice: Bdt): Bdt {
        require(unitPrice >= Bdt.ZERO)
        return (units * unitPrice.poisha.toBigDecimal()).roundMoney()
    }

    fun sell(quantity: BigDecimal, proceeds: Bdt, fees: Bdt = Bdt.ZERO): Disposal {
        require(quantity.scale() in 0..18 && quantity.precision() <= 38)
        require(quantity.signum() > 0 && quantity <= units && proceeds >= Bdt.ZERO && fees >= Bdt.ZERO)
        val used = Bdt((basis.poisha.toBigDecimal() * quantity).divide(units, 0, RoundingMode.HALF_EVEN).longValueExact())
        return Disposal(Position(units - quantity, basis - used), used, proceeds - fees - used)
    }
}

data class Disposal(val remaining: Position, val costBasis: Bdt, val realizedGain: Bdt)

data class LoanBalance(val id: String, val direction: LoanDirection, val outstanding: Bdt) {
    init { require(id.isNotBlank() && outstanding >= Bdt.ZERO) }

    fun repay(principal: Bdt, interest: Bdt = Bdt.ZERO, fees: Bdt = Bdt.ZERO): Settlement {
        require(principal >= Bdt.ZERO && principal <= outstanding && interest >= Bdt.ZERO && fees >= Bdt.ZERO)
        val total = principal + interest + fees
        require(total > Bdt.ZERO)
        return Settlement(copy(outstanding = outstanding - principal), total, interest, fees)
    }
}

data class Settlement(val remaining: LoanBalance, val total: Bdt, val interest: Bdt, val fees: Bdt)

data class WealthSummary(
    val funds: Bdt,
    val pricedAssets: Bdt,
    val receivables: Bdt,
    val liabilities: Bdt,
    val missingPrices: Set<String>,
) {
    internal val assetsWide get() = if (missingPrices.isEmpty())
        listOf(funds, pricedAssets, receivables).sumWide() else null
    internal val netWide get() = assetsWide?.minus(liabilities.poisha.toBigInteger())
    val totalAssets: Bdt? get() = assetsWide?.money()
    val netWorth: Bdt? get() = netWide?.money()
}

/** Pass one attributable valuation per holding, using null when no price exists at the cutoff. */
fun wealthSummary(funds: Bdt, assets: Map<String, Bdt?>, loans: List<LoanBalance>): WealthSummary {
    require(loans.distinctBy { it.id }.size == loans.size)
    require(assets.all { (id, value) -> id.isNotBlank() && (value == null || value >= Bdt.ZERO) })
    fun total(direction: LoanDirection) = loans.filter { it.direction == direction }.map { it.outstanding }.sumWide().money()
    return WealthSummary(funds, assets.values.filterNotNull().sumWide().money(), total(LoanDirection.LENT),
        total(LoanDirection.BORROWED), assets.filterValues { it == null }.keys)
}
