package com.shawkikjoha.finora

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import com.shawkikjoha.finora.reminders.reminderToken
import com.shawkikjoha.finora.ui.ReminderDestination
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.os.Build
import android.view.WindowManager.LayoutParams
import androidx.fragment.app.FragmentActivity
import androidx.activity.viewModels
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager
import com.shawkikjoha.finora.lock.*
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.shawkikjoha.finora.ui.FinoraApp
import com.shawkikjoha.finora.ui.theme.*
import com.shawkikjoha.finora.ui.home.homeStore
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat

class MainActivity : FragmentActivity() {
    internal val protection by viewModels<LockModel>()
    private lateinit var prompt: BiometricPrompt
    // Even the same token needs a fresh lookup after a payment, edit or deletion.
    private class ReminderRequest(val token: String)
    private val reminder = mutableStateOf<ReminderRequest?>(null)

    override fun onResume() {
        super.onResume()
        protection.resume()
        val alarms = (application as FinoraApplication).reminderAlarms
        if (alarms.enabled.value) alarms.request()
    }

    override fun onPause() {
        if (protection.enabled) window.decorView.alpha = 0f
        protection.pause()
        super.onPause()
    }

    override fun onStop() {
        protection.stopped(isChangingConfigurations)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        protection.checkTime()
        super.onNewIntent(intent)
        intent.reminderToken()?.let { reminder.value = ReminderRequest(it) }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        protection.touch()
    }

    private val generation by lazy { (application as FinoraApplication).active.value }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("finora.dataset", generation?.id)
        outState.putString("finora.reminder", reminder.value?.token)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // A process may have died after committing a restore but before clearing the old task.
        super.onCreate(savedInstanceState?.takeIf { it.getString("finora.dataset") == generation?.id })
        val restoredToken = if (savedInstanceState == null) intent.reminderToken()
            else savedInstanceState.takeIf { it.getString("finora.dataset") == generation?.id }?.getString("finora.reminder")
        reminder.value = restoredToken?.let(::ReminderRequest)
        if (protection.enabled) window.addFlags(LayoutParams.FLAG_SECURE)
        prompt = BiometricPrompt(this, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                protection.biometricResult(result.cryptoObject?.cipher)
            }
            override fun onAuthenticationError(code: Int, message: CharSequence) {
                protection.biometricError()
            }
        })
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                    LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val app = application as FinoraApplication
        val opened = generation
        lifecycleScope.launch {
            app.active.collect { current ->
                if (current !== opened && !isFinishing) {
                    // A fresh task drops drafts, pending Undo and all pre-restore ViewModels.
                    startActivity(Intent(this@MainActivity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var processed: LocalDate? = null
                while (true) {
                    val day = LocalDate.now()
                    if (day != processed) {
                        try {
                            app.budgets.advance(day)
                            processed = day
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // Retry on the next tick. The budget screen also offers manual retry.
                        }
                    }
                    delay(60_000L)
                }
            }
        }
        setContent {
            val appearance = savedAppearance(app.homeStore) ?: Appearance()
            val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
            var system24 by androidx.compose.runtime.remember {
                mutableStateOf(android.text.format.DateFormat.is24HourFormat(this@MainActivity))
            }
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                system24 = android.text.format.DateFormat.is24HourFormat(this@MainActivity)
                onPauseOrDispose { }
            }
            val formats = androidx.compose.runtime.remember(appearance.dateStyle, appearance.clockStyle, system24, locale) {
                DisplayFormats(appearance.dateStyle, appearance.clockStyle, system24, locale)
            }
            val lightBars = !appearance.dark(isSystemInDarkTheme())
            SideEffect {
                baseCurrency = appearance.unit
                currencyStyle = appearance.currency
                displayFormats = formats
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
            AppearanceTheme(appearance) {
                LockGate(this@MainActivity, protection, { cipher ->
                    val info = BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Finora")
                        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                        .setNegativeButtonText("Use PIN").build()
                    prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
                }) {
                    FinoraApp(app.accounts, app.categories, app.transactions)
                    reminder.value?.let { request ->
                        key(request) {
                            ReminderDestination(app, request.token) {
                                if (reminder.value === request) reminder.value = null
                            }
                        }
                    }
                }
            }
        }
    }
}
