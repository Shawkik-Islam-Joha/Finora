@file:Suppress("DEPRECATION")

package com.shawkikjoha.finora.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.BuildConfig
import com.shawkikjoha.finora.updates.*
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@Composable
internal fun includePrereleases(): Boolean {
    val store = LocalContext.current.applicationContext.updateStore
    return remember(store) {
        store.data.map { it[prereleases] ?: false }.catch {
            if (it !is java.io.IOException) throw it
            emit(false)
        }
    }.collectAsStateWithLifecycle(false).value
}

@Composable
private fun UpdateToggle(label: String, detail: String, value: Boolean, tag: String,
    enabled: Boolean, change: (Boolean) -> Unit) {
    ListItem(headlineContent = { Text(label) }, supportingContent = { Text(detail) },
        trailingContent = { Switch(checked = value, enabled = enabled, onCheckedChange = null) },
        modifier = Modifier.testTag(tag).toggleable(value, enabled, Role.Switch, onValueChange = change))
}

@Composable
internal fun UpdatePreferences(close: () -> Unit, checkNow: Boolean = false) {
    val context = LocalContext.current
    val model = viewModel<UpdateModel>()
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val release by model.release.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    val ready by model.ready.collectAsStateWithLifecycle()
    var requested by rememberSaveable { mutableStateOf(false) }
    var explain by rememberSaveable { mutableStateOf(false) }
    val done = { model.reset(); close() }
    LaunchedEffect(checkNow) {
        if (checkNow && !requested) {
            requested = true
            model.check()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.message.value = if (context.packageManager.canRequestPackageInstalls())
            "Access granted. Tap Install to continue." else "Installation access denied. You can retry or cancel."
    }
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.discard()
        model.message.value = if (it.resultCode == android.app.Activity.RESULT_OK) "Installation complete."
            else "Installation cancelled or blocked. You can download again."
    }
    fun open(action: () -> Unit) {
        try { action() } catch (_: RuntimeException) {
            model.message.value = "Android could not open this action. Visit $HISTORY"
        }
    }
    FeaturePage(done) {
        Column {
            PageTitle("App updates", done, "updates-close")
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Installed · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                val p = prefs
                if (p != null) {
                    Text("Last successful check · " + (p[checked]?.let {
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
                    } ?: "Never"), style = MaterialTheme.typography.bodySmall)
                }
                if (busy) {
                    val percent = progress
                    if (percent == null) {
                        Text("Checking GitHub…")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        Text(if (percent == 100) "Verifying APK…" else "Downloading · $percent%")
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedButton(model::cancel) { Text("Cancel") }
                } else {
                    OutlinedButton(model::check, Modifier.fillMaxWidth().testTag("check-now")) {
                        Text("Check for updates")
                    }
                }
                if (message.isNotBlank()) Text(message)
                val item = release
                if (item != null && p != null) {
                    val name = item.version.name
                    Text("Finora $name", style = MaterialTheme.typography.titleLarge)
                    Text((if (item.preview) "Prerelease" else "Stable") + " · " + item.date)
                    val asset = item.asset
                    val file = ready
                    if (asset == null) {
                        Text("A verified download is unavailable for this release. Check GitHub for details.")
                    } else if (!busy && file == null) {
                        Text("Download size · %.2f MiB".format(asset.bytes / 1048576.0))
                        Button(model::downloadApk, Modifier.fillMaxWidth()) { Text("Download APK") }
                    } else if (!busy && file != null) {
                        Text("Verified Finora APK. Android will ask you to confirm installation.")
                        Button({
                            open {
                                if (!file.exists()) {
                                    model.discard()
                                    model.message.value = "Temporary file removed. Download again."
                                } else if (!context.packageManager.canRequestPackageInstalls()) {
                                    explain = true
                                } else {
                                    val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file)
                                    installer.launch(Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        .putExtra(Intent.EXTRA_RETURN_RESULT, true))
                                }
                            }
                        }, Modifier.fillMaxWidth()) { Text("Install") }
                        TextButton(model::cancel) { Text("Discard download") }
                    }
                    if (!busy) {
                        TextButton({
                            model.save {
                                it.remove(later)
                                if (it[skipped] == name) it.remove(skipped) else it[skipped] = name
                            }
                        }) { Text(if (p[skipped] == name) "Undo skip" else "Skip this version") }
                        TextButton({
                            model.save {
                                if (it[skipped] == name) it.remove(skipped)
                                it[later] = System.currentTimeMillis() + 86400000L
                            }
                        }, enabled = p[notices] != false) { Text("Remind me tomorrow") }
                        if ((p[later] ?: 0L) > System.currentTimeMillis())
                            Text("Reminder scheduled for tomorrow if Android allows notifications.")
                    }
                    Text(item.notes.ifBlank { "No release notes provided." })
                }
                TextButton({ open { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HISTORY))) } }) {
                    Text("View releases on GitHub")
                }
                HorizontalDivider()
                if (p != null) {
                    val auto = p.automaticChecks
                    UpdateToggle("Automatic checks", "Check GitHub in the background. Downloads always need approval.",
                        auto, "auto-checks", !busy) { v -> model.save { it[automatic] = v } }
                    var menu by remember { mutableStateOf(false) }
                    val intervals = mapOf(1 to "Daily", 7 to "Weekly", 30 to "Every 30 days")
                    Box {
                        OutlinedButton({ menu = true }, enabled = !busy) {
                            Text("Frequency · " + intervals[p.checkIntervalDays])
                        }
                        DropdownMenu(menu, { menu = false }) {
                            intervals.forEach { (number, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    menu = false
                                    model.save { it[days] = number }
                                })
                            }
                        }
                    }
                    UpdateToggle("Wi-Fi-only downloads", "Checks may use mobile data.",
                        p[wifiOnly] != false, "wifi-only", !busy) { v -> model.save { it[wifiOnly] = v } }
                    UpdateToggle("Include prereleases", "Preview builds may contain bugs.",
                        p[prereleases] == true, "include-prereleases", !busy) { v ->
                        model.reset()
                        model.save { it[prereleases] = v }
                    }
                    UpdateToggle("Update notifications", "Alert after automatic checks when Android allows notifications.",
                        p[notices] != false, "update-notices", !busy) { v -> model.save { it[notices] = v; if (!v) it.remove(later) } }
                    if (p[notices] != false) {
                        TextButton({ open {
                            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                        } }) { Text("Android notification settings") }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        if (explain) AlertDialog(onDismissRequest = { explain = false },
            title = { Text("Allow installation from Finora?") },
            text = { Text("Android requires permission for this source. Enable Allow from this source for Finora, then return and tap Install. You can revoke access afterward.") },
            confirmButton = { TextButton({
                explain = false
                open { permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.packageName))) }
            }) { Text("Open settings") } },
            dismissButton = { TextButton({ explain = false }) { Text("Cancel") } })
    }
}
