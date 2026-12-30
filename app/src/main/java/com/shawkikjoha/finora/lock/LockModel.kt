package com.shawkikjoha.finora.lock

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import javax.crypto.Cipher
import kotlinx.coroutines.*

internal class Session {
    var open by mutableStateOf(false)
        private set
    private var last = 0L
    fun grant(now: Long) { last = now; open = true }
    fun lock() { open = false }
    fun check(now: Long, seconds: Int, background: Boolean = false): Boolean {
        if (seconds == 0 && background || seconds > 0 && now - last >= seconds * 1000L) lock()
        return open
    }
    fun touch(now: Long, seconds: Int) {
        if (check(now, seconds)) last = now
    }
}

internal val LocalLock = staticCompositionLocalOf<LockModel?> { null }

internal class LockModel(app: Application, private val store: Credentials) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, LockStore(app))

    private val session = Session()
    private val initial = runCatching { store.policy() }
    val damaged = initial.isFailure
    var policy by mutableStateOf(initial.getOrNull())
        private set
    var paused by mutableStateOf(true)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var cooldown by mutableLongStateOf(0L)
        private set
    var revision by mutableIntStateOf(0)
        private set
    val enabled get() = policy != null || damaged
    val allowed get() = !enabled || !damaged && session.open && !paused
    private var epoch = 0
    private var pending: Cipher? = null
    private var preparing = false
    private var timer: Job? = null

    init { if (policy != null) refreshPenalty() }

    private fun refreshPenalty() {
        timer?.cancel()
        timer = viewModelScope.launch {
            val wait = withContext(Dispatchers.IO) { runCatching { store.remaining() }.getOrDefault(0L) }
            val end = SystemClock.elapsedRealtime() + wait
            do {
                cooldown = (end - SystemClock.elapsedRealtime() + 999).coerceAtLeast(0L) / 1000
                if (cooldown > 0) delay(250)
            } while (cooldown > 0)
        }
    }

    fun resume() {
        checkTime()
        paused = false
    }
    fun pause() { paused = true }
    fun stopped(rotating: Boolean) {
        if (!rotating) {
            epoch++
            pending = null
            policy?.let { session.check(SystemClock.elapsedRealtime(), it.seconds, true) }
        }
    }
    fun checkTime() {
        policy?.let { session.check(SystemClock.elapsedRealtime(), it.seconds) }
    }
    fun permitOperation(): Boolean {
        checkTime()
        return allowed
    }
    fun touch() {
        if (!paused) policy?.let { session.touch(SystemClock.elapsedRealtime(), it.seconds) }
    }
    fun lockNow() {
        epoch++
        session.lock()
        pending = null
        message = null
    }

    fun submit(pin: CharArray, changing: Boolean = false, replacement: CharArray? = null, next: Policy? = null) {
        if (busy || damaged || cooldown > 0 || changing && !allowed) {
            pin.fill('\u0000')
            replacement?.fill('\u0000')
            return
        }
        val started = epoch
        busy = true
        message = null
        pending = null
        viewModelScope.launch {
            try {
                val accepted = withContext(Dispatchers.IO) {
                    if (changing) store.change(pin, replacement, next) else store.unlock(pin)
                }
                if (!accepted) message = "Incorrect PIN."
                else {
                    if (changing) {
                        policy = next
                        revision++
                    }
                    if (started == epoch) session.grant(SystemClock.elapsedRealtime()) else session.lock()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Could not verify protection on this device. Try again."
            } finally {
                pin.fill('\u0000')
                replacement?.fill('\u0000')
                busy = false
                refreshPenalty()
            }
        }
    }

    fun requestBiometric(show: (Cipher) -> Unit) {
        if (busy || preparing || pending != null || policy?.biometric != true || paused || session.open) return
        message = null
        val started = epoch
        preparing = true
        viewModelScope.launch {
            try {
                val cipher = withContext(Dispatchers.IO) { store.biometricCipher() }
                if (started == epoch && !paused && !busy && !session.open) {
                    pending = cipher
                    show(cipher)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { biometricError() } finally { preparing = false }
        }
    }

    fun biometricResult(cipher: Cipher?) {
        if (cipher == null || cipher !== pending || policy?.biometric != true) return
        pending = null
        // The authentication-bound key must complete this exact operation.
        if (runCatching { cipher.doFinal(byteArrayOf(1)) }.isSuccess) {
            message = null
            session.grant(SystemClock.elapsedRealtime())
        } else biometricError()
    }

    fun biometricError() {
        pending = null
        message = "Use your PIN. If biometric enrollment changed, enable biometrics again in App lock."
    }
}
