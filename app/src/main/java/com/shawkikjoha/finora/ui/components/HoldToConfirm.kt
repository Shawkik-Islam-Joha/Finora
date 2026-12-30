package com.shawkikjoha.finora.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

private const val HOLD_NANOS = 1_000_000_000L

@Composable
internal fun HoldToConfirm(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String = "Hold to delete",
    onConfirm: () -> Unit,
) {
    val confirm by rememberUpdatedState(onConfirm)
    var press by remember(enabled) { mutableStateOf<Any?>(null) }
    var fraction by remember(enabled) { mutableFloatStateOf(0f) }
    fun cancel() {
        press = null
        fraction = 0f
    }
    LifecycleResumeEffect(Unit) { onPauseOrDispose { cancel() } }
    // Frame time keeps the safety interval independent of the system animation scale.
    LaunchedEffect(press, enabled) {
        val token = press ?: return@LaunchedEffect
        val start = withFrameNanos { it }
        while (press === token) {
            val elapsed = withFrameNanos { it } - start
            if (press !== token) break
            fraction = (elapsed.toFloat() / HOLD_NANOS).coerceIn(0f, 1f)
            if (elapsed >= HOLD_NANOS) {
                cancel()
                confirm()
                break
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val input = if (!enabled) Modifier.semantics { disabled() } else Modifier
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val token = Any()
                press = token
                try {
                    while (press === token) {
                        val event = awaitPointerEvent()
                        val change = event.changes.singleOrNull() ?: break
                        val pos = change.position
                        if (change.id != down.id || !change.pressed || change.isConsumed ||
                            pos.x < 0 || pos.y < 0 || pos.x >= size.width || pos.y >= size.height) break
                        change.consume()
                    }
                } finally {
                    if (press === token) cancel()
                }
            }
        }
        .onFocusChanged { if (!it.isFocused && press is Key) cancel() }
        .onKeyEvent { event ->
            if (event.key !in listOf(Key.Enter, Key.Spacebar, Key.DirectionCenter)) false
            else {
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) press = event.key
                if (event.type == KeyEventType.KeyUp && press == event.key) cancel()
                true
            }
        }
        .focusable()
    Surface(modifier.then(input).semantics(mergeDescendants = true) {
        role = Role.Button
        stateDescription = "Hold for one second"
        if (enabled) onLongClick(label) { cancel(); confirm(); true }
    }, shape = MaterialTheme.shapes.extraLarge, color = colors.errorContainer) {
        Box(Modifier.heightIn(min = 48.dp).drawBehind {
            drawRect(colors.onErrorContainer.copy(alpha = .14f), size = Size(size.width * fraction, size.height))
            drawRect(colors.onErrorContainer, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 4.dp.toPx()),
                size = Size(size.width * fraction, 4.dp.toPx()))
        }.padding(horizontal = 20.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, color = colors.onErrorContainer, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun FormConfirmation(
    destructive: Boolean, enabled: Boolean, modifier: Modifier = Modifier, textOnly: Boolean = false,
    onClick: () -> Unit, content: @Composable RowScope.() -> Unit,
) {
    if (destructive) HoldToConfirm(modifier, enabled, "Hold to confirm", onClick)
    else if (textOnly) TextButton(onClick, modifier, enabled, content = content)
    else Button(onClick, modifier, enabled, content = content)
}
