package com.shawkikjoha.finora.backup

import android.content.Context
import android.system.Os
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*

private val restoreId = Regex("restore-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

// An absent pointer selects the original install. Never treat an unreadable pointer as an empty install.
internal class GenerationIndex(private val directory: File) {
    private val current = File(directory, "active-data")
    fun read(): String? = if (!current.exists()) null else current.readText().also { require(restoreId.matches(it)) }

    @Synchronized
    fun commit(id: String, beforeRename: () -> Unit = {}) {
        require(restoreId.matches(id))
        val pending = File(directory, "pending-data")
        pending.outputStream().use {
            it.write(id.toByteArray())
            it.fd.sync()
        }
        beforeRename()
        // Single commit point on the same private filesystem. A process restart sees either complete set.
        Os.rename(pending.path, current.path)
    }
}

internal class Generation(private val context: Context, val id: String = "restore-" + UUID.randomUUID()) {
    init { require(restoreId.matches(id)) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val databaseName = "$id.db"
    private fun file(store: String) = context.preferencesDataStoreFile("$id-$store")
    val database = FinoraDatabase.open(context, databaseName)
    val repositories by lazy { com.shawkikjoha.finora.Repositories(database, home, savings) }
    val home = PreferenceDataStoreFactory.create(scope = scope) { file("dashboard") }
    val savings = PreferenceDataStoreFactory.create(scope = scope) { file("savings") }

    suspend fun close() {
        scope.coroutineContext.job.cancelAndJoin()
        database.close()
    }

    suspend fun discard() {
        close()
        context.deleteDatabase(databaseName)
        file("dashboard").delete()
        file("savings").delete()
    }
}

// Only called at process startup, before any preview can exist. Never remove unrelated files.
internal fun clearAbandoned(context: Context, active: String?) {
    clearTransferCache(context.cacheDir)
    if (active != null && context.getDatabasePath("$active.db").isFile) {
        // The original install uses unsuffixed names. Retire it only on the next cold
        // start after a confirmed switch, when no process-local handles are using it.
        context.deleteDatabase("finora.db")
        for (store in listOf("dashboard", "savings")) context.preferencesDataStoreFile(store).delete()
    }
    for (name in context.databaseList()) {
        val id = name.removeSuffix(".db")
        if (name == "$id.db" && restoreId.matches(id) && id != active) {
            context.deleteDatabase(name)
            for (store in listOf("dashboard", "savings")) context.preferencesDataStoreFile("$id-$store").delete()
        }
    }
}

internal fun clearTransferCache(cache: File) {
    // Process death can skip the ZIP writers’ finally blocks. Only retire files
    // with the internal createTempFile names, before any new work can start.
    val scratch = Regex("""(?:(?:finora|restore)-[0-9]+[.]zip|export-[0-9]+[.]tmp)""")
    cache.listFiles()?.forEach { file ->
        if (scratch.matches(file.name) && file.isFile) file.delete()
    }
}
