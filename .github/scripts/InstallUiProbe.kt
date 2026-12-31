package com.shawkikjoha.finora

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

// Injected only into the candidate test APK on disposable CI emulators.
class InstallUiProbe {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication

    private fun awaitNode(matcher: SemanticsMatcher) = ui.waitUntil(20000) {
        ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }
    private fun balance(value: String) = awaitNode(hasTestTag("home-available") and hasText(value))
    private fun type(tag: String, value: String) = ui.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
    private fun tap(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun offlineSetup() {
        awaitNode(hasTestTag("go-accounts"))
        assertTrue(runBlocking { app.transactions.observeOverview().first().let {
            it.history.isEmpty() && it.accounts.rows.isEmpty()
        } })
        assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission("android.permission.INTERNET"))
        assertFalse(app.reminderAlarms.enabled.value)
        assertEquals(Build.VERSION.SDK_INT < 33, app.reminderAlarms.permitted)
        ui.onNodeWithTag("go-accounts").performClick()
        awaitNode(hasText("Add account"))
        ui.onNodeWithText("Add account").performClick()
        type("account-name", "Offline cash")
        type("opening-amount", "123.45")
        ui.onNodeWithTag("save-account").performClick()
        awaitNode(hasTestTag("account-total") and hasText("৳123.45"))
    }

    @Test fun optIn() {
        balance("৳123.45")
        assertTrue(app.reminderAlarms.available)
        assertFalse(app.reminderAlarms.enabled.value)
        ui.onNodeWithTag("nav-more").performClick()
        tap("settings")
        tap("notification-control")
        ui.onNodeWithText("Turn on").performClick()
        ui.waitUntil(20000) { app.reminderAlarms.enabled.value }
    }

    @Test fun restart() {
        balance("৳123.45")
        assertTrue(app.reminderAlarms.available && app.reminderAlarms.enabled.value)
        assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission("android.permission.INTERNET"))
    }

    @Test fun upgraded() {
        val fixture = InstallProbe()
        if (fixture.extended) {
            awaitNode(hasTestTag("locked"))
            ui.onNodeWithTag("nav-home").assertDoesNotExist()
            type("unlock-pin", "582619")
            tap("unlock-button")
        }
        balance(if (fixture.extended) "BDT 1,135.01" else "৳1,135.01")
        val code = requireNotNull(InstrumentationRegistry.getArguments().getString("candidateCode")).toInt()
        runBlocking { fixture.verify(code) }
    }
}
