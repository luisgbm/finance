package com.luisgbm.finance.ui.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.domain.formatMoneyCompact
import com.luisgbm.finance.domain.report.CategoryTotal
import com.luisgbm.finance.ui.theme.LocalFinanceColors
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

data class ChartSeries(val name: String, val color: Color)

/** One position on the x axis, with a value for each series. */
data class ChartGroup(val label: String, val values: List<Long>)

private const val TICKS = 4
private val PlotHeight = 220.dp
private val PlotTopPadding = 8.dp
private val AxisWidth = 48.dp
/** Room for one character of a column's label; in sp so that it follows the user's font size. */
private val LabelCharWidth = 6.7.sp

/** The smallest round step that lets [TICKS] steps cover [max]; never less than one unit of currency. */
internal fun axisStep(max: Long): Long {
    val raw = (max / TICKS.toDouble()).coerceAtLeast(100.0)
    val magnitude = 10.0.pow(floor(log10(raw)))
    val factor = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * magnitude >= raw - 1e-6 }
    return (factor * magnitude).toLong()
}

/**
 * Columns over time. Scrolls sideways when there are more groups than fit, composing only what is
 * visible, so years of daily data stay smooth. Tapping a group shows its exact amounts.
 */
@Composable
fun ColumnChart(groups: List<ChartGroup>, series: List<ChartSeries>, currency: String, startAtEnd: Boolean) {
    val step = remember(groups) { axisStep(groups.maxOf { it.values.max() }) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val listState = rememberLazyListState(if (startAtEnd) groups.lastIndex else 0)

    Column {
        if (series.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                series.forEach { LegendKey(it.name, it.color) }
            }
        }
        Text(
            text = selected?.let(groups::getOrNull)?.describe(series, currency) ?: "Tap a column for exact amounts.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minLines = 2,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        Row {
            YAxis(step, currency)
            BoxWithConstraints(Modifier.weight(1f)) {
                val minGroupWidth = with(LocalDensity.current) { LabelCharWidth.toDp() } * groups.maxOf { it.label.length }
                val fitting = maxWidth / minGroupWidth
                // When it has to scroll, half a column shows at the edge as a hint.
                val visible = if (groups.size <= fitting) groups.size.toFloat() else maxOf(1f, floor(fitting - 0.5f) + 0.5f)
                val groupWidth = maxWidth / visible
                LazyRow(state = listState) {
                    itemsIndexed(groups) { index, group ->
                        ChartColumn(
                            group = group,
                            series = series,
                            currency = currency,
                            axisMax = step * TICKS,
                            isSelected = index == selected,
                            onClick = { selected = if (selected == index) null else index },
                            modifier = Modifier.width(groupWidth),
                        )
                    }
                }
            }
        }
    }
}

private fun ChartGroup.describe(series: List<ChartSeries>, currency: String): String =
    label + "\n" + series.zip(values) { s, value -> "${s.name}: ${formatMoney(value, currency)}" }.joinToString(" · ")

@Composable
private fun YAxis(step: Long, currency: String) {
    // Hidden from screen readers: every column already announces its exact amounts.
    Box(Modifier.width(AxisWidth).height(PlotHeight + PlotTopPadding).clearAndSetSemantics {}) {
        for (tick in 0..TICKS) {
            Text(
                formatMoneyCompact(step * tick, currency),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .offset(y = PlotHeight * (1 - tick / TICKS.toFloat()))
                    .fillMaxWidth()
                    .padding(end = 6.dp),
            )
        }
    }
}

@Composable
private fun ChartColumn(
    group: ChartGroup,
    series: List<ChartSeries>,
    currency: String,
    axisMax: Long,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val grid = LocalFinanceColors.current.grid
    val highlight = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent
    val description = group.describe(series, currency)
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                onClick { onClick(); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.fillMaxWidth().padding(top = PlotTopPadding).height(PlotHeight).background(highlight)) {
            for (tick in 0..TICKS) {
                val y = size.height * (1 - tick / TICKS.toFloat())
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            val gap = 2.dp.toPx()
            val barWidth = minOf(24.dp.toPx(), size.width * 0.7f / series.size)
            var x = (size.width - barWidth * series.size - gap * (series.size - 1)) / 2
            group.values.forEachIndexed { index, value ->
                drawBar(series[index].color, x, barWidth, size.height * (value / axisMax.toDouble()).toFloat())
                x += barWidth + gap
            }
        }
        Text(
            group.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** A bar standing on the baseline with rounded top corners. */
private fun DrawScope.drawBar(color: Color, x: Float, width: Float, height: Float) {
    if (height <= 0f) return
    val radius = CornerRadius(minOf(4.dp.toPx(), height))
    val bounds = Rect(Offset(x, size.height - height), Size(width, height))
    val path = Path().apply { addRoundRect(RoundRect(bounds, topLeft = radius, topRight = radius)) }
    drawPath(path, color)
}

@Composable
private fun LegendKey(name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
    }
}

private fun percentOf(value: Long, total: Long): String =
    String.format(Locale.US, "%.1f%%", 100.0 * value / total)

/**
 * A donut with one slice per category. There are only so many distinguishable colors, so when there
 * are more categories than that, the smallest share an "Other" slice; the list names every one.
 */
@Composable
fun CategoryPieChart(totals: List<CategoryTotal>, currency: String) {
    val colors = LocalFinanceColors.current
    val background = MaterialTheme.colorScheme.background
    val sum = totals.sumOf { it.value }
    // Color by category id rather than rank, so categories tend to keep their color between periods.
    val named = totals.take(colors.series.size)
    val colorById = named.sortedBy { it.categoryId }.mapIndexed { i, it -> it.categoryId to colors.series[i] }.toMap()
    fun colorOf(item: CategoryTotal) = colorById[item.categoryId] ?: colors.otherSeries
    val other = totals.drop(named.size).sumOf { it.value }

    Column {
        Canvas(
            Modifier.padding(16.dp).size(220.dp).align(Alignment.CenterHorizontally).clearAndSetSemantics {},
        ) {
            val stroke = size.minDimension * 0.22f
            val inset = Offset(stroke / 2, stroke / 2)
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val slices = named.map { colorOf(it) to it.value } + (colors.otherSeries to other)
            var start = -90f
            slices.filter { it.second > 0 }.forEach { (color, value) ->
                val sweep = 360f * value / sum
                drawArc(color, start, sweep, false, inset, arcSize, style = Stroke(stroke))
                start += sweep
            }
            // Gaps between slices, in the background color.
            if (slices.count { it.second > 0 } > 1) {
                var angle = 0f
                slices.filter { it.second > 0 }.forEach { (_, value) ->
                    rotate(angle) {
                        drawLine(background, Offset(center.x, 0f), Offset(center.x, stroke), 2.dp.toPx())
                    }
                    angle += 360f * value / sum
                }
            }
        }
        totals.forEachIndexed { index, item ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).background(colorOf(item), CircleShape))
                Text(
                    if (index >= named.size) "${item.name} (Other)" else item.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(
                    percentOf(item.value, sum),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp),
                )
                Text(formatMoney(item.value, currency))
            }
        }
    }
}

/** Horizontal bars, which leave room for long category names. */
@Composable
fun CategoryBarChart(totals: List<CategoryTotal>, currency: String, color: Color) {
    val max = totals.maxOf { it.value }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        totals.forEach { item ->
            Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                Row {
                    Text(
                        item.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Text(formatMoney(item.value, currency))
                }
                Box(
                    Modifier
                        .padding(top = 4.dp)
                        .fillMaxWidth((item.value / max.toDouble()).toFloat().coerceAtLeast(0.005f))
                        .height(16.dp)
                        .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                        .background(color),
                )
            }
        }
    }
}
