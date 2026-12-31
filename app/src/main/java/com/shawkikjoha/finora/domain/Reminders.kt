package com.shawkikjoha.finora.domain

import java.time.*
import java.time.temporal.ChronoUnit
import java.util.UUID

internal enum class Cadence(val label: String) {
    ONCE("Once"), DAILY("Daily"), WEEKLY("Weekly"), MONTHLY("Monthly"), YEARLY("Yearly")
}

internal enum class ReminderKind(val label: String) {
    PAYMENT("Payment"), DPS("DPS installment"), MATURITY("Deposit maturity"),
    DEBT("Debt due"), GOAL("Goal deadline")
}

internal data class ReminderLink(val kind: ReminderKind, val id: String) {
    init { require(kind != ReminderKind.PAYMENT && id.isNotBlank()) }
}

internal data class ReminderSource(val link: ReminderLink, val name: String, val dates: List<LocalDate>)

internal fun reminderSources(deposits: List<DepositRecord>, debts: List<Debt>, goals: List<GoalRecord>) = buildList {
    for ((terms, schedule, _, closed) in deposits) {
        if (closed) continue
        val name = "${terms.bank} · ${terms.start} · ${terms.principal.format()}"
        if (terms.dps) {
            val unpaid = schedule.filter { it.paid < it.amount }.map { it.due }
            if (unpaid.isNotEmpty()) add(ReminderSource(ReminderLink(ReminderKind.DPS, terms.id), name, unpaid))
        }
        add(ReminderSource(ReminderLink(ReminderKind.MATURITY, terms.id), name, listOf(terms.maturity)))
    }
    for (debt in debts) {
        if (debt.archived || debt.remaining <= Bdt.ZERO) continue
        val terms = debt.terms
        val dates = if (terms.schedule.isEmpty()) listOfNotNull(terms.due)
            else debt.dues.filter { it.left > Bdt.ZERO }.map { it.due.date }
        if (dates.isNotEmpty()) add(ReminderSource(ReminderLink(ReminderKind.DEBT, terms.id),
            "${terms.party} · ${terms.issue} · ${terms.original.format()}", dates))
    }
    for (record in goals) {
        val goal = record.goal
        if (goal.archived || goal.status != GoalStatus.ACTIVE || goal.deadline == null) continue
        if (record.saved < goal.target)
            add(ReminderSource(ReminderLink(ReminderKind.GOAL, goal.id), goal.name, listOf(goal.deadline)))
    }
}

internal data class Reminder(
    val id: String, val title: String, val time: LocalTime, val start: LocalDate?,
    val cadence: Cadence = Cadence.ONCE, val link: ReminderLink? = null, val paused: Boolean = false,
) {
    init {
        require(UUID.fromString(id).toString() == id)
        require(title.isNotBlank() && title.length <= 80 && title.none(Char::isISOControl))
        require(time.second == 0 && time.nano == 0)
        require(if (link == null) start != null && start.year in 1..9999 else start == null && cadence == Cadence.ONCE)
    }

    // Keep wall time when travelling. atZone shifts gaps forward and chooses the earlier overlap.
    fun next(now: ZonedDateTime, sources: List<ReminderSource>): ZonedDateTime? {
        if (paused) return null
        fun occurrence(day: LocalDate) = day.atTime(time).atZone(now.zone)
        if (link != null) return sources.find { it.link == link }?.dates?.asSequence()
            ?.filter { it >= now.toLocalDate() }?.map(::occurrence)?.filter { it > now }?.minOrNull()

        val anchor = requireNotNull(start)
        if (cadence == Cadence.ONCE) return occurrence(anchor).takeIf { it > now }
        val today = now.toLocalDate()
        // Compute every date from the original anchor so clamping never causes drift.
        val index = when (cadence) {
            Cadence.DAILY -> ChronoUnit.DAYS.between(anchor, today)
            Cadence.WEEKLY -> ChronoUnit.WEEKS.between(anchor, today)
            Cadence.MONTHLY -> ChronoUnit.MONTHS.between(YearMonth.from(anchor), YearMonth.from(today))
            Cadence.YEARLY -> (today.year - anchor.year).toLong()
            Cadence.ONCE -> error("Handled above")
        }.coerceAtLeast(0)
        fun date(i: Long) = when (cadence) {
            Cadence.DAILY -> anchor.plusDays(i)
            Cadence.WEEKLY -> anchor.plusWeeks(i)
            Cadence.MONTHLY -> anchor.plusMonths(i)
            Cadence.YEARLY -> anchor.plusYears(i)
            Cadence.ONCE -> anchor
        }
        return occurrence(date(index)).takeIf { it > now } ?: occurrence(date(index + 1))
    }
}
