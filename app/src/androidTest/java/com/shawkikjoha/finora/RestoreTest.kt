package com.shawkikjoha.finora

import androidx.datastore.preferences.core.edit
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.ui.accounts.savingsStore
import com.shawkikjoha.finora.ui.home.homeStore
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

// The CI upgrade script supplies the real v0.5 fixture and runs the original oracle after a force-stop.
class RestoreTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication
    private val fixture = File(app.filesDir, "synthetic.zip")
    private val secret = "test-only-finora"
    private fun rows(db: FinoraDatabase) = portableTables.associateWith { name ->
        db.openHelper.readableDatabase.query("SELECT * FROM $name ORDER BY rowid").use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(List(cursor.columnCount) { if (cursor.isNull(it)) null else cursor.getString(it) })
            }.groupingBy { it }.eachCount()
        }
    }

    @Test fun overExisting() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("baseline") == "5")
        val before = rows(app.database)
        val stores = mapOf("dashboard" to app.homeStore.data.first(), "savings" to app.savingsStore.data.first())
        check(fixture.createNewFile())
        createBackup(app.database, { stores }, app.cacheDir, secret.toCharArray(), object : BackupDestination {
            override fun read() = fixture.inputStream()
            override fun write() = fixture.outputStream()
        })
        val preview = stageRestore(app, secret.toCharArray()) { fixture.inputStream() }
        app.savingsStore.edit { it.clear() }
        app.homeStore.edit { it.clear() }
        app.database.openHelper.writableDatabase.execSQL("UPDATE accounts SET name='Changed' WHERE id='cash'")
        preview.replace(app)
        assertEquals(before, rows(app.database))
        assertEquals(stores["dashboard"], app.homeStore.data.first())
        assertEquals(stores["savings"], app.savingsStore.data.first())
    }

    @Test fun abandonPreview() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("baseline") == "5")
        val ready = stageRestore(app, secret.toCharArray()) { fixture.inputStream() }
        assertEquals(138501L, ready.summary.total.poisha)
        assertNull(app.index.read())
        // The runner force-stops this process without confirming or disposing the preview.
    }

    @Test fun cleanInstall() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("baseline") == "5")
        check(app.index.read() == null && app.accounts.observe().first().rows.isEmpty())
        check(app.databaseList().none { it.startsWith("restore-") })
        val preview = stageRestore(app, secret.toCharArray()) { fixture.inputStream() }
        preview.replace(app)
        assertEquals(138501L, app.ledger.snapshot().summary().total.poisha)
    }
}
