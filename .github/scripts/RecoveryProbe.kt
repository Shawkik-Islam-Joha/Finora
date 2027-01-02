package com.shawkikjoha.finora

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.shawkikjoha.finora.ui.RestoreConfirmation
import org.junit.Rule
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.lock.*
import com.shawkikjoha.finora.ui.home.homeStore
import com.shawkikjoha.finora.ui.theme.Appearance
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.lingala.zip4j.ZipFile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

// Invoked only on clean CI installs. Each phase runs in a new process.
class RecoveryProbe {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication
    private val fixture = InstallProbe()
    private val source = File(app.filesDir, "source.zip")
    private val safety = File(app.filesDir, "safety.zip")
    private val password get() = "synthetic-source".toCharArray()
    private val localPin get() = "419265".toCharArray()
    private val localPolicy = Policy(60)
    private val account = Account("safe", "Safety", AccountType.CASH, LocalDate.of(2025, 1, 1), Bdt(7890))

    private fun localLock() {
        val lock = LockStore(app)
        assertEquals(localPolicy, lock.policy())
        assertFalse(lock.unlock("582619".toCharArray()))
        assertTrue(lock.unlock(localPin))
    }

    private suspend fun original() {
        localLock()
        assertEquals(account, app.accounts.observe().first().rows.single().account)
        assertEquals(Bdt(7890), app.ledger.snapshot().summary().total)
        assertTrue(app.transactions.observeAll().first().isEmpty())
        assertEquals(Appearance(), Appearance.decode(requireNotNull(app.homeStore.data.first()[Appearance.key])))
    }

    private suspend fun inspect() = stageRestore(app, password) { source.inputStream() }

    @Test fun interrupt() {
        runBlocking {
            assertTrue(app.accounts.observe().first().rows.isEmpty())
            assertTrue(LockStore(app).change(charArrayOf(), localPin, localPolicy))
            app.accounts.save(account)
            Appearance().save(app.homeStore)
            fixture.writeZip(safety, "synthetic-safety")
            val wrong = runCatching { stageRestore(app, "incorrect".toCharArray()) { source.inputStream() } }
            assertTrue(wrong.isFailure)
            val damaged = source.readBytes()
            assertTrue(runCatching {
                stageRestore(app, password) { damaged.copyOf(damaged.size / 2).inputStream() }
            }.isFailure)
            val full = IOException("Simulated ENOSPC")
            val error = runCatching {
                stageRestore(app, password, { if (it == Phase.HOME) throw full }) { source.inputStream() }
            }.exceptionOrNull()
            assertSame(full, error)
            inspect().discard()
            val ready = inspect()
            assertEquals(Bdt(138501), ready.summary.total)
            original()
            // The runner now force-stops this process with an unconfirmed preview.
        }
    }

    @Test fun verifyOriginal() = runBlocking {
        assertNull(app.index.read())
        assertTrue(app.databaseList().none { it.startsWith("restore-") })
        original()
    }

    @Test fun verifyReplacement() = runBlocking {
        localLock()
        fixture.verify(fixture.candidateCode, localPolicy)
        ZipFile(source, password).use { zip ->
            val transactions = zip.getInputStream(zip.getFileHeader("transactions.json")).bufferedReader().use {
                JSONObject(it.readText()).getJSONArray("transactions")
            }
            val csv = zip.getInputStream(zip.getFileHeader("transactions.csv")).use { readCsv(it) }
            assertEquals(5, transactions.length())
            assertEquals(5, csv.size)
            val byId = csv.associateBy { it.cells[0] }
            assertEquals(5, byId.size)
            repeat(transactions.length()) { i ->
                val row = transactions.getJSONObject(i)
                val cells = byId.getValue(row.getString("id")).cells
                assertEquals(row.getString("kind"), cells[2])
                assertEquals(Bdt(row.getLong("amountMinor")), Bdt.parseOrNull(cells[3]))
                assertEquals(row.getString("accountId"), cells[4])
            }
            assertEquals("চা, দুধ", byId.getValue("cost").cells[10])
            assertEquals("s", byId.getValue("move").cells[8])
            assertEquals("PRINCIPAL", csv.single { it.cells[11] == "true" }.cells[12])
        }
    }

    @Test fun recoverSafety() = runBlocking {
        val ready = stageRestore(app, "synthetic-safety".toCharArray()) { safety.inputStream() }
        assertEquals(Bdt(7890), ready.summary.total)
        ready.replace(app)
    }

    @Test fun verifySafety() = runBlocking { original() }
}

// Exercise the same preview and press handling as RestoreScreen, with an isolated ZIP.
class RecoveryConfirmationProbe {
    @get:Rule val ui = createComposeRule()

    @Test fun replace() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication
        val ready = runBlocking {
            stageRestore(app, "synthetic-source".toCharArray()) { File(app.filesDir, "source.zip").inputStream() }
        }
        assertEquals(5L, ready.meta.rows.getValue("transactions"))
        assertEquals(Bdt(113501), ready.summary.available)
        assertEquals(Bdt(138501), ready.summary.total)
        val current = InstrumentationRegistry.getArguments().getString("origin") == "current"
        val amount = if (current) "EUR 1,385.01" else "৳1,385.01"
        var confirmations = 0
        ui.setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                RestoreConfirmation(ready, safety = {}) { confirmations++ }
            }
        }
        ui.onNodeWithText("Total funds  $amount").assertDoesNotExist()
        ui.onNodeWithText("Show totals").performScrollTo().performClick()
        ui.onNodeWithText("Total funds  $amount").assertExists()
        val hold = ui.onNodeWithTag("restore-confirm").performScrollTo()
        ui.mainClock.autoAdvance = false
        try {
            hold.performTouchInput { down(center) }
            ui.mainClock.advanceTimeBy(500)
            hold.performTouchInput { up() }
            ui.mainClock.advanceTimeBy(1100)
            assertEquals(0, confirmations)
            assertNull(app.index.read())
            assertEquals(Bdt(7890), runBlocking { app.ledger.snapshot().summary().total })
            hold.performTouchInput { down(center) }
            ui.mainClock.advanceTimeBy(1100)
            hold.performTouchInput { up() }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.runOnIdle { assertEquals(1, confirmations) }
        runBlocking { ready.replace(app) }
    }
}
