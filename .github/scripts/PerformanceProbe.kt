package com.shawkikjoha.finora

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo as Node
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.domain.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

// Built only in the isolated CI profile job, in the instrumentation APK.
class PerformanceProbe {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as FinoraApplication

    @Test fun everyday() {
        runBlocking {
            val day = LocalDate.of(2026, 1, 1)
            app.accounts.save(Account("c", "Cash", AccountType.CASH, day, Bdt(100000)))
            app.accounts.save(Account("s", "Savings", AccountType.SAVINGS, day, Bdt(25000)))
            val at = java.time.Instant.parse("2026-01-15T06:00:00Z").toEpochMilli()
            app.transactions.create(LedgerEntry("pay", "c", TransactionKind.INCOME, Bdt(50025), at - 2))
            app.transactions.create(LedgerEntry("tea", "c", TransactionKind.EXPENSE, Bdt(7535), at - 1), "চা, দুধ")
            app.transactions.create(LedgerEntry("move", "c", TransactionKind.TRANSFER, Bdt(20000), at, "s"))
            assertEquals(Bdt(167490), app.ledger.snapshot().summary().total)
        }
    }

    private fun find(node: Node?, match: (Node) -> Boolean): Node? {
        if (node == null || match(node)) return node
        for (i in 0 until node.childCount) find(node.getChild(i), match)?.let { return it }
        return null
    }

    private fun await(label: String, match: (Node) -> Boolean): Node {
        val end = SystemClock.elapsedRealtime() + 20000
        while (SystemClock.elapsedRealtime() < end) {
            find(instrumentation.uiAutomation.rootInActiveWindow, match)?.let { return it }
            SystemClock.sleep(25)
        }
        error("Timed out waiting for " + label)
    }

    @Test fun activity() {
        val screen = instrumentation.startActivitySync(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            var tab = await("activity tab") { it.text?.toString() == "Activity" || it.contentDescription?.toString() == "Activity" }
            while (!tab.isClickable) tab = requireNotNull(tab.parent)
            check(tab.performAction(Node.ACTION_CLICK))
            await("search box") { it.isEditable }
            val bounds = android.graphics.Rect()
            await("transaction list") { it.isScrollable }.getBoundsInScreen(bounds)
            val x = bounds.left + bounds.width() / 4
            val startY = bounds.bottom - bounds.height() / 5
            val endY = bounds.top + bounds.height() / 5
            SystemClock.sleep(500)
            var total = 0
            var janky = 0
            var longest = 0L
            var dropped = 0
            val listener = Window.OnFrameMetricsAvailableListener { _, metrics, missed ->
                val duration = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
                if (duration > metrics.getMetric(FrameMetrics.DEADLINE)) janky++
                longest = maxOf(longest, duration)
                dropped += missed
                total++
            }
            instrumentation.runOnMainSync {
                screen.window.addOnFrameMetricsAvailableListener(listener, android.os.Handler(screen.mainLooper))
            }
            repeat(5) {
                val result = instrumentation.uiAutomation.executeShellCommand("input swipe $x $startY $x $endY 600")
                val output = android.os.ParcelFileDescriptor.AutoCloseInputStream(result)
                try {
                    check(output.read() == -1)
                } finally {
                    output.close()
                }
                SystemClock.sleep(300)
            }
            instrumentation.runOnMainSync {
                screen.window.removeOnFrameMetricsAvailableListener(listener)
                check(total >= 30)
                Log.i("FinoraUI", "frames=$total missed=$janky longestMs=${longest / 1000000} dropped=$dropped")
            }
            val input = await("search") { it.isEditable }
            val args = Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "expense 9999") }
            val start = SystemClock.elapsedRealtime()
            check(input.performAction(Node.ACTION_SET_TEXT, args))
            await("single match") { it.text?.toString() == "Matches · 1" }
            Log.i("FinoraUI", "searchMs=${SystemClock.elapsedRealtime() - start}")
        } finally {
            instrumentation.runOnMainSync { screen.finish() }
        }
    }
}
