package com.shawkikjoha.finora.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.backup.Interval
import com.shawkikjoha.finora.lock.LocalLock
import com.shawkikjoha.finora.ui.accounts.FormChoice
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

@Composable
internal fun BackupOffer() {
    val app = LocalContext.current.applicationContext as FinoraApplication
    val prefs = app.automatic.prefs
    var show by rememberSaveable { mutableStateOf(!prefs.getBoolean("offered", false)) }
    var setup by rememberSaveable { mutableStateOf(false) }
    if (show) {
        LaunchedEffect(Unit) { prefs.edit().putBoolean("offered", true).apply() }
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Keep two encrypted backups", style = MaterialTheme.typography.titleMedium)
                Text("Choose a folder and schedule now or later in Settings → Backup.")
                Row {
                    TextButton({ show = false; setup = true }) { Text("Set up") }
                    TextButton({ show = false }) { Text("Skip") }
                }
            }
        }
    }
    if (setup) AutomaticScreen(app) { setup = false }
}

@Composable
internal fun AutomaticScreen(app: FinoraApplication, close: () -> Unit) {
    val auto = app.automatic
    val lock = LocalLock.current
    val scope = rememberCoroutineScope()
    var tree by rememberSaveable { mutableStateOf(auto.folder) }
    var period by rememberSaveable { mutableStateOf(auto.interval) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) tree = uri
        message = if (uri == null) "Folder selection cancelled." else null
    }
    fun runTask(success: String, task: suspend () -> Unit) {
        if (busy || lock?.permitOperation() == false) return
        busy = true
        message = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { task() }
                message = success
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                message = "Could not finish. Check free space and folder access, or select the folder again and enter a new passphrase."
            } finally { busy = false }
            scroll.scrollTo(0)
        }
    }
    val leave = { if (!busy) close() }
    FeaturePage(back = leave, busy = busy, secure = true) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(leave, enabled = !busy) { Text("Back") }
            Text("Automatic backups", style = MaterialTheme.typography.headlineSmall)
            val enabled = auto.folder != null
            val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            Text(if (enabled) "On · " + auto.interval.label else "Off")
            if (enabled) {
                Text("Current folder · " + auto.folder?.lastPathSegment.orEmpty())
                Text("Last verified backup · " + if (auto.last == 0L) "None yet" else format.format(Date(auto.last)))
                Text("Estimated next check · " + if (auto.due <= System.currentTimeMillis()) "Pending" else format.format(Date(auto.due)))
                if (auto.failures > 0) Text("Backup needs attention. Check the folder and retry.", color = MaterialTheme.colorScheme.error)
                OutlinedButton({
                    runTask("Encrypted ZIP saved and verified.") { auto.runDue(force = true) }
                }, enabled = !busy) { Text("Back up now") }
                TextButton({
                    runTask("Automatic backups disabled. Existing files kept.") { auto.disable() }
                }, enabled = !busy) { Text("Disable automatic backups") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it) }
            Text("Finora keeps the two latest automatic ZIPs in the selected folder. Manual files and copies in previous folders stay untouched. Your storage provider may sync this folder.")
            Text("Backups can run while Finora is locked. Android may delay checks. Unchanged data is skipped.")
            OutlinedButton({
                try { picker.launch(tree) }
                catch (_: Exception) { message = "Android could not open the folder picker." }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("auto-folder")) {
                Text(if (tree == null) "Choose folder" else "Change folder")
            }
            tree?.let { Text(it.lastPathSegment ?: it.authority.orEmpty()) }
            if (!busy) FormChoice("Frequency", Interval.entries.map { it.name to it.label }, period.name) {
                period = Interval.valueOf(it)
            }
            Text("Keep your passphrase separately. You need it to restore on another device. Finora cannot recover it. Changing it affects only new backups.")
            if (enabled) Text("Leave both fields blank to keep the current passphrase.")
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), enabled = !busy,
                label = { Text("Passphrase") }, singleLine = true,
                supportingText = { Text("Use at least 12 characters.") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth(), enabled = !busy,
                label = { Text("Confirm passphrase") }, singleLine = true,
                isError = confirm.isNotEmpty() && confirm != password,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Button({
                val folder = tree ?: return@Button
                val frequency = period
                val secret = password.takeIf { it.isNotEmpty() }?.toCharArray()
                password = ""
                confirm = ""
                runTask("Schedule saved and backup verified.") {
                    try { auto.configure(folder, frequency, secret) }
                    finally { secret?.fill(Char.MIN_VALUE) }
                }
            }, enabled = !busy && tree != null && password == confirm &&
                (password.trim().length >= 12 || enabled && password.isEmpty()),
                modifier = Modifier.fillMaxWidth()) {
                Text(if (enabled) "Save and back up" else "Enable and back up")
            }
            if (busy) Text("Please wait…")
        }
    }
}
