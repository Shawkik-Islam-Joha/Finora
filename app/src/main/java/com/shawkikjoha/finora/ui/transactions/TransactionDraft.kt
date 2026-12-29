package com.shawkikjoha.finora.ui.transactions

import com.shawkikjoha.finora.domain.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.UUID

internal data class TransactionDraft(
    val id: String = UUID.randomUUID().toString(),
    val kind: TransactionKind = TransactionKind.EXPENSE,
    val amount: String = "",
    val source: String? = null,
    val destination: String? = null,
    val category: String? = null,
    val anchor: ZonedDateTime = ZonedDateTime.now(),
    val date: LocalDate = anchor.toLocalDate(),
    val description: String = "",
    val time: LocalTime = anchor.toLocalTime(),
) {
    fun selectKind(value: TransactionKind) =
        if (kind == value) this else copy(kind = value, category = null, destination = null)

    fun selectSource(value: String) = copy(source = value, destination = destination?.takeUnless { it == value })

    fun entry(now: ZonedDateTime, retainedMillis: Long? = null): LedgerEntry {
        val money = Bdt.parseOrNull(amount) ?: throw LedgerViolation(LedgerError.NON_POSITIVE_AMOUNT)
        if (money <= Bdt.ZERO) throw LedgerViolation(LedgerError.NON_POSITIVE_AMOUNT)
        val local = date.atTime(time)
        // Retain the original offset during an overlap. Never silently shift a time in a DST gap.
        val instant = ZonedDateTime.ofLocal(local, anchor.zone, anchor.offset)
        val millis = instant.toInstant().toEpochMilli()
        if (instant.toLocalDateTime() != local || (millis != retainedMillis && instant.isAfter(now))) {
            throw LedgerViolation(LedgerError.FUTURE_POSTING)
        }
        return LedgerEntry(
            id, source ?: throw LedgerViolation(LedgerError.ACCOUNT_MISSING), kind, money,
            millis, destination, category,
        )
    }

    companion object {
        fun from(posted: PostedTransaction, duplicate: Boolean, now: ZonedDateTime): TransactionDraft {
            val entry = posted.entry
            val stamp = if (duplicate) now else Instant.ofEpochMilli(entry.occurredAtMillis).atZone(now.zone)
            return TransactionDraft(
                id = if (duplicate) UUID.randomUUID().toString() else entry.id,
                kind = entry.kind, amount = entry.amount.decimal(), source = entry.accountId,
                destination = entry.destinationAccountId, category = entry.categoryId,
                description = posted.description.orEmpty(), anchor = stamp,
            )
        }
    }
}

// The displayed balance already includes the old posting. Reverse its effect on the
// selected source before warning, even when reversing a transfer or changing type.
internal fun TransactionDraft.overdraws(balance: Bdt, debit: Bdt, original: LedgerEntry?): Boolean {
    var remaining = balance.poisha.toBigInteger() - debit.poisha.toBigInteger()
    if (original != null) {
        val old = original.amount.poisha.toBigInteger()
        when (source) {
            original.accountId -> remaining += if (original.kind == TransactionKind.INCOME) -old else old
            original.destinationAccountId -> remaining -= old
        }
    }
    return remaining.signum() < 0
}
