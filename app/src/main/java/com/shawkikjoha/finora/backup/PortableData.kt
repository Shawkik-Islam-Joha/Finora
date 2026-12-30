package com.shawkikjoha.finora.backup

import android.database.Cursor
import android.util.JsonWriter
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.Writer
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Hold only while reading the two immutable snapshots inside Room's transaction.
internal val preferenceGate = Mutex()

internal suspend fun DataStore<Preferences>.editPortable(change: (MutablePreferences) -> Unit) =
    preferenceGate.withLock { edit { change(it) } }

internal val portableTables = listOf(
    "accounts", "categories", "transactions", "wealth_events", "wealth_links", "goals",
    "goal_allocations", "deposit_plans", "deposit_installments", "deposit_payments", "deposit_terms",
    "deposit_actions", "loan_terms", "loan_dues", "loan_receipts", "investment_entries", "metal_details",
    "metal_prices", "holdings", "asset_movements", "valuations", "counterparties", "loans", "repayments",
    "budgets", "category_limits",
)

internal fun JsonWriter.settings(stores: Map<String, Preferences>) {
    beginObject()
    for ((store, prefs) in stores) {
        name(store).beginObject()
        for ((key, item) in prefs.asMap()) {
            val field = key.name
            val allowed = when (store) {
                "dashboard" -> field in setOf("order", "disabled", "recent", "period", "month", "masked", "quick-add-v1")
                "savings" -> field == "monthlyTarget" || (':' in field &&
                    field.substringBefore(':') in setOf("institution", "nickname", "digits", "rate"))
                else -> false
            }
            check(allowed)
            name(field)
            when (item) {
                is String -> value(item)
                is Boolean -> value(item)
                is Long -> value(item)
                is Int -> value(item.toLong())
                is Set<*> -> {
                    beginArray()
                    item.forEach { value(it as String) }
                    endArray()
                }
                else -> error("Unsupported preference type")
            }
        }
        endObject()
    }
    endObject()
}

internal fun JsonWriter.table(db: SupportSQLiteDatabase, table: String, job: Job): Long {
    require(table in portableTables)
    var count = 0L
    name(table).beginArray()
    db.query("SELECT * FROM " + table).use { cursor ->
        val columns = cursor.columnNames
        while (cursor.moveToNext()) {
            job.ensureActive()
            beginObject()
            for ((index, column) in columns.withIndex()) {
                name(column)
                when (cursor.getType(index)) {
                    Cursor.FIELD_TYPE_NULL -> nullValue()
                    Cursor.FIELD_TYPE_INTEGER -> value(cursor.getLong(index))
                    Cursor.FIELD_TYPE_STRING -> value(cursor.getString(index))
                    else -> error("Unexpected schema type")
                }
            }
            endObject()
            count++
        }
    }
    endArray()
    return count
}

private fun csvCell(raw: String): String {
    val first = raw.trimStart { it.isWhitespace() || it == '\uFEFF' }.firstOrNull()
    val escaped = if (first != null && first in "=+-@＝＋－＠" || raw.firstOrNull() in listOf('\t','\r','\n'))
        "'" + raw else raw
    return "\"" + escaped.replace("\"", "\"\"") + "\""
}

// One posting per row. Preserve missing references as empty fields, including uncategorized expenses.
internal fun Writer.transactionCsv(db: SupportSQLiteDatabase, filter: CsvFilter, job: Job): Long {
    write("id,timestamp,kind,amount_bdt,account_id,account,category_id,category,destination_id,destination,note,linked,role\r\n")
    var count = 0L
    val zone = filter.zone
    db.query(filter.query("""
        SELECT t.id,t.occurredAtMillis,t.kind,t.amountMinor,t.accountId,a.name,t.categoryId,c.name,
               t.destinationAccountId,d.name,t.description,l.role
        FROM transactions t
        JOIN accounts a ON a.id=t.accountId
        LEFT JOIN categories c ON c.id=t.categoryId
        LEFT JOIN accounts d ON d.id=t.destinationAccountId
        LEFT JOIN wealth_links l ON l.transactionId=t.id
    """, " ORDER BY t.occurredAtMillis,t.id")).use { row ->
        while (row.moveToNext()) {
            job.ensureActive()
            fun field(i: Int) = if (row.isNull(i)) "" else row.getString(i)
            val timestamp = Instant.ofEpochMilli(row.getLong(1)).atZone(zone).toOffsetDateTime().toString()
            val amount = BigDecimal.valueOf(row.getLong(3), 2).toPlainString()
            val cells = listOf(field(0), timestamp, field(2), amount, field(4), field(5), field(6),
                field(7), field(8), field(9), field(10), (!row.isNull(11)).toString(), field(11))
            write(cells.joinToString(",", transform = ::csvCell))
            write("\r\n")
            count++
        }
    }
    return count
}
