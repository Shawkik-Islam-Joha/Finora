package com.shawkikjoha.finora

import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsActions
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
    private fun enter(tag: String, digits: String) {
        waitTag(tag)
        ui.onNode(hasSetTextAction()).assertDoesNotExist()
        digits.forEach { tap("pin-key-$it") }
    }

    // Only modify the real app policy on a dedicated, disposable install.
    @Test fun enroll() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("lockFixture") == "yes")
        assertNull(LockStore(app).policy())
        ui.onNodeWithTag("nav-more").performClick()
        tap("settings")
        tap("app-lock")
        ui.onNodeWithText("Immediately on leaving").performScrollTo().performClick()
        tap("save-lock")
        enter("new-pin", "5")
        tap("pin-erase")
        ui.onNodeWithTag("pin-erase").assertIsNotEnabled()
        enter("new-pin", "582619")
        enter("confirm-pin", "582618")
        ui.onNodeWithText("PINs do not match.").assertExists()
        enter("confirm-pin", "582619")
        ui.waitUntil(20000) {
            ui.onAllNodesWithTag("save-lock").fetchSemanticsNodes().isEmpty() &&
                ui.onAllNodesWithTag("confirm-pin").fetchSemanticsNodes().isEmpty() &&
                ui.activity.protection.enabled && !ui.activity.protection.busy
        }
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
        // Dispatch five taps before recomposition. A partial PIN must not unlock or survive leaving.
        val press = requireNotNull(ui.onNodeWithTag("pin-key-5").fetchSemanticsNode()
            .config[SemanticsActions.OnClick].action)
        ui.runOnIdle { repeat(5) { press() } }
        ui.onNodeWithTag("unlock-pin").assert(
            SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,
                "5 of 6 digits entered"))
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitTag("locked")
        ui.onNodeWithTag("pin-erase").assertIsNotEnabled()
        enter("unlock-pin", "58")
        ui.activityRule.scenario.recreate()
        waitTag("locked")
        ui.onNodeWithTag("pin-erase").assertIsNotEnabled()
        enter("unlock-pin", "111111")
        ui.waitUntil(20000) { ui.onAllNodesWithText("Incorrect PIN.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("nav-home").assertDoesNotExist()
        enter("unlock-pin", "582619")
        waitTag("nav-home")
        ui.onNodeWithTag("nav-more").performClick()
        tap("settings")
        tap("backup")
        waitTag("backup-password")
        ui.onNodeWithTag("backup-password").performScrollTo().performTextReplacement("synthetic-private-passphrase")
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ui.activityRule.scenario.onActivity {
            assertFalse(it.protection.permitOperation())
            assertEquals(0f, it.window.decorView.alpha, 0f)
            assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitTag("locked")
        ui.onNodeWithTag("backup-password").assertDoesNotExist()
        ui.onNodeWithTag("nav-home").assertDoesNotExist()
    }

    private fun isolated() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("lockFixture") == "yes")
    }

    private fun unlockWith(pin: String) {
        waitTag("locked")
        enter("unlock-pin", pin)
        waitTag("nav-home")
    }

    private fun openProtection() {
        ui.onNodeWithTag("nav-more").performClick()
        tap("settings")
        tap("app-lock")
        waitTag("save-lock")
    }

    @Test fun changeAndTimeout() {
        isolated()
        unlockWith("582619")
        openProtection()
        ui.onNodeWithText("Change PIN").performScrollTo().performClick()
        ui.onNodeWithText("After 1 min of inactivity").performScrollTo().performClick()
        tap("save-lock")
        enter("current-pin", "582619")
        enter("new-pin", "291854")
        enter("confirm-pin", "291854")
        ui.waitUntil(20000) {
            ui.onAllNodesWithTag("save-lock").fetchSemanticsNodes().isEmpty() &&
                ui.onAllNodesWithTag("confirm-pin").fetchSemanticsNodes().isEmpty() &&
                ui.activity.protection.enabled && !ui.activity.protection.busy
        }
        assertEquals(Policy(60), LockStore(app).policy())
        ui.onNodeWithTag("settings-close").performClick()
        ui.onNodeWithTag("nav-home").performClick()
        waitTag("home-visibility")
        ui.activityRule.scenario.recreate()
        waitTag("home-visibility")
        ui.runOnIdle { assertTrue(ui.activity.protection.allowed) }
        // Production uses elapsedRealtime, independent of the Compose clock.
        ui.waitUntil(80000) { ui.onAllNodesWithTag("locked").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("home-visibility").assertDoesNotExist()
        enter("unlock-pin", "582619")
        ui.waitUntil(20000) { ui.onAllNodesWithText("Incorrect PIN.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("nav-home").assertDoesNotExist()
    }

    // Use a synthetic full-window marker. Inspect only in memory, never save screenshots.
    private fun checkCapture(protected: Boolean) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val marker = android.graphics.Color.rgb(249, 13, 219)
        ui.runOnIdle {
            val activity = ui.activity
            assertEquals(protected, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            activity.addContentView(android.view.View(activity).apply { setBackgroundColor(marker) },
                android.view.ViewGroup.LayoutParams(-1, -1))
        }
        fun markerVisible(): Boolean {
            val screen = requireNotNull(automation.takeScreenshot())
            val image = screen.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
            screen.recycle()
            try {
                var hits = 0
                for (y in 1 until image.height step 10) for (x in 1 until image.width step 10) {
                    val pixel = image.getPixel(x, y)
                    if (android.graphics.Color.red(pixel) > 230 && android.graphics.Color.green(pixel) < 30 &&
                        android.graphics.Color.blue(pixel) in 200..235) hits++
                }
                return hits > image.width * image.height / 10000
            } finally {
                image.recycle()
            }
        }
        automation.waitForIdle(500, 10000)
        assertEquals("Foreground marker visibility", !protected, markerVisible())
        if (protected) {
            // Go Home first. Opening overview directly can leave the activity
            // resumed underneath the launcher on gesture-navigation devices.
            ui.activityRule.scenario.onActivity { assertTrue(it.moveTaskToBack(true)) }
            ui.waitUntil(10000) { !ui.activityRule.scenario.state.isAtLeast(Lifecycle.State.RESUMED) }
            automation.waitForIdle(500, 10000)
            assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS))
            automation.waitForIdle(1000, 10000)
            val owner = requireNotNull(automation.rootInActiveWindow).packageName.toString()
            assertNotEquals(app.packageName, owner)
            assertTrue("Unexpected overview host $owner", owner.contains("launcher") || owner == "com.android.systemui")
            assertFalse("Protected content visible in Recents", markerVisible())
        }
    }

    @Test fun privateRecents() {
        isolated()
        unlockWith("291854")
        waitTag("home-visibility")
        checkCapture(true)
    }

    @Test fun disableAfterRestart() {
        isolated()
        unlockWith("291854")
        openProtection()
        ui.onNodeWithText("Turn off").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        ui.onNodeWithText("Turn off").assertIsSelected()
        ui.onNodeWithTag("save-lock").assertTextEquals("Turn off app lock").performScrollTo().performClick()
        enter("current-pin", "291854")
        ui.waitUntil(20000) { !ui.activity.protection.enabled }
        assertNull(LockStore(app).policy())
        ui.runOnIdle { assertFalse(ui.activity.protection.enabled) }
    }

    @Test fun disabledColdStart() {
        isolated()
        waitTag("home-visibility")
        assertNull(LockStore(app).policy())
        ui.onNodeWithTag("locked").assertDoesNotExist()
        ui.runOnIdle { assertEquals(0, ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) }
        if (android.os.Build.VERSION.SDK_INT == 35) checkCapture(false)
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
        assertFalse(reopened.change(testPin, null, null))
        assertEquals(Policy(), reopened.policy())
    }
}
