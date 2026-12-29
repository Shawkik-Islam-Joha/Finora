package com.shawkikjoha.finora.domain

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Test

class PortfolioOracleTest {
    // Independent integer arithmetic for bounded positive fixtures. No production rounding helpers.
    private fun nearest(n: Long, d: Long): Long {
        val q = n / d
        val twice = (n % d) * 2
        return if (twice > d || twice == d && q % 2 == 1L) q + 1 else q
    }

    @Test fun reconcileRandomPortfolios() {
        val rng = Random(410)
        val date = LocalDate.of(2024, 1, 31)
        repeat(2000) { index ->
            val principal = rng.nextLong(10000, 100000000)
            val count = rng.nextInt(2, 61)
            val annual = rng.nextInt(1, 31)
            val method = if (index % 2 == 0) LoanMethod.REDUCING else LoanMethod.FLAT
            val plan = loanSchedule(Bdt(principal), date, count, LoanFrequency.MONTHLY,
                method, annual.toBigDecimal(), Bdt(15))
            var left = principal
            var actualInterest = 0L
            val paid = rng.nextInt(1, count)
            var balance = 0L
            for ((i, row) in plan.withIndex()) {
                val part = (left + count - i - 1) / (count - i)
                val interest = nearest((if (method == LoanMethod.FLAT) principal else left) * annual, 1200L)
                check(row.date == date.plusMonths(i.toLong()) && row.principal.poisha == part)
                check(row.interest.poisha == interest && row.total.poisha == part + interest + 15)
                left -= part
                if (i < paid) {
                    balance = left
                    actualInterest += interest
                }
            }
            check(left == 0L)
            val days = rng.nextLong(1, 2000)
            val fdr = DepositTerms("d", "locked", "cash", "Bank", date, date.plusDays(days),
                Bdt(principal), rate = annual.toString())
            check(fdr.estimatedProceeds().poisha == principal + nearest(principal * annual * days, 36500L))

            val ana = rng.nextLong(1, 100)
            val price = rng.nextLong(1, 10000000)
            val gold = MetalRate("m", "gold", "22", 0, WeightUnit.BHORI, Bdt(price), 5.toBigDecimal())
                .value(WeightUnit.ANA.weight(ana.toBigDecimal()), resale = true)
            val expectedGold = nearest(ana * price * 95, 1600L)
            check(gold.poisha == expectedGold)

            val units = rng.nextLong(2, 1000)
            val sold = rng.nextLong(1, units)
            val proceeds = rng.nextLong(100, 100000)
            val sale = Position(units.toBigDecimal(), Bdt(principal)).sell(sold.toBigDecimal(), Bdt(proceeds), Bdt(25))
            val used = nearest(principal * sold, units)
            check(sale.remaining.basis.poisha == principal - used && sale.realizedGain.poisha == proceeds - 25 - used)
            val cash = proceeds - 25 - (principal - balance) - actualInterest - paid * 15
            val result = wealthSummary(Bdt(cash), mapOf("gold" to gold, "shares" to sale.remaining.value(Bdt(120))),
                listOf(LoanBalance("debt", LoanDirection.BORROWED, Bdt(balance))))
            check(result.netWorth?.poisha == proceeds - 25 - principal - actualInterest - paid * 15 +
                expectedGold + (units - sold) * 120)
        }
    }
}
