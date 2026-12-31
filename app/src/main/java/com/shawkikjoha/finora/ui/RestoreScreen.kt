package com.shawkikjoha.finora.ui

import com.shawkikjoha.finora.ui.theme.displayAmount

import android.content.ActivityNotFoundException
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
import com.shawkikjoha.finora.backup.Preview
import com.shawkikjoha.finora.backup.stageRestore
import com.shawkikjoha.finora.ui.components.HoldToConfirm
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.*

internal class RestoreModel : ViewModel() {
    var selected by mutableStateOf<Uri?>(null)
    var preview by mutableStateOf<Preview?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var replacing by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var safety by mutableStateOf(false)
    private var work: Job? = null

    fun inspect(app: FinoraApplication, password: CharArray) {
        val uri = requireNotNull(selected)
        busy = true
        error = null
        work = viewModelScope.launch {
            try {
                preview = stageRestore(app, password) {
                    require(uri.scheme == "content")
                    checkNotNull(app.contentResolver.openInputStream(uri))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Cannot verify this backup. Check the file, passphrase and available space. Your data is unchanged."
            } finally {
                password.fill('\u0000')
                busy = false
            }
        }
    }

    fun replace(app: FinoraApplication) {
        val ready = preview ?: return
        if (busy) return
        busy = true
        replacing = true
        viewModelScope.launch {
            try {
                ready.replace(app)
            } catch (_: Exception) {
                error = "Could not replace data. Your original records are still active."
                busy = false
                replacing = false
            }
        }
    }

    fun cancel() { if (!replacing) work?.cancel() }
    fun reset() {
        val previous = preview
        preview = null
        selected = null
        error = null
        safety = false
        if (previous != null) CoroutineScope(Dispatchers.IO).launch { previous.discard() }
    }
    override fun onCleared() = reset()
}

@Composable
internal fun RestoreScreen(app: FinoraApplication, close: () -> Unit) {
    val model = viewModel<RestoreModel>()
    val lock = LocalLock.current
    if (model.safety) {
        BackupScreen(app) { model.safety = false }
        return
    }
    var password by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            password = ""
            model.selected = uri
            model.error = null
        }
    }
    val leave = { if (!model.busy) { model.reset(); close() } }
    FeaturePage(back = leave, busy = model.busy) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Restore", style = MaterialTheme.typography.headlineSmall)
            model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val ready = model.preview
            if (model.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(if (model.replacing) "Replacing data…" else "Verifying backup and checking records…")
                if (!model.replacing) TextButton(model::cancel) { Text("Cancel") }
            } else {
                if (ready == null) {
                    Text("Choose a Finora ZIP to check its contents before replacing anything.")
                    OutlinedButton(onClick = {
                        try {
                            picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                        } catch (_: ActivityNotFoundException) {
                            model.error = "No file picker is available."
                        }
                    }) { Text(if (model.selected == null) "Choose backup" else "Change backup") }
                    if (model.selected != null) {
                        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(),
                            label = { Text("Backup passphrase") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        Button(onClick = {
                            if (lock?.permitOperation() != false) model.inspect(app, password.toCharArray())
                            password = ""
                        }, enabled = password.isNotEmpty()) { Text("Verify and preview") }
                    }
                } else {
                    val zone = ready.meta.zone
                    val date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(zone)
                    Text("Verified backup", style = MaterialTheme.typography.titleLarge)
                    Text(date.format(ready.meta.date) + " · " + zone.id)
                    if (zone != ZoneId.systemDefault()) Text("Dates in reports may shift in your current time zone.")
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val counts = ready.meta.rows
                            Text("${counts["accounts"]} accounts · ${counts["transactions"]} transactions")
                            Text("${counts["goals"]} goals · ${counts["budgets"]} budgets")
                            var visible by remember { mutableStateOf(false) }
                            if (visible) {
                                Text("Total funds  ${ready.summary.total.displayAmount()}")
                                Text("Income  ${ready.summary.income.displayAmount()}")
                                Text("Expenses  ${ready.summary.expenses.displayAmount()}")
                            }
                            TextButton({ visible = !visible }) { Text(if (visible) "Hide totals" else "Show totals") }
                        }
                    }
                    Text("This replaces all local financial records and portable settings. Changes since the backup will be lost. Device protection stays on this device.")
                    OutlinedButton({ model.safety = true }) { Text("Back up current data first") }
                    HoldToConfirm(Modifier.fillMaxWidth().testTag("restore-confirm"), label = "Hold to replace data") {
                        if (lock?.permitOperation() != false) model.replace(app)
                    }
                }
                TextButton(leave) { Text("Cancel") }
            }
        }
    }
}
