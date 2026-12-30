package com.shawkikjoha.finora.domain

import com.shawkikjoha.finora.domain.InvestmentAction.*
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class InvestmentTest {
    private val start = LocalDate.of(2024, 2, 29)
    private val info = AssetInfo("Studio", AssetClass.PROPERTY, "unit", 25.toBigDecimal())
    private val opening = InvestmentEntry("a", start, OPENING, 2.toBigDecimal(), Bdt(10000))
    private val manual = InvestmentEntry("v", start, TOTAL, amount = Bdt(80000))
    private fun holding(vararg rows: InvestmentEntry) = Investment(info, listOf(opening, *rows), start)

    @Test fun ownershipOnceAndPartialSale() {
        val sale = InvestmentEntry("s", start, SALE, BigDecimal.ONE, Bdt(8000), Bdt(200), account = "a")
        val dividend = InvestmentEntry("d", start, DIVIDEND, amount = Bdt(123), account = "a")
        val row = holding(manual, sale, dividend)
        assertEquals(Bdt(10000), row.value)
        assertEquals(Bdt(5000), row.unrealized)
        assertEquals(Bdt(2800), row.realized)
        assertEquals(Bdt(123), row.dividends)
        assertEquals(Bdt(7800), sale.cash)
        assertEquals(Bdt(10000), holding(manual.copy(action = UNIT, amount = Bdt(40000)), sale).value)
        assertEquals(Bdt.ZERO, holding(sale, sale.copy(id = "s2")).value)
        assertNull(holding().value)
    }

    @Test fun averageBasisAcrossBuysAndRemainder() {
        val buy = InvestmentEntry("b", start, PURCHASE, BigDecimal.ONE, Bdt(5000), Bdt(1), account = "c")
        val loss = InvestmentEntry("l", start, LOSS, BigDecimal.ONE)
        assertEquals(Bdt(-5001), buy.cash)
        assertEquals(Bdt(10001), holding(buy, loss).position.basis)
        assertEquals(Bdt(-15001), holding(buy, loss, loss.copy(id = "f", quantity = 2.toBigDecimal())).realized)
    }

    @Test fun annualDeclineAndStraightLineUseCompleteClampedMonths() {
        fun quote(action: InvestmentAction, months: Long) = AssetQuote(
            manual.copy(action = action, rate = 20.toBigDecimal()), opening.quantity
        ).value(opening.quantity, info.ownership, start.plusMonths(months))
        assertEquals(Bdt(16000), quote(STRAIGHT, 12))
        assertEquals(Bdt(12000), quote(STRAIGHT, 24))
        assertEquals(Bdt(12800), quote(DECLINING, 24))
        assertEquals(Bdt(14400), quote(DECLINING, 18))
        assertEquals(Bdt.ZERO, quote(STRAIGHT, 72))
    }

    @Test fun rejectInvalidInputsAndOverflow() {
        fun reject(block: () -> Unit) = assertThrows(IllegalArgumentException::class.java) { block() }
        reject { info.copy(ownership = BigDecimal.ZERO) }
        reject { info.copy(ownership = 101.toBigDecimal()) }
        reject { holding(opening.copy(action = LOSS, quantity = 3.toBigDecimal(), amount = Bdt.ZERO)) }
        reject { holding(manual.copy(day = start.plusDays(1))) }
        reject { manual.copy(action = STRAIGHT, rate = 101.toBigDecimal()) }
        reject { opening.copy(action = PURCHASE) }
        reject { holding(opening.copy(id = "extra")) }
        assertThrows(ArithmeticException::class.java) {
            Investment(info.copy(ownership = 100.toBigDecimal()),
                listOf(opening, manual.copy(action = UNIT, amount = Bdt(Long.MAX_VALUE))), start)
        }
    }
}
