package com.shawkikjoha.finora.backup

import android.content.Context
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.domain.LedgerSummary
import com.shawkikjoha.finora.ui.theme.Appearance
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

internal enum class Phase { DATABASE, HOME, SAVINGS, REOPEN, SWITCH }

internal class Preview(val data: Generation, val meta: Metadata, val summary: LedgerSummary,
    val appearance: Appearance) {
    private var consumed = false

    @Synchronized
    fun activate(index: GenerationIndex, checkpoint: (Phase) -> Unit = {}) {
        check(!consumed)
        index.commit(data.id) { checkpoint(Phase.SWITCH) }
        consumed = true
    }

    suspend fun replace(app: FinoraApplication) = withContext(NonCancellable + Dispatchers.IO) {
        backupGate.withLock {
            preferenceGate.withLock {
                activate(app.index)
                app.active.value = data
            }
        }
    }

    @Synchronized
    private fun claim(): Boolean {
        if (consumed) return false
        consumed = true
        return true
    }

    suspend fun discard() {
        if (claim()) withContext(NonCancellable + Dispatchers.IO) { data.discard() }
    }
}

internal suspend fun stageRestore(
    context: Context, secret: CharArray, checkpoint: (Phase) -> Unit = {}, open: () -> InputStream,
): Preview = withContext(Dispatchers.IO) {
    val job = currentCoroutineContext().job
    val archive = File.createTempFile("restore-", ".zip", context.cacheDir)
    var staged: Generation? = null
    try {
        archive.outputStream().use { out -> open().use { it.measure(job, 64L * 1024 * 1024, out) } }
        val preview = readArchive(archive, secret, job) { zip, meta ->
            val settings = zip.json("settings.json") { it.readSettings(meta) }
            val first = Generation(context)
            staged = first
            first.database.loadRows(zip, meta, job)
            checkpoint(Phase.DATABASE)
            first.home.updateData { settings.getValue("dashboard") }
            checkpoint(Phase.HOME)
            first.savings.updateData { settings.getValue("savings") }
            checkpoint(Phase.SAVINGS)
            first.close()
            val reopened = Generation(context, first.id)
            staged = reopened
            require(reopened.home.data.first() == settings.getValue("dashboard"))
            require(reopened.savings.data.first() == settings.getValue("savings"))
            val summary = reopened.database.validateRestore()
            checkpoint(Phase.REOPEN)
            val appearance = settings.getValue("dashboard")[Appearance.key]?.let(Appearance::decode) ?: Appearance()
            Preview(reopened, meta, summary, appearance)
        }
        job.ensureActive()
        staged = null
        preview
    } finally {
        archive.delete()
        withContext(NonCancellable) { staged?.discard() }
    }
}
