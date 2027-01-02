package com.shawkikjoha.finora.backup

import android.app.*
import android.app.job.*
import android.content.*
import android.net.Uri
import android.provider.DocumentsContract
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.ui.accounts.savingsStore
import com.shawkikjoha.finora.ui.home.homeStore
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

internal val backupGate = Mutex()
private const val JOB = 8310
private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

internal class ScheduledBackups(private val app: FinoraApplication) {
    val prefs = app.getSharedPreferences("automatic-backup", Context.MODE_PRIVATE)
    private val resolver = app.contentResolver
    private val scheduler = app.getSystemService(JobScheduler::class.java)!!
    private val notices = app.getSystemService(NotificationManager::class.java)!!
    val folder get() = prefs.getString("folder", null)?.let(Uri::parse)
    val interval get() = Interval.valueOf(prefs.getString("period", null) ?: Interval.WEEKLY.name)
    val due get() = prefs.getLong("due", 0)
    val last get() = prefs.getLong("last", 0)
    val failures get() = prefs.getInt("failures", 0)

    // A single persisted job polls the calendar deadline. Android can defer it in Doze.
    fun repairSchedule() {
        if (folder != null) runCatching { schedule() }.onFailure {
            prefs.edit().putInt("failures", failures + 1).apply()
        }
    }

    private fun schedule() {
        if (scheduler.getPendingJob(JOB) != null) return
        val info = JobInfo.Builder(JOB, ComponentName(app, BackupJob::class.java))
            .setPersisted(true).setPeriodic(6 * 3600_000L).build()
        check(scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS)
    }

    private fun release(uri: Uri) {
        runCatching { resolver.releasePersistableUriPermission(uri, ACCESS) }
    }

    suspend fun configure(tree: Uri, period: Interval, password: CharArray?) = backupGate.withLock {
        val old = folder
        val previous = prefs.getString("alias", null)
        require(password != null || old != null)
        val alias = if (password != null) "finora.auto." + UUID.randomUUID() else checkNotNull(previous)
        try {
            resolver.takePersistableUriPermission(tree, ACCESS)
            val wrapped = password?.let { BackupKey(alias).wrap(it) } ?: checkNotNull(prefs.getString("secret", null))
            schedule()
            val edit = prefs.edit().putString("folder", tree.toString()).putString("period", period.name)
                .putString("alias", alias).putString("secret", wrapped).putBoolean("offered", true)
                .putLong("due", 0).putInt("failures", 0)
            if (old != tree || password != null) edit.remove("signature").remove("last")
            check(edit.commit())
        } catch (e: Exception) {
            if (alias != previous) runCatching { BackupKey(alias).remove() }
            if (old != tree) release(tree)
            throw e
        }
        if (old != null && old != tree) release(old)
        if (previous != null && previous != alias) runCatching { BackupKey(previous).remove() }
        writeSnapshot(tree, true)
    }

    suspend fun disable() = backupGate.withLock {
        val old = folder
        val alias = prefs.getString("alias", null)
        check(prefs.edit().remove("folder").remove("alias").remove("secret").remove("signature")
            .remove("due").remove("last").remove("failures").commit())
        scheduler.cancel(JOB)
        notices.cancel(JOB)
        old?.let(::release)
        if (alias != null) BackupKey(alias).remove()
    }

    private fun rotation(tree: Uri, job: Job): Rotation {
        val key = "copies:$tree"
        return Rotation(
            load = {
                val list = JSONArray(prefs.getString(key, null) ?: "[]")
                List(list.length()) { i ->
                    val item = list.getJSONObject(i)
                    CopyRecord(item.getString("uri"), item.getString("name"),
                        Fingerprint(item.getLong("bytes"), item.getString("sha")))
                }
            },
            save = { records ->
                val list = JSONArray()
                records.forEach { list.put(JSONObject().put("uri", it.uri).put("name", it.name)
                    .put("bytes", it.digest.bytes).put("sha", it.digest.sha256)) }
                check(prefs.edit().putString(key, list.toString()).commit())
            },
            valid = { record ->
                val uri = Uri.parse(record.uri)
                // An interrupted or offline provider must not look like an empty folder.
                check(uri.authority == tree.authority &&
                    DocumentsContract.getTreeDocumentId(uri) == DocumentsContract.getTreeDocumentId(tree))
                val name = checkNotNull(resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null, null, null)).use {
                    check(!it.extras.getBoolean(DocumentsContract.EXTRA_LOADING))
                    check(!it.extras.containsKey(DocumentsContract.EXTRA_ERROR))
                    if (it.moveToFirst()) it.getString(0) else null
                }
                name == record.name && NewDocument(resolver, uri).read().use {
                    it.measure(job, 64L * 1024 * 1024) == record.digest
                }
            },
            retire = { record ->
                job.ensureActive()
                check(DocumentsContract.deleteDocument(resolver, Uri.parse(record.uri)))
            },
        )
    }

    suspend fun runDue(force: Boolean = false) = backupGate.withLock {
        val tree = folder ?: return@withLock
        if (!force && due > System.currentTimeMillis()) return@withLock
        writeSnapshot(tree, force)
    }

    private suspend fun writeSnapshot(tree: Uri, force: Boolean) {
        try {
            val secret = BackupKey(checkNotNull(prefs.getString("alias", null)))
                .unwrap(checkNotNull(prefs.getString("secret", null)))
            try {
                buildBackup(app.database, {
                    mapOf("dashboard" to app.homeStore.data.first(), "savings" to app.savingsStore.data.first())
                }, app.cacheDir, secret) { file, signature, job ->
                    val rotation = rotation(tree, job)
                    val copies = rotation.recover()
                    val edit = prefs.edit()
                    if (needsPublication(force, copies.lastOrNull(), prefs.getString("latest", null),
                            signature, prefs.getString("signature", null))) {
                        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                        val name = "Finora-auto-" + System.currentTimeMillis() + "-" + UUID.randomUUID() + ".zip"
                        val hash = file.inputStream().use { it.measure(job, file.length()) }
                        val uri = checkNotNull(DocumentsContract.createDocument(resolver, parent, "application/zip", name))
                        rotation.stage(copies, CopyRecord(uri.toString(), name, hash)) {
                            file.inputStream().use { NewDocument(resolver, uri).copyVerified(it, file.length(), job) }
                        }
                        edit.putString("signature", signature).putString("latest", uri.toString())
                            .putLong("last", System.currentTimeMillis())
                    }
                    check(edit.putLong("due", interval.after(ZonedDateTime.now())).putInt("failures", 0).commit())
                }
            } finally { secret.fill(Char.MIN_VALUE) }
            notices.cancel(JOB)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val count = failures + 1
            prefs.edit().putInt("failures", count).apply()
            if (count >= 2) runCatching { notifyFailure() }
            throw e
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun notifyFailure() {
        if (!notices.areNotificationsEnabled()) return
        val channel = "backup-status"
        notices.createNotificationChannel(NotificationChannel(channel, "Backup status", NotificationManager.IMPORTANCE_DEFAULT))
        notices.notify(JOB, Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_backup)
            .setVisibility(Notification.VISIBILITY_SECRET).setOnlyAlertOnce(true)
            .setContentTitle("Automatic backup needs attention")
            .setContentText("Open Finora → Settings → Backup to retry.").build())
    }
}

class BackupJob : JobService() {
    private var running: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        running = CoroutineScope(Dispatchers.Main).launch {
            val retry = try {
                withContext(Dispatchers.IO) { (application as FinoraApplication).automatic.runDue() }
                false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { true }
            jobFinished(params, retry)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }
}
