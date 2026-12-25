package com.example.frogreader.ui.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.model.GoalHistory
import com.example.frogreader.ui.components.OnePhrase
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.goalMet
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun ActivitySection(
    period: Period,
    heading: String,
    summary: ReadingSummary,
    date: LocalDate,
    today: LocalDate,
    stats: ReadingStats,
    history: GoalHistory,
    /** Null until they are read. */
    sessions: List<Session>?,
    swipe: Modifier,
    onDrillIntoMonth: (LocalDate) -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onOpenWeekBooks: (LocalDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val locale = Locale.ENGLISH
    val shortMonthDay = remember(locale) { DateTimeFormatter.ofPattern("MMM d", locale) }
    val shortMonth = remember(locale) { DateTimeFormatter.ofPattern("MMM", locale) }
    val weekBooksCount = remember(sessions, period, summary.start, summary.end, today) {
        if (sessions == null || period != Period.WEEK) return@remember null
        val days = summary.start.toString()..minOf(summary.end, today).toString()
        sessions.asSequence().filter { it.day in days && it.seconds > 0L }.mapTo(hashSetOf()) { it.bookId }.size
    }

    val bestDayInPeriod = remember(summary.start, summary.end, today, stats) {
        val cappedEnd = minOf(summary.end, today)
        generateSequence(summary.start) { it.plusDays(1) }
            .takeWhile { it <= cappedEnd }
            .maxByOrNull { stats.secondsOn(it) }
            ?.takeIf { stats.secondsOn(it) > 0L }
    }

    // 1. Top Period Summary + Circular Goal Ring Card
    Surface(
        modifier = swipe.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.cardSurface,
        tonalElevation = 0.dp,
    ) {
        val daysSpan = (minOf(summary.end, today).toEpochDay() - summary.start.toEpochDay() + 1L).toInt().coerceAtLeast(1)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 18.dp, top = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val step = FrogMotion.rememberStep()
            AnimatedContent(
                targetState = Triple(period, heading, summary),
                modifier = Modifier.weight(1f),
                contentKey = { (range, _, data) -> range to data.start },
                transitionSpec = { periodMove(step, initialState.first, initialState.third.start, targetState.first, targetState.third.start) },
                label = "activitySummary",
            ) { (range, title, data) ->
                val span = (minOf(data.end, today).toEpochDay() - data.start.toEpochDay() + 1L).toInt().coerceAtLeast(1)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        readingTime(data.seconds),
                        fontSize = 32.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        if (range == Period.YEAR) pluralStringResource(R.plurals.stats_active_days_count, data.activeDays, data.activeDays)
                        else stringResource(R.string.stats_days_read_of, data.activeDays, span),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
            // Stays in place and fills to its new share.
            GoalDaysRing(goalDays = summary.goalDays, totalDays = daysSpan)
        }
    }

    // 2. Period Chart Card
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.cardSurface,
        tonalElevation = 0.dp,
    ) {
        Box(Modifier.padding(14.dp)) {
            val step = FrogMotion.rememberStep()
            AnimatedContent(
                targetState = period to summary,
                // The bars of a week stay and move to the values of the next one.
                contentKey = { (range, data) -> range to data.start.takeIf { range != Period.WEEK } },
                transitionSpec = { periodMove(step, initialState.first, initialState.second.start, targetState.first, targetState.second.start) },
                label = "activityChart",
            ) { (range, data) ->
                if (range == Period.YEAR) MonthBars(
                    summary = data,
                    today = today,
                    stats = stats,
                    history = history,
                    open = onDrillIntoMonth,
                ) else DayChart(
                    period = range,
                    start = data.start,
                    date = if (date < data.start) data.start else minOf(date, data.end, today),
                    today = today,
                    stats = stats,
                    history = history,
                    onSelect = onSelectDay,
                )
            }
        }
    }

    // 3. Bottom 3-Column Comparison Strip
    val hasDelta = summary.previousSeconds > 0L
    val deltaPct = if (hasDelta) {
        (((summary.seconds - summary.previousSeconds) * 100.0) / summary.previousSeconds).roundToInt()
    } else null
    val deltaText = when {
        deltaPct == null -> "—"
        deltaPct > 0 -> "+$deltaPct%"
        deltaPct < 0 -> "−${abs(deltaPct)}%"
        else -> "0%"
    }
    val prevLabel = when (period) {
        Period.WEEK -> stringResource(R.string.stats_vs_prev_week)
        Period.MONTH -> stringResource(R.string.stats_vs_prev, summary.previousStart.format(shortMonth))
        Period.YEAR -> stringResource(R.string.stats_vs_prev, summary.previousStart.year.toString())
    }
    val avgPerDay = if (summary.activeDays > 0) readingTime(summary.seconds / summary.activeDays) else "—"

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.cardSurface,
        tonalElevation = 0.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActivityStripCell(
                value = deltaText,
                label = prevLabel,
                accentValue = (deltaPct ?: 0) > 0,
                modifier = Modifier.weight(1f),
            )
            VerticalStripDivider()
            ActivityStripCell(
                value = avgPerDay,
                label = stringResource(R.string.stats_per_active_day),
                accentValue = false,
                modifier = Modifier.weight(1f),
            )
            VerticalStripDivider()
            if (period == Period.WEEK) {
                val booksText = if (weekBooksCount == null) "—" else "$weekBooksCount " + if (weekBooksCount == 1) "book" else "books"
                val anyBooks = (weekBooksCount ?: 0) > 0
                ActivityStripCell(
                    value = booksText,
                    label = stringResource(R.string.stats_books_read_link),
                    accentValue = anyBooks,
                    accentLabel = anyBooks,
                    onClick = if (anyBooks) {
                        { onOpenWeekBooks(minOf(summary.end, today)) }
                    } else null,
                    modifier = Modifier.weight(1f),
                )
            } else {
                val bestSec = bestDayInPeriod?.let { stats.secondsOn(it) } ?: 0L
                val bestVal = if (bestSec > 0L) readingTime(bestSec) else "—"
                val bestLbl = if (bestDayInPeriod != null) {
                    stringResource(R.string.stats_best_day_date, bestDayInPeriod.format(shortMonthDay))
                } else {
                    stringResource(R.string.stats_best_day)
                }
                ActivityStripCell(
                    value = bestVal,
                    label = bestLbl,
                    accentValue = bestSec > 0L,
                    onClick = bestDayInPeriod?.let { bestDay -> { onSelectDay(bestDay) } },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ActivityStripCell(
    value: String,
    label: String,
    accentValue: Boolean,
    modifier: Modifier = Modifier,
    accentLabel: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    Column(
        modifier
            .pressScale(press)
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (onClick != null) Modifier.clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
                else Modifier,
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Swap(value to accentValue) { (shown, accent) ->
            Text(
                shown,
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
                color = if (accent) colors.primary else colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            )
        }
        Swap(label to accentLabel) { (shown, accent) ->
            Text(
                shown,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
                color = if (accent) colors.primary else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun GoalDaysRing(
    goalDays: Int,
    totalDays: Int,
) {
    val colors = MaterialTheme.colorScheme
    val ratio = (goalDays.toFloat() / totalDays.coerceAtLeast(1)).coerceIn(0f, 1f)
    val filled = animateFloatAsState(ratio, FrogMotion.fill(.001f), label = "goalRing")
    Box(
        Modifier.size(100.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = Stroke(width = 7.5.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(colors.cardInsetSurface, style = stroke)
            if (filled.value > 0f) {
                drawArc(
                    color = colors.goalMet,
                    startAngle = -90f,
                    sweepAngle = 360f * filled.value,
                    useCenter = false,
                    style = stroke,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Swap(goalDays to totalDays) { (days, of) ->
                OnePhrase { Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        days.toString(),
                        fontSize = if (of >= 100) 18.sp else 22.sp,
                        lineHeight = if (of >= 100) 20.sp else 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        "/$of",
                        fontSize = if (of >= 100) 11.sp else 13.sp,
                        lineHeight = if (of >= 100) 14.sp else 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 1.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    )
                } }
            }
            Text(
                stringResource(R.string.stats_goals),
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Later weeks, months and years come from the right. Another kind of period changes in place. */
private fun AnimatedContentTransitionScope<*>.periodMove(step: (Boolean) -> ContentTransform, fromPeriod: Period, from: LocalDate, toPeriod: Period, to: LocalDate): ContentTransform =
    if (fromPeriod == toPeriod && from != to) step(to > from)
    else FrogMotion.swap() using SizeTransform { _, _ -> FrogMotion.moveSize }
