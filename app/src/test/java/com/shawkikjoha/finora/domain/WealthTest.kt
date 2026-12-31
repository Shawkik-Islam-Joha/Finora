package com.shawkikjoha.finora.domain

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class WealthTest {
    private fun decimal(value: String) = BigDecimal(value)

    @Test fun lockedAndAllocatedFundsAreSubsetsOfSavings() {
        assertEquals(Bdt(1_000_000), availableSavings(Bdt(2_200_000), Bdt(400_000), Bdt(800_000)))
        assertThrows(IllegalArgumentException::class.java) { availableSavings(Bdt(100), Bdt(50), Bdt(51)) }
        assertThrows(IllegalArgumentException::class.java) { availableSavings(Bdt(100), Bdt(-1), Bdt.ZERO) }
    }

    @Test fun halfPoishaTiesRoundOnlyAtTheDefinedBoundary() {
        // 1% simple annual interest on 50 and 150 poisha produces exact 50.5 and 151.5 ties.
        assertEquals(Bdt(50), estimatedMaturity(Bdt(50), decimal("1"), 12))
        assertEquals(Bdt(152), estimatedMaturity(Bdt(150), decimal("1"), 12))
        // Analytics averages are displayed half-up, unlike a maturity estimate.
        assertEquals(51.toBigInteger(), 101.toBigInteger().mean(2))
    }

    @Test fun maturityUsesWholePeriodsAndRoundsOnlyTheFinalEstimate() {
        val start = Bdt(100000)
        assertEquals(start, estimatedMaturity(start, decimal("0"), 36, 12))
        assertEquals(Bdt(118000), estimatedMaturity(start, decimal("12"), 18))
        assertEquals(Bdt(112683), estimatedMaturity(start, decimal("12"), 12, 12))
        assertEquals(Bdt(2), estimatedMaturity(Bdt(1), decimal("50"), 12))
        assertEquals(Bdt(4), estimatedMaturity(Bdt(3), decimal("50"), 12))
        assertThrows(IllegalArgumentException::class.java) { estimatedMaturity(start, decimal("6"), 5, 4) }
        assertThrows(ArithmeticException::class.java) { estimatedMaturity(Bdt(Long.MAX_VALUE), decimal("1"), 12) }
    }

    @Test fun fractionalSalePreservesResidualCostAndSubtractsFeesOnce() {
        val holding = Position(BigDecimal.ZERO, Bdt.ZERO).buy(decimal("1.50"), Bdt(99), Bdt(1))
        assertEquals(Bdt(300), holding.value(Bdt(200)))
        val first = holding.sell(decimal("0.50"), Bdt(100), Bdt(2))
        assertEquals(Bdt(33), first.costBasis)
        assertEquals(Bdt(65), first.realizedGain)
        val last = first.remaining.sell(decimal("1"), Bdt(60))
        assertEquals(Bdt(-7), last.realizedGain)
        assertEquals(holding.basis, first.costBasis + last.costBasis)
        assertEquals(Bdt.ZERO, last.remaining.basis)
        assertThrows(IllegalArgumentException::class.java) { holding.sell(decimal("1.50001"), Bdt.ZERO) }
    }

    @Test fun repaymentsReducePrincipalOnlyAndNeverReverseTheDirection() {
        val debt = LoanBalance("bank", LoanDirection.BORROWED, Bdt(1000000))
        val paid = debt.repay(Bdt(200000), Bdt(25000), Bdt(5000))
        assertEquals(Bdt(230000), paid.total)
        assertEquals(Bdt(800000), paid.remaining.outstanding)
        val before = wealthSummary(Bdt(1000000), emptyMap(), listOf(debt))
        val after = wealthSummary(Bdt(770000), emptyMap(), listOf(paid.remaining))
        assertEquals(Bdt.ZERO, before.netWorth)
        assertEquals(Bdt(-30000), after.netWorth)
        assertThrows(IllegalArgumentException::class.java) { paid.remaining.repay(Bdt(800001)) }
        assertThrows(IllegalArgumentException::class.java) { debt.repay(Bdt.ZERO) }
        val lent = LoanBalance("friend", LoanDirection.LENT, Bdt(500000))
        val received = lent.repay(Bdt(200000), Bdt(10000))
        assertEquals(Bdt(510000), wealthSummary(received.total, emptyMap(), listOf(received.remaining)).netWorth)
    }

    @Test fun portfolioReconcilesAndAnUnknownPriceIsNotZero() {
        val funds = Bdt(6982325)
        val loans = listOf(LoanBalance("friend", LoanDirection.LENT, Bdt(1500000)),
            LoanBalance("loan", LoanDirection.BORROWED, Bdt(5000000)),
            LoanBalance("other", LoanDirection.BORROWED, Bdt(500000)))
        val complete = wealthSummary(funds, mapOf("gold" to Bdt(40000000)), loans)
        assertEquals(Bdt(48482325), complete.totalAssets)
        assertEquals(Bdt(42982325), complete.netWorth)
        assertEquals(Bdt(1500000), complete.receivables)
        assertEquals(Bdt(5500000), complete.liabilities)
        val unknown = wealthSummary(funds, mapOf("gold" to null, "scrap" to Bdt.ZERO), loans)
        assertEquals(setOf("gold"), unknown.missingPrices)
        assertNull(unknown.netWorth)
        assertNull(unknown.totalAssets)
        assertThrows(IllegalArgumentException::class.java) { wealthSummary(funds, emptyMap(), loans + loans.first()) }
    }

    @Test fun wideIntermediatesCancelButOverflowingFinalValuesFail() {
        val max = Bdt(Long.MAX_VALUE)
        val summary = wealthSummary(max, mapOf("land" to max), listOf(LoanBalance("bank", LoanDirection.BORROWED, max)))
        assertEquals(max, summary.netWorth)
        assertThrows(ArithmeticException::class.java) { summary.totalAssets }
        assertThrows(ArithmeticException::class.java) { wealthSummary(max, mapOf("land" to Bdt(1)), emptyList()).netWorth }
    }
}
