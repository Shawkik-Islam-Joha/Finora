package com.shawkikjoha.finora

import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.ReminderStore
import com.shawkikjoha.finora.backup.BackupDestination
import com.shawkikjoha.finora.backup.createBackup
import com.shawkikjoha.finora.ui.accounts.savingsStore
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.lock.*
import com.shawkikjoha.finora.ui.home.*
import com.shawkikjoha.finora.ui.theme.Appearance
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

// Compiled separately against each checkout, using its own repositories and preference codecs.
class InstallProbe {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication
    private val ledger = SchemaTenProbe()
    private val origin = InstrumentationRegistry.getArguments().getString("origin")
    internal val extended = when (origin) {
        "tagged9" -> false
        "post7", "current" -> true
        else -> error("Expected an isolated upgrade fixture")
    }
    private val home = ledger.settings.copy(order = HomeSection.entries.reversed())
    private val appearance = "DARK:CUSTOM:809727" + when (origin) {
        "current" -> ":true:CODE:EUR"
        "post7" -> ":true:CODE"
        else -> ""
    }
    private val rule = Reminder("00000000-0000-4000-8000-000000000001", "Synthetic", LocalTime.NOON,
        LocalDate.of(2030, 1, 1), Cadence.MONTHLY)
    private val snapshot = File(app.filesDir, "install-fixture.txt")

    // Include generated IDs, composite keys and links. Compare every persisted Room row.
    private fun records() = buildString {
        val sql = app.database.openHelper.readableDatabase
        sql.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' " +
            "AND name NOT IN ('android_metadata','room_master_table','room_table_modification_log') ORDER BY name").use { tables ->
            while (tables.moveToNext()) {
                val table = tables.getString(0)
                require(table.matches(Regex("[A-Za-z0-9_]+")))
                sql.query("SELECT * FROM \"$table\"").use { rows ->
                    appendLine("$table ${rows.count}")
                    val values = mutableListOf<String>()
                    while (rows.moveToNext()) {
                        values += (0 until rows.columnCount).joinToString { i ->
                            if (rows.isNull(i)) "null" else rows.getString(i).let { "${it.length}:$it" }
                        }
                    }
                    values.sorted().forEach { appendLine(it) }
                }
            }
        }
    }

    @Test fun seed() {
        runBlocking {
            ledger.seedRecords()
            HomePreferences.save(app.homeStore, home)
            Appearance.decode(appearance).save(app.homeStore)
            ReminderStore.change(app.homeStore, null, rule)
            if (extended) assertTrue(LockStore(app).change(charArrayOf(), "582619".toCharArray(), Policy(0)))
            snapshot.writeText(records())
            verify(if (origin == "current") candidateCode else 6)
        }
    }

    internal val candidateCode get() = requireNotNull(InstrumentationRegistry.getArguments().getString("candidateCode")).toInt()

    // Run the writer from the installed source build before uninstalling it.
    @Test fun writeArchive() {
        seed()
        if (!extended) assertTrue(LockStore(app).change(charArrayOf(), "582619".toCharArray(), Policy(0)))
        runBlocking { writeZip(File(app.filesDir, "source.zip"), "synthetic-source") }
    }

    internal suspend fun writeZip(file: File, password: String) {
        check(file.createNewFile())
        createBackup(app.database, {
            mapOf("dashboard" to app.homeStore.data.first(), "savings" to app.savingsStore.data.first())
        }, app.cacheDir, password.toCharArray(), object : BackupDestination {
            override fun read() = file.inputStream()
            override fun write() = file.outputStream()
        })
    }

    internal suspend fun verify(code: Int, policy: Policy? = if (extended) Policy(0) else null) {
        ledger.verify(code, false, home)
        assertEquals(snapshot.readText(), records())
        val raw = requireNotNull(app.homeStore.data.first()[Appearance.key])
        assertEquals(appearance, raw)
        assertEquals(appearance, Appearance.decode(raw).encode())
        assertEquals(listOf(rule), ReminderStore.observe(app.homeStore).first())
        assertFalse(app.reminderAlarms.enabled.value)
        assertEquals(policy, LockStore(app).policy())
    }
}
