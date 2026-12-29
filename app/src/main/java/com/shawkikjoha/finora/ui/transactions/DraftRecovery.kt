package com.shawkikjoha.finora.ui.transactions

import android.os.Bundle
import com.shawkikjoha.finora.domain.PostedTransaction
import com.shawkikjoha.finora.domain.TransactionKind
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

// Save only the editor, never the ledger or a pending command. Retain the submission ID
// and original edit version so a restored screen cannot replay or overwrite a write.
internal fun FinanceState.editorBundle() = Bundle().apply {
    val current = draft ?: return@apply
    val start = initial ?: return@apply
    if (current.amount.length > 1024 || current.description.length > 4096) return@apply
    putBundle("current", current.pack())
    putBundle("start", start.pack())
    editing?.let {
        putLong("created", it.createdAtMillis)
        putLong("updated", it.updatedAtMillis)
        putLong("time", it.entry.occurredAtMillis)
        putString("memo", it.description)
    }
}

internal fun restoreEditor(bundle: Bundle?): FinanceState {
    val current = bundle?.getBundle("current") ?: return FinanceState()
    val start = bundle.getBundle("start") ?: return FinanceState()
    return try {
        val initial = start.unpack()
        val draft = current.unpack()
        require(initial.id == draft.id)
        val original = if (bundle.containsKey("updated")) {
            val entry = initial.entry(initial.anchor, bundle.getLong("time"))
            require(entry.occurredAtMillis == bundle.getLong("time"))
            PostedTransaction(entry, bundle.getString("memo"), bundle.getLong("created"), bundle.getLong("updated"))
        } else null
        FinanceState(selected = original, draft = draft, initial = initial)
    } catch (_: RuntimeException) {
        FinanceState()
    }
}

private fun TransactionDraft.pack() = Bundle().apply {
    putString("id", id)
    putString("kind", kind.name)
    putString("amount", amount)
    putString("source", source)
    putString("target", destination)
    putString("category", category)
    putString("anchor", anchor.toString())
    putString("date", date.toString())
    putString("clock", time.toString())
    putString("description", description)
}

private fun Bundle.unpack() = TransactionDraft(
    id = requireNotNull(getString("id")),
    kind = TransactionKind.valueOf(requireNotNull(getString("kind"))),
    amount = getString("amount").orEmpty(),
    source = getString("source"),
    destination = getString("target"),
    category = getString("category"),
    anchor = ZonedDateTime.parse(requireNotNull(getString("anchor"))),
    date = LocalDate.parse(requireNotNull(getString("date"))),
    time = LocalTime.parse(requireNotNull(getString("clock"))),
    description = getString("description").orEmpty(),
)
