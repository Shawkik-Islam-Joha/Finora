package com.shawkikjoha.finora

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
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

class NotificationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FinoraApplication
    private val alarms get() = app.reminderAlarms
    private val prefs get() = app.getSharedPreferences("local-delivery", Context.MODE_PRIVATE)
    private val name = "Private payment 781"
    private fun fixture() = org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("lockFixture") == "yes")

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
