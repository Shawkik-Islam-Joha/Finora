package com.shawkikjoha.finora.backup

import android.content.ContentResolver
import android.net.Uri
import android.util.JsonWriter
import androidx.datastore.preferences.core.Preferences
import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import java.io.*
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.json.JSONObject

internal data class Fingerprint(val bytes: Long, val sha256: String)

// Hash the exact UTF-8 bytes passed to the compressor. No plaintext temporary files.
private class Meter(private val target: OutputStream? = null) : OutputStream() {
    private val digest = MessageDigest.getInstance("SHA-256")
    private var count = 0L
    override fun write(b: Int) = write(byteArrayOf(b.toByte()))
    override fun write(b: ByteArray, off: Int, len: Int) {
        target?.write(b, off, len)
        digest.update(b, off, len)
        count += len
    }
    fun finish() = Fingerprint(count, digest.digest().joinToString("") { "%02x".format(it) })
}

internal fun InputStream.measure(job: Job, limit: Long, copy: OutputStream? = null): Fingerprint {
    val buffer = ByteArray(32768)
    val meter = Meter(copy)
    var total = 0L
    while (true) {
        job.ensureActive()
        val n = read(buffer)
        if (n < 0) break
        total += n
        check(total <= limit)
        meter.write(buffer, 0, n)
    }
    return meter.finish()
}

private class Archive(private val zip: ZipOutputStream, private val job: Job) {
    val entries = linkedMapOf<String, Fingerprint>()
    fun entry(name: String, body: (Writer) -> Unit) {
        job.ensureActive()
        zip.putNextEntry(ZipParameters().apply {
            fileNameInZip = name
            isEncryptFiles = true
            encryptionMethod = EncryptionMethod.AES
            aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
        })
        val meter = Meter(zip)
        meter.bufferedWriter(Charsets.UTF_8).use(body)
        zip.closeEntry()
        entries[name] = meter.finish()
    }

    fun manifest(created: Instant, zone: ZoneId, rows: Map<String, Long>, stores: Map<String, Preferences>) {
        val files = JSONObject()
        for ((name, hash) in entries) {
            files.put(name, JSONObject().put("bytes", hash.bytes).put("sha256", hash.sha256))
        }
        val json = JSONObject().put("archiveVersion", 1).put("payloadVersion", 1)
            .put("roomVersion", 10).put("createdAt", created.toString()).put("zone", zone.id)
            .put("rows", JSONObject(rows)).put("preferences", JSONObject(stores.mapValues { it.value.asMap().size }))
            .put("files", files)
        entry("manifest.json") { it.write(json.toString()) }
    }
}

// Only verify our own freshly generated file against trusted, in-memory fingerprints.
// A user-supplied archive needs independent validation before restore.
private fun verify(file: File, password: CharArray, expected: Map<String, Fingerprint>, job: Job) {
    ZipFile(file, password).use { zip ->
        val headers = zip.fileHeaders
        check(headers.map { it.fileName } == expected.keys.toList())
        for (header in headers) {
            check(header.isEncrypted && header.encryptionMethod == EncryptionMethod.AES &&
                header.aesExtraDataRecord.aesKeyStrength == AesKeyStrength.KEY_STRENGTH_256)
            val hash = expected.getValue(header.fileName)
            zip.getInputStream(header).use { check(it.measure(job, hash.bytes) == hash) }
        }
    }
}

internal interface BackupDestination {
    fun read(): InputStream
    fun write(): OutputStream
}

internal class NewDocument(private val resolver: ContentResolver, private val uri: Uri) : BackupDestination {
    init { require(uri.scheme == ContentResolver.SCHEME_CONTENT) }
    override fun read() = checkNotNull(resolver.openInputStream(uri))
    override fun write() = checkNotNull(resolver.openOutputStream(uri, "w"))
}

internal suspend fun createBackup(
    database: FinoraDatabase,
    preferences: suspend () -> Map<String, Preferences>,
    cache: File,
    password: CharArray,
    destination: BackupDestination,
): Unit = withContext(Dispatchers.IO) {
    require(password.isNotEmpty())
    val job = currentCoroutineContext().job
    val file = File.createTempFile("finora-", ".zip", cache)
    try {
        val expected = file.outputStream().buffered().use { out ->
            ZipOutputStream(out, password).use { zip ->
                val archive = Archive(zip, job)
                database.withTransaction {
                    val db = database.openHelper.writableDatabase
                    check(db.version == 10)
                    val stores = preferenceGate.withLock { preferences() }
                    check(stores.keys == setOf("dashboard", "savings"))
                    val zone = ZoneId.systemDefault()
                    val created = Instant.now()
                    val rows = linkedMapOf<String, Long>()
                    archive.entry("settings.json") { JsonWriter(it).settings(stores) }
                    for (name in listOf("transactions.json", "data.json")) {
                        archive.entry(name) { writer ->
                            val json = JsonWriter(writer).beginObject()
                            for (table in portableTables) {
                                if ((table == "transactions") == (name == "transactions.json")) {
                                    rows[table] = json.table(db, table, job)
                                }
                            }
                            json.endObject()
                        }
                    }
                    archive.entry("transactions.csv") {
                        check(it.transactionCsv(db, zone, job) == rows.getValue("transactions"))
                    }
                    archive.manifest(created, zone, rows, stores)
                }
                archive.entries
            }
        }
        verify(file, password, expected, job)
        job.ensureActive()
        // ACTION_CREATE_DOCUMENT normally returns a fresh file. Refuse a populated URI.
        destination.read().use { check(it.read() == -1) }
        val copied = destination.write().use { output ->
            file.inputStream().use { it.measure(job, file.length(), output) }
        }
        check(copied.bytes == file.length())
        destination.read().use { check(it.measure(job, copied.bytes) == copied) }
    } finally {
        file.delete()
    }
}
