package com.shawkikjoha.finora.backup

import android.util.JsonReader
import android.util.JsonToken
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.data.repository.*
import com.shawkikjoha.finora.domain.LedgerSummary
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import net.lingala.zip4j.ZipFile

private val flags = setOf("archived","isArchived","closed","renew","reversed","funded","writeOff","template")
private val positive = setOf("targetMinor","amountMinor","originalMinor","fixedMinor","units")
private fun checkNumber(table: String, name: String, n: Long) {
    when {
        name in flags -> require(n in 0L..1L)
        name == "deltaMinor" -> require(n != 0L)
        name == "amountMinor" && table == "asset_movements" -> require(n >= 0)
        name in positive || table == "loans" && name == "principalMinor" -> require(n > 0)
        name.endsWith("Minor") && name != "openingBalanceMinor" -> require(n >= 0)
        name in setOf("fee","amount","tax","fees") -> require(n >= 0)
        name in setOf("day","startDay","maturityDay","targetDay","monthDay","openedOnEpochDay","dueDay") ->
            LocalDate.ofEpochDay(n)
    }
}

private fun checkText(table: String, column: String, text: String) {
    require(text.length <= 65536)
    if (column == "id" || column.endsWith("Id") || column == "name") require(text.isNotBlank())
    when ("$table.$column") {
        "wealth_events.kind" -> WealthKind.valueOf(text)
        "wealth_links.role" -> LinkRole.valueOf(text)
        "deposit_plans.type" -> DepositType.valueOf(text)
        "asset_movements.action" -> AssetAction.valueOf(text)
        "asset_movements.quantity" -> require(text.matches(Regex("[0-9]{1,20}([.][0-9]{1,18})?")) && text.toBigDecimal().signum() > 0)
    }
    if (column in setOf("rate","ownership","gross","stones","deduction","annualPercent"))
        require(text.matches(Regex("[0-9]{1,32}([.][0-9]{1,24})?")))
}

private data class Column(val index: Int, val integer: Boolean, val required: Boolean)

// SQL identifiers come exclusively from the allowlist and the locally generated Room schema.
private fun JsonReader.rows(sql: SupportSQLiteDatabase, table: String, expected: Long, job: Job) {
    require(table in portableTables)
    val columns = linkedMapOf<String, Column>()
    sql.query("PRAGMA table_info(\u0060$table\u0060)").use { c ->
        while (c.moveToNext()) columns[c.getString(1)] = Column(c.getInt(0) + 1, c.getString(2) == "INTEGER", c.getInt(3) == 1)
    }
    val args = columns.keys.joinToString(",") { "?" }
    sql.compileStatement("INSERT INTO \u0060$table\u0060 VALUES ($args)").use { insert ->
        beginArray()
        var count = 0L
        while (hasNext()) {
            job.ensureActive()
            require(++count <= expected)
            insert.clearBindings()
            val names = fields { name ->
                val col = columns.getValue(name)
                when {
                    peek() == JsonToken.NULL -> {
                        require(!col.required)
                        nextNull()
                        insert.bindNull(col.index)
                    }
                    col.integer -> {
                        val n = integer()
                        checkNumber(table, name, n)
                        insert.bindLong(col.index, n)
                    }
                    else -> {
                        val value = text()
                        checkText(table, name, value)
                        insert.bindString(col.index, value)
                    }
                }
            }
            require(names == columns.keys)
            insert.executeInsert()
        }
        endArray()
        require(count == expected)
    }
}

internal suspend fun FinoraDatabase.loadRows(zip: ZipFile, meta: Metadata, job: Job) = withTransaction {
    val sql = openHelper.writableDatabase
    require(sql.version == 10)
    sql.execSQL("PRAGMA defer_foreign_keys=ON")
    for (file in listOf("data.json", "transactions.json")) {
        val expected = if (file == "transactions.json") setOf("transactions") else portableTables.toSet() - "transactions"
        zip.json(file) { reader ->
            require(reader.fields { name ->
                require(name in expected)
                reader.rows(sql, name, meta.rows.getValue(name), job)
            } == expected)
        }
    }
    sql.query("PRAGMA foreign_key_check").use { require(!it.moveToFirst()) }
}

internal suspend fun FinoraDatabase.validateRestore(): LedgerSummary {
    val sql = openHelper.readableDatabase
    sql.query("PRAGMA integrity_check").use { require(it.moveToFirst() && it.getString(0) == "ok") }
    sql.query("""
        SELECT 1 FROM transactions t LEFT JOIN wealth_links l ON t.id=l.transactionId
        WHERE t.kind IN ('LOAN_IN','LOAN_OUT','ASSET_BUY','ASSET_SALE','METAL_BUY','METAL_SALE')
        AND l.transactionId IS NULL LIMIT 1
    """).use { require(!it.moveToFirst()) }
    val summary = RoomLedgerRepository(this).snapshot().summary()
    withTransaction {
        summary.balances.forEach { (id, balance) -> checkReservation(id, balance) }
        RoomDebtRepository(this@validateRestore).records()
        RoomDepositRepository(this@validateRestore).records()
    }
    RoomGoalRepository(this).observe().first()
    RoomInvestmentRepository(this).observe().first()
    RoomMetalRepository(this).observe().first()
    RoomBudgetRepository(this).timeline(ZoneId.systemDefault(), LocalDate.now()).first()
    RoomWealthRepository(this).summary()
    return summary
}
