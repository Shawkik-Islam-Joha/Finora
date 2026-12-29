package com.shawkikjoha.finora.domain

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DebtTest {
    private val issue = LocalDate.of(2024, 1, 1)
    private val first = issue.plusDays(30)
    private val amount = Bdt(1000000)
    private val schedule = loanSchedule(amount, first, 5, LoanFrequency.MONTHLY,
        LoanMethod.FREE, 0.toBigDecimal(), Bdt.ZERO)
    private val loan = Debt(DebtTerms("id", "Bank", LoanDirection.BORROWED, amount, amount, issue,
        schedule.last().date, "cash", true, method = LoanMethod.FREE, schedule = schedule))

    @Test fun manualAndCalculatedDuesAreExact() {
        assertEquals(LocalDate.of(2024, 2, 29), schedule[1].date)
        assertEquals(LocalDate.of(2024, 3, 31), schedule[2].date)
        val rows = parseLoanSchedule("2024-01-31 ২০০০ ২৫০ ৫০\n2024-02-29,8000,0,0")
        assertEquals(Bdt(230000), rows.first().total)
        assertEquals(2, loan.terms.copy(method = LoanMethod.MANUAL, due = rows.last().date, schedule = rows).schedule.size)
        assertThrows(IllegalArgumentException::class.java) { loan.terms.copy(schedule = rows + rows) }
        val flat = loanSchedule(Bdt(10001), first, 3, LoanFrequency.MONTHLY, LoanMethod.FLAT, 12.toBigDecimal(), Bdt(10))
        val declining = loanSchedule(Bdt(10001), first, 3, LoanFrequency.MONTHLY, LoanMethod.REDUCING, 12.toBigDecimal(), Bdt(10))
        assertEquals(10001L, flat.sumOf { it.principal.poisha })
        assertEquals(listOf(100L, 100L, 100L), flat.map { it.interest.poisha })
        assertEquals(listOf(100L, 67L, 33L), declining.map { it.interest.poisha })
    }

    @Test fun partialPaymentDuplicateAndSettlement() {
        val p = DebtPayment("a", first, Bdt(100000), Bdt(25000), Bdt(5000), "cash")
        val partial = loan.add(p, first)
        assertEquals(Bdt(100000), partial.next!!.left)
        val complete = p.copy(id = "b", installment = 1)
        val after = partial.add(complete, first)
        assertEquals(2, after.next!!.number)
        assertEquals("Overdue", after.next!!.status(first.plusMonths(2)))
        assertThrows(IllegalArgumentException::class.java) { after.add(complete.copy(id = "again"), first) }
        assertThrows(IllegalArgumentException::class.java) { after.add(p.copy(principal = amount), first) }
        assertThrows(IllegalArgumentException::class.java) { loan.add(p.copy(day = first.plusDays(1)), first) }
        val settled = after.add(DebtPayment("c", first, after.remaining, account = "cash"), first)
        assertNull(settled.next)
        assertEquals(Bdt.ZERO, settled.remaining)
    }

    @Test fun existingPrincipalWriteOffAndCashLegs() {
        val opening = loan.terms.copy(funded = false, original = Bdt(1500000))
        assertEquals(Bdt.ZERO, opening.cash)
        assertThrows(IllegalArgumentException::class.java) { DebtPayment("bad", first, amount, writeOff = true) }
        val loss = DebtPayment("w", first, amount, note = "Forgiven", writeOff = true)
        assertEquals(Bdt.ZERO, loss.cash(LoanDirection.LENT))
        assertEquals(Bdt.ZERO, loan.add(loss, first).remaining)
        val collect = DebtPayment("c", first, Bdt(200000), Bdt(10000), account = "cash")
        assertEquals(Bdt(210000), collect.cash(LoanDirection.LENT))
        assertEquals(Bdt(-230000), collect.copy(interest = Bdt(25000), fee = Bdt(5000)).cash(LoanDirection.BORROWED))
    }
}
