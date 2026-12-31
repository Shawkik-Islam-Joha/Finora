package com.shawkikjoha.finora.reminders

import com.shawkikjoha.finora.data.ReminderStore
import com.shawkikjoha.finora.domain.*
import java.security.MessageDigest
import java.time.*
import java.util.Base64
import java.util.UUID

// Local delivery journal. Never persist titles, amounts or source names in alarm or notification intents.
internal data class Delivery(
    val revision: String,
    val due: Long = 0,
    val last: LocalDate? = null,
    val snooze: Long = 0,
    val token: String = "",
) {
    val wake get() = listOf(due, snooze).filter { it > 0 }.minOrNull()
    fun encode() = listOf(revision, due, last ?: "", snooze, token).joinToString("|")

    companion object {
        fun read(raw: String?): Delivery? = raw?.let {
            val fields = it.split('|')
            Delivery(fields[0], fields[1].toLong(), fields[2].takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                fields[3].toLong(), fields[4])
        }
    }
}

internal fun Reminder.revision() = Base64.getEncoder().encodeToString(
    MessageDigest.getInstance("SHA-256").digest(ReminderStore.encode(this).toByteArray()))

internal enum class Command { REFRESH, RESET_CLOCK, SNOOZE, DISMISS }

internal fun Reminder.plan(
    previous: Delivery?, sources: List<ReminderSource>, now: ZonedDateTime,
    command: Command = Command.REFRESH,
): Delivery {
    val revision = revision()
    val millis = now.toInstant().toEpochMilli()
    val dates = if (link == null) null else sources.find { it.link == link }?.dates.orEmpty()
    val prior = previous?.takeIf { it.revision == revision } ?: Delivery(revision, last = previous?.last)
    if (paused || dates?.isEmpty() == true) return Delivery(revision, last = prior.last)
    val valid = dates == null || prior.last?.let { it in dates } == true
    var token = if (valid) prior.token else ""
    var snooze = if (valid) prior.snooze else 0L
    if (token.isNotEmpty() && (command == Command.DISMISS || command == Command.SNOOZE)) {
        token = ""
        if (command == Command.SNOOZE) snooze = millis + 15 * 60_000L
    }

    // Revalidate a delayed alarm against the current source and zone. Never replay missed days.
    val today = now.toLocalDate()
    val candidate = today.atTime(time).atZone(now.zone)
    val fire = command != Command.RESET_CLOCK && prior.due in 1..millis &&
        candidate.toInstant().toEpochMilli() == prior.due && prior.last != today &&
        next(candidate.minusNanos(1), sources) == candidate
    if (fire || snooze in 1..millis) {
        if (fire || millis - snooze < 24 * 3600_000L) token = UUID.randomUUID().toString()
        snooze = 0
    }
    val last = if (fire) today else prior.last
    val upcoming = next(now, sources)
    val scheduled = if (upcoming != null && upcoming.toLocalDate() == last) next(upcoming, sources) else upcoming
    return Delivery(revision, scheduled?.toInstant()?.toEpochMilli() ?: 0L, last, snooze, token)
}
