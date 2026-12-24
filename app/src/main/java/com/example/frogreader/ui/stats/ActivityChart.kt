package com.example.frogreader.ui.stats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.model.GoalHistory
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.goalMet
import com.example.frogreader.ui.theme.goalPartial
import com.example.frogreader.ui.theme.onGoalMet
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private data class GoalSpanGroup(
    val goalMinutes: Int,
    val firstDay: String,
    val lastDay: String,
    val count: Int,
)

@Composable
private fun WeekBarsChart(
    start: LocalDate,
    today: LocalDate,
    stats: ReadingStats,
    history: GoalHistory,
    onSelect: (LocalDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val partialInk = colors.goalPartial
    val locale = Locale.ENGLISH
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("EEE, MMM d", locale) }
    val days = remember(start) { List(7) { start.plusDays(it.toLong()) } }
    val dayNames = remember(days, locale) { days.map { it.format(formatter) } }
    val weekdays = remember(locale) { DayOfWeek.entries.map { it.getDisplayName(TextStyle.SHORT, locale) } }
    val minutesByDay = remember(days, today, stats) {
        days.map { day ->
            if (day > today) 0L else {
                val sec = stats.secondsOn(day).coerceAtLeast(0L)
                if (sec in 1..59) 1L else (sec + 30L) / 60L
            }
        }
    }
    val maxMinutes = remember(minutesByDay) { minutesByDay.maxOrNull()?.coerceAtLeast(1L) ?: 1L }
    val goalSpans = remember(days, history, locale) {
        val groups = mutableListOf<GoalSpanGroup>()
        days.forEach { day ->
            val g = history.minutesOn(day)
            val wd = day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
            val last = groups.lastOrNull()
            if (last != null && last.goalMinutes == g) {
                groups[groups.lastIndex] = last.copy(lastDay = wd, count = last.count + 1)
            } else {
                groups.add(GoalSpanGroup(g, wd, wd, 1))
            }
        }
        groups
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.stats_minutes_read),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            days.forEachIndexed { index, day ->
                val future = day > today
                val seconds = if (future) 0L else stats.secondsOn(day).coerceAtLeast(0L)
                val minutes = minutesByDay[index]
                val targetMinutes = history.minutesOn(day)
                val targetSeconds = (targetMinutes * 60L).coerceAtLeast(60L)
                val reached = !future && seconds >= targetSeconds
                val some = !future && seconds > 0L && !reached
                val barFraction = if (minutes > 0L) (minutes.toFloat() / maxMinutes).coerceIn(0f, 1f) else 0f
                val barHeight = when {
                    future || seconds <= 0L -> 8f
                    else -> 24f + 132f * barFraction
                }
                val barColor = when {
                    reached -> colors.goalMet
                    some -> partialInk
                    else -> colors.cardInsetSurface
                }
                val shownHeight = animateFloatAsState(barHeight, FrogMotion.fill(.1f), label = "weekBar")
                val shownColor = animateColorAsState(barColor, FrogMotion.fade(), label = "weekBarColor")
                val detail = stringResource(R.string.stats_day_detail, dayNames[index], readingTime(seconds))
                val description = stringResource(R.string.stats_with_goal, detail, targetMinutes)
                val wdLabel = weekdays[index]

                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !future, role = Role.Button) { onSelect(day) }
                        .clearAndSetSemantics { contentDescription = description }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Column(
                        Modifier.height(184.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Swap(if (future) "" else minutes.toString()) { amount ->
                            Text(
                                amount,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (amount != "0") colors.onSurface else colors.onSurfaceVariant,
                                maxLines = 1,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        Box(
                            Modifier
                                .width(26.dp)
                                .layout { measurable, constraints ->
                                    val height = shownHeight.value.dp.roundToPx()
                                    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                                    layout(placeable.width, height) { placeable.place(0, 0) }
                                }
                                .drawBehind { drawRoundRect(shownColor.value, cornerRadius = CornerRadius(9.dp.toPx())) },
                        )
                    }
                    Text(
                        wdLabel,
                        fontSize = 12.sp,
                        fontWeight = if (day == today) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (day == today) colors.onSurface else colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                    ActivityDayDisc(
                        dayNumber = day.dayOfMonth,
                        reached = reached,
                        fraction = if (future) 0f else (seconds.toFloat() / targetSeconds).coerceIn(0f, 1f),
                        future = future,
                        isToday = day == today,
                        size = 35.dp,
                        moves = true,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            goalSpans.forEach { span ->
                Column(
                    Modifier.weight(span.count.toFloat()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val bracketColor = colors.outlineVariant
                    Canvas(Modifier.fillMaxWidth().height(8.dp).padding(horizontal = 4.dp)) {
                        val r = 4.dp.toPx().coerceAtMost(size.width / 3f)
                        val stroke = 1.1.dp.toPx()
                        val path = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(0f, size.height - r)
                            quadraticTo(0f, size.height, r, size.height)
                            lineTo(size.width - r, size.height)
                            quadraticTo(size.width, size.height, size.width, size.height - r)
                            lineTo(size.width, 0f)
                        }
                        drawPath(path, bracketColor, style = Stroke(width = stroke, cap = StrokeCap.Round))
                    }
                    Spacer(Modifier.height(4.dp))
                    val spanTitle = when {
                        span.count == 1 -> stringResource(R.string.stats_goal_short_single)
                        span.count == 7 || span.count == 2 -> stringResource(R.string.stats_goal_label)
                        else -> stringResource(R.string.stats_daily_goal_span, "${span.firstDay}–${span.lastDay}")
                    }
                    Text(
                        spanTitle,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (span.count == 1) "${span.goalMinutes}m"
                        else stringResource(R.string.stats_goal_minutes, span.goalMinutes),
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
        ActivityLegend()
    }
}

@Composable
private fun ActivityDayDisc(
    dayNumber: Int,
    reached: Boolean,
    fraction: Float,
    future: Boolean,
    isToday: Boolean,
    size: Dp,
    /** On where the disc stays and takes another day's value. A month has too many to give each its own springs. */
    moves: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val partialInk = colors.goalPartial
    val some = !future && !reached && fraction > 0f
    val rest = colors.cardInsetSurface
    val fillTarget = if (reached) colors.goalMet else if (some) rest.copy(alpha = 0f) else rest
    val sweepTarget = if (some) 360f * fraction.coerceIn(0.08f, 0.96f) else 0f
    val ringTarget = if (some) 1f else 0f
    val fill = if (moves) animateColorAsState(fillTarget, FrogMotion.fade(), label = "dayDisc") else rememberUpdatedState(fillTarget)
    val sweep = if (moves) animateFloatAsState(sweepTarget, FrogMotion.fill(.5f), label = "dayDiscSweep") else rememberUpdatedState(sweepTarget)
    val ring = if (moves) animateFloatAsState(ringTarget, FrogMotion.fadeAlpha, label = "dayDiscRing") else rememberUpdatedState(ringTarget)
    Box(
        Modifier
            .size(size)
            .drawBehind {
                drawCircle(fill.value)
                if (ring.value > 0f) {
                    val stroke = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                    val inset = 1.5.dp.toPx()
                    drawCircle(rest, radius = this.size.minDimension / 2 - inset, alpha = ring.value, style = stroke)
                    drawArc(
                        color = partialInk,
                        startAngle = -90f,
                        sweepAngle = sweep.value,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(this.size.width - inset * 2, this.size.height - inset * 2),
                        alpha = ring.value,
                        style = stroke,
                    )
                }
            }
            .then(if (isToday && !reached && !some) Modifier.border(1.5.dp, colors.primary, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val ink = when {
            future -> colors.onSurfaceVariant
            reached -> colors.onGoalMet
            else -> colors.onSurface
        }
        if (moves) Swap(dayNumber to ink) { (day, color) -> DiscNumber(day, color) } else DiscNumber(dayNumber, ink)
    }
}

@Composable
private fun DiscNumber(day: Int, color: Color) = Text(
    day.toString(),
    fontSize = 14.sp,
    fontWeight = FontWeight.SemiBold,
    color = color,
    maxLines = 1,
    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
)

@Composable
internal fun ActivityLegend() {
    val colors = MaterialTheme.colorScheme
    val partialInk = colors.goalPartial
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(14.dp).background(colors.goalMet, CircleShape))
                Text(stringResource(R.string.stats_legend_goal_met), fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.size(14.dp).padding(1.dp)) {
                    val stroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(colors.cardInsetSurface, style = stroke)
                    drawArc(partialInk, -90f, 225f, false, style = stroke)
                }
                Text(stringResource(R.string.stats_legend_below_goal), fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(14.dp).background(colors.cardInsetSurface, CircleShape))
                Text(stringResource(R.string.stats_legend_no_reading), fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun DayChart(
    period: Period,
    start: LocalDate,
    date: LocalDate,
    today: LocalDate,
    stats: ReadingStats,
    history: GoalHistory,
    onSelect: (LocalDate) -> Unit,
) {
    if (period == Period.WEEK) {
        WeekBarsChart(start, today, stats, history, onSelect)
        return
    }
    val offset = start.dayOfWeek.value - 1
    val count = start.lengthOfMonth()
    val locale = Locale.ENGLISH
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("EEE, MMM d", locale) }
    val largeText = LocalDensity.current.fontScale > 1.2f
    val colors = MaterialTheme.colorScheme
    val targets = remember(start, count, history) {
        List(count) { history.minutesOn(start.plusDays(it.toLong())) }
    }
    val dayNames = remember(start, count) { List(count) { start.plusDays(it.toLong()).format(formatter) } }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clearAndSetSemantics {}) {
            DayOfWeek.entries.forEach {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        it.getDisplayName(if (largeText) TextStyle.NARROW else TextStyle.SHORT, locale),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
        val rows = (offset + count + 6) / 7
        Column(verticalArrangement = Arrangement.spacedBy(if (rows >= 6) 4.dp else 6.dp)) {
            repeat(rows) { row ->
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) cell@{ column ->
                        val index = row * 7 + column - offset
                        if (index !in 0 until count) {
                            Spacer(Modifier.weight(1f))
                            return@cell
                        }
                        val day = start.plusDays(index.toLong())
                        val future = day > today
                        val seconds = if (!future) stats.secondsOn(day).coerceAtLeast(0L) else 0L
                        val targetSeconds = (targets[index] * 60L).coerceAtLeast(60L)
                        val detail = stringResource(R.string.stats_day_detail, dayNames[index], readingTime(seconds))
                        val description = stringResource(R.string.stats_with_goal, detail, targets[index])
                        val active = day == date
                        val reached = !future && seconds >= targetSeconds
                        Box(
                            Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .selectable(active, enabled = !future) { onSelect(day) }
                                .clearAndSetSemantics { contentDescription = description; selected = active },
                            contentAlignment = Alignment.Center,
                        ) {
                            ActivityDayDisc(
                                dayNumber = day.dayOfMonth,
                                reached = reached,
                                fraction = if (future) 0f else (seconds.toFloat() / targetSeconds).coerceIn(0f, 1f),
                                future = future,
                                isToday = day == today,
                                size = 36.dp,
                            )
                        }
                    }
                }
            }
        }
        ActivityLegend()
    }
}

private fun compactMonthDuration(seconds: Long): String {
    if (seconds <= 0L) return "0m"
    val mins = (seconds + 30L) / 60L
    if (mins <= 0L) return "1m"
    if (mins < 60L) return "${mins}m"
    val h = mins / 60L
    val rem = mins % 60L
    return if (rem == 0L) "${h}h" else "${h}h ${rem}m"
}

@Composable
internal fun MonthBars(
    summary: ReadingSummary,
    today: LocalDate,
    stats: ReadingStats? = null,
    history: GoalHistory? = null,
    open: (LocalDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val partialInk = colors.goalPartial
    val compactLayout = LocalDensity.current.fontScale > 1.2f || LocalConfiguration.current.screenWidthDp < 340
    val columns = if (compactLayout) 3 else 4
    val rows = 12 / columns

    Column(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(rows) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(columns) { column ->
                        val index = row * columns + column
                        val monthStart = summary.start.plusMonths(index.toLong())
                        val futureMonth = monthStart > today
                        val seconds = summary.months[index]
                        val monthName = monthStart.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                        val daysInMonth = monthStart.lengthOfMonth()
                        val firstWeekdayOffset = monthStart.dayOfWeek.value - 1
                        val dayStates = remember(monthStart, today, stats, history, seconds) {
                            IntArray(daysInMonth) { d ->
                                val day = monthStart.plusDays(d.toLong())
                                if (day > today) {
                                    -1
                                } else if (stats != null && history != null) {
                                    val sec = stats.secondsOn(day)
                                    val goalSec = history.minutesOn(day) * 60L
                                    when {
                                        sec >= goalSec -> 2
                                        sec > 0L -> 1
                                        else -> 0
                                    }
                                } else {
                                    if (seconds > 0L) 1 else 0
                                }
                            }
                        }

                        val press = remember { MutableInteractionSource() }
                        Surface(
                            onClick = { open(minOf(monthStart.withDayOfMonth(daysInMonth), today)) },
                            enabled = !futureMonth,
                            modifier = Modifier.weight(1f).pressScale(press),
                            interactionSource = press,
                            color = colors.surface.copy(alpha = 0f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Column(
                                Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    monthName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (futureMonth) colors.onSurfaceVariant else colors.onSurface,
                                    maxLines = 1,
                                )
                                val restDotColor = colors.cardInsetSurface
                                val pendingDotColor = colors.cardInsetSurface.copy(alpha = 0.45f)
                                val winDotColor = colors.goalMet
                                Canvas(Modifier.width(56.dp).height(46.dp)) {
                                    val cellW = size.width / 7f
                                    val cellH = size.height / 6f
                                    val radius = minOf(cellW, cellH) * 0.36f
                                    for (d in 0 until daysInMonth) {
                                        val slot = firstWeekdayOffset + d
                                        val c = slot % 7
                                        val r = slot / 7
                                        val dotColor = when (dayStates[d]) {
                                            2 -> winDotColor
                                            1 -> partialInk
                                            0 -> restDotColor
                                            else -> pendingDotColor
                                        }
                                        drawCircle(
                                            color = dotColor,
                                            radius = radius,
                                            center = Offset(cellW * (c + 0.5f), cellH * (r + 0.5f)),
                                        )
                                    }
                                }
                                Text(
                                    if (futureMonth) "—" else compactMonthDuration(seconds),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }
                }
            }
        }
        ActivityLegend()
    }
}
