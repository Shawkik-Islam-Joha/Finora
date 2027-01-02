package com.shawkikjoha.finora

import android.app.Notification
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import com.shawkikjoha.finora.backup.*
import com.shawkikjoha.finora.ui.accounts.savingsStore
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.data.ReminderStore
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.reminders.*
import com.shawkikjoha.finora.ui.home.homeStore
import java.time.*
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

abstract class NotificationFixture {
    internal val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication
    internal val alarms get() = app.reminderAlarms
    internal val prefs get() = app.getSharedPreferences("local-delivery", Context.MODE_PRIVATE)
    internal val name = "Private payment 781"
    internal fun fixture() = org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("lockFixture") == "yes")

    internal val notifications get() = app.getSystemService(NotificationManager::class.java)!!
    internal fun entry(rule: Reminder) = Delivery.read(prefs.getString("rule:" + rule.id, null))
    internal fun alert(rule: Reminder) = notifications.activeNotifications.singleOrNull { it.tag == rule.id }
    internal val future get() = LocalDate.now().plusDays(3).atTime(12, 0).atZone(ZoneId.systemDefault())
    internal fun standalone() = Reminder(UUID.randomUUID().toString(), name, LocalTime.NOON, future.toLocalDate())

}

class NotificationTest : NotificationFixture() {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun prepareReboot() {
        fixture()
        runBlocking {
            val rule = standalone()
            ReminderStore.change(app.homeStore, null, rule)
            alarms.enable(true)
            alarms.refresh()
            assertEquals(future.toInstant().toEpochMilli(), entry(rule)?.wake)
        }
    }

    @Test fun afterReboot() {
        fixture()
        runBlocking {
            val rule = app.schedule().first().rules.single()
            assertTrue(alarms.enabled.value)
            assertEquals(future.toInstant().toEpochMilli(), entry(rule)?.wake)
            assertNull(alert(rule))
            val zone = ZoneId.of("Asia/Dhaka")
            alarms.refresh(Command.RESET_CLOCK) { ZonedDateTime.now(zone) }
            val local = future.withZoneSameLocal(zone)
            assertEquals(local.toInstant().toEpochMilli(), entry(rule)?.wake)
            alarms.refresh(Command.RESET_CLOCK) { local.plusMinutes(2) }
            assertNull(entry(rule)?.wake)
            assertEquals("", entry(rule)?.token)
            ReminderStore.change(app.homeStore, rule, null)
            alarms.enable(false)
            alarms.refresh()
        }
    }

    @Test fun paymentAndRestore() {
        fixture()
        runBlocking {
            val saved = standalone()
            ReminderStore.change(app.homeStore, null, saved)
            val file = java.io.File.createTempFile("reminders-", ".zip", app.filesDir)
            fun password() = "fixture-reminder-backup".toCharArray()
            createBackup(app.database, {
                mapOf("dashboard" to app.homeStore.data.first(), "savings" to app.savingsStore.data.first())
            }, app.cacheDir, password(), object : BackupDestination {
                override fun read() = file.inputStream()
                override fun write() = file.outputStream()
            })
            val today = LocalDate.now()
            app.accounts.save(Account("test-cash", "Test cash", AccountType.CASH, today, Bdt(10000)))
            app.debts.open(DebtTerms("loan", "Sam", LoanDirection.LENT, Bdt(5000), Bdt(5000),
                today, future.toLocalDate(), "test-cash", false))
            val linked = standalone().copy(start = null, link = ReminderLink(ReminderKind.DEBT, "loan"))
            ReminderStore.change(app.homeStore, null, linked)
            alarms.refresh()
            alarms.refresh { future }
            val paidToken = entry(linked)!!.token
            val editToken = entry(saved)!!.token
            ui.waitUntil(15000) { alert(linked) != null && alert(saved) != null }
            val debt = app.debts.observe().first().single { it.terms.id == "loan" }
            app.debts.pay(debt, DebtPayment("receipt", today, Bdt(5000), Bdt.ZERO, account = "test-cash"))
            ui.waitUntil(15000) { alert(linked) == null }
            assertNull(alarms.target(paidToken))
            assertNull(entry(linked)?.wake)
            val changed = saved.copy(title = "Changed", start = future.toLocalDate().plusDays(1))
            ReminderStore.change(app.homeStore, saved, changed)
            ui.waitUntil(15000) { alert(saved) == null }
            assertNull(alarms.target(editToken))
            alarms.refresh { future.plusDays(1) }
            ui.waitUntil(15000) { alert(saved) != null }
            val oldToken = entry(saved)!!.token
            stageRestore(app, password()) { file.inputStream() }.replace(app)
            alarms.refresh()
            assertFalse(alarms.failed.value)
            assertNull(alarms.target(oldToken))
            assertNull(entry(linked))
            ui.waitUntil(15000) { alert(saved) == null }
            assertEquals(future.toInstant().toEpochMilli(), entry(saved)?.wake)
            alarms.enable(false)
            alarms.refresh()
            assertNull(entry(saved))
            assertNull(android.app.PendingIntent.getBroadcast(app, 0,
                Intent(app, ReminderReceiver::class.java).setAction("tick")
                    .setData(android.net.Uri.fromParts("finora-alarm", "tick", null)),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_NO_CREATE))
            file.delete()
        }
    }

    @Test fun channelRecovery() {
        fixture()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        app.startActivity(Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, app.packageName)
            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        fun toggle(block: Boolean) {
            fun find(node: android.view.accessibility.AccessibilityNodeInfo?): Boolean {
                if (node == null || node.packageName != "com.android.settings") return false
                if (node.isCheckable && node.isChecked == block && node.isEnabled) {
                    var click: android.view.accessibility.AccessibilityNodeInfo? = node
                    while (click != null && !click.isClickable) click = click.parent
                    return click?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true
                }
                return (0 until node.childCount).any { find(node.getChild(it)) }
            }
            ui.waitUntil(15000) { find(automation.rootInActiveWindow) }
            ui.waitUntil(15000) { alarms.channelBlocked == block }
        }
        toggle(true)
        alarms.enable(true)
        assertFalse(alarms.enabled.value)
        toggle(false)
        alarms.enable(true)
        runBlocking {
            alarms.refresh()
            assertTrue(alarms.enabled.value)
            assertTrue(alarms.available)
            assertTrue(prefs.all.keys.any { it.startsWith("rule:") })
            alarms.enable(false)
            alarms.refresh()
        }
    }

    @Test fun denied() {
        fixture()
        assertFalse(alarms.permitted)
        alarms.enable(true)
        assertFalse(alarms.enabled.value)
    }

    @Test fun deliver() {
        fixture()
        if (android.os.Build.VERSION.SDK_INT == 35) {
            val power = app.getSystemService(android.os.PowerManager::class.java)!!
            ui.waitUntil(10000) { power.isPowerSaveMode }
        }
        val notifications = app.getSystemService(NotificationManager::class.java)!!
        assertFalse(alarms.enabled.value)
        val tomorrow = LocalDate.now().plusDays(1).atTime(9, 0).atZone(ZoneId.systemDefault())
        val rule = Reminder(UUID.randomUUID().toString(), name, tomorrow.toLocalTime(), tomorrow.toLocalDate())
        fun entry() = Delivery.read(prefs.getString("rule:" + rule.id, null))
        fun posted() = notifications.activeNotifications.find { it.tag == rule.id }?.notification
        runBlocking {
            ReminderStore.change(app.homeStore, null, rule)
            alarms.enable(true)
            alarms.refresh()
            assertEquals(tomorrow.toInstant().toEpochMilli(), entry()?.wake)
            alarms.refresh { tomorrow }
            val token = entry()!!.token
            assertTrue(token.isNotBlank())
            alarms.refresh { tomorrow }
            assertEquals(token, entry()!!.token)
            ui.waitUntil(15000) { posted() != null }
            val item = posted()!!
            assertEquals(Notification.VISIBILITY_PRIVATE, item.visibility)
            assertEquals("Finora reminder", item.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertEquals("Open Finora to review your reminder.", item.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
            assertFalse(item.actions.any { it.title.contains(name) })
            assertEquals(2, item.actions.size)
            item.actions[0].actionIntent.send()
            ui.waitUntil(15000) { (entry()?.snooze ?: 0) > 0 && posted() == null }
            alarms.refresh { ZonedDateTime.now().plusMinutes(16) }
            ui.waitUntil(15000) { posted() != null }
            assertNotEquals(token, entry()!!.token)
            assertEquals(rule, alarms.target(entry()!!.token))

            // Resolve an actual linked record, exercise dismissal, then retire the source.
            val goal = Goal("fixture-goal", "Private goal", Bdt(10000), tomorrow.toLocalDate())
            app.goals.save(goal)
            val linked = rule.copy(id = UUID.randomUUID().toString(), start = null,
                link = ReminderLink(ReminderKind.GOAL, goal.id))
            ReminderStore.change(app.homeStore, null, linked)
            alarms.refresh()
            alarms.refresh { tomorrow }
            fun linkedPost() = notifications.activeNotifications.find { it.tag == linked.id }
            ui.waitUntil(15000) { linkedPost() != null }
            val linkToken = Delivery.read(prefs.getString("rule:" + linked.id, null))!!.token
            assertEquals(linked, alarms.target(linkToken))
            linkedPost()!!.notification.actions[1].actionIntent.send()
            ui.waitUntil(15000) { linkedPost() == null }
            assertNull(alarms.target(linkToken))
            app.goals.save(goal.copy(archived = true), goal)
            ReminderStore.change(app.homeStore, linked, null)
            alarms.refresh()
            assertFalse(prefs.contains("rule:" + linked.id))
        }
    }

    @Test fun lockedNavigation() {
        fixture()
        val raw = prefs.all.entries.single { it.key.startsWith("rule:") }.value as String
        val token = Delivery.read(raw)!!.token
        assertTrue(token.isNotBlank())
        // During intent handoff the old window can detach before the new root registers.
        fun waitFor(tag: String) = ui.waitUntil(20000) {
            ui.onAllNodesWithTag(tag).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        fun unlock() {
            waitFor("locked")
            ui.onNodeWithTag("reminder-detail").assertDoesNotExist()
            ui.onNodeWithTag("nav-home").assertDoesNotExist()
            ui.onNodeWithText(name, substring = true).assertDoesNotExist()
            ui.onNodeWithTag("unlock-pin").performScrollTo().performTextReplacement("582619")
            ui.onNodeWithTag("unlock-button").performScrollTo().performClick()
            waitFor("reminder-detail")
        }
        ActivityScenario.launch<MainActivity>(openReminder(app, token).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)).use { scenario ->
            unlock()
            ui.onNodeWithTag("reminder-detail").assertTextContains(name, substring = true)
            ui.onNodeWithText("Close reminder").performClick()
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitFor("locked")
            scenario.onActivity { it.startActivity(openReminder(app, UUID.randomUUID().toString())) }
            unlock()
            ui.onNodeWithTag("reminder-detail").assertTextContains("no longer available", substring = true)
            ui.onNodeWithText("Close reminder").performClick()
        }
        alarms.enable(false)
        runBlocking { alarms.refresh() }
        assertFalse(prefs.all.keys.any { it.startsWith("rule:") })
    }
}

// Keep this cross-window scenario on Android's real frame clock. The other
// notification tests use Compose's clock and semantics for in-process controls.
class ReminderNavigationTest : NotificationFixture() {
    private fun <T : Any> awaitWindow(message: String, timeout: Long = 20_000, read: () -> T?): T {
        val deadline = SystemClock.elapsedRealtime() + timeout
        do {
            read()?.let { return it }
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        val root = InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow
        throw AssertionError("$message, active package=${root?.packageName}, children=${root?.childCount}")
    }

    private fun awaitCondition(condition: () -> Boolean) {
        awaitWindow("Notification or focus transition timed out", 15_000) { true.takeIf { condition() } }
    }

    @Test fun unlockedNavigation() {
        fixture()
        val rule = standalone()
        val token = runBlocking {
            ReminderStore.change(app.homeStore, null, rule)
            alarms.enable(true)
            alarms.refresh()
            alarms.refresh { future }
            awaitCondition { alert(rule) != null }
            val posted = alert(rule)!!.postTime
            val current = entry(rule)!!.token
            // Process interrupted after notify(), then before notify().
            fun interrupt() = check(prefs.edit().putStringSet("unposted", setOf(current)).commit())
            interrupt()
            alarms.refresh()
            assertEquals(posted, alert(rule)!!.postTime)
            notifications.cancel(rule.id, 1)
            awaitCondition { alert(rule) == null }
            interrupt()
            alarms.refresh()
            awaitCondition { alert(rule) != null }
            assertEquals(current, entry(rule)!!.token)
            assertTrue(prefs.getStringSet("unposted", null)!!.isEmpty())
            current
        }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun AccessibilityNodeInfo.findLabel(label: String): AccessibilityNodeInfo? {
            if (isVisibleToUser && text?.contains(label) == true) return this
            for (index in 0 until childCount) {
                getChild(index)?.findLabel(label)?.let { return it }
            }
            return null
        }
        var closedWindow: Int? = null
        fun detail(expected: String, close: Boolean = true) {
            val root = awaitWindow("Expected reminder: $expected") {
                automation.rootInActiveWindow?.takeIf {
                    it.windowId != closedWindow && it.packageName == app.packageName && it.findLabel(expected) != null &&
                        it.findLabel("Close reminder") != null
                }
            }
            val snooze = root.findLabel("Snooze 15 min")
            if (!close) {
                assertNotNull(snooze)
                return
            }
            assertNull(snooze)
            assertNull(root.findLabel(name))
            closedWindow = root.windowId
            var button = requireNotNull(root.findLabel("Close reminder"))
            while (!button.isClickable) button = requireNotNull(button.parent)
            assertTrue(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        ActivityScenario.launch<MainActivity>(openReminder(app, token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)).use { scenario ->
            detail(name, close = false)
            runBlocking {
                ReminderStore.change(app.homeStore, rule, null)
                alarms.refresh()
                assertNull(alarms.target(token))
                awaitCondition { alert(rule) == null }
            }
            // Route repeat taps through Android so the OS owns pause and resume.
            fun reopen() {
                scenario.onActivity { it.startActivity(openReminder(app, token)) }
            }
            reopen()
            detail("no longer available")
            // Oreo can report no accessibility root between dialogs. Require the
            // host to regain focus and a distinct window ID on the next open.
            awaitCondition {
                var focused = false
                scenario.onActivity { focused = it.hasWindowFocus() }
                focused
            }
            reopen()
            detail("no longer available")
        }
    }
}
