package com.shawkikjoha.finora.lock

import android.content.Context
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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

private const val recovery = "There is no PIN reset. Keep an encrypted backup and its passphrase separately. If locked out, clearing app storage erases all local records. Only a saved backup can restore them."

@Composable
internal fun Feedback(model: LockModel) {
    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (model.cooldown > 0) Text("Try again in ${model.cooldown} seconds.")
    else model.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Unlock(model: LockModel, prompt: (Cipher) -> Unit) {
    var help by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize().testTag("locked")) {
        Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Finora is locked", style = MaterialTheme.typography.headlineMedium)
            if (model.damaged) {
                Text("Protection settings cannot be read.")
                Text(recovery)
            } else {
                PinPad("Enter your PIN", "unlock-pin", model) { model.submit(it) }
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
    var entering by remember { mutableStateOf(false) }
    var change by remember { mutableStateOf(original == null) }
    var disable by remember { mutableStateOf(false) }
    var policy by remember { mutableStateOf(original ?: Policy()) }
    val capable = strongBiometrics(LocalContext.current)
    LaunchedEffect(model.revision) { if (model.revision != revision) close() }
    val leave = { if (!model.busy) { model.message = null; close() } }
    val back = { if (entering) { model.message = null; entering = false } else leave() }
    FeaturePage(back = back, busy = model.busy, secure = true) {
        if (entering) {
            PinSetup(model, original != null, change, if (disable) null else policy) { entering = false }
            return@FeaturePage
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("App lock", style = MaterialTheme.typography.headlineSmall)
                TextButton(leave, enabled = !model.busy) { Text("Close") }
            }
            Text(recovery, style = MaterialTheme.typography.bodyMedium)
            if (original != null) {
                OutlinedButton({ close(); model.lockNow() }, enabled = !model.busy) { Text("Lock now") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(change, { change = !change; disable = false }, { Text("Change PIN") })
                    FilterChip(disable, { disable = !disable; change = false }, { Text("Turn off") })
                }
            }
            if (!disable) {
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
            Button(onClick = { model.message = null; entering = true },
                enabled = !model.busy && model.cooldown == 0L && (disable || !policy.biometric || capable),
                modifier = Modifier.fillMaxWidth().testTag("save-lock")) {
                Text(if (disable) "Turn off app lock" else if (original == null) "Enable app lock" else "Save changes")
            }
        }
    }
}

private class PinDraft {
    var current: CharArray? by mutableStateOf(null)
    var replacement: CharArray? by mutableStateOf(null)

    fun clear() {
        current?.fill(Char.MIN_VALUE)
        replacement?.fill(Char.MIN_VALUE)
        current = null
        replacement = null
    }
}

@Composable
private fun PinSetup(model: LockModel, existing: Boolean, change: Boolean, next: Policy?, finish: () -> Unit) {
    val draft = remember { PinDraft() }
    androidx.lifecycle.compose.LifecycleResumeEffect(draft) {
        onPauseOrDispose { draft.clear() }
    }
    fun submit() {
        // LockModel owns and wipes the submitted copies after verification.
        model.submit(draft.current?.copyOf() ?: charArrayOf(), true, draft.replacement?.copyOf(), next)
        draft.clear()
        finish()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(when {
            next == null -> "Turn off app lock"
            !existing -> "Enable app lock"
            change -> "Change PIN"
            else -> "Save changes"
        }, style = MaterialTheme.typography.headlineSmall)
        when {
            existing && draft.current == null -> PinPad("Current PIN", "current-pin", model) {
                draft.current = it
                if (!change) submit()
            }
            draft.replacement == null -> PinPad("New six-digit PIN", "new-pin", model) {
                draft.replacement = it
            }
            else -> PinPad("Confirm PIN", "confirm-pin", model) { confirmation ->
                val matches = confirmation.contentEquals(draft.replacement)
                confirmation.fill(Char.MIN_VALUE)
                if (matches) submit() else model.message = "PINs do not match."
            }
        }
        TextButton({ model.message = null; draft.clear(); finish() }) { Text("Cancel") }
    }
}
