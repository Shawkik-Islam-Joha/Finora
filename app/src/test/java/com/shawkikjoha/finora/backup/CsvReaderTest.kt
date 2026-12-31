package com.shawkikjoha.finora.backup

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CsvReaderTest {
    @Test fun bomReorderQuotesAndPhysicalNumbers() = runBlocking {
        val header = CSV_HEADER.split(',').reversed().joinToString(",")
        val content = "\uFEFF$header\r\n,false,\"চা, \"\"দুধ\"\"\r\nline\",,,,,,,,,,key\r\nwrong,width\n"
        val rows = readCsv(content.byteInputStream())
        assertEquals(listOf(2,4), rows.map { it.line })
        assertEquals("key", rows.first().cells[0])
        assertEquals("চা, \"দুধ\"\r\nline", rows.first().cells[10])
        assertTrue(rows.last().cells.isEmpty())
    }

    @Test fun invalidStructureIsNeverPartiallyRead() = runBlocking {
        for (data in listOf("", "id,id", "$CSV_HEADER\n\"open", "$CSV_HEADER\n\"done\"text", "$CSV_HEADER\nbad\"value")) {
            assertTrue(runCatching { readCsv(data.byteInputStream()) }.exceptionOrNull() is CsvProblem)
        }
    }
}
