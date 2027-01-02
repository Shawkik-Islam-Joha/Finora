package com.shawkikjoha.finora

import com.shawkikjoha.finora.data.ReminderStore
import com.shawkikjoha.finora.ui.theme.Appearance
import com.shawkikjoha.finora.ui.theme.Palette
import com.shawkikjoha.finora.domain.Reminder
import androidx.datastore.preferences.core.*
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.AccountType
import com.shawkikjoha.finora.domain.TransactionKind
import java.io.*
import kotlinx.coroutines.*
import net.lingala.zip4j.ZipFile
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, FinoraDatabase::class.java).build()
    private val dir = File(context.cacheDir, "backup-test").apply { mkdirs() }
    private val file = File(dir, "example.zip")
    private val secret = "synthetic-backup-test"
    private val target = object : BackupDestination {
        override fun read() = file.inputStream()
        override fun write() = file.outputStream()
    }

    @After fun cleanup() {
        db.close()
        if (InstrumentationRegistry.getArguments().getString("keepFixture") != "yes") dir.deleteRecursively()
    }

    private suspend fun save(to: BackupDestination = target) {
        createBackup(db, {
            mapOf("dashboard" to preferencesOf(booleanPreferencesKey("masked") to false,
                Appearance.key to Appearance(palette = Palette.CUSTOM, rgb = 0x019ABC, black = true, currency = com.shawkikjoha.finora.ui.theme.CurrencyStyle.CODE,
                    unit = com.shawkikjoha.finora.domain.BaseCurrency.EUR).encode(),
                ReminderStore.key to setOf(ReminderStore.encode(Reminder(java.util.UUID.randomUUID().toString(),
                    "Rent", java.time.LocalTime.NOON, java.time.LocalDate.of(2030, 1, 1)))),
                stringSetPreferencesKey("disabled") to emptySet<String>()),
                "savings" to preferencesOf(stringPreferencesKey("digits:s") to "0123"))
        }, dir, secret.toCharArray(), to)
    }

    @Test fun encryptedLedger() = runBlocking {
        file.writeBytes(byteArrayOf())
        db.accounts().insert(AccountEntity("cash", "Cash", AccountType.CASH, 0))
        db.accounts().insert(AccountEntity("s", "সঞ্চয়", AccountType.SAVINGS, 0))
        db.transactions().insert(TransactionEntity("move", "cash", TransactionKind.TRANSFER, 10001, 1, 1,
            destinationAccountId = "s", description = "চা, \"দুধ\"\nline"))
        db.transactions().insert(TransactionEntity("linked", "cash", TransactionKind.LOAN_IN, 300, 2, 2,
            description = "=1+1"))
        db.wealth().addEvent(WealthEventEntity("event", WealthKind.LOAN, 2))
        db.wealth().link(WealthLinkEntity("linked", "event", LinkRole.PRINCIPAL))
        save()
        ZipFile(file, secret.toCharArray()).use { zip ->
            fun read(name: String) = zip.getInputStream(zip.getFileHeader(name)).bufferedReader().use { it.readText() }
            assertEquals(5, zip.fileHeaders.size)
            assertTrue(zip.fileHeaders.all { it.isEncrypted })
            val manifest = JSONObject(read("manifest.json"))
            assertEquals(26, manifest.getJSONObject("rows").length())
            assertEquals(4, manifest.getJSONObject("files").length())

            val settings = JSONObject(read("settings.json"))
            assertEquals(Appearance(palette = Palette.CUSTOM, rgb = 0x019ABC, black = true, currency = com.shawkikjoha.finora.ui.theme.CurrencyStyle.CODE,
                    unit = com.shawkikjoha.finora.domain.BaseCurrency.EUR),
                Appearance.decode(settings.getJSONObject("dashboard").getString("appearance-v1")))
            assertEquals("0123", settings.getJSONObject("savings").getString("digits:s"))
            assertEquals("Rent", ReminderStore.decode(setOf(settings.getJSONObject("dashboard")
                .getJSONArray("reminders-v1").getString(0))).single().title)
            assertFalse(settings.getJSONObject("dashboard").getBoolean("masked"))
            val data = JSONObject(read("data.json"))
            assertEquals(25, data.length())
            assertEquals(1, data.getJSONArray("wealth_links").length())
            val rows = JSONObject(read("transactions.json")).getJSONArray("transactions")
            assertEquals(2, rows.length())
            assertEquals(10301L, (0 until 2).sumOf { rows.getJSONObject(it).getLong("amountMinor") })
            val csv = read("transactions.csv")
            assertTrue(csv.contains("\"100.01\""))
            assertTrue(csv.contains("\"'="+ "1+1\""))
            assertTrue(csv.contains("চা, \"\"দুধ\"\"\nline"))
            assertTrue(csv.contains("\"true\",\"PRINCIPAL\""))
        }
        val restored = stageRestore(context, secret.toCharArray()) { file.inputStream() }
        assertEquals(300L, restored.summary.total.poisha)
        restored.discard()
        val original = file.readBytes()
        assertTrue(runCatching { save() }.isFailure)
        assertArrayEquals(original, file.readBytes())
    }

    @Test fun emptyLedgerAndFreshEncryption() = runBlocking {
        file.writeBytes(byteArrayOf())
        save()
        val first = file.readBytes()
        ZipFile(file, secret.toCharArray()).use { zip ->
            val csv = zip.getInputStream(zip.getFileHeader("transactions.csv")).bufferedReader().use { it.readLines() }
            assertEquals(1, csv.size)
        }
        file.writeBytes(byteArrayOf())
        save()
        assertFalse(first.contentEquals(file.readBytes()))
    }

    @Test fun failedDestinationsAndCancellation() = runBlocking {
        for (mode in listOf("full", "unavailable", "interrupted", "truncated")) {
            val broken = object : BackupDestination {
                override fun read(): InputStream {
                    if (mode == "unavailable") throw FileNotFoundException()
                    return ByteArrayInputStream(byteArrayOf())
                }
                override fun write() = object : OutputStream() {
                    override fun write(b: Int) {
                        when (mode) {
                            "full" -> throw IOException("No space")
                            "interrupted" -> throw InterruptedIOException()
                        }
                    }
                }
            }
            assertTrue(runCatching { save(broken) }.isFailure)
            assertTrue(dir.listFiles()!!.isEmpty())
        }
        val ready = CompletableDeferred<Unit>()
        val work = launch {
            createBackup(db, { ready.complete(Unit); awaitCancellation() }, dir, secret.toCharArray(), target)
        }
        ready.await()
        work.cancelAndJoin()
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun rejectInvalidArchiveAndRollbackAtEachBoundary() = runBlocking {
        file.writeBytes(byteArrayOf())
        save()
        val bytes = file.readBytes()
        suspend fun rejected(input: ByteArray, password: String = secret) {
            assertTrue(runCatching { stageRestore(context, password.toCharArray()) { input.inputStream() } }.isFailure)
        }
        rejected(bytes, "wrong passphrase")
        rejected(bytes.copyOf(bytes.size - 5))
        rejected(bytes.clone().apply { this[90] = (this[90].toInt() xor 1).toByte() })
        val index = GenerationIndex(dir)
        val prior = "restore-" + java.util.UUID.randomUUID()
        index.commit(prior)
        for (phase in Phase.entries) {
            var reached = false
            val fail: (Phase) -> Unit = { if (it == phase) { reached = true; throw IOException("simulated") } }
            val attempt = runCatching {
                val preview = stageRestore(context, secret.toCharArray(), fail) { file.inputStream() }
                try { preview.activate(index, fail) } finally { preview.discard() }
            }
            assertTrue(phase.name, reached && attempt.isFailure)
            assertEquals(prior, GenerationIndex(dir).read())
        }
    }
}
