package com.shawkikjoha.finora.ui

import com.shawkikjoha.finora.ui.theme.displayFormats
import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.domain.Reminder
import com.shawkikjoha.finora.domain.ReminderKind
import com.shawkikjoha.finora.reminders.*
import com.shawkikjoha.finora.ui.accounts.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun NotificationControl(alarms: ReminderAlarms, asSetting: Boolean = false) {
    val context = LocalContext.current
    val enabled by alarms.enabled.collectAsStateWithLifecycle()
    val failed by alarms.failed.collectAsStateWithLifecycle()
    var available by remember { mutableStateOf(alarms.available) }
    var show by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        available = alarms.available
        denied = !granted
        if (granted && available) {
            alarms.enable(true)
            show = false
        }
    }
    LifecycleResumeEffect(Unit) {
        available = alarms.available
        onPauseOrDispose { }
    }
    val status = when {
        !available && (enabled || denied || alarms.channelBlocked) -> "Blocked"
        enabled && failed -> "Retrying"
        enabled -> "On"
        else -> "Off"
    }
    if (asSetting) SettingsRow(com.shawkikjoha.finora.R.drawable.ic_account_calendar, "Notifications",
        "Reminder alerts · $status", "notification-control") { show = true }
    else OutlinedButton({ show = true }, Modifier.fillMaxWidth().testTag("notification-control")) {
        Text("Notifications · $status")
    }
    if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text("Reminder notifications") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Get private alerts on this device, even offline. Notifications hide record details. Reminders never move money.")
                Text("Expand an alert for Snooze 15 min or Dismiss. You can also snooze a payment after opening its alert.")
                Text("Delivery is approximate. Battery restrictions and idle mode may delay alerts. After a force stop, open Finora to resume.")
                if (!available) {
                    Text(if (alarms.channelBlocked) "The Reminders channel is disabled in Android settings."
                        else "Allow notifications in Android to receive alerts. Your saved rules still work without alerts.")
                    TextButton({
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        if (alarms.channelBlocked) intent.setAction(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
                        unavailable = runCatching { context.startActivity(intent) }.isFailure
                    }) { Text("Android settings") }
                    if (unavailable) Text("Open Settings → Apps → Finora → Notifications.")
                }
                if (failed && enabled) Text("Scheduling failed. Finora will retry automatically.")
            }
        }, confirmButton = {
            TextButton({
                when {
                    enabled -> { alarms.enable(false); show = false }
                    Build.VERSION.SDK_INT >= 33 && !alarms.permitted ->
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else -> { alarms.enable(true); show = false }
                }
            }, enabled = enabled || available || Build.VERSION.SDK_INT >= 33 && !alarms.permitted) {
                Text(if (enabled) "Turn off" else "Turn on")
            }
        }, dismissButton = { TextButton({ show = false }) { Text("Cancel") } })
}

// This composable is mounted only inside LockGate. Resolve the opaque token against the active data.
@Composable
internal fun ReminderDestination(app: FinoraApplication, token: String, close: () -> Unit) {
    var loading by remember { mutableStateOf(true) }
    var target by remember { mutableStateOf<Reminder?>(null) }
    LaunchedEffect(token) {
        try {
            target = app.reminderAlarms.target(token)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            target = null
        }
        loading = false
    }
    val rule = target
    val link = rule?.link
    when (link?.kind) {
        ReminderKind.DEBT -> DebtScreen(app.debts, app.transactions, link.id, close)
        ReminderKind.GOAL -> GoalScreen(app.goals, app.wealth, app.transactions, link.id, close)
        ReminderKind.DPS, ReminderKind.MATURITY -> DepositScreen(app.deposits, app.transactions, link.id, close)
        else -> AlertDialog(onDismissRequest = close, title = { Text("Finora reminder") },
            text = {
                if (loading) CircularProgressIndicator()
                else Text(if (rule == null) "This reminder is no longer available."
                    else "${rule.title}\n${rule.cadence.label} · ${rule.time.format(displayFormats.time)}", Modifier.testTag("reminder-detail"))
            }, confirmButton = { TextButton(close) { Text("Close reminder") } },
            dismissButton = {
                if (rule != null) TextButton({
                    app.reminderAlarms.request(Command.SNOOZE.name, token)
                    close()
                }, Modifier.testTag("reminder-snooze")) { Text("Snooze 15 min") }
            })
    }
}
