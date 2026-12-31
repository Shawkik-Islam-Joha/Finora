package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.currencyStyle

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.MoneyText
import com.shawkikjoha.finora.ui.theme.LocalFinanceColors
import com.shawkikjoha.finora.ui.theme.onSurfaceOf
import java.math.BigInteger
import java.time.format.DateTimeFormatter
import kotlin.math.atan2

private fun BigInteger.bdt() = displayPoisha(this)
private val monthFormat = DateTimeFormatter.ofPattern("MMM yy")

@Composable
internal fun insightPalette(): List<Color> {
    val scheme = MaterialTheme.colorScheme
    val finance = LocalFinanceColors.current
    return listOf(scheme.primary, scheme.tertiary, finance.income, finance.warning,
        scheme.secondary, finance.transfer, scheme.outline).map { it.onSurfaceOf(scheme.surfaceContainer) }
}

@Composable
internal fun ChartFrame(title: String, content: @Composable ColumnScope.(Boolean) -> Unit) {
    var large by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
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
internal fun ChartLegend(label: String, amount: String, ink: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp)) { drawCircle(ink) }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) { Line(label, amount) }
    }
}

@Composable
private fun SelectionValue(label: String, value: String, focus: Int, count: Int, select: (Int) -> Unit,
                           ink: Color = LocalContentColor.current) {
    // Explicit 48dp step controls complement direct touch/scrub and TalkBack actions.
    @Composable fun Controls() {
        Row {
            IconButton({ select(focus - 1) }, enabled = focus > 0,
                modifier = Modifier.testTag("chart-previous").semantics { contentDescription = "Previous point" }) {
                Text("‹", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clearAndSetSemantics {})
            }
            IconButton({ select(focus + 1) }, enabled = focus < count - 1,
                modifier = Modifier.testTag("chart-next").semantics { contentDescription = "Next point" }) {
                Text("›", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clearAndSetSemantics {})
            }
        }
    }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (fontScale > 1.3f || maxWidth < 260.dp) {
            Column {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(value, ink, MaterialTheme.typography.headlineSmall, Modifier.testTag("chart-selected-value"))
                Box(Modifier.align(Alignment.End)) { Controls() }
            }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(value, ink, MaterialTheme.typography.headlineSmall, Modifier.testTag("chart-selected-value"))
            }
            Controls()
        }
    }
}

@Composable
private fun marker(focus: Int): Float {
    // Compose animation respects the system MotionDurationScale (including 0x).
    val value by animateFloatAsState(focus.toFloat(), tween(160), label = "Selected point")
    return value
}

@Composable
private fun Plot(
    axis: PlotAxis, labels: List<String>, focus: Int, large: Boolean, summary: String,
    tag: String, choose: (Int) -> Unit, draw: DrawScope.() -> Unit,
) {
    val select by rememberUpdatedState(choose)
    val guide = MaterialTheme.colorScheme.outlineVariant
    val baseline = MaterialTheme.colorScheme.outline
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val count = labels.size
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val height = (if (large) 236.dp else 148.dp) * fontScale.coerceAtMost(1.5f)
    val inset = 10.dp * fontScale
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.widthIn(max = 110.dp)) {
            Text(currencyStyle.mark, style = MaterialTheme.typography.labelSmall, color = muted)
            Column(Modifier.height(height), verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End) {
                axis.ticks.forEach { tick ->
                    Text(axisAmount(tick), style = MaterialTheme.typography.labelSmall, color = muted,
                        maxLines = 1, textAlign = TextAlign.End)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Spacer(Modifier.height(16.dp * fontScale))
            Canvas(Modifier.fillMaxWidth().height(height).padding(vertical = inset)
                .testTag(tag).semantics {
                    contentDescription = summary
                    customActions = buildList {
                        if (focus > 0) add(CustomAccessibilityAction("Previous point") { select(focus - 1); true })
                        if (focus < count - 1) add(CustomAccessibilityAction("Next point") { select(focus + 1); true })
                    }
                }
                .pointerInput(count) {
                    detectTapGestures { select(chartIndex(it.x, size.width.toFloat(), count)) }
                }
                .pointerInput(count) {
                    detectHorizontalDragGestures(onDragStart = { select(chartIndex(it.x, size.width.toFloat(), count)) }) { change, _ ->
                        select(chartIndex(change.position.x, size.width.toFloat(), count))
                    }
                }) {
                axis.ticks.forEach { tick ->
                    val y = size.height * (1f - axis.height(tick))
                    drawLine(if (tick.signum() == 0) baseline else guide, Offset(0f, y), Offset(size.width, y))
                }
                draw()
            }
            // Labels use the same slot centers as the data. Thin labels on narrow screens.
            BoxWithConstraints(Modifier.fillMaxWidth().height(20.dp * fontScale)) {
                val slot = maxWidth / count
                val labelWidth = minOf(maxWidth, maxOf(slot, 44.dp * fontScale))
                val stride = if (slot.value > 0f) maxOf(1, kotlin.math.ceil((labelWidth / slot).toDouble()).toInt()) else count
                labels.forEachIndexed { i, label ->
                    if (i % stride == 0) {
                        val left = (slot * (i + .5f) - labelWidth / 2).coerceIn(0.dp, maxWidth - labelWidth)
                        Text(label, Modifier.offset(x = left).width(labelWidth),
                            style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                            color = if (focus == i) primary else muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private fun InsightSeries.bucketLabel(i: Int): String {
    val first = buckets.getOrNull(i) ?: start.plusDays(i.toLong())
    val last = if (buckets.isEmpty()) first else buckets.getOrNull(i + 1)?.minusDays(1) ?: end
    return if (first == last) chartDate(first) else chartDate(first) + " – " + chartDate(last)
}

private fun shortDate(day: java.time.LocalDate) = day.format(DateTimeFormatter.ofPattern("d MMM"))

@Composable
internal fun MonthlyBars(series: InsightSeries, stacked: Boolean, incomeOnly: Boolean = false) {
    val colors = insightPalette()
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val finance = LocalFinanceColors.current
    val cashColors = listOf(finance.income.onSurfaceOf(surface), finance.expense.onSurfaceOf(surface))
    val ranged = series.buckets.isNotEmpty()
    val labels = if (ranged) series.buckets.indices.map { series.bucketLabel(it) } else series.months.map { it.format(monthFormat) }
    val ticks = if (ranged) series.buckets.map(::shortDate) else labels.map { it.substringBefore(' ') }
    var selectedIndex by rememberSaveable(series.start, series.end) { mutableIntStateOf(labels.lastIndex) }
    val focus = selectedIndex.coerceIn(labels.indices)
    val totals = series.flows
    val values = totals.flatMap { if (stacked) listOf(it.expenses) else if (incomeOnly) listOf(it.income) else listOf(it.income, it.expenses) }
    val peak = values.maxOrNull() ?: BigInteger.ZERO
    val amounts = totals.map { if (stacked) it.expenses.bdt() else if (incomeOnly) it.income.bdt()
        else "Income ${it.income.bdt()}, expenses ${it.expenses.bdt()}" }
    val title = if (stacked) "Spending trend" else if (incomeOnly) "Income trend" else "Cash flow"
    ChartFrame(title) { large ->
        if (ranged) {
            val income = totals.sumOf { it.income }
            val expense = totals.sumOf { it.expenses }
            if (!stacked && !incomeOnly) {
                Line("Period income", income.bdt())
                Line("Period expenses", expense.bdt())
                Line("Net cash flow", (income - expense).bdt(), true)
            } else Line("Period total", (if (stacked) expense else income).bdt(), true)
        } else Text("Six months through ${chartDate(series.end)}", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (peak.signum() == 0) {
            Text("No recorded ${if (stacked) "spending" else if (incomeOnly) "income" else "income or expenses"} in this period.")
            return@ChartFrame
        }
        val pair = totals[focus]
        val net = if (stacked) pair.expenses else if (incomeOnly) pair.income else pair.net
        SelectionValue(labels[focus] + if (!stacked && !incomeOnly) " · Net cash flow" else "", net.bdt(),
            focus, labels.size, { selectedIndex = it }, if (stacked || incomeOnly) LocalContentColor.current else
                if (net.signum() < 0) cashColors[1] else if (net.signum() > 0) cashColors[0] else LocalContentColor.current)
        val selected = marker(focus)
        val axis = remember(values) { PlotAxis(values) }
        val highlight = MaterialTheme.colorScheme.primary.copy(alpha = .12f)
        Plot(axis, ticks, focus, large, labels[focus] + " · " + amounts[focus] + if (!stacked && !incomeOnly) " · Net " + net.bdt() else "",
            if (stacked) "spending-plot" else if (incomeOnly) "income-plot" else "cash-flow-plot", { selectedIndex = it }) {
            val slot = size.width / labels.size
            drawRoundRect(highlight, Offset(selected * slot + slot * .04f, 0f),
                Size(slot * .92f, size.height), CornerRadius(8.dp.toPx()))
            totals.forEachIndexed { i, flow ->
                val x = slot * i
                if (stacked) {
                    val h = size.height * axis.height(flow.expenses)
                    if (h > 0f) {
                        val left = x + slot * .18f
                        val width = slot * .64f
                        val top = size.height - h
                        val radius = minOf(6.dp.toPx(), width / 2f, h / 2f)
                        val shape = Path().apply { addRoundRect(RoundRect(left, top, left + width, size.height, CornerRadius(radius))) }
                        clipPath(shape) {
                            var bottom = size.height
                            series.stacks[i].forEachIndexed { j, value ->
                                val segment = size.height * axis.height(value)
                                bottom -= segment
                                drawRect(colors[j], Offset(left, bottom), Size(width, segment))
                            }
                        }
                    }
                } else {
                    val parts = if (incomeOnly) listOf(flow.income) else listOf(flow.income, flow.expenses)
                    parts.forEachIndexed { j, value ->
                        val h = size.height * axis.height(value)
                        val w = if (incomeOnly) slot * .58f else slot * .32f
                        val left = x + slot * (if (incomeOnly) .21f else .15f + j * .38f)
                        if (h > 0f) drawRoundRect(cashColors[j], Offset(left, size.height - h), Size(w, h),
                            CornerRadius(minOf(6.dp.toPx(), w / 2f, h / 2f)))
                    }
                }
            }
        }
        if (stacked) {
            val keys = series.leaders.map { series.name(it) } + "Remaining categories"
            series.stacks[focus].forEachIndexed { i, value -> ChartLegend(keys[i], value.bdt(), colors[i]) }
        } else if (!incomeOnly) {
            ChartLegend("Income", pair.income.bdt(), cashColors[0])
            ChartLegend("Expenses", pair.expenses.bdt(), cashColors[1])
        }
        if (large) {
            HorizontalDivider()
            labels.forEachIndexed { i, label -> Line(label, amounts[i]) }
        }
    }
}

@Composable
private fun Curve(values: List<BigInteger?>, labels: List<String>, focus: Int, large: Boolean,
                  summary: String, tag: String, select: (Int) -> Unit) {
    val axis = remember(values) { PlotAxis(values) }
    val ink = MaterialTheme.colorScheme.primary.onSurfaceOf(MaterialTheme.colorScheme.surfaceContainer)
    val selected = marker(focus)
    Plot(axis, labels, focus, large, summary, tag, select) {
        val slot = size.width / values.size
        val zero = size.height * (1f - axis.height(BigInteger.ZERO))
        val x = slot * (selected + .5f)
        drawLine(ink.copy(alpha = .4f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        var prev: Offset? = null
        values.forEachIndexed { index, value ->
            val point = value?.let { Offset(slot * (index + .5f), size.height * (1f - axis.height(it))) }
            if (point != null) {
                prev?.let { last ->
                    drawPath(Path().apply {
                        moveTo(last.x, zero); lineTo(last.x, last.y); lineTo(point.x, point.y); lineTo(point.x, zero); close()
                    }, Brush.verticalGradient(listOf(ink.copy(alpha = .20f), ink.copy(alpha = .04f))))
                    drawLine(ink, last, point, 3.dp.toPx(), cap = StrokeCap.Round)
                }
                if (focus == index) drawCircle(ink.copy(alpha = .20f), 9.dp.toPx(), point)
                drawCircle(ink, (if (focus == index) 5.dp else 2.dp).toPx(), point)
            }
            prev = point // never connect through incomplete valuations
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WealthLines(points: List<WealthPoint>) {
    if (points.isEmpty()) return
    var funds by rememberSaveable { mutableStateOf(false) }
    var selectedIndex by rememberSaveable(points.first().date, points.last().date) { mutableIntStateOf(points.lastIndex) }
    val focus = selectedIndex.coerceIn(points.indices)
    val values = points.map { if (funds) it.summary.funds.poisha.toBigInteger() else it.summary.netWide }
    val amounts = values.map { it?.bdt() ?: "Incomplete" }
    val labels = points.map { shortDate(it.date) }
    ChartFrame("Balance history") { large ->
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Net worth", "Total funds").forEachIndexed { i, label ->
                SegmentedButton(selected = funds == (i == 1), onClick = { funds = i == 1 },
                    shape = SegmentedButtonDefaults.itemShape(i, 2), label = { Text(label) })
            }
        }
        SelectionValue(chartDate(points[focus].date), amounts[focus], focus, points.size, { selectedIndex = it })
        Curve(values, labels, focus, large,
            chartDate(points[focus].date) + " · " + amounts[focus], "balance-plot") { selectedIndex = it }
        if (values.contains(null)) Text("Gaps indicate missing valuations.")
        if (!funds && points[focus].staleMetalIds.isNotEmpty()) Text("Some metal prices are over 30 days old.")
        if (large) points.forEachIndexed { i, p -> Line(chartDate(p.date), amounts[i]) }
        Text("End-of-day balances from the current ledger. Today shows the latest balance.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun InsightDonut(
    labels: List<String>, values: List<BigInteger>, colors: List<Color>, selected: Int?, select: (Int?) -> Unit,
    large: Boolean, totalLabel: String,
) {
    val total = values.sumOf { it }
    if (total.signum() <= 0) return
    val shares = remember(values) { values.map { it.fraction(total) } }
    val caption = selected?.let(labels::getOrNull) ?: totalLabel
    val amount = selected?.let(values::getOrNull) ?: total
    val selectLatest by rememberUpdatedState(select)
    val selectedLatest by rememberUpdatedState(selected)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(if (large) 248.dp else 200.dp).padding(16.dp)
            .semantics { contentDescription = "$caption · ${amount.bdt()}" }
            .pointerInput(shares) {
                detectTapGestures { tap ->
                    val dx = tap.x - size.width / 2f
                    val dy = tap.y - size.height / 2f
                    val radius = minOf(size.width, size.height) / 2f - 14.dp.toPx()
                    val distance = kotlin.math.sqrt(dx * dx + dy * dy)
                    if (kotlin.math.abs(distance - radius) > 18.dp.toPx()) {
                        selectLatest(null)
                    } else {
                        var fraction = ((atan2(dy, dx) / (2 * Math.PI) + 1.25) % 1).toFloat()
                        val i = shares.indexOfFirst { fraction -= it; fraction < 0 }
                        selectLatest(i.takeIf { it >= 0 && it != selectedLatest })
                    }
                }
            }) {
            val margin = 14.dp.toPx()
            val diameter = size.minDimension - 2 * margin
            if (diameter <= 0) return@Canvas
            val origin = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            var angle = -90f
            shares.forEachIndexed { i, share ->
                val sweep = share * 360f
                val gap = if (shares.size == 1) 0f else minOf(3f, sweep * .25f)
                val color = colors[i % colors.size].copy(alpha = if (selected == null || selected == i) 1f else .35f)
                if (sweep > 0f) drawArc(color, angle + gap / 2, sweep - gap, false, origin, Size(diameter, diameter),
                    style = Stroke((if (selected == i) 28.dp else 22.dp).toPx()))
                angle += sweep
            }
        }
        // Keep full, arbitrarily long amounts outside the ring so they never clip.
        if (LocalDensity.current.fontScale <= 1.3f) Column(Modifier.widthIn(max = if (large) 124.dp else 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(selected?.let { values.getOrNull(it)?.rateOf(total) } ?: "Total",
                style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
            val compact = currencyStyle.prefix + axisAmount(amount)
            Text(compact, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    MoneyText(amount.bdt(), LocalContentColor.current, MaterialTheme.typography.titleLarge)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryChart(rows: List<InsightCategory>, income: Boolean, selected: Int?, select: (Int?) -> Unit) {
    val total = rows.sumOf { it.total }
    val colors = insightPalette()
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    var percent by rememberSaveable { mutableStateOf(false) }
    val shares = remember(rows) { rows.map { it.total.fraction(total) } }
    ChartFrame(if (income) "Income by category" else "Spending by category") { large ->
        if (total.signum() <= 0) {
            Text("No entries recorded for this period.")
            return@ChartFrame
        }
        InsightDonut(rows.map { it.label }, rows.map { it.total }, colors, selected, select, large,
            if (income) "Total income" else "Total spending")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Amount", "Share").forEachIndexed { i, label ->
                SegmentedButton(selected = percent == (i == 1), onClick = { percent = i == 1 },
                    shape = SegmentedButtonDefaults.itemShape(i, 2), label = { Text(label) })
            }
        }
        if (selected != null) TextButton({ select(null) }) { Text("Clear category filter") }
        rows.take(if (large) rows.size else 5).forEachIndexed { index, row ->
            val color = colors[index % colors.size]
            Surface(shape = MaterialTheme.shapes.medium,
                color = if (selected == index) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("category-rank-$index")
                    .selectable(selected == index, onClick = { select(index.takeUnless { it == selected }) })) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChartLegend(row.label, if (percent) row.total.rateOf(total) ?: "—" else row.total.bdt(), color)
                    Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                        drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
                        drawRoundRect(color, size = Size(size.width * shares[index], size.height),
                            cornerRadius = CornerRadius(size.height / 2))
                    }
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
        category?.days ?: List(rows.firstOrNull()?.days?.size ?: 0) { index -> rows.sumOf { it.days[index] } }
    }
    if (days.isEmpty()) return
    val cumulative = remember(days) { days.runningFold(BigInteger.ZERO, BigInteger::add).drop(1) }
    var selectedIndex by rememberSaveable(series.start, series.end) { mutableIntStateOf(days.lastIndex) }
    val focus = selectedIndex.coerceIn(days.indices)
    val peak = days.maxOrNull() ?: BigInteger.ZERO
    val ink = MaterialTheme.colorScheme.primary
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val start = series.start
    val grouped = series.end.toEpochDay() - start.toEpochDay() + 1 > days.size
    val dates = series.buckets.ifEmpty { days.indices.map { start.plusDays(it.toLong()) } }
    val gap = start.dayOfWeek.value - 1
    ChartFrame(if (grouped) "Cumulative trend" else if (income) "Daily income" else "Daily spending") { large ->
        Text(category?.label ?: "All categories", Modifier.testTag("daily-category"))
        SelectionValue(series.bucketLabel(focus), days[focus].bdt(), focus, days.size, { selectedIndex = it })
        Line("Running total", cumulative[focus].bdt())
        Curve(cumulative, dates.map(::shortDate), focus, large,
            "Cumulative · ${series.bucketLabel(focus)} · ${cumulative[focus].bdt()}", "daily-plot") { selectedIndex = it }
        if (grouped) {
            if (large) days.forEachIndexed { i, amount -> Line(series.bucketLabel(i), amount.bdt()) }
            return@ChartFrame
        }
        Text("Deeper color means a larger daily amount. Blank shading means no entries.", style = MaterialTheme.typography.bodySmall)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row {
                listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach {
                    Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) { Text(it, style = MaterialTheme.typography.labelSmall) }
                }
            }
            repeat((gap + days.size + 6) / 7) { week ->
                Row {
                    repeat(7) { column ->
                        val i = week * 7 + column - gap
                        if (i !in days.indices) Spacer(Modifier.size(48.dp))
                        else {
                            val color = androidx.compose.ui.graphics.lerp(base, ink, days[i].fraction(peak) * .48f)
                            val label = chartDate(start.plusDays(i.toLong())) + " · " + days[i].bdt()
                            Surface(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("heat-${i+1}")
                                .selectable(i == focus, onClick = { selectedIndex = i }).semantics { contentDescription = label }
                                .padding(3.dp), shape = MaterialTheme.shapes.small,
                                color = if (focus == i) ink else color,
                                contentColor = if (focus == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.onSurfaceOf(color)) {
                                Box(contentAlignment = Alignment.Center) { Text(dates[i].dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium) }
                            }
                        }
                    }
                }
            }
        }
        if (large) days.forEachIndexed { i, amount -> Line(chartDate(start.plusDays(i.toLong())), amount.bdt()) }
    }
}

@Composable
internal fun BudgetRing(label: String, spent: BigInteger, limit: BigInteger, remaining: BigInteger,
                        detail: @Composable ColumnScope.() -> Unit = {}) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val ink = if (remaining.signum() < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    ChartFrame(label) { large ->
        val ratio = spent.rateOf(limit) ?: "No limit available"
        if (limit.signum() > 0) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(if (large) 194.dp else 126.dp).padding(10.dp)) {
                    val stroke = Stroke(12.dp.toPx(), cap = StrokeCap.Round)
                    val inset = 6.dp.toPx()
                    val diameter = size.minDimension - 2 * inset
                    drawCircle(track, radius = diameter / 2, style = stroke)
                    if (spent.signum() > 0) drawArc(ink, -90f, 360f * spent.fraction(limit), false,
                        Offset(inset, inset), Size(diameter, diameter), style = stroke)
                }
                if (ratio.length <= 6) Text(ratio, style = MaterialTheme.typography.titleMedium)
            }
        }
        Line("Used", ratio)
        Line("Spent", spent.bdt())
        Line("Limit", limit.bdt())
        Line(if (remaining.signum() < 0) "Over budget" else "Remaining", remaining.abs().bdt(), true)
        detail()
    }
}
