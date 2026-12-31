package com.shawkikjoha.finora.lock

import android.content.Context
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.shawkikjoha.finora.ui.FeaturePage
import kotlinx.coroutines.delay
import javax.crypto.Cipher

internal fun strongBiometrics(context: Context) = runCatching {
    BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS
}.getOrDefault(false)

internal fun Modifier.watchActivity(model: LockModel?): Modifier =
    if (model?.enabled != true) this else onPreviewKeyEvent { model.touch(); false }.pointerInput(model) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                model.touch()
            }
        }
    }

@Composable
internal fun LockGate(host: FragmentActivity, model: LockModel, prompt: (Cipher) -> Unit,
                      content: @Composable () -> Unit) {
    val holder = rememberSaveableStateHolder()
    val protected = model.enabled
    val visible = model.allowed
    val paused = model.paused
    SideEffect {
        if (android.os.Build.VERSION.SDK_INT >= 33) host.setRecentsScreenshotEnabled(!protected)

        if (protected) host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (!paused || !protected) host.window.decorView.alpha = 1f
    }
    LaunchedEffect(visible, protected) {
        if (visible && protected) while (true) {
            delay(250)
            model.checkTime()
        }
    }
    CompositionLocalProvider(LocalLock provides model) {
        if (visible) {
            holder.SaveableStateProvider("unlocked") {
                Box(Modifier.fillMaxSize().watchActivity(model)) { content() }
            }
        } else if (!paused) Unlock(model, prompt)
    }
}

@Composable
private fun Pin(value: String, label: String, tag: String, change: (String) -> Unit) {
    OutlinedTextField(value, { text ->
        if (text.length <= 6 && text.all { it in '0'..'9' }) change(text)
    }, Modifier.fillMaxWidth().testTag(tag), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        visualTransformation = PasswordVisualTransformation())
}

private const val recovery = "There is no PIN reset. Keep an encrypted backup and its passphrase separately. If locked out, clearing app storage erases all local records. Only a saved backup can restore them."

@Composable
private fun Feedback(model: LockModel) {
    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (model.cooldown > 0) Text("Try again in ${model.cooldown} seconds.")
    else model.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Unlock(model: LockModel, prompt: (Cipher) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var help by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize().testTag("locked")) {
        Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.height(32.dp))
            Text("Finora is locked", style = MaterialTheme.typography.headlineMedium)
            if (model.damaged) {
                Text("Protection settings cannot be read.")
                Text(recovery)
            } else {
                Pin(pin, "Enter your PIN", "unlock-pin") { pin = it }
                Feedback(model)
                Button(onClick = { model.submit(pin.toCharArray()); pin = "" },
                    enabled = pin.length == 6 && !model.busy && model.cooldown == 0L,
                    modifier = Modifier.fillMaxWidth().testTag("unlock-button")) { Text("Unlock") }
                if (model.policy?.biometric == true && strongBiometrics(LocalContext.current)) {
                    OutlinedButton({ model.requestBiometric(prompt) }, enabled = !model.busy,
                        modifier = Modifier.fillMaxWidth()) { Text("Use biometrics") }
                }
                TextButton({ help = !help }) { Text("Forgot PIN?") }
                if (help) Text(recovery)
            }
        }
    }
}

@Composable
internal fun LockSettings(model: LockModel, close: () -> Unit) {
    val original = model.policy
    val revision = remember { model.revision }
    var current by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var change by remember { mutableStateOf(original == null) }
    var disable by remember { mutableStateOf(false) }
    var policy by remember { mutableStateOf(original ?: Policy()) }
    val capable = strongBiometrics(LocalContext.current)
    LaunchedEffect(model.revision) { if (model.revision != revision) close() }
    val leave = { if (!model.busy) { model.message = null; close() } }
    FeaturePage(back = leave, busy = model.busy, secure = true) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("App lock", style = MaterialTheme.typography.headlineSmall)
                TextButton(leave, enabled = !model.busy) { Text("Close") }
            }
            Text(recovery, style = MaterialTheme.typography.bodyMedium)
            if (original != null) {
                OutlinedButton({ close(); model.lockNow() }, enabled = !model.busy) { Text("Lock now") }
                Pin(current, "Current PIN", "current-pin") { current = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(change, { change = !change; disable = false }, { Text("Change PIN") })
                    FilterChip(disable, { disable = !disable; change = false }, { Text("Turn off") })
                }
            }
            if (!disable) {
                if (change) {
                    Pin(pin, "New six-digit PIN", "new-pin") { pin = it }
                    Pin(confirm, "Confirm PIN", "confirm-pin") { confirm = it }
                    if (confirm.length == 6 && confirm != pin) Text("PINs do not match.", color = MaterialTheme.colorScheme.error)
                }
                Text("Lock automatically", style = MaterialTheme.typography.titleMedium)
                timeouts.forEach { seconds ->
                    FilterChip(policy.seconds == seconds, { policy = policy.copy(seconds = seconds) },
                        { Text(if (seconds == 0) "Immediately on leaving" else "After ${seconds / 60} min of inactivity") })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Biometric unlock", Modifier.weight(1f))
                    Switch(policy.biometric, { policy = policy.copy(biometric = it) },
                        enabled = capable || policy.biometric)
                }
                Text(if (capable) "Your PIN always works as a fallback. Save again after enrollment changes."
                    else "No supported strong biometric is available. Use your PIN.",
                    style = MaterialTheme.typography.bodySmall)
            } else Text("Turning off app lock removes PIN and biometric protection.")
            Feedback(model)
            Button(onClick = {
                model.submit(current.toCharArray(), true, if (change) pin.toCharArray() else null,
                    if (disable) null else policy)
                current = ""
                pin = ""
                confirm = ""
            }, enabled = !model.busy && model.cooldown == 0L && (original == null || current.length == 6) &&
                (!change || pin.length == 6 && pin == confirm) && (disable || !policy.biometric || capable),
                modifier = Modifier.fillMaxWidth().testTag("save-lock")) {
                Text(if (disable) "Turn off app lock" else if (original == null) "Enable app lock" else "Save changes")
            }
        }
    }
}
