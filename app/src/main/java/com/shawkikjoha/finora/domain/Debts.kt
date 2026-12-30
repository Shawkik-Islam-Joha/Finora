package com.shawkikjoha.finora.domain

import java.math.BigDecimal
import java.math.RoundingMode.HALF_EVEN
import java.time.LocalDate

enum class LoanMethod(val label: String) {
    PERSONAL("Personal"), FREE("Interest-free"), FLAT("Flat rate"), REDUCING("Reducing balance"), MANUAL("Lender schedule")
}

enum class LoanFrequency(val label: String, val periods: Int) {
    WEEKLY("Weekly", 52), MONTHLY("Monthly", 12), QUARTERLY("Quarterly", 4), YEARLY("Yearly", 1);

    fun date(first: LocalDate, index: Int): LocalDate =
        if (this == WEEKLY) first.plusWeeks(index.toLong()) else first.plusMonths(index * (12L / periods))
}

data class LoanDue(val date: LocalDate, val principal: Bdt, val interest: Bdt = Bdt.ZERO, val fee: Bdt = Bdt.ZERO) {
    val total = principal + interest + fee
    init { require(principal > Bdt.ZERO && interest >= Bdt.ZERO && fee >= Bdt.ZERO) }
}

fun loanSchedule(
    opening: Bdt, first: LocalDate, count: Int, frequency: LoanFrequency,
    method: LoanMethod, rate: BigDecimal, fee: Bdt,
): List<LoanDue> {
    require(count in 1..1200 && opening.poisha >= count && fee >= Bdt.ZERO)
    require(method in listOf(LoanMethod.FREE, LoanMethod.FLAT, LoanMethod.REDUCING))
    require(rate.signum() >= 0 && rate.scale() in 0..10 && rate < BigDecimal("100000000"))
    require(method != LoanMethod.FREE || rate.signum() == 0)
    var balance = opening
    return List(count) { index ->
        val principal = Bdt(opening.poisha / count + if (index < opening.poisha % count) 1 else 0)
        val base = if (method == LoanMethod.REDUCING) balance else opening
        val interest = (base.poisha.toBigDecimal() * rate).divide((100 * frequency.periods).toBigDecimal(), 0, HALF_EVEN)
        balance -= principal
        LoanDue(frequency.date(first, index), principal, Bdt(interest.longValueExact()), fee)
    }
}

fun parseLoanSchedule(text: String): List<LoanDue> = text.lineSequence().filter { it.isNotBlank() }.map { line ->
    val fields = line.trim().map { if (it in '০'..'৯') '0' + (it - '০') else it }.joinToString("")
        .split(Regex("""[,\s]+"""))
    require(fields.size in 2..4)
    fun amount(i: Int) = requireNotNull(Bdt.parseOrNull(fields.getOrElse(i) { "0" }))
    LoanDue(LocalDate.parse(fields[0]), amount(1), amount(2), amount(3))
}.toList()

data class DebtTerms(
    val id: String, val party: String, val direction: LoanDirection, val original: Bdt, val opening: Bdt,
    val issue: LocalDate, val due: LocalDate?, val account: String?, val funded: Boolean,
    val notes: String = "", val method: LoanMethod = LoanMethod.PERSONAL,
    val frequency: LoanFrequency = LoanFrequency.MONTHLY, val rate: BigDecimal = BigDecimal.ZERO,
    val schedule: List<LoanDue> = emptyList(),
) {
    init {
        require(id.isNotBlank() && party.trim().length in 1..80 && party.none(Char::isISOControl) && notes.length <= 500)
        require(opening > Bdt.ZERO && opening <= original && (due == null || due >= issue))
        require(!funded || (original == opening && !account.isNullOrBlank()))
        require(rate.signum() >= 0 && rate.scale() in 0..12 && rate < BigDecimal("100000000"))
        require(method != LoanMethod.FREE || rate.signum() == 0)
        if (method == LoanMethod.PERSONAL) require(schedule.isEmpty())
        else {
            require(schedule.size in 1..1200 && schedule.first().date > issue && schedule.last().date == due)
            require(schedule.zipWithNext().all { (a, b) -> a.date < b.date })
            require(schedule.fold(Bdt.ZERO) { total, row -> total + row.principal } == opening)
        }
    }

    val cash get() = when {
        !funded -> Bdt.ZERO
        direction == LoanDirection.LENT -> Bdt.ZERO - opening
        else -> opening
    }
}

data class DebtPayment(
    val id: String, val day: LocalDate, val principal: Bdt, val interest: Bdt = Bdt.ZERO,
    val fee: Bdt = Bdt.ZERO, val account: String? = null, val note: String = "",
    val writeOff: Boolean = false, val installment: Int? = null,
) {
    val total = principal + interest + fee
    init {
        require(id.isNotBlank() && note.length <= 500 && total > Bdt.ZERO)
        require(principal >= Bdt.ZERO && interest >= Bdt.ZERO && fee >= Bdt.ZERO)
        if (writeOff) require(note.isNotBlank() && principal == total && account == null && installment == null)
        require(installment == null || installment > 0)
    }

    fun cash(direction: LoanDirection) = when {
        writeOff -> Bdt.ZERO
        direction == LoanDirection.LENT -> principal + interest - fee
        else -> Bdt.ZERO - total
    }
}

data class OpenDue(val number: Int, val due: LoanDue, val left: Bdt, val interest: Bdt, val fee: Bdt) {
    val total = left + interest + fee
    fun status(today: LocalDate) = when {
        left == Bdt.ZERO -> "Covered"
        due.date < today -> "Overdue"
        due.date == today -> "Due today"
        else -> "Upcoming"
    }
}

data class Debt(
    val terms: DebtTerms, val history: List<DebtPayment> = emptyList(),
    val archived: Boolean = false, val managed: Boolean = true,
) {
    val remaining = history.fold(terms.opening) { balance, p ->
        LoanBalance(terms.id, terms.direction, balance).repay(p.principal, p.interest, p.fee).remaining.outstanding
    }

    // Apply principal oldest first. Interest and charges are projections until explicitly paid.
    val dues: List<OpenDue> by lazy {
        var covered = terms.opening - remaining
        var paidInterest = history.sumOf { it.interest.poisha.toBigInteger() }
        var paidFees = history.sumOf { it.fee.poisha.toBigInteger() }
        terms.schedule.mapIndexed { i, row ->
            val applied = minOf(covered, row.principal)
            covered -= applied
            val left = row.principal - applied
            val interest = minOf(paidInterest, row.interest.poisha.toBigInteger())
            val fees = minOf(paidFees, row.fee.poisha.toBigInteger())
            paidInterest -= interest
            paidFees -= fees
            OpenDue(i + 1, row, left,
                if (left == Bdt.ZERO) Bdt.ZERO else row.interest - Bdt(interest.toLong()),
                if (left == Bdt.ZERO) Bdt.ZERO else row.fee - Bdt(fees.toLong()))
        }
    }
    val next get() = dues.firstOrNull { it.left > Bdt.ZERO }

    fun add(p: DebtPayment, today: LocalDate): Debt {
        require(!archived && remaining > Bdt.ZERO && p.principal <= remaining)
        require(p.day in (history.lastOrNull()?.day ?: terms.issue)..today)
        require(history.none { it.id == p.id })
        require(p.writeOff || !p.account.isNullOrBlank())
        if (p.installment != null) {
            val due = requireNotNull(next)
            require(due.number == p.installment && p.principal == due.left)
            require(history.none { it.installment == p.installment })
        }
        return copy(history = history + p)
    }
}
