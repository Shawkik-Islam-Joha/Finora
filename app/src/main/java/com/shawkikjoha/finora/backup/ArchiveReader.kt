package com.shawkikjoha.finora.backup

import android.util.JsonReader
import android.util.JsonToken
import java.io.*
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod

private const val MB = 1024L * 1024
private val limits = mapOf("manifest.json" to 64L * 1024, "settings.json" to 4 * MB,
    "transactions.json" to 64 * MB, "data.json" to 64 * MB, "transactions.csv" to 64 * MB)

internal data class Metadata(val date: Instant, val zone: ZoneId, val rows: Map<String, Long>,
    val preferences: Map<String, Long>, val files: Map<String, Fingerprint>)

internal fun JsonReader.fields(action: (String) -> Unit): Set<String> {
    val seen = mutableSetOf<String>()
    beginObject()
    while (hasNext()) {
        val key = nextName()
        require(seen.add(key))
        action(key)
    }
    endObject()
    return seen
}

internal fun JsonReader.integer(): Long {
    require(peek() == JsonToken.NUMBER)
    return nextString().toLong()
}

internal fun JsonReader.text(): String {
    require(peek() == JsonToken.STRING)
    return nextString()
}

internal fun <T> ZipFile.json(name: String, parse: (JsonReader) -> T): T =
    getInputStream(getFileHeader(name)).use { stream ->
        JsonReader(InputStreamReader(stream, Charsets.UTF_8.newDecoder())).use { reader ->
            parse(reader).also { require(reader.peek() == JsonToken.END_DOCUMENT) }
        }
    }

private fun metadata(reader: JsonReader): Metadata = with(reader) {
    var date: Instant? = null
    var zone: ZoneId? = null
    val rows = mutableMapOf<String, Long>()
    val stores = mutableMapOf<String, Long>()
    val files = mutableMapOf<String, Fingerprint>()
    val keys = fields { key ->
        when (key) {
            "archiveVersion", "payloadVersion" -> require(integer() == 1L)
            "roomVersion" -> require(integer() == 10L)
            "createdAt" -> date = Instant.parse(text())
            "zone" -> zone = ZoneId.of(text())
            "rows" -> fields { rows[it] = integer().also { n -> require(n in 0L..250000L) } }
            "preferences" -> fields { stores[it] = integer() }
            "files" -> fields { name ->
                var bytes = -1L
                var hash = ""
                fields {
                    when (it) {
                        "bytes" -> bytes = integer()
                        "sha256" -> hash = text()
                        else -> error("Unknown file attribute")
                    }
                }
                files[name] = Fingerprint(bytes, hash)
            }
            else -> error("Unsupported metadata")
        }
    }
    require(keys.size == 8 && files.keys == limits.keys - "manifest.json")
    require(rows.keys == portableTables.toSet() && stores.keys == setOf("dashboard", "savings"))
    Metadata(requireNotNull(date), requireNotNull(zone), rows, stores, files)
}

private fun RandomAccessFile.u16() = readUnsignedByte() or (readUnsignedByte() shl 8)

// The v1 writer produces a single disk, five short ASCII names and no archive comment.
// Bound the directory before asking the ZIP library to materialize header objects.
private fun RandomAccessFile.directory(): Long {
    require(length() >= 22)
    seek(length() - 22)
    require(readInt() == 0x504b0506 && readInt() == 0 && u16() == 5 && u16() == 5)
    val size = Integer.reverseBytes(readInt()).toLong()
    val offset = Integer.reverseBytes(readInt()).toLong()
    require(size in 1L..65536L && offset > 0 && offset + size == length() - 22 && u16() == 0)
    return offset
}

internal suspend fun <T> readArchive(
    file: File, secret: CharArray, job: Job, expected: Map<String, Fingerprint>? = null,
    consume: suspend (ZipFile, Metadata) -> T,
): T {
    require(file.length() in 1L..64 * MB)
    RandomAccessFile(file, "r").use { raw ->
        val central = raw.directory()
        ZipFile(file, secret).use { zip ->
            val headers = zip.fileHeaders
            require(headers.size == 5 && headers.map { it.fileName }.toSet() == limits.keys)
            var total = 0L
            var next = 0L
            val hashes = mutableMapOf<String, Fingerprint>()
            for (h in headers.sortedBy { it.offsetLocalHeader }) {
                job.ensureActive()
                require(h.offsetLocalHeader == next && !h.isDirectory && h.isEncrypted &&
                    h.encryptionMethod == EncryptionMethod.AES &&
                    h.aesExtraDataRecord.aesKeyStrength == AesKeyStrength.KEY_STRENGTH_256)
                val attributes = h.externalFileAttributes
                require(attributes == null || attributes.size < 4 || (attributes[3].toInt() and 0xf0) != 0xa0)
                raw.seek(next)
                require(raw.readInt() == 0x504b0304)
                raw.skipBytes(2)
                val flags = raw.u16()
                require(flags and 1 == 1 && raw.u16() == 99)
                raw.skipBytes(16)
                require(raw.u16() == h.fileName.length)
                val extra = raw.u16()
                val name = ByteArray(h.fileName.length)
                raw.readFully(name)
                require(name.contentEquals(h.fileName.toByteArray()))
                require(h.compressedSize in 1..file.length())
                next = raw.filePointer + extra + h.compressedSize + (if (flags and 8 != 0) 16 else 0)
                require(next <= central)
                val limit = limits.getValue(h.fileName)
                require(h.uncompressedSize in 1L..limit)
                total += h.uncompressedSize
                require(total <= 128 * MB)
                val hash = zip.getInputStream(h).use { it.measure(job, h.uncompressedSize) }
                require(hash.bytes == h.uncompressedSize)
                if (expected != null) require(expected.getValue(h.fileName) == hash)
                if (h.fileName != "manifest.json") hashes[h.fileName] = hash
            }
            require(next == central)
            val meta = zip.json("manifest.json", ::metadata)
            require(meta.files == hashes)
            return consume(zip, meta)
        }
    }
}
