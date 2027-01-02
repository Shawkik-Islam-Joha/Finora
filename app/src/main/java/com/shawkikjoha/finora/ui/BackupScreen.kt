package com.shawkikjoha.finora.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.lock.LocalLock
import com.shawkikjoha.finora.backup.NewDocument
import com.shawkikjoha.finora.backup.createBackup
import com.shawkikjoha.finora.ui.accounts.savingsStore
import com.shawkikjoha.finora.ui.home.homeStore
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import androidx.compose.runtime.saveable.rememberSaveable

internal class BackupModel : ViewModel() {
    private var pending: CharArray? = null
    var destination by mutableStateOf<Uri?>(null)
    private var task: Job? = null
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun prepare(password: String) {
        message = null
        pending = password.toCharArray()
    }

    fun pickerFailed() {
        reset()
        message = "Android could not open the file picker. Check that the system Files app is enabled and try again."
    }

    fun start(app: FinoraApplication, uri: Uri?) {
        val secret = pending
        pending = null
        if (uri == null || secret == null) {
            secret?.fill('\u0000')
            message = if (uri == null) "Backup cancelled." else "Please enter your passphrase again."
            return
        }
        busy = true
        task = viewModelScope.launch {
            try {
                com.shawkikjoha.finora.backup.backupGate.withLock {
                    createBackup(app.database, {
                        mapOf("dashboard" to app.homeStore.data.first(), "savings" to app.savingsStore.data.first())
                    }, app.cacheDir, secret, NewDocument(app.contentResolver, uri))
                }
                message = "Encrypted ZIP saved and verified."
            } catch (cancelled: CancellationException) {
                message = "Backup cancelled. Discard any incomplete new file."
                throw cancelled
            } catch (_: Exception) {
                message = "Backup could not be verified. Check free space and choose a new file. Keep your previous backup."
            } finally {
                secret.fill('\u0000')
                busy = false
            }
        }
    }

    fun cancel() { task?.cancel() }
    fun reset() {
        destination = null
        pending?.fill('\u0000')
        pending = null
        message = null
    }
    override fun onCleared() = reset()
}

@Composable
internal fun BackupScreen(app: FinoraApplication, close: () -> Unit) {
    var automatic by rememberSaveable { mutableStateOf(false) }
    if (automatic) {
        AutomaticScreen(app) { automatic = false }
        return
    }
    val model = viewModel<BackupModel>()
    // Never persist secrets in the saved activity state.
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val lock = LocalLock.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        if (it == null) model.start(app, null) else model.destination = it
    }
    // A picker result can arrive before onResume or while a new PIN challenge is due.
    LaunchedEffect(model.destination, lock?.allowed) {
        val destination = model.destination
        if (destination != null && lock?.permitOperation() != false) {
            model.destination = null
            model.start(app, destination)
        }
    }
    val leave = { if (!model.busy) { model.reset(); close() } }
    FeaturePage(back = leave, busy = model.busy, secure = true) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Backup", style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = leave, enabled = !model.busy) { Text("Close") }
            }
            OutlinedButton({
                password = ""
                confirm = ""
                automatic = true
            }, enabled = !model.busy, modifier = Modifier.fillMaxWidth().testTag("automatic-backup")) {
                Text("Automatic backups")
            }
            Text("Save an encrypted ZIP", style = MaterialTheme.typography.titleMedium)
            Text("Includes settings, all transactions and other financial records in JSON, plus a readable transaction CSV.")
            Text("Keep your passphrase safe. Finora cannot recover it. Extracted files are readable by anyone with access to them.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (model.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Saving and verifying your backup…")
                OutlinedButton(onClick = model::cancel) { Text("Cancel") }
            } else {
                model.message?.let { Text(it, Modifier.testTag("backup-status")) }
                val mismatch = confirm.isNotEmpty() && confirm != password
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth().testTag("backup-password"),
                    label = { Text("Passphrase") }, singleLine = true,
                    supportingText = { Text("Use at least 12 characters. Choose several unrelated words.") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth().testTag("backup-confirm"),
                    label = { Text("Confirm passphrase") }, singleLine = true, isError = mismatch,
                    supportingText = { if (mismatch) Text("Passphrases do not match.") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Button(onClick = {
                    if (lock?.permitOperation() == false) return@Button
                    model.prepare(password)
                    password = ""
                    confirm = ""
                    try {
                        picker.launch("Finora-" + LocalDate.now() + ".zip")
                    } catch (_: android.content.ActivityNotFoundException) {
                        model.pickerFailed()
                    } catch (_: SecurityException) {
                        model.pickerFailed()
                    } catch (_: IllegalStateException) {
                        model.pickerFailed()
                    }
                }, enabled = password.trim().length >= 12 && password == confirm,
                    modifier = Modifier.fillMaxWidth().testTag("backup-save")) {
                    Text("Choose where to save")
                }
            }
        }
    }
}
