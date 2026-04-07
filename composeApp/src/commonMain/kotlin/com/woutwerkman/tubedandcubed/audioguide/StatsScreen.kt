package com.woutwerkman.tubedandcubed.audioguide

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

enum class Series(val label: String, val color: Color) {
    SINGLE("Single", Color(0xFF90CAF9)),
    AO5("AO5", Color(0xFF4CAF50)),
    AO12("AO12", Color(0xFFFF9800)),
    PB("PB", Color(0xFFE91E63)),
    TPS("TPS", Color(0xFF9C27B0)),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(
    records: List<SolveRecord>,
    onBack: () -> Unit,
) {
    var selectedSeries by remember { mutableStateOf(Series.entries.toSet()) }
    var selectedDay by remember { mutableStateOf<String?>(null) }
    val textMeasurer = rememberTextMeasurer()

    val days = remember(records) {
        records.map { dayLabel(it.timestamp) }.distinct().sorted()
    }
    val filteredRecords = remember(records, selectedDay) {
        if (selectedDay == null) records
        else records.filter { dayLabel(it.timestamp) == selectedDay }
    }

    val stats = remember(filteredRecords) { computeStats(filteredRecords) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Statistics",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Button(onClick = onBack) { Text("Back") }
        }

        if (records.isEmpty()) {
            Spacer(Modifier.height(32.dp))
            Text(
                "No solves recorded yet.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            return@Column
        }

        Spacer(Modifier.height(12.dp))

        // Summary cards
        SummaryRow(stats, filteredRecords.size)

        Spacer(Modifier.height(16.dp))

        // Series toggles
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (series in Series.entries) {
                FilterChip(
                    selected = series in selectedSeries,
                    onClick = {
                        selectedSeries = if (series in selectedSeries)
                            selectedSeries - series
                        else
                            selectedSeries + series
                    },
                    label = { Text(series.label, fontSize = 13.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = series.color.copy(alpha = 0.2f),
                        selectedLabelColor = series.color,
                    ),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Chart
        if (filteredRecords.size >= 2) {
            StatsChart(
                stats = stats,
                selectedSeries = selectedSeries,
                textMeasurer = textMeasurer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1E1E1E))
                    .padding(top = 16.dp, bottom = 24.dp, start = 40.dp, end = 16.dp),
            )
        } else {
            Text(
                "Need at least 2 solves for a chart.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(16.dp))

        // Day filter
        Text("Filter by day", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DayChip(
                label = "All",
                selected = selectedDay == null,
                onClick = { selectedDay = null },
            )
            for (day in days) {
                DayChip(
                    label = day,
                    selected = selectedDay == day,
                    onClick = { selectedDay = day },
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Recent solves list
        Text(
            "Recent Solves (${filteredRecords.size})",
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(Modifier.height(8.dp))
        for ((i, record) in filteredRecords.withIndex().toList().asReversed().take(50)) {
            SolveRow(i + 1, record)
        }
    }
}

@Composable
private fun SummaryRow(stats: SolveStats, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SummaryCard("Solves", count.toString(), Modifier.weight(1f))
        SummaryCard("PB", stats.pb?.formatShort() ?: "-", Modifier.weight(1f))
        SummaryCard("AO5", stats.currentAo5?.formatShort() ?: "-", Modifier.weight(1f))
        SummaryCard("AO12", stats.currentAo12?.formatShort() ?: "-", Modifier.weight(1f))
    }
}

@Composable
private fun SummaryCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp, fontFamily = FontFamily.Monospace)
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DayChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
    )
}

@Composable
private fun SolveRow(number: Int, record: SolveRecord) {
    val tps = if (record.solveTime.inWholeMilliseconds > 0)
        record.moves.size.toDouble() / (record.solveTime.inWholeMilliseconds / 1000.0)
    else 0.0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            "#$number",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(40.dp),
        )
        Text(
            record.solveTime.formatShort(),
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
        )
        Text(
            "${record.moves.size} moves",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "${"%.1f".format(tps)} TPS",
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            color = Series.TPS.color,
        )
    }
}

// --- Chart ---

@Composable
private fun StatsChart(
    stats: SolveStats,
    selectedSeries: Set<Series>,
    textMeasurer: TextMeasurer,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val count = stats.singles.size
        if (count < 2) return@Canvas

        // Gather all visible Y values to compute range
        val allValues = mutableListOf<Double>()
        if (Series.SINGLE in selectedSeries) allValues.addAll(stats.singles)
        if (Series.AO5 in selectedSeries) allValues.addAll(stats.ao5.filterNotNull())
        if (Series.AO12 in selectedSeries) allValues.addAll(stats.ao12.filterNotNull())
        if (Series.PB in selectedSeries) allValues.addAll(stats.pbLine)
        // TPS uses a separate axis so we don't include it in the time range

        if (allValues.isEmpty() && Series.TPS !in selectedSeries) return@Canvas

        val timeMin = if (allValues.isNotEmpty()) floor(allValues.min()).coerceAtLeast(0.0) else 0.0
        val timeMax = if (allValues.isNotEmpty()) ceil(allValues.max()) else 1.0
        val timeRange = (timeMax - timeMin).coerceAtLeast(1.0)

        // Draw Y-axis labels and grid lines for time
        val labelStyle = TextStyle(fontSize = 10.sp, color = Color.Gray, fontFamily = FontFamily.Monospace)
        val gridLines = 5
        for (i in 0..gridLines) {
            val value = timeMin + timeRange * i / gridLines
            val y = size.height * (1.0 - (value - timeMin) / timeRange).toFloat()
            drawLine(
                Color.Gray.copy(alpha = 0.2f),
                Offset(0f, y),
                Offset(size.width, y),
            )
            val label = if (value < 60) "${"%.0f".format(value)}s"
            else "${(value / 60).toInt()}:${"%02.0f".format(value % 60)}"
            val measured = textMeasurer.measure(label, labelStyle)
            drawText(
                measured,
                topLeft = Offset(-measured.size.width.toFloat() - 4f, y - measured.size.height / 2f),
            )
        }

        fun timeToY(seconds: Double): Float =
            (size.height * (1.0 - (seconds - timeMin) / timeRange)).toFloat()

        fun indexToX(i: Int): Float =
            size.width * i / (count - 1).toFloat()

        // Draw time series
        if (Series.SINGLE in selectedSeries) {
            drawDots(stats.singles, Series.SINGLE.color.copy(alpha = 0.4f), count, ::indexToX, ::timeToY)
        }
        if (Series.PB in selectedSeries) {
            drawSeriesLine(
                stats.pbLine.mapIndexed { i, v -> i to v },
                Series.PB.color,
                count,
                ::indexToX,
                ::timeToY,
                dashed = true,
            )
        }
        if (Series.AO5 in selectedSeries) {
            drawSeriesLine(
                stats.ao5.mapIndexedNotNull { i, v -> v?.let { i to it } },
                Series.AO5.color,
                count,
                ::indexToX,
                ::timeToY,
            )
        }
        if (Series.AO12 in selectedSeries) {
            drawSeriesLine(
                stats.ao12.mapIndexedNotNull { i, v -> v?.let { i to it } },
                Series.AO12.color,
                count,
                ::indexToX,
                ::timeToY,
            )
        }

        // TPS on secondary axis
        if (Series.TPS in selectedSeries && stats.tps.isNotEmpty()) {
            val tpsMax = ceil(stats.tps.max()).coerceAtLeast(1.0)
            fun tpsToY(v: Double): Float = (size.height * (1.0 - v / tpsMax)).toFloat()
            drawSeriesLine(
                stats.tps.mapIndexed { i, v -> i to v },
                Series.TPS.color,
                count,
                ::indexToX,
                ::tpsToY,
            )
        }
    }
}

private fun DrawScope.drawDots(
    values: List<Double>,
    color: Color,
    count: Int,
    indexToX: (Int) -> Float,
    valueToY: (Double) -> Float,
) {
    for ((i, v) in values.withIndex()) {
        drawCircle(color, 3f, Offset(indexToX(i), valueToY(v)))
    }
}

private fun DrawScope.drawSeriesLine(
    points: List<Pair<Int, Double>>,
    color: Color,
    count: Int,
    indexToX: (Int) -> Float,
    valueToY: (Double) -> Float,
    dashed: Boolean = false,
) {
    if (points.size < 2) return
    val path = Path()
    val first = points.first()
    path.moveTo(indexToX(first.first), valueToY(first.second))
    for (j in 1 until points.size) {
        path.lineTo(indexToX(points[j].first), valueToY(points[j].second))
    }
    drawPath(
        path,
        color,
        style = Stroke(
            width = 2f,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 4f)) else null,
        ),
    )
}

private fun <T, R> List<T>.mapIndexedNotNull(transform: (Int, T) -> R?): List<R> =
    buildList { this@mapIndexedNotNull.forEachIndexed { i, v -> transform(i, v)?.let { add(it) } } }

// --- Stats computation ---

data class SolveStats(
    val singles: List<Double>,
    val ao5: List<Double?>,
    val ao12: List<Double?>,
    val pbLine: List<Double>,
    val tps: List<Double>,
    val pb: Duration?,
    val currentAo5: Duration?,
    val currentAo12: Duration?,
)

private fun computeStats(records: List<SolveRecord>): SolveStats {
    val singles = records.map { it.solveTime.inWholeMilliseconds / 1000.0 }
    val ao5 = rollingTrimmedAverage(singles, 5)
    val ao12 = rollingTrimmedAverage(singles, 12)

    val pbLine = mutableListOf<Double>()
    var best = Double.MAX_VALUE
    for (s in singles) {
        best = minOf(best, s)
        pbLine.add(best)
    }

    val tps = records.map { r ->
        if (r.solveTime.inWholeMilliseconds > 0)
            r.moves.size.toDouble() / (r.solveTime.inWholeMilliseconds / 1000.0)
        else 0.0
    }

    return SolveStats(
        singles = singles,
        ao5 = ao5,
        ao12 = ao12,
        pbLine = pbLine,
        tps = tps,
        pb = records.minByOrNull { it.solveTime }?.solveTime,
        currentAo5 = ao5.lastOrNull { it != null }?.let { durationFromSeconds(it) },
        currentAo12 = ao12.lastOrNull { it != null }?.let { durationFromSeconds(it) },
    )
}

/**
 * WCA-style rolling average: remove best and worst, average the rest.
 */
private fun rollingTrimmedAverage(values: List<Double>, window: Int): List<Double?> =
    values.mapIndexed { i, _ ->
        if (i < window - 1) return@mapIndexed null
        val w = values.subList(i - window + 1, i + 1)
        val sorted = w.sorted()
        val trimmed = sorted.subList(1, sorted.size - 1)
        trimmed.average()
    }

private fun durationFromSeconds(seconds: Double): Duration =
    (seconds * 1000).roundToInt().milliseconds

private fun Duration.formatShort(): String {
    val totalMs = inWholeMilliseconds
    val seconds = totalMs / 1000
    val tenths = (totalMs % 1000) / 100
    return if (seconds >= 60) {
        val m = seconds / 60
        val s = seconds % 60
        "$m:${s.toString().padStart(2, '0')}.$tenths"
    } else {
        "$seconds.$tenths"
    }
}

private fun dayLabel(timestampMs: Long): String {
    // Simple day grouping using epoch math (UTC)
    val daysSinceEpoch = timestampMs / 86_400_000L
    val year = epochDayToDate(daysSinceEpoch)
    return year
}

private fun epochDayToDate(daysSinceEpoch: Long): String {
    // Convert epoch days to YYYY-MM-DD
    var days = daysSinceEpoch
    var year = 1970
    while (true) {
        val daysInYear = if (isLeapYear(year)) 366 else 365
        if (days < daysInYear) break
        days -= daysInYear
        year++
    }
    val monthDays = if (isLeapYear(year))
        intArrayOf(31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    else
        intArrayOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    var month = 0
    while (month < 12 && days >= monthDays[month]) {
        days -= monthDays[month]
        month++
    }
    return "${year}-${(month + 1).toString().padStart(2, '0')}-${(days + 1).toString().padStart(2, '0')}"
}

private fun isLeapYear(y: Int): Boolean = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

private fun String.format(vararg args: Any?): String {
    // Simple format for %.0f and %.1f patterns
    var result = this
    for (arg in args) {
        val idx = result.indexOf("%")
        if (idx == -1) break
        val end = result.indexOfAny(charArrayOf('f', 'd', 's'), idx + 1)
        if (end == -1) break
        val spec = result.substring(idx, end + 1)
        val replacement = when {
            spec.endsWith("f") && arg is Double -> {
                val decimals = spec.substringAfter('.').substringBefore('f').toIntOrNull() ?: 1
                val factor = Math.pow(10.0, decimals.toDouble())
                val rounded = (arg * factor).roundToInt() / factor
                if (decimals == 0) rounded.toInt().toString()
                else {
                    val s = rounded.toString()
                    val dotIdx = s.indexOf('.')
                    if (dotIdx == -1) "$s.${"0".repeat(decimals)}"
                    else {
                        val fracLen = s.length - dotIdx - 1
                        if (fracLen >= decimals) s.substring(0, dotIdx + decimals + 1)
                        else s + "0".repeat(decimals - fracLen)
                    }
                }
            }
            else -> arg.toString()
        }
        result = result.replaceFirst(spec, replacement)
    }
    return result
}

// Math.pow not available in common, use simple implementation
private object Math {
    fun pow(base: Double, exp: Double): Double {
        val n = exp.toInt()
        var result = 1.0
        repeat(n) { result *= base }
        return result
    }
}
