package com.shawkikjoha.finora.backup

import android.util.JsonWriter
import androidx.datastore.preferences.core.Preferences
import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock

internal data class Mapping(val ref: Ref, val options: List<Pair<String,String>>, val selected: String?, val warning: String?)
internal data class BulkPlan(val file: BulkFile, val selections: Map<Ref,String>, val repeats: Set<Int>,
    val mappings: List<Mapping>, val accounts: List<AccountEntity>, val categories: List<CategoryEntity>,
    val duplicates: Set<Int>, val errors: Map<Int,String>, val ledger: ImportPlan) {
    val ready get() = errors.isEmpty() && ledger.accepted > 0 && mappings.all { it.selected != null }
    fun report() = errorCsv(errors)
}

internal fun errorCsv(errors: Map<Int,String>) = "row,problem\r\n" + errors.toSortedMap().entries.joinToString("") { (line, reason) ->
        "$line,\"" + spreadsheetText(reason).replace("\"", "\"\"") + "\"\r\n"
    }

private fun String.foldName() = trim().lowercase().filter { it.isLetterOrDigit() }

internal suspend fun FinoraDatabase.bulkPlan(file: BulkFile, selections: Map<Ref,String> = emptyMap(),
    repeats: Set<Int> = emptySet()): BulkPlan = withTransaction {
    val zone = ZoneId.systemDefault()
    val accounts = accounts().all()
    val categories = categories().all()
    val errors = file.errors.toMutableMap()
    val refs = file.refs.distinctBy { it.kind to it.name.lowercase() }
    val ids = mutableMapOf<Ref,String>()
    val newAccounts = mutableListOf<AccountEntity>()
    val newCategories = mutableListOf<CategoryEntity>()
    val mappings = refs.map { ref ->
        val candidates = if (ref.kind == null) accounts.map { Triple(it.id, it.name, it.isArchived) }
            else categories.filter { it.kind == ref.kind }.map { Triple(it.id, it.name, it.isArchived) }
        val exact = candidates.filter { it.second.trim().equals(ref.name, true) }
        val similar = candidates.firstOrNull { it.second.foldName() == ref.name.foldName() }
        val warning = when {
            exact.any { it.third } -> "Archived name. Map to an active record."
            exact.size > 1 -> "Ambiguous name. Choose a match."
            exact.isEmpty() && similar != null -> "Similar name: " + similar.second
            exact.isEmpty() && refs.any { it != ref && it.kind == ref.kind && it.name.foldName() == ref.name.foldName() } ->
                "Similar names in file. Check spelling."
            else -> null
        }
        val choices = candidates.filterNot { it.third }.map {
            val label = if (exact.size > 1 && it in exact) it.second + " · " + it.first else it.second
            "use:" + it.first to label
        }.toMutableList()
        if (exact.isEmpty()) {
            if (ref.kind == null) AccountType.entries.forEach {
                choices.add("new:" + it.name to "Create " + it.name.lowercase().replace('_',' ') + " · 0.00")
            } else choices.add("new:category" to "Create category")
        }
        val default = exact.singleOrNull()?.let { "use:" + it.first } ?: if (exact.isEmpty() && warning == null && ref.kind != null) "new:category" else null
        val selected = (selections[ref] ?: default)?.takeIf { value -> choices.any { it.first == value } }
        if (selected != null) {
            val id = if (selected.startsWith("use:")) selected.drop(4) else file.ids.getValue(ref)
            if (selected.startsWith("new:")) {
                if (ref.kind == null) {
                    val first = file.rows.filter { it.source.name.equals(ref.name,true) ||
                        it.destination?.name.equals(ref.name,true) == true }.minOf { it.date }
                    newAccounts.add(AccountEntity(id, ref.name, AccountType.valueOf(selected.drop(4)), first.toEpochDay()))
                } else newCategories.add(CategoryEntity(id, ref.name, ref.kind))
            }
            file.refs.filter { it.kind == ref.kind && it.name.equals(ref.name,true) }.forEach { ids[it] = id }
        }
        Mapping(ref, choices, selected, warning)
    }
    val existing = transactions().analyticsEntries()
    fun signature(day: String, kind: TransactionKind, amount: Long, from: String, to: String?, category: String?, note: String?) =
        listOf(day, kind.name, amount.toString(), from, to, category, note.orEmpty().trim())
    val seen = existing.mapTo(hashSetOf()) {
        signature(Instant.ofEpochMilli(it.occurredAtMillis).atZone(zone).toLocalDate().toString(),
            it.kind, it.amountMinor, it.accountId, it.destinationAccountId, it.categoryId, it.description)
    }
    val duplicates = mutableSetOf<Int>()
    val records = file.rows.mapNotNull { row ->
        val from = ids[row.source] ?: return@mapNotNull null
        val to = row.destination?.let { ids[it] ?: return@mapNotNull null }
        val category = row.category?.let { ids[it] ?: return@mapNotNull null }
        if (from == to) {
            errors[row.line] = "Transfer accounts must differ."
            return@mapNotNull null
        }
        if (!seen.add(signature(row.date.toString(), row.type, row.amount.poisha, from, to, category, row.note))) {
            duplicates.add(row.line)
            if (row.line !in repeats) return@mapNotNull null
        }
        CsvRecord(row.line, listOf(file.postings.getValue(row.line), row.date.atStartOfDay(zone).toOffsetDateTime().toString(),
            row.type.name, row.amount.decimal(), from, "", category.orEmpty(), "", to.orEmpty(), "", row.note, "false", ""))
    }
    val ledger = plan(records, newAccounts, newCategories)
    ledger.rows.filter { it.decision == Decision.REJECT }.forEach { errors[it.line] = it.detail }
    BulkPlan(file, selections, repeats, mappings, newAccounts, newCategories, duplicates, errors, ledger)
}

// Include linked tables and portable preferences so undo cannot remove newly referenced records.
internal typealias BulkSettings = suspend () -> Map<String, Preferences>
private suspend fun FinoraDatabase.stamp(settings: BulkSettings): List<Byte> {
    val hash = MessageDigest.getInstance("SHA-256")
    val sink = object : java.io.OutputStream() {
        override fun write(b: Int) = hash.update(b.toByte())
        override fun write(b: ByteArray, off: Int, len: Int) = hash.update(b, off, len)
    }
    JsonWriter(sink.bufferedWriter()).use { writer ->
        writer.beginObject().name("preferences").settings(settings())
        for (table in portableTables) writer.table(openHelper.writableDatabase, table, currentCoroutineContext().job)
        writer.endObject()
    }
    return hash.digest().toList()
}

internal class BulkUndo(private val db: FinoraDatabase, private val plan: BulkPlan,
    private val after: List<Byte>, private val before: List<Byte>) {
    suspend fun undo(settings: BulkSettings) = db.withTransaction {
        preferenceGate.withLock {
            if (db.stamp(settings) != after) throw StaleImport()
            plan.ledger.rows.forEach { check(db.transactions().deleteById(it.posting!!.entry.id) == 1) }
            plan.accounts.forEach { check(db.accounts().delete(it.id) == 1) }
            plan.categories.forEach { check(db.categories().deleteImported(it.id) == 1) }
            check(db.stamp(settings) == before)
        }
    }
}

internal suspend fun FinoraDatabase.commitBulk(review: BulkPlan, settings: BulkSettings,
    recovery: suspend () -> Unit): BulkUndo = backupGate.withLock {
    require(review.ready)
    val before = withTransaction { preferenceGate.withLock { stamp(settings) } }
    recovery()
    withTransaction {
        preferenceGate.withLock {
            if (stamp(settings) != before || bulkPlan(review.file, review.selections, review.repeats) != review)
                throw StaleImport()
            review.accounts.forEach { accounts().insert(it) }
            review.categories.forEach { categories().insert(it) }
            applyImport(review.ledger)
            BulkUndo(this, review, stamp(settings), before)
        }
    }
}
