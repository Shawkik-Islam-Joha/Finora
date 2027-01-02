package com.shawkikjoha.finora.lock

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

private const val length = 6

// Only the count is observable. Never put credentials in saved state or editable semantics.
private class Digits {
    private val buffer = CharArray(length)
    var count by mutableIntStateOf(0)
        private set

    fun erase() {
        if (count > 0) buffer[--count] = Char.MIN_VALUE
    }

    fun clear() {
        buffer.fill(Char.MIN_VALUE)
        count = 0
    }

    fun append(digit: Char, complete: (CharArray) -> Unit) {
        if (count >= length) return
        buffer[count++] = digit
        if (count == length) {
            val result = buffer.copyOf()
            clear()
            complete(result)
        }
    }
}

@Composable
internal fun PinPad(
    label: String, tag: String, model: LockModel, complete: (CharArray) -> Unit,
) {
    val digits = remember(tag) { Digits() }
    LifecycleResumeEffect(digits) { onPauseOrDispose { digits.clear() } }
    val view = LocalView.current
    fun ready() = !model.paused && !model.busy && model.cooldown == 0L
    val enabled = ready()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Row(Modifier.testTag(tag).semantics {
            password()
            stateDescription = "${digits.count} of $length digits entered"
        }, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(length) { index ->
                val filled = index < digits.count
                val size by animateFloatAsState(if (filled) 1f else 0.72f, label = "PIN dot")
                Spacer(Modifier.size(16.dp).scale(size).background(
                    if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    CircleShape))
            }
        }
        Box(Modifier.heightIn(min = 24.dp)) { Feedback(model) }
        Column(Modifier.widthIn(max = 320.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("123", "456", "789", " 0<").forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { key ->
                        val cell = Modifier.weight(1f).heightIn(min = 56.dp)
                        when (key) {
                            ' ' -> Spacer(cell)
                            '<' -> TextButton(
                                onClick = {
                                    if (ready()) {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                        digits.erase()
                                    }
                                },
                                enabled = enabled && digits.count > 0,
                                modifier = cell.testTag("pin-erase").semantics { contentDescription = "Delete last digit" },
                                contentPadding = PaddingValues(4.dp),
                            ) { Text("⌫", style = MaterialTheme.typography.headlineSmall) }
                            else -> FilledTonalButton(
                                onClick = {
                                    if (ready()) {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                        model.message = null
                                        digits.append(key, complete)
                                    }
                                },
                                enabled = enabled, modifier = cell.testTag("pin-key-$key"),
                                contentPadding = PaddingValues(4.dp),
                            ) { Text(key.toString(), style = MaterialTheme.typography.headlineSmall) }
                        }
                    }
                }
            }
        }
    }
}
