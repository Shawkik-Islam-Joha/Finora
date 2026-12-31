package com.shawkikjoha.finora.backup

import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class CsvFilter(
    val start: LocalDate? = null,
    val end: LocalDate? = null,
    val account: String? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    init { require(start == null || end == null || start <= end) }

    fun query(select: String, order: String = ""): SimpleSQLiteQuery {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<Any>()
        start?.let {
            clauses += "t.occurredAtMillis >= ?"
            args += it.atStartOfDay(zone).toInstant().toEpochMilli()
        }
        end?.let {
            clauses += "t.occurredAtMillis < ?"
            args += it.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        }
        account?.let {
            clauses += "(t.accountId = ? OR t.destinationAccountId = ?)"
            args += it
            args += it
        }
        val where = if (clauses.isEmpty()) "" else clauses.joinToString(" AND ", prefix = " WHERE ")
        return SimpleSQLiteQuery(select + where + order, args.toTypedArray())
    }
}

internal fun FinoraDatabase.csvCount(filter: CsvFilter): Flow<Long> =
    invalidationTracker.createFlow("transactions").map {
        openHelper.readableDatabase.query(filter.query("SELECT COUNT(*) FROM transactions t")).use {
            check(it.moveToFirst())
            it.getLong(0)
        }
    }.flowOn(Dispatchers.IO).distinctUntilChanged()

internal class ChangedCsvCount : Exception()

internal suspend fun exportCsv(
    database: FinoraDatabase, filter: CsvFilter, expected: Long, cache: File, destination: BackupDestination,
): Long = withContext(Dispatchers.IO) {
    val job = currentCoroutineContext().job
    val file = File.createTempFile("export-", ".tmp", cache)
    try {
        // Unlink before writing any plaintext. Open handles keep the snapshot available
        // for copying without leaving a readable file behind on process death.
        file.inputStream().use { input ->
            val count = file.outputStream().use { output ->
                check(file.delete())
                output.bufferedWriter(Charsets.UTF_8).use { writer ->
                    database.withTransaction {
                        writer.transactionCsv(database.openHelper.writableDatabase, filter, job)
                    }
                }
            }
            if (count != expected) throw ChangedCsvCount()
            destination.copyVerified(input, input.channel.size(), job)
            count
        }
    } finally {
        if (file.exists()) file.delete()
    }
}
