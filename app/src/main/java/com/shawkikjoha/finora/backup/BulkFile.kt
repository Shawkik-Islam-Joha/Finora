package com.shawkikjoha.finora.backup

import android.util.JsonReader
import android.util.JsonToken
import com.shawkikjoha.finora.domain.*
import java.io.InputStream
import java.time.LocalDate
import java.util.UUID

internal const val bulkHeader = "date,type,amount,account,category,to_account,note"
internal val bulkCsv = """$bulkHeader
2025-01-01,income,30000,Bank,Salary,,January salary
2025-01-02,expense,150,Cash,Food,,Breakfast
2025-01-03,transfer,5000,Bank,,Cash,Withdrawal
"""
internal val bulkJson = """[
  {"date":"2025-01-01","type":"income","amount":"30000","account":"Bank","category":"Salary","note":"January salary"},
  {"date":"2025-01-02","type":"expense","amount":"150","account":"Cash","category":"Food","note":"Breakfast"},
  {"date":"2025-01-03","type":"transfer","amount":"5000","account":"Bank","to_account":"Cash","note":"Withdrawal"}
]"""

internal data class Ref(val name: String, val kind: CategoryKind? = null)
internal data class BulkLine(val line: Int, val date: LocalDate, val type: TransactionKind, val amount: Bdt,
    val source: Ref, val category: Ref?, val destination: Ref?, val note: String)
internal data class BulkFile(val rows: List<BulkLine>, val errors: Map<Int, String>) {
    val refs = rows.flatMap { listOfNotNull(it.source, it.destination, it.category) }.distinct()
    val ids = refs.associateWith { UUID.randomUUID().toString() }
    val postings = rows.associate { it.line to UUID.randomUUID().toString() }
}

private fun jsonRows(text: String): List<CsvRecord> {
    val keys = bulkHeader.split(',')
    val result = mutableListOf<CsvRecord>()
    JsonReader(text.reader()).use { reader ->
        reader.beginArray()
        while (reader.hasNext()) {
            val index = result.size + 1
            if (index > 2000) throw CsvProblem(index, "Split into batches of 2,000.")
            reader.beginObject()
            val fields = mutableMapOf<String, String>()
            while (reader.hasNext()) {
                val key = reader.nextName()
                if (key !in keys || key in fields) throw CsvProblem(index, "Unknown or repeated key.")
                if (reader.peek() != JsonToken.STRING && !(key == "amount" && reader.peek() == JsonToken.NUMBER))
                    throw CsvProblem(index, "Use text fields and a decimal amount.")
                fields[key] = reader.nextString()
            }
            reader.endObject()
            result += CsvRecord(index, keys.map { fields[it].orEmpty() })
        }
        reader.endArray()
        require(reader.peek() == JsonToken.END_DOCUMENT)
    }
    return result
}

internal suspend fun readBulk(input: InputStream): BulkFile {
    val limit = 2 * 1024 * 1024
    val bytes = java.io.ByteArrayOutputStream()
    val chunk = ByteArray(8192)
    while (true) {
        val count = input.read(chunk)
        if (count < 0) break
        if (bytes.size() + count > limit) throw CsvProblem(1, "File exceeds 2 MiB.")
        bytes.write(chunk, 0, count)
    }
    val text = bytes.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    val records = if (text.trimStart().startsWith("[")) jsonRows(text)
        else readCsv(text.byteInputStream(), bulkHeader)
    if (records.size !in 1..2000) throw CsvProblem(1, "Provide 1 to 2,000 rows.")
    val errors = mutableMapOf<Int, String>()
    val today = LocalDate.now()
    val rows = records.mapNotNull { (line, cells) ->
        fun bad(reason: String): Nothing = throw CsvProblem(line, reason)
        try {
            if (cells.size != 7) bad("Expected seven fields.")
            val date = runCatching { LocalDate.parse(cells[0].trim()) }.getOrNull() ?: bad("Use YYYY-MM-DD.")
            if (date.year !in 1..9999 || date > today) bad("Invalid or future date.")
            val type = TransactionKind.entries.find { !it.principal && it.name.equals(cells[1].trim(), true) }
                ?: bad("Use income, expense or transfer.")
            val amount = Bdt.parseOrNull(cells[2])?.takeIf { it > Bdt.ZERO } ?: bad("Use a positive amount with up to two decimals.")
            fun ref(index: Int, kind: CategoryKind? = null): Ref {
                val name = cells[index].trim()
                if (name.isEmpty() || name.length > 60 || name.any { it.isISOControl() }) bad("Invalid account or category name.")
                return Ref(name, kind)
            }
            val transfer = type == TransactionKind.TRANSFER
            if (transfer && cells[4].isNotBlank()) bad("Transfers cannot have a category.")
            if (!transfer && cells[5].isNotBlank()) bad("Only transfers have a destination.")
            val category = if (cells[4].isBlank()) null else ref(4, CategoryKind.valueOf(type.name))
            if (cells[6].length > 500 || '\u0000' in cells[6]) bad("Invalid note or more than 500 characters.")
            BulkLine(line, date, type, amount, ref(3), category, if (transfer) ref(5) else null, cells[6])
        } catch (e: CsvProblem) { errors[line] = e.detail; null }
    }
    return BulkFile(rows, errors).also { if (it.refs.size > 200) throw CsvProblem(1, "Split into batches of at most 200 distinct names.") }
}
