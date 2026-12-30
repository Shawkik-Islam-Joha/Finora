package com.shawkikjoha.finora.domain

import java.time.LocalDate
import java.time.YearMonth
import java.math.BigInteger
import org.junit.Assert.*
import org.junit.Test

class BudgetTest {
    @Test fun rolloverIsSignedCappedAndRecomputedFromLedger() {
        val zone = java.time.ZoneId.of("Asia/Dhaka")
        val jan = BudgetPlan(YearMonth.of(2024, 1), fixed = Bdt(2000000))
        val feb = jan.copy(month = month, rollover = RolloverRule(Rollover.BOTH))
        val march = feb.copy(month = month.plusMonths(1))
        fun result(spend: Long, rule: RolloverRule = feb.rollover, date: LocalDate = march.period.start) =
            budgetTimeline(listOf(jan, feb.copy(rollover = rule), march),
                listOf(CashFlowRow(TransactionKind.EXPENSE, spend, null, "a",
                    jan.period.start.atStartOfDay(zone).toInstant().toEpochMilli())), zone, date)
        assertEquals(2200000.toBigInteger(), result(1800000).getValue(month).limit)
        assertEquals(4200000.toBigInteger(), result(1800000).getValue(march.month).limit)
        assertEquals(BigInteger.ZERO, result(1800000, RolloverRule()).getValue(month).carry)
        assertEquals(BigInteger.ZERO, result(1800000, RolloverRule(Rollover.DEFICIT)).getValue(month).carry)
        assertEquals(BigInteger.ZERO, result(2100000, RolloverRule(Rollover.SURPLUS)).getValue(month).carry)
        val cap = RolloverRule(Rollover.BOTH, Bdt(100))
        assertEquals(100.toBigInteger(), result(1, cap).getValue(month).carry)
        assertEquals((-100).toBigInteger(), result(2100000, cap).getValue(month).carry)
        assertEquals(BigInteger.ZERO, result(1, date = jan.period.start).getValue(month).carry)
        assertThrows(IllegalArgumentException::class.java) { RolloverRule(Rollover.BOTH, Bdt.ZERO) }
        val extreme = result(5000000)
        assertEquals(BigInteger.ZERO, extreme.getValue(month).limit)
        assertEquals((-1000000).toBigInteger(), extreme.getValue(month).remaining)
        assertEquals(1000000.toBigInteger(), extreme.getValue(march.month).limit)
        val gap = budgetTimeline(listOf(jan, march), emptyList(), zone, march.period.start)
        assertEquals(BigInteger.ZERO, gap.getValue(march.month).carry)
        val late = feb.copy(cycleDay = 3)
        assertFalse(budgetTimeline(listOf(jan, late), emptyList(), zone, march.period.start).getValue(month).adjacent)
    }

    @Test fun paceIncludesTodayAndRoundsOnlyTheFinalForecast() {
        val plan = BudgetPlan(month, fixed = Bdt(10000))
        val report = BudgetProgress(plan, PeriodAnalytics.aggregate(listOf(
            CashFlowRow(TransactionKind.EXPENSE, 3001, null, "cash"))))
        val pace = BudgetTracking(report, month.atDay(3))
        assertEquals(27L, pace.left)
        assertEquals(259.toBigInteger(), pace.dailyAllowance)
        assertEquals(1000.toBigInteger(), pace.average)
        assertEquals(29010.toBigInteger(), pace.projected)
        assertEquals(19010.toBigInteger(), pace.overage)
        assertTrue(pace.abovePace)
        assertNull(BudgetTracking(report, month.atDay(1).minusDays(1)).projected)
        val closed = BudgetTracking(report, plan.period.endExclusive)
        assertNull(closed.dailyAllowance)
        assertEquals(3001.toBigInteger(), closed.projected)
        assertEquals(1L, BudgetTracking(report, month.atEndOfMonth()).left)
    }

    @Test fun categoryLimitsAreExactAndNeverCountPrincipal() {
        val food = CategoryLimit(10000)
        val plan = BudgetPlan(month, fixed = Bdt(15000), limits = mapOf("food" to food))
        val rows = listOf(
            CashFlowRow(TransactionKind.EXPENSE, 10001, "food", "cash"),
            CashFlowRow(TransactionKind.EXPENSE, 300, "travel", "cash"),
            CashFlowRow(TransactionKind.EXPENSE, 50, null, "cash"),
            CashFlowRow(TransactionKind.INCOME, 9000, null, "cash"),
            CashFlowRow(TransactionKind.LOAN_OUT, 9000, null, "cash"),
        )
        val report = CategoryBreakdown(BudgetProgress(plan, PeriodAnalytics.aggregate(rows)))
        assertEquals(5000.toBigInteger(), report.unallocated)
        assertEquals(350.toBigInteger(), report.unbudgeted)
        assertEquals(LimitStatus.OVER, report.rows.first().status)
        assertEquals(listOf(LimitStatus.HEALTHY, LimitStatus.CAUTION, LimitStatus.NEAR, LimitStatus.REACHED),
            listOf(6999, 7000, 9000, 10000).map { food.status(10000.toBigInteger(), it.toBigInteger()) })
        assertEquals(LimitStatus.NEAR, food.copy(caution = 40, near = 60).status(100.toBigInteger(), 60.toBigInteger()))
        assertThrows(IllegalArgumentException::class.java) { food.copy(near = 70) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(fixed = Bdt(9999)) }
        assertThrows(IllegalArgumentException::class.java) {
            plan.copy(limits = mapOf("food" to food, "other" to CategoryLimit(Long.MAX_VALUE)))
        }
    }

    @Test fun sharesTrackIncomeAndKeepRoundingRemainders() {
        val plan = BudgetPlan(month, incomeBasisPoints = 5000,
            limits = mapOf("a" to CategoryLimit(5000), "b" to CategoryLimit(5000)))
        fun report(rows: List<CashFlowRow>) = CategoryBreakdown(BudgetProgress(plan, PeriodAnalytics.aggregate(rows)))
        val result = report(listOf(CashFlowRow(TransactionKind.INCOME, 202, null, "bank")))
        assertEquals(1.toBigInteger(), result.unallocated)
        assertTrue(result.rows.all { it.limit == 50.toBigInteger() })
        assertTrue(report(emptyList()).rows.all { it.status == LimitStatus.NO_INCOME })
    }

    @Test fun plannedSavingsAndActualSpendingAreIndependent() {
        val report = PeriodAnalytics.aggregate(listOf(
            CashFlowRow(TransactionKind.INCOME, 3000000, null, "bank"),
            CashFlowRow(TransactionKind.EXPENSE, 850000, null, "bank"),
        ))
        val plan = BudgetPlan(month, fixed = Bdt(2000000), plannedIncome = Bdt(3000000))
        val fixed = BudgetProgress(plan, report)
        assertEquals("42.5", fixed.usage?.toPlainString())
        assertEquals(1150000.toBigInteger(), fixed.remaining)
        assertEquals(1000000.toBigInteger(), fixed.plannedSavings)
        val share = plan.copy(fixed = null, incomeBasisPoints = 5000, plannedIncome = Bdt(4000000))
        val actual = BudgetProgress(share, report)
        assertEquals(1500000.toBigInteger(), actual.limit)
        assertEquals(2000000.toBigInteger(), actual.plannedSavings)
        assertNull(BudgetProgress(share, PeriodAnalytics.aggregate(emptyList())).usage)
    }

    private val month = YearMonth.of(2024, 2)

    @Test fun endOfMonthAnchorRecoversAndNeverDoubleCounts() {
        for (anchor in 1..31) for (offset in -24L..24L) {
            val m = month.plusMonths(offset)
            val p = ReportPeriod.monthly(m, anchor)
            assertEquals(p.endExclusive, ReportPeriod.monthly(m.plusMonths(1), anchor).start)
            assertEquals(p, ReportPeriod.containing(p.start, anchor))
            assertEquals(p, ReportPeriod.containing(p.endExclusive.minusDays(1), anchor))
        }
        val plan = BudgetPlan(month, 31, Bdt(10))
        assertEquals(LocalDate.of(2024, 2, 29), plan.period.start)
        assertEquals(LocalDate.of(2024, 3, 31), plan.period.endExclusive)
        assertEquals(29L, plan.comparison(plan.period.endExclusive.minusDays(1)).days)
        assertEquals(1L, plan.comparison(plan.period.start).days)
        assertEquals(plan.period.start, plan.period.previous().endExclusive)
    }

    @Test fun budgetsUsePoishaAndRoundOnce() {
        val plan = BudgetPlan(month, incomeBasisPoints = 3333, plannedIncome = Bdt(999))
        assertEquals(BigInteger.ZERO, plan.limit(BigInteger.ZERO))
        assertEquals(33.toBigInteger(), plan.limit(101.toBigInteger()))
        assertThrows(IllegalArgumentException::class.java) { plan.copy(fixed = Bdt(1)) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(incomeBasisPoints = 10001) }
        assertThrows(IllegalArgumentException::class.java) { BudgetPlan(month, fixed = Bdt.ZERO) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(cycleDay = 0) }
    }

    @Test fun principalAndTransfersStayOutOfCashFlow() {
        val rows = TransactionKind.entries.map { CashFlowRow(it, 51, null, "cash") } +
            List(2) { CashFlowRow(TransactionKind.EXPENSE, Long.MAX_VALUE, "food", "bank") }
        val report = PeriodAnalytics.aggregate(rows)
        val food = Long.MAX_VALUE.toBigInteger() * 2.toBigInteger()
        assertEquals(food, report.accounts.getValue("bank").expenses)
        assertEquals(51.toBigInteger(), report.categories.getValue(null).expenses)
        assertEquals(51.toBigInteger(), report.totals.income)
        assertEquals(-food, report.totals.net)
        assertEquals(-food, BudgetProgress(BudgetPlan(month, fixed = Bdt(51)), report).remaining)
    }
}
