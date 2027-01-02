package com.shawkikjoha.finora.reminders

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.shawkikjoha.finora.*
import com.shawkikjoha.finora.data.ReminderStore
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.home.homeStore
import java.time.ZonedDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val CHANNEL = "local-reminders"
private const val OPEN = "com.shawkikjoha.finora.OPEN_REMINDER"
private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

internal fun Intent.reminderToken() = data?.takeIf { action == OPEN && it.scheme == "finora-reminder" }
    ?.schemeSpecificPart?.takeIf { it.length == 36 }

internal fun openReminder(context: Context, token: String) = Intent(context, MainActivity::class.java)
    .setAction(OPEN).setData(Uri.fromParts("finora-reminder", token, null))

internal data class Schedule(val rules: List<Reminder>, val sources: List<ReminderSource>)

@OptIn(ExperimentalCoroutinesApi::class)
internal fun FinoraApplication.schedule() = ReminderStore.observe(homeStore).distinctUntilChanged().flatMapLatest { rules ->
    if (rules.none { it.link != null && !it.paused }) flowOf(Schedule(rules, emptyList()))
    else combine(deposits.observe(), debts.observe(), goals.observe()) { plans, loans, targets ->
        Schedule(rules, reminderSources(plans, loans, targets))
    }
}

internal class ReminderAlarms(private val app: FinoraApplication) {
    private val prefs = app.getSharedPreferences("local-delivery", Context.MODE_PRIVATE)
    private val manager = app.getSystemService(NotificationManager::class.java)!!
    private val alarms = app.getSystemService(AlarmManager::class.java)!!
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    val enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    val failed = MutableStateFlow(false)
    val channelBlocked get() = manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
    val permitted get() = Build.VERSION.SDK_INT < 33 ||
        app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val available get() = permitted && manager.areNotificationsEnabled() && !channelBlocked

    init {
        scope.launch {
            combine(app.active, enabled) { generation, on -> generation to on }.collectLatest { (_, on) ->
                if (on) app.schedule().distinctUntilChanged().retryWhen { _, _ ->
                    failed.value = true
                    delay(60_000)
                    true
                }.collect { refresh() }
            }
        }
    }

    fun enable(value: Boolean) {
        if (value && !available) return
        prefs.edit().putBoolean("enabled", value).apply()
        enabled.value = value
        request()
    }

    fun request(action: String? = null, token: String? = null, finish: () -> Unit = {}) {
        scope.launch {
            try {
                val reset = action in listOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_BOOT_COMPLETED)
                val command = when {
                    reset -> Command.RESET_CLOCK
                    action == Command.SNOOZE.name -> Command.SNOOZE
                    action == Command.DISMISS.name -> Command.DISMISS
                    else -> Command.REFRESH
                }
                refresh(command, token)
            } finally { finish() }
        }
    }

    private fun broadcast(action: String, token: String) =
        Intent(app, ReminderReceiver::class.java).setAction(action)
            .setData(Uri.fromParts("finora-alarm", token.ifEmpty { "tick" }, null))

    private fun intent(action: String, token: String = "") =
        PendingIntent.getBroadcast(app, 0, broadcast(action, token), FLAGS)

    private fun arm(time: Long?) {
        if (time == null) {
            val tick = PendingIntent.getBroadcast(app, 0, broadcast("tick", ""),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE) ?: return
            alarms.cancel(tick)
            tick.cancel()
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent("tick"))
        }
    }

    private fun journal() = prefs.all.filterKeys { it.startsWith("rule:") }.mapKeys { it.key.removePrefix("rule:") }
        .mapValues { Delivery.read(it.value as String)!! }

    private val dataset get() = app.active.value?.id ?: "original"

    suspend fun target(token: String): Reminder? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val generation = dataset
            if (!enabled.value || !available || prefs.getString("dataset", null) != generation) return@withLock null
            val entry = journal().entries.find { it.value.token == token && token.isNotEmpty() } ?: return@withLock null
            val data = app.schedule().first()
            if (generation != dataset || !enabled.value || !available) return@withLock null
            data.rules.find { rule -> rule.id == entry.key && !rule.paused && rule.revision() == entry.value.revision &&
                (rule.link == null || data.sources.any { it.link == rule.link && entry.value.last?.let(it.dates::contains) == true }) }
        }
    }

    internal suspend fun refresh(command: Command = Command.REFRESH, token: String? = null,
                                 clock: () -> ZonedDateTime = { ZonedDateTime.now() }) = mutex.withLock {
        try {
            val generation = dataset
            val old = journal()
            val same = prefs.getString("dataset", null) == generation
            val data = if (enabled.value && available) app.schedule().first() else Schedule(emptyList(), emptyList())
            if (generation != dataset) return@withLock
            val now = clock()
            val changes = prefs.edit().putString("dataset", generation)
            val pending = mutableMapOf<String, Delivery>()
            for (rule in data.rules) {
                val prior = old[rule.id].takeIf { same }
                val op = if (command == Command.RESET_CLOCK || token != null && token == prior?.token && token.isNotEmpty())
                    command else Command.REFRESH
                val next = rule.plan(prior, data.sources, now, op)
                pending[rule.id] = next
                changes.putString("rule:" + rule.id, next.encode())
            }
            for ((id, delivery) in old) {
                if (id !in pending) changes.remove("rule:$id")
                if (delivery.token.isNotEmpty() && pending[id]?.token != delivery.token) manager.cancel(id, 1)
            }
            // Persist outstanding tokens with the schedule so an interrupted post can resume.
            val retry = prefs.getStringSet("unposted", emptySet()).orEmpty()
            val outstanding = pending.filter { (id, item) ->
                item.token.isNotEmpty() && (item.token != old[id]?.token || item.token in retry)
            }.mapValues { it.value.token }
            val remaining = outstanding.values.toMutableSet()
            check(changes.putStringSet("unposted", remaining.toSet()).commit())
            arm(pending.values.mapNotNull { it.wake }.minOrNull())
            for ((id, nextToken) in outstanding) {
                if (!enabled.value || !available || generation != dataset) break
                val visible = nextToken in retry && manager.activeNotifications.any {
                    it.tag == id && it.id == 1 && it.notification.contentIntent == contentIntent(nextToken)
                }
                if (!visible) post(id, nextToken)
                remaining.remove(nextToken)
                check(prefs.edit().putStringSet("unposted", remaining.toSet()).commit())
            }
            failed.value = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed.value = true
            if (enabled.value) runCatching { arm(System.currentTimeMillis() + 60_000L) }
        }
        Unit
    }

    private fun contentIntent(token: String) = PendingIntent.getActivity(app, 0, openReminder(app, token), FLAGS)

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(id: String, token: String) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val dismiss = intent(Command.DISMISS.name, token)
        val notification = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_account_calendar)
            .setContentTitle("Finora reminder")
            .setContentText("Open Finora to review your reminder.")
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentIntent(token))
            .setDeleteIntent(dismiss)
            .addAction(Notification.Action.Builder(null, "Snooze 15 min", intent(Command.SNOOZE.name, token)).build())
            .addAction(Notification.Action.Builder(null, "Dismiss", dismiss).build())
            .build()
        manager.notify(id, 1, notification)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        (context.applicationContext as FinoraApplication).reminderAlarms.request(intent.action,
            intent.data?.schemeSpecificPart) { result.finish() }
    }
}
