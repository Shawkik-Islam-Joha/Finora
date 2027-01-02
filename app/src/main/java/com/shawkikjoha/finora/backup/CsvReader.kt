package com.shawkikjoha.finora.backup

import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackReader
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val CSV_HEADER = "id,timestamp,kind,amount_bdt,account_id,account,category_id,category,destination_id,destination,note,linked,role"
internal class CsvProblem(val row: Int, val detail: String) : Exception()
internal data class CsvRecord(val line: Int, val cells: List<String>)

private fun risky(value: String): Boolean {
    val first = value.trimStart { it.isWhitespace() || it == '\uFEFF' }.firstOrNull()
    return first != null && first in "=+-@＝＋－＠" || value.firstOrNull() in listOf('\t', '\r', '\n')
}

// Double an existing prefix so literal apostrophes survive a round trip.
internal fun spreadsheetText(value: String) =
    if (value.startsWith("'") || risky(value)) "'" + value else value

private fun original(value: String): String {
    if (!value.startsWith("'")) return value
    val tail = value.drop(1)
    return if (tail.startsWith("'") || risky(tail)) tail else value
}

// Strict UTF-8 and quoted CSV. Structural failures stop the file because the
// next record boundary may be ambiguous. Field-level errors are reported later.
internal suspend fun readCsv(input: InputStream, header: String = CSV_HEADER): List<CsvRecord> {
    val reader = PushbackReader(InputStreamReader(input, Charsets.UTF_8.newDecoder()).buffered(), 1)
    val expected = header.split(',')
    val result = mutableListOf<CsvRecord>()
    val context = currentCoroutineContext()
    var line = 1
    var start = 1
    var size = 0
    var mapping: List<Int>? = null
    val fields = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var closed = false
    fun fail(reason: String): Nothing = throw CsvProblem(start, reason)
    fun field() {
        if (fields.size >= 64) fail("Too many columns.")
        fields.add(cell.toString())
        cell.clear()
        closed = false
    }
    fun record() {
        field()
        val order = mapping
        if (order == null) {
            if (fields.size != expected.size || fields.toSet() != expected.toSet())
                fail(if (header == CSV_HEADER) "Use all 13 Finora columns exactly once." else "Use the seven template columns exactly once.")
            mapping = expected.map { fields.indexOf(it) }
        } else if (fields.size != 1 || fields[0].isNotEmpty()) {
            if (result.size >= 50000) fail("Split the file into batches of 50,000 rows or fewer.")
            result += CsvRecord(start, if (fields.size != expected.size) emptyList() else order.map { if (header == CSV_HEADER) original(fields[it]) else fields[it] })
        }
        fields.clear()
    }
    try {
        while (true) {
            if (size % 4096 == 0) context.ensureActive()
            val code = reader.read()
            if (code == -1) break
            if (++size > 16000000 || cell.length > 8192) fail("File or field is too large.")
            val c = code.toChar()
            if (size == 1 && c == '\uFEFF') continue
            if (c == '\u0000') fail("Unexpected NUL character.")
            when {
                quoted && c == '"' -> { quoted = false; closed = true }
                quoted -> { cell.append(c); if (c == '\n') line++ }
                c == '"' && closed -> { cell.append('"'); closed = false; quoted = true }
                c == ',' -> field()
                c == '\n' || c == '\r' -> {
                    if (c == '\r') {
                        val next = reader.read()
                        if (next != -1 && next != 10) reader.unread(next)
                    }
                    record()
                    line++
                    start = line
                }
                closed -> fail("Unexpected text after a closing quote.")
                c == '"' && cell.isEmpty() -> quoted = true
                c == '"' -> fail("Unexpected quote in an unquoted field.")
                else -> cell.append(c)
            }
        }
    } catch (_: CharacterCodingException) {
        fail("File must use UTF-8.")
    }
    if (quoted) fail("Unclosed quoted field.")
    if (closed || fields.isNotEmpty() || cell.isNotEmpty()) record()
    if (mapping == null) fail("Missing header.")
    return result
}
