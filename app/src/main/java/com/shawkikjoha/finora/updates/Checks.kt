package com.shawkikjoha.finora.updates

import android.app.*
import android.app.job.*
import android.content.*
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.shawkikjoha.finora.MainActivity
import com.shawkikjoha.finora.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.IOException

internal val Context.updateStore by preferencesDataStore(name = "updates")
internal val prereleases = booleanPreferencesKey("include-prereleases")
internal val automatic = booleanPreferencesKey("automatic")
internal val wifiOnly = booleanPreferencesKey("wifi-only")
internal val notices = booleanPreferencesKey("notifications")
internal val days = intPreferencesKey("interval-days")
internal val checked = longPreferencesKey("last-check")
internal val skipped = stringPreferencesKey("skip")
internal val later = longPreferencesKey("later")
private const val JOB = 8311
private const val REMINDER = 8312
internal const val CHANNEL = "finora_updates"

internal val Preferences.automaticChecks get() = this[automatic] ?: true
internal val Preferences.checkIntervalDays get() = this[days] ?: 7

// Read the device's saved choice before scheduling. Never fetch releases on the startup path.
internal fun Application.restoreUpdateSchedule() {
    CoroutineScope(Dispatchers.Main).launch {
        try {
            val prefs = updateStore.data.first()
            getSystemService(JobScheduler::class.java)?.scheduleChecks(this@restoreUpdateSchedule, prefs)
        } catch (_: IOException) {
            // Never substitute defaults for unreadable preferences. Retry next launch.
        } catch (_: IllegalStateException) {
            // Android may temporarily reject scheduling.
        }
    }
}

internal fun Context.scheduleUpdates(p: Preferences): Boolean {
    val scheduler = requireNotNull(getSystemService(JobScheduler::class.java))
    val delay = (p[later] ?: 0L) - System.currentTimeMillis()
    if (delay > 0 && p[notices] != false) {
        val reminder = JobInfo.Builder(REMINDER, ComponentName(this, UpdateJob::class.java))
            .setPersisted(true).setMinimumLatency(delay).build()
        if (scheduler.schedule(reminder) != JobScheduler.RESULT_SUCCESS) return false
    } else scheduler.cancel(REMINDER)
    return scheduler.scheduleChecks(this, p)
}

private fun JobScheduler.scheduleChecks(context: Context, p: Preferences): Boolean {
    if (!p.automaticChecks) {
        cancel(JOB)
        return true
    }
    val period = p.checkIntervalDays.coerceIn(1, 30) * 86400000L
    if (getPendingJob(JOB)?.intervalMillis == period) return true
    val job = JobInfo.Builder(JOB, ComponentName(context, UpdateJob::class.java))
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        .setPersisted(true).setPeriodic(period).build()
    return schedule(job) == JobScheduler.RESULT_SUCCESS
}

internal fun Context.clearUpdateNotice() = getSystemService(NotificationManager::class.java)?.cancel(JOB)

internal suspend fun Context.checkUpdates(p: Preferences): Release? {
    val result = fetchRelease(p[prereleases] == true)
    currentCoroutineContext().ensureActive()
    updateStore.edit { it[checked] = System.currentTimeMillis() }
    return result
}

class UpdateJob : JobService() {
    private val tasks = mutableMapOf<Int, Job>()
    override fun onStartJob(params: JobParameters): Boolean {
        tasks[params.jobId] = CoroutineScope(Dispatchers.Main).launch {
            var retry = false
            try {
                val prefs = updateStore.data.first()
                if (params.jobId == REMINDER) {
                    // A user-requested reminder never initiates a network call.
                    if (prefs[notices] != false && prefs[later] != null) {
                        notifyUpdate("Review Finora updates")
                        updateStore.edit { it.remove(later) }
                    }
                } else if (prefs.automaticChecks) {
                    val release = checkUpdates(prefs)
                    val now = updateStore.data.first()
                    if (release?.asset != null && now.automaticChecks && now[notices] != false &&
                        (!release.preview || now[prereleases] == true) && now[skipped] != release.version.name &&
                        (now[later] ?: 0L) <= System.currentTimeMillis()) notifyUpdate("Finora ${release.version.name} available")
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                retry = failure is IOException && failure !is UpdateError
            }
            tasks.remove(params.jobId)
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        tasks.remove(params.jobId)?.cancel()
        return true
    }

    private fun notifyUpdate(title: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(this, JOB, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(JOB, Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_restore)
            .setContentTitle(title)
            .setContentText("Open More → About → Check for updates.").setContentIntent(open)
            .setAutoCancel(true).build())
    }
}
