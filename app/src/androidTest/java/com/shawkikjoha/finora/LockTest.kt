package com.shawkikjoha.finora

import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.lock.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LockTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val testPin get() = "582619".toCharArray()

    private fun waitTag(tag: String) = ui.waitUntil(20000) {
        ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }
    private fun tap(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
    private fun type(tag: String, text: String) = ui.onNodeWithTag(tag).performScrollTo().performTextReplacement(text)

    // Only modify the real app policy on a dedicated, disposable install.
    @Test fun enroll() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("lockFixture") == "yes")
        assertNull(LockStore(app).policy())
        ui.onNodeWithTag("nav-more").performClick()
        tap("settings")
        tap("app-lock")
        type("new-pin", "582619")
        type("confirm-pin", "582618")
        ui.onNodeWithTag("save-lock").assertIsNotEnabled()
        type("confirm-pin", "582619")
        ui.onNodeWithText("Immediately on leaving").performScrollTo().performClick()
        tap("save-lock")
        ui.waitUntil(20000) { ui.onAllNodesWithTag("save-lock").fetchSemanticsNodes().isEmpty() }
        assertEquals(Policy(0), LockStore(app).policy())
        assertFalse(java.io.File(app.noBackupFilesDir, "finora-lock").readBytes().decodeToString().contains("582619"))
    }

    @Test fun coldStart() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("lockFixture") == "yes")
        waitTag("locked")
        ui.onNodeWithTag("nav-more").assertDoesNotExist()
        ui.onNodeWithText("Your finances").assertDoesNotExist()
        ui.runOnIdle {
            assertTrue(ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            ui.activity.protection.biometricError()
            ui.activity.protection.biometricResult(null)
        }
        if (!strongBiometrics(app)) ui.onNodeWithText("Use biometrics").assertDoesNotExist()
        ui.activityRule.scenario.recreate()
        waitTag("locked")
        type("unlock-pin", "111111")
        tap("unlock-button")
        ui.waitUntil(20000) { ui.onAllNodesWithText("Incorrect PIN.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("nav-home").assertDoesNotExist()
        type("unlock-pin", "582619")
        tap("unlock-button")
        waitTag("nav-home")
        ui.onNodeWithTag("nav-more").performClick()
        tap("settings")
        tap("backup")
        waitTag("backup-password")
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitTag("locked")
        ui.onNodeWithTag("backup-password").assertDoesNotExist()
        ui.onNodeWithTag("nav-home").assertDoesNotExist()
    }

    @Test fun protectedChangesAndPersistentThrottle() {
        val name = "test-lock-" + java.util.UUID.randomUUID()
        val store = LockStore(app, name)
        assertTrue(store.change(charArrayOf(), testPin, Policy()))
        val next = "291854".toCharArray()
        assertFalse(store.change(next, null, null))
        assertTrue(store.change(testPin, next, Policy(300)))
        assertFalse(store.unlock(testPin))
        assertTrue(store.unlock(next))
        assertTrue(store.change(next, null, null))
        assertNull(store.policy())
        assertTrue(store.change(charArrayOf(), testPin, Policy()))
        repeat(5) { assertFalse(store.unlock(next)) }
        val reopened = LockStore(app, name)
        assertTrue(reopened.remaining() > 0)
        assertFalse(reopened.unlock(testPin))
    }
}
