package com.shawkikjoha.finora.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.domain.*
import java.math.BigInteger
import java.time.format.DateTimeFormatter
import kotlin.math.atan2

internal val LocalChartMotion = staticCompositionLocalOf { false }
private fun BigInteger.bdt() = Bdt.formatPoisha(this)
private val monthFormat = DateTimeFormatter.ofPattern("MMM yy")

@Composable
private fun palette(): List<Color> = with(MaterialTheme.colorScheme) {
    listOf(primary, tertiary, Color(0xff32a38c), Color(0xffd9933d), secondary, Color(0xffbb7394), outline)
}

@Composable
private fun ChartFrame(title: String, content: @Composable ColumnScope.(Boolean) -> Unit) {
    var large by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                TextButton({ large = !large }, Modifier.semantics { contentDescription = (if (large) "Collapse " else "Expand ") + title }) {
                    Text(if (large) "Collapse" else "Expand")
                }
            }
            content(large)
        }
    }
}

@Composable
private fun Legend(label: String, amount: String, ink: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp)) { drawCircle(ink) }
        Spacer(Modifier.width(8.dp))
        Line(label, amount)
    }
}

@Composable
private fun Points(labels: List<String>, values: List<String>, focus: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(Int.MAX_VALUE)),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, label ->
            FilterChip(focus == i, { select(i) }, { Text(label) },
                Modifier.testTag("chart-point-$i").semantics { stateDescription = values[i] })
        }
    }
}

private fun Modifier.plot(count: Int, large: Boolean, summary: String, choose: (Int) -> Unit) =
    fillMaxWidth().height(if (large) 242.dp else 142.dp).padding(vertical = 8.dp)
        .semantics { contentDescription = summary }
        .pointerInput(count, choose) {
            detectTapGestures { choose((it.x / size.width * count).toInt().coerceIn(0, count - 1)) }
        }

@Composable
private fun marker(focus: Int): Float {
    val value by animateFloatAsState(focus.toFloat(), if (LocalChartMotion.current) tween(180) else snap(),
        label = "Selected point")
    return value
}

@Composable
internal fun MonthlyBars(series: InsightSeries, stacked: Boolean) {
    val colors = palette()
    val labels = series.months.map { it.format(monthFormat) }
    var focus by rememberSaveable(series.end.toEpochDay()) { mutableIntStateOf(5) }
    val totals = series.flows
    val peak = totals.maxOf { if (stacked) it.expenses else maxOf(it.income, it.expenses) }
    val amounts = totals.map { if (stacked) it.expenses.bdt() else "Income ${it.income.bdt()}, expenses ${it.expenses.bdt()}" }
    ChartFrame(if (stacked) "Monthly spending" else "Cash flow") { large ->
        if (peak.signum() == 0) {
            Text(if (stacked) "No spending recorded in six months." else "No income or expenses recorded in six months.")
            return@ChartFrame
        }
        Text("Six months through ${series.end}", style = MaterialTheme.typography.bodySmall)
        val selected = marker(focus)
        val guide = MaterialTheme.colorScheme.outlineVariant
        Canvas(Modifier.plot(labels.size, large, labels[focus] + " · " + amounts[focus]) { focus = it }) {
            val slot = size.width / labels.size
            drawRect(colors.first().copy(alpha = .09f), Offset(selected * slot, 0f), Size(slot, size.height))
            drawLine(guide, Offset(0f, size.height), Offset(size.width, size.height))
            totals.forEachIndexed { i, pair ->
                val x = slot * i
                if (stacked) {
                    var bottom = size.height
                    series.stacks[i].forEachIndexed { j, value ->
                        val h = size.height * value.fraction(peak)
                        bottom -= h
                        drawRect(colors[j], Offset(x + slot * .18f, bottom), Size(slot * .64f, h))
                    }
                } else {
                    listOf(pair.income, pair.expenses).forEachIndexed { j, value ->
                        val h = size.height * value.fraction(peak)
                        drawRect(colors[j], Offset(x + slot * (.15f + j * .38f), size.height - h), Size(slot * .32f, h))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { label -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(label.takeWhile { it != ' ' }, style = MaterialTheme.typography.labelSmall)
            } }
        }
        Points(labels, amounts, focus) { focus = it }
        val pair = totals[focus]
        if (stacked) {
            Line(labels[focus], pair.expenses.bdt(), true)
            val keys = series.leaders.map { series.name(it) } + "Remaining categories"
            series.stacks[focus].forEachIndexed { i, value -> Legend(keys[i], value.bdt(), colors[i]) }
        } else {
            Legend("Income", pair.income.bdt(), colors[0])
            Legend("Expenses", pair.expenses.bdt(), colors[1])
            Line("Net · " + labels[focus], pair.net.bdt(), true)
        }
        if (large) labels.forEachIndexed { i, label -> Line(label, amounts[i]) }
    }
}

@Composable
private fun Curve(values: List<BigInteger?>, focus: Int, large: Boolean, area: Boolean,
                  summary: String, select: (Int) -> Unit) {
    val scale = remember(values) { ChartScale(values) }
    val guide = MaterialTheme.colorScheme.outline
    val ink = MaterialTheme.colorScheme.primary
    val selected = marker(focus)
    Canvas(Modifier.plot(values.size, large, summary, select)) {
        val slot = size.width / values.size
        val zero = size.height * (1f - scale.height(BigInteger.ZERO))
        drawLine(guide, Offset(0f, zero), Offset(size.width, zero))
        val x = slot * (selected + .5f)
        drawLine(ink.copy(alpha = .35f), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        var prev: Offset? = null
        values.forEachIndexed { index, value ->
            val point = value?.let { Offset(slot * (index + .5f), size.height * (1f - scale.height(it))) }
            if (point != null) {
                prev?.let { last ->
                    if (area) drawPath(Path().apply {
                        moveTo(last.x, zero)
                        lineTo(last.x, last.y)
                        lineTo(point.x, point.y)
                        lineTo(point.x, zero)
                        close()
                    }, ink.copy(alpha = .16f))
                    drawLine(ink, last, point, 2.dp.toPx())
                }
                drawCircle(ink, (if (focus == index) 5.dp else 2.dp).toPx(), point)
            }
            prev = point
        }
    }
}

@Composable
internal fun WealthLines(points: List<WealthPoint>) {
    if (points.isEmpty()) return
    var funds by rememberSaveable { mutableStateOf(false) }
    var focus by rememberSaveable(points.last().date.toEpochDay()) { mutableIntStateOf(points.lastIndex) }
    val values = points.map { if (funds) it.summary.funds.poisha.toBigInteger() else it.summary.netWide }
    val amounts = values.map { it?.bdt() ?: "Incomplete" }
    val labels = points.map { it.date.format(monthFormat) }
    ChartFrame("Balance history") { large ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!funds, { funds = false }, { Text("Net worth") })
            FilterChip(funds, { funds = true }, { Text("Total funds") })
        }
        Line(points[focus].date.toString(), amounts[focus], true)
        Curve(values, focus, large, false, labels[focus] + " · " + amounts[focus]) { focus = it }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { label -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(label.takeWhile { it != ' ' }, style = MaterialTheme.typography.labelSmall)
            } }
        }
        Points(labels, amounts, focus) { focus = it }
        if (values.contains(null)) Text("Gaps indicate missing valuations.")
        if (!funds && points[focus].staleMetalIds.isNotEmpty()) Text("Some metal prices are over 30 days old.")
        if (large) points.forEachIndexed { i, p -> Line(p.date.toString(), amounts[i]) }
        Text("Month ends and selected date, reconstructed from the current ledger.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun CategoryChart(rows: List<InsightCategory>, income: Boolean, selected: Int?, select: (Int?) -> Unit) {
    val total = rows.sumOf { it.total }
    val colors = palette()
    val track = MaterialTheme.colorScheme.surfaceVariant
    var percent by rememberSaveable { mutableStateOf(false) }
    val shares = remember(rows) { rows.map { it.total.fraction(total) } }
    ChartFrame(if (income) "Income by category" else "Spending by category") { large ->
        if (total.signum() <= 0) {
            Text("No entries recorded for this period.")
            return@ChartFrame
        }
        Line("Total", total.bdt(), true)
        val summary = rows.getOrNull(selected ?: -1)?.let { it.label + " · " + it.total.bdt() }
            ?: "Largest category · " + rows.first().label + " · " + rows.first().total.rateOf(total)
        Canvas(Modifier.align(Alignment.CenterHorizontally).size(if (large) 248.dp else 168.dp)
            .padding(16.dp).semantics { contentDescription = summary }
            .pointerInput(shares, selected, income) {
                detectTapGestures { tap ->
                    val dx = tap.x - size.width / 2f
                    val dy = tap.y - size.height / 2f
                    val radius = minOf(size.width, size.height) / 2f
                    val distance = kotlin.math.sqrt(dx * dx + dy * dy)
                    if (distance > radius + 14.dp.toPx() || (!income && distance < radius - 14.dp.toPx())) {
                        select(null)
                        return@detectTapGestures
                    }
                    var fraction = ((atan2(dy, dx) / (2 * Math.PI) + 1.25) % 1).toFloat()
                    val index = shares.indexOfFirst { fraction -= it; fraction < 0 }.let { if (it < 0) rows.lastIndex else it }
                    select(index.takeUnless { it == selected })
                }
            }) {
            var angle = -90f
            shares.forEachIndexed { i, share ->
                val sweep = share * 360
                val color = colors[i % colors.size].copy(alpha = if (selected == null || selected == i) 1f else .35f)
                drawArc(color, angle, sweep, income, style = if (income) Fill else Stroke((if (selected == i) 28.dp else 21.dp).toPx()))
                angle += sweep
            }
        }
        Text(summary, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Show percentages", Modifier.weight(1f))
            Switch(percent, { percent = it }, Modifier.semantics { contentDescription = "Show percentages" })
        }
        if (selected != null) TextButton({ select(null) }) { Text("Clear category filter") }
        rows.take(if (large) rows.size else 5).forEachIndexed { index, row ->
            val color = colors[index % colors.size]
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("category-rank-$index")
                .selectable(selected == index, onClick = { select(index.takeUnless { it == selected }) })
                .padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Legend(row.label, if (percent) row.total.rateOf(total) ?: "—" else row.total.bdt(), color)
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    drawRect(track)
                    drawRect(color, size = Size(size.width * shares[index], size.height))
                }
            }
        }
        if (rows.size > 5 && !large) Text("Expand to see all ${rows.size} categories.")
        Text("Choose a category to filter the daily chart.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun DailyChart(series: InsightSeries, income: Boolean, category: InsightCategory?) {
    val rows = if (income) series.income else series.expenses
    val days = remember(rows, category) {
        category?.days ?: List(series.end.dayOfMonth) { index -> rows.sumOf { it.days[index] } }
    }
    val cumulative = remember(days) { days.runningFold(BigInteger.ZERO, BigInteger::add).drop(1) }
    var focus by rememberSaveable(series.end.toEpochDay()) { mutableIntStateOf(days.lastIndex) }
    val peak = days.maxOrNull() ?: BigInteger.ZERO
    val ink = MaterialTheme.colorScheme.primary
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val start = series.end.withDayOfMonth(1)
    val gap = start.dayOfWeek.value - 1
    ChartFrame(if (income) "Daily income" else "Daily spending") { large ->
        Text(category?.label ?: "All categories", Modifier.testTag("daily-category"))
        Line(start.plusDays(focus.toLong()).toString(), days[focus].bdt(), true)
        Line("Month to date", cumulative[focus].bdt())
        Curve(cumulative, focus, large, true, "Cumulative through day ${focus + 1} · ${cumulative[focus].bdt()}") { focus = it }
        Text("Deeper color means a larger daily amount. Blank shading means no entries.",
            style = MaterialTheme.typography.bodySmall)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row {
                listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach {
                    Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                        Text(it, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            repeat((gap + days.size + 6) / 7) { week ->
                Row {
                    repeat(7) { column ->
                        val i = week * 7 + column - gap
                        if (i !in days.indices) Spacer(Modifier.size(48.dp))
                        else {
                            val color = androidx.compose.ui.graphics.lerp(base, ink, days[i].fraction(peak) * .48f)
                            val label = start.plusDays(i.toLong()).toString() + " · " + days[i].bdt()
                            Surface(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("heat-${i+1}")
                                .selectable(i == focus, onClick = { focus = i }).semantics { contentDescription = label }
                                .padding(3.dp), shape = MaterialTheme.shapes.small,
                                color = if (focus == i) ink else color,
                                contentColor = if (focus == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
                                Box(contentAlignment = Alignment.Center) { Text((i + 1).toString(), style = MaterialTheme.typography.labelMedium) }
                            }
                        }
                    }
                }
            }
        }
        if (large) days.forEachIndexed { i, amount -> Line(start.plusDays(i.toLong()).toString(), amount.bdt()) }
    }
}

@Composable
internal fun BudgetRing(label: String, spent: BigInteger, limit: BigInteger, remaining: BigInteger) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val ink = if (remaining.signum() < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    ChartFrame(label) { large ->
        val ratio = spent.rateOf(limit) ?: "No limit available"
        if (limit.signum() > 0) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(if (large) 194.dp else 126.dp).padding(10.dp)) {
                    val stroke = Stroke(12.dp.toPx())
                    drawCircle(track, style = stroke)
                    drawArc(ink, -90f, 360f * spent.fraction(limit), false, style = stroke)
                }
                if (ratio.length <= 6) Text(ratio, style = MaterialTheme.typography.titleMedium)
            }
        }
        Line("Used", ratio)
        Line("Spent", spent.bdt())
        Line("Limit", limit.bdt())
        Line(if (remaining.signum() < 0) "Over budget" else "Remaining", remaining.abs().bdt(), true)
    }
}
