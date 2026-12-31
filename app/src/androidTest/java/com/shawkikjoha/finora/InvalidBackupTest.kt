package com.shawkikjoha.finora

import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.AccountEntity
import com.shawkikjoha.finora.data.local.entity.TransactionEntity
import com.shawkikjoha.finora.domain.AccountType
import com.shawkikjoha.finora.domain.TransactionKind
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InvalidBackupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val password = "isolated-test-backup".toCharArray()

    private suspend fun original(): Map<String, ByteArray> {
        val file = File.createTempFile("source", ".zip", context.cacheDir)
        val db = Room.inMemoryDatabaseBuilder(context, FinoraDatabase::class.java).build()
        try {
            db.accounts().insert(AccountEntity("cash", "Test", AccountType.CASH, 0))
            db.transactions().insert(TransactionEntity("cost", "cash", TransactionKind.EXPENSE, 100, 2, 2))
            createBackup(db, { mapOf("dashboard" to emptyPreferences(), "savings" to emptyPreferences()) },
                context.cacheDir, password, object : BackupDestination {
                    override fun read() = file.inputStream()
                    override fun write() = file.outputStream()
                })
            return ZipFile(file, password).use { zip ->
                zip.fileHeaders.associate { h -> h.fileName to zip.getInputStream(h).use { it.readBytes() } }
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    private fun repack(entries: List<Pair<String, ByteArray>>, plaintext: String? = null): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes, password).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipParameters().apply {
                    fileNameInZip = name
                    if (name != plaintext) {
                        isEncryptFiles = true
                        encryptionMethod = EncryptionMethod.AES
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                })
                zip.write(data)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    @Test fun rejectsInvalidStructureAndAuthenticatedBadRecords() = runBlocking {
        val good = original()
        val entries = good.toList()
        val initial = context.databaseList().toSet()
        val valid = stageRestore(context, password) { repack(entries).inputStream() }
        assertEquals(-100L, valid.summary.total.poisha)
        valid.discard()
        suspend fun reject(bytes: ByteArray) {
            assertTrue(runCatching { stageRestore(context, password) { bytes.inputStream() } }.isFailure)
            assertEquals(initial, context.databaseList().toSet())
        }
        reject(repack(entries.dropLast(1)))
        reject(repack(entries.dropLast(1) + entries.first()))
        reject(repack(entries.dropLast(1) + ("../manifest.json" to entries.last().second)))
        reject(repack(entries, "transactions.csv"))
        reject(repack((good + ("transactions.csv" to "different".toByteArray())).toList()))
        val meta = JSONObject(good.getValue("manifest.json").decodeToString())
        for (key in listOf("archiveVersion", "payloadVersion", "roomVersion")) {
            val future = JSONObject(meta.toString()).put(key, meta.getInt(key) + 1)
            reject(repack((good + ("manifest.json" to future.toString().toByteArray())).toList()))
        }
        for ((key, value) in listOf("amountMinor" to -1, "accountId" to "missing")) {
            val payload = JSONObject(good.getValue("transactions.json").decodeToString())
            payload.getJSONArray("transactions").getJSONObject(0).put(key, value)
            val changed = payload.toString().toByteArray()
            val hash = MessageDigest.getInstance("SHA-256").digest(changed).joinToString("") { "%02x".format(it) }
            meta.getJSONObject("files").getJSONObject("transactions.json").put("bytes", changed.size).put("sha256", hash)
            reject(repack((good + mapOf("manifest.json" to meta.toString().toByteArray(), "transactions.json" to changed)).toList()))
        }
    }
}
