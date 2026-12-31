package com.shawkikjoha.finora.ui.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.shawkikjoha.finora.R

// Keep the source row mounted until drop. The neighboring rows yield their space
// as the handle crosses them, even with wrapped labels or a scrolling viewport.
private class SectionDrag(val source: Int, val initialScroll: Int, val startY: Float) {
    var travel by mutableFloatStateOf(0f)
    fun offset(scroll: ScrollState) = travel + scroll.value - initialScroll
}

internal fun dropIndex(source: Int, delta: Float, heights: List<Int>): Int {
    var index = source
    var remaining = kotlin.math.abs(delta)
    val step = if (delta < 0) -1 else 1
    while (index + step in heights.indices) {
        val size = heights[index + step]
        if (size <= 0 || remaining < size / 2f) break
        remaining -= size
        index += step
    }
    return index
}

@Composable
internal fun SectionOrder(draft: HomeSettings, scroll: ScrollState, viewportTop: Float, change: (HomeSettings) -> Unit) {
    val heights = remember { mutableStateMapOf<HomeSection, Int>() }
    val sizes = draft.order.map { heights[it] ?: 0 }
    var drag by remember(draft.order) { mutableStateOf<SectionDrag?>(null) }
    val active = drag
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    val latest by rememberUpdatedState(draft)
    val currentSizes by rememberUpdatedState(sizes)
    val target = active?.let { dropIndex(it.source, it.offset(scroll), sizes) }
    LaunchedEffect(active) {
        if (active == null) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (drag === active) {
            val frame = withFrameNanos { it }
            val seconds = ((frame - previous) / 1e9f).coerceAtMost(.04f)
            previous = frame
            val y = active.startY + active.travel
            val speed = when {
                y < edge -> (y - edge) / edge
                y > scroll.viewportSize - edge -> (y - scroll.viewportSize + edge) / edge
                else -> 0f
            }.coerceIn(-1f, 1f)
            if (speed != 0f) scroll.scrollBy(speed * edge * 12 * seconds)
        }
    }
    Column {
        draft.order.forEachIndexed { index, section ->
            key(section) {
                val name = stringResource(section.label())
                val visible = section !in draft.disabled
                val moving = active?.source == index
                val shift = when {
                    active == null || target == null -> 0f
                    moving -> active.offset(scroll)
                    index > active.source && index <= target -> -sizes[active.source].toFloat()
                    index < active.source && index >= target -> sizes[active.source].toFloat()
                    else -> 0f
                }
                val up = stringResource(R.string.home_up, name)
                val down = stringResource(R.string.home_down, name)
                fun move(by: Int): Boolean {
                    if (index + by !in draft.order.indices || drag != null) return false
                    change(draft.move(section, by))
                    return true
                }
                Row(Modifier.fillMaxWidth().onSizeChanged { heights[section] = it.height }
                    .zIndex(if (moving) 1f else 0f)
                    .graphicsLayer { translationY = shift }
                    .background(if (moving) MaterialTheme.colorScheme.secondaryContainer else
                        androidx.compose.ui.graphics.Color.Transparent, MaterialTheme.shapes.medium),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).heightIn(min = 48.dp).testTag("section-" + section.name)
                        .semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction(up) { move(-1) })
                                if (index < draft.order.lastIndex) add(CustomAccessibilityAction(down) { move(1) })
                            }
                        }
                        .toggleable(visible, enabled = active == null, role = Role.Checkbox) { checked ->
                            change(draft.copy(disabled =
                                if (checked) draft.disabled - section else draft.disabled + section))
                        }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(visible, null, Modifier.padding(end = 12.dp))
                        Text(name)
                    }
                    var top by remember { mutableFloatStateOf(0f) }
                    val viewport by rememberUpdatedState(viewportTop)
                    Box(Modifier.size(48.dp).testTag("drag-" + section.name)
                        .onGloballyPositioned { top = it.positionInRoot().y }
                        .onKeyEvent {
                            it.type == KeyEventType.KeyDown && when (it.key) {
                                Key.DirectionUp -> move(-1)
                                Key.DirectionDown -> move(1)
                                else -> false
                            }
                        }.focusable()
                        .pointerInput(draft.order) {
                            detectVerticalDragGestures(
                                onDragStart = { pos -> drag = SectionDrag(index, scroll.value, top + pos.y - viewport) },
                                onDragCancel = { drag = null },
                                onDragEnd = {
                                    val session = drag
                                    drag = null
                                    if (session != null) {
                                        val to = dropIndex(index, session.offset(scroll), currentSizes)
                                        change(latest.move(section, to - index))
                                    }
                                },
                            ) { event, dy ->
                                event.consume()
                                drag?.let { it.travel += dy }
                            }
                        }, contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_drag_handle), stringResource(R.string.home_drag, name),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
