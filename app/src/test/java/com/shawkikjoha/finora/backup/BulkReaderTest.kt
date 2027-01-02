package com.shawkikjoha.finora.backup

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BulkReaderTest {
    @Test fun templatesAndUnicode() = runBlocking {
        val rows = readBulk(bulkCsv.byteInputStream()).rows
        assertEquals(3, rows.size)
        assertEquals("Cash", rows.last().destination?.name)
        val input = "\uFEFF$bulkHeader\n2025-01-01,expense,১২.৩৪,নগদ,চা,,\"one,\ntwo\""
        val line = readBulk(input.byteInputStream()).rows.single()
        assertEquals(1234L, line.amount.poisha)
        assertEquals("one,\ntwo", line.note)
    }

    @Test fun errorCsvEscapesFormulaPrefixesAndQuotes() {
        val row = errorCsv(mapOf(7 to "=test(\"value\")"))
        assertTrue(row.contains("\"'=test(\"\"value\"\")\""))
        assertFalse(row.contains("7,="))
    }

    @Test fun invalidMoneyDatesAndRoutes() = runBlocking {
        val rows = listOf("2025-02-30,income,12,Bank,,,", "2025-01-01,expense,1.001,Bank,,,",
            "2025-01-01,transfer,1,Bank,Food,Cash,", "2025-01-01,expense,1,Bank,,Cash,",
            "2025-01-01,income,0,Bank,,,", "2025-01-01,income,1e9,Bank,,,")
        val file = readBulk((bulkHeader + "\n" + rows.joinToString("\n")).byteInputStream())
        assertTrue(file.rows.isEmpty())
        assertEquals(rows.size, file.errors.size)
        assertTrue(runCatching { readBulk(ByteArray(2097153).inputStream()) }.isFailure)
        assertTrue(runCatching { readBulk(CSV_HEADER.byteInputStream()) }.isFailure)
    }
}
