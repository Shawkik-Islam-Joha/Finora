package com.shawkikjoha.finora.backup

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import com.shawkikjoha.finora.data.repository.*
import com.shawkikjoha.finora.domain.*
import java.time.DateTimeException
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class Decision { ACCEPT, SKIP, REJECT }
internal data class Posting(val entry: LedgerEntry, val note: String?)
internal data class ReviewRow(
    val line: Int, val decision: Decision, val detail: String,
    val posting: Posting? = null, val similar: Boolean = false,
)
internal data class ImportPlan(
    val source: List<CsvRecord>, val rows: List<ReviewRow>, val zone: ZoneId,
    val before: LedgerSummary, val after: LedgerSummary, val names: Map<String, String>,
) {
    val accepted = rows.count { it.decision == Decision.ACCEPT }
    val skipped = rows.count { it.decision == Decision.SKIP }
    val rejected = rows.size - accepted - skipped
    val similar = rows.count { it.similar }
    val delta = Bdt.formatPoisha(after.total.poisha.toBigInteger() - before.total.poisha.toBigInteger())
}
internal class StaleImport : Exception()

private fun CsvRecord.parse(accounts: Map<String, String>, categories: Map<String, String>): Posting {
    fun invalid(detail: String): Nothing = throw CsvProblem(line, detail)
    if (cells.size != 13) invalid("Expected 13 fields.")
    val id = cells[0]
    if (id.isBlank() || id.length > 256 || id.any(Char::isISOControl)) invalid("Invalid transaction ID.")
    val kind = TransactionKind.entries.find { it.name == cells[2] } ?: invalid("Unknown transaction kind.")
    if (kind.principal || cells[11] == "true" || cells[12].isNotBlank())
        invalid("Linked or principal posting. Use encrypted restore to preserve its links.")
    if (cells[11] != "false") invalid("Expected true or false in linked.")
    val instant = OffsetDateTime.parse(cells[1]).toInstant()
    if (instant.nano % 1000000 != 0) invalid("Timestamp exceeds millisecond precision.")
    val amount = Bdt.parseOrNull(cells[3]) ?: invalid("Invalid BDT amount or overflow.")
    if (amount <= Bdt.ZERO) invalid("Amount must be positive.")
    fun resolve(index: Int, label: String, names: Map<String, String>): String {
        val key = cells[index]
        if (key.isNotBlank()) return key.takeIf(names::containsKey) ?: invalid("Unknown $label ID.")
        val name = cells[index + 1]
        if (name.isBlank()) invalid("Missing $label.")
        return names.entries.singleOrNull { it.value == name }?.key ?: invalid("Unknown or ambiguous $label name.")
    }
    val from = resolve(4, "account", accounts)
    val to = if (kind == TransactionKind.TRANSFER) resolve(8, "destination", accounts) else {
        if (cells[8].isNotEmpty() || cells[9].isNotEmpty()) invalid("Only transfers can have a destination.")
        null
    }
    val category = if (cells[6].isEmpty() && cells[7].isEmpty()) null else resolve(6, "category", categories)
    val note = cells[10].ifEmpty { null }
    if (note != null && note.length > PostedTransaction.DESCRIPTION_LIMIT) invalid("Note exceeds 500 characters.")
    return Posting(LedgerEntry(id, from, kind, amount, instant.toEpochMilli(), to, category), note)
}

private fun Posting.signature() = copy(entry = entry.copy(id = ""))

// Both preview and confirmation use the same mapping and ledger rules inside one Room snapshot.
internal suspend fun FinoraDatabase.plan(records: List<CsvRecord>,
    proposed: List<com.shawkikjoha.finora.data.local.entity.AccountEntity> = emptyList(),
    proposedLabels: List<com.shawkikjoha.finora.data.local.entity.CategoryEntity> = emptyList(),
): ImportPlan {
    val zone = ZoneId.systemDefault()
    val now = System.currentTimeMillis()
    val names = (accounts().all() + proposed).associate { it.id to it.name }
    val labels = (categories().all() + proposedLabels).associate { it.id to it.name }
    val existing = transactions().analyticsEntries().associate {
        val posted = it.toModel()
        it.id to Posting(posted.entry, posted.description)
    }
    val ledger = LedgerSnapshot(
        ledger().accounts() + proposed.map { LedgerAccount(it.id, it.type, java.time.LocalDate.ofEpochDay(it.openedOnEpochDay)) },
        ledger().categories() + proposedLabels.map { LedgerCategory(it.id, it.kind) },
        existing.values.map { it.entry })
    val wealth = RoomWealthRepository(this)
    val minimum = names.keys.associateWith { maxOf(wealth.reserved(it), principalHeld(it)) }
    val batch = ledger.ImportBatch(zone, minimum)
    val before = ledger.summary()
    var after = before
    val seen = mutableMapOf<String, Posting>()
    val conflicts = mutableSetOf<String>()
    val signatures = existing.values.mapTo(hashSetOf()) { it.signature() }
    val firstById = mutableMapOf<String, List<String>>()
    for (record in records) {
        if (record.cells.isEmpty()) continue
        val id = record.cells.first()
        val first = firstById.getOrPut(id) { record.cells }
        if (first != record.cells) conflicts += id
    }
    val rows = records.map { record ->
        currentCoroutineContext().ensureActive()
        val line = record.line
        fun reject(reason: String) = ReviewRow(line, Decision.REJECT, reason)
        try {
            val posting = record.parse(names, labels)
            val e = posting.entry
            val prior = existing[e.id] ?: seen[e.id]
            val from = names.getValue(e.accountId)
            val route = from + (e.destinationAccountId?.let { " → " + names.getValue(it) } ?: "")
            val detail = route + (e.categoryId?.let { " · " + labels.getValue(it) } ?: "")
            when {
                e.id in conflicts -> reject("Conflicting rows share this ID.")
                prior != null && prior != posting -> reject("ID conflicts with a different posting.")
                prior != null -> ReviewRow(line, Decision.SKIP, "Already included · $detail", posting)
                e.occurredAtMillis > now -> reject("Future posting date.")
                else -> {
                    after = batch.accept(e)
                    seen[e.id] = posting
                    ReviewRow(line, Decision.ACCEPT, detail, posting, !signatures.add(posting.signature()))
                }
            }
        } catch (e: CsvProblem) { reject(e.detail) }
        catch (_: DateTimeException) { reject("Invalid timestamp. Include the UTC offset.") }
        catch (_: ArithmeticException) { reject("Timestamp or balance overflow.") }
        catch (e: LedgerViolation) { reject(e.reason.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }) }
    }
    return ImportPlan(records, rows, zone, before, after, names)
}

internal suspend fun FinoraDatabase.previewImport(records: List<CsvRecord>) = withTransaction { plan(records) }

internal suspend fun FinoraDatabase.applyImport(preview: ImportPlan) = withTransaction {
    require(preview.accepted > 0)
    if (plan(preview.source) != preview) throw StaleImport()
    val now = System.currentTimeMillis()
    for (row in preview.rows) {
        if (row.decision != Decision.ACCEPT) continue
        currentCoroutineContext().ensureActive()
        val posting = requireNotNull(row.posting)
        val e = posting.entry
        transactions().insert(TransactionEntity(e.id, e.accountId, e.kind, e.amount.poisha, e.occurredAtMillis,
            now, destinationAccountId = e.destinationAccountId, categoryId = e.categoryId, description = posting.note))
    }
    check(ledger().readSnapshot().summary() == preview.after)
    currentCoroutineContext().ensureActive()
}
