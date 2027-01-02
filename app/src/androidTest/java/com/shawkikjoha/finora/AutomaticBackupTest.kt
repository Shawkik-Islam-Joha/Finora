package com.shawkikjoha.finora

import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AutomaticBackupTest {
    @Test fun unchangedSnapshotAndRecoveryWithoutWrappingKey() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, FinoraDatabase::class.java).build()
        val key = BackupKey("test-auto-" + UUID.randomUUID())
        val password = "synthetic-সঞ্চয়-123"
        val archives = mutableListOf<ByteArray>()
        val signatures = mutableSetOf<String>()
        try {
            val wrapped = key.wrap(password.toCharArray())
            repeat(2) {
                val secret = key.unwrap(wrapped)
                try {
                    buildBackup(db, {
                        mapOf("dashboard" to emptyPreferences(), "savings" to emptyPreferences())
                    }, context.cacheDir, secret) { file, signature, _ ->
                        archives.add(file.readBytes())
                        signatures.add(signature)
                    }
                } finally { secret.fill(Char.MIN_VALUE) }
            }
            assertEquals(1, signatures.size)
            key.remove()
            assertTrue(runCatching { key.unwrap(wrapped) }.isFailure)
            archives.forEach { bytes ->
                stageRestore(context, password.toCharArray()) { bytes.inputStream() }.discard()
            }
        } finally {
            db.close()
            key.remove()
        }
    }
}
