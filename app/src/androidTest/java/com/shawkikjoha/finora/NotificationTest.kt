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
import com.shawkikjoha.finora.domain.Reminder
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

    @Test fun deliver() {
        fixture()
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
            assertFalse(item.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains(name))
            assertEquals(2, item.actions.size)
            item.actions[0].actionIntent.send()
            ui.waitUntil(15000) { (entry()?.snooze ?: 0) > 0 && posted() == null }
            alarms.refresh { ZonedDateTime.now().plusMinutes(16) }
            ui.waitUntil(15000) { posted() != null }
            assertNotEquals(token, entry()!!.token)
            assertEquals(rule, alarms.target(entry()!!.token))
        }
    }

    @Test fun lockedNavigation() {
        fixture()
        val raw = prefs.all.entries.single { it.key.startsWith("rule:") }.value as String
        val token = Delivery.read(raw)!!.token
        assertTrue(token.isNotBlank())
        fun waitFor(tag: String) = ui.waitUntil(20000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        fun unlock() {
            waitFor("locked")
            ui.onNodeWithTag("reminder-detail").assertDoesNotExist()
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
