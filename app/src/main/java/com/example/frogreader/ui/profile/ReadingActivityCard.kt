package com.example.frogreader.ui.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.model.GoalHistory
import com.example.frogreader.ui.components.OnePhrase
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.goalMet
import com.example.frogreader.ui.theme.goalPartial
import com.example.frogreader.ui.theme.onGoalMet
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val MediumDateFormatters = ConcurrentHashMap<Locale, DateTimeFormatter>()

private fun mediumDateFormatter(locale: Locale): DateTimeFormatter =
    MediumDateFormatters.computeIfAbsent(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(it)
    }

@Composable
internal fun ReadingActivityCard(
    stats: ReadingStats,
    today: LocalDate,
    goalMinutes: Int,
    history: GoalHistory?,
    onSaveGoal: suspend (Int) -> Unit,
    compact: Boolean = false,
    ready: Boolean = true,
) {
    var draftGoal by rememberSaveable(goalMinutes) { mutableIntStateOf(readingGoalMinutes(goalMinutes.toFloat())) }
    var saveError by remember { mutableStateOf(false) }
    var goalExpanded by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val activity = remember(stats, today, draftGoal, history, goalMinutes) {
        readingActivity(stats, draftGoal, today, history ?: GoalHistory(goalMinutes, today.toEpochDay()))
    }
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    // The first real numbers are simply there. Only what changes later fills up.
    var filling by remember { mutableStateOf(ready) }
    LaunchedEffect(ready) { filling = ready }
    val fill: AnimationSpec<Float> = if (filling) FrogMotion.fill(.001f) else snap()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(6.dp),
        color = scheme.cardSurface,
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier.padding(start = 16.dp, top = if (compact) 10.dp else 16.dp, end = 16.dp, bottom = if (compact) 8.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 12.dp),
        ) {
            ActivityHeading(activity, draftGoal, goalExpanded) { goalExpanded = !goalExpanded }
            TodayProgress(activity, draftGoal, fill)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                WeekReadingDays(activity.weekDays, compact, today, fill)
                WeekGoals(activity.weekDays, today, history, draftGoal)
            }
            Column {
                // The ruler is a rare edit, so it stays tucked away until asked for.
                AnimatedVisibility(goalExpanded, enter = FrogMotion.unfold(), exit = FrogMotion.fold()) {
                    GoalRuler(
                        minutes = draftGoal,
                        onChange = { value ->
                            if (value != draftGoal) {
                                draftGoal = value
                                saveError = false
                                haptics.detent()
                            }
                        },
                        onFinished = {
                            if (draftGoal != goalMinutes) {
                                val requestedGoal = draftGoal
                                scope.launch {
                                    try {
                                        onSaveGoal(requestedGoal)
                                        haptics.confirm()
                                    } catch (_: IOException) {
                                        if (draftGoal == requestedGoal) draftGoal = readingGoalMinutes(goalMinutes.toFloat())
                                        saveError = true
                                        haptics.reject()
                                    }
                                }
                            }
                        },
                    )
                }
                Unfolding(Unit.takeIf { saveError }) {
                    Text(stringResource(R.string.profile_goal_save_error), Modifier.padding(top = if (compact) 7.dp else 12.dp),
                        color = scheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityHeading(activity: ReadingActivity, goal: Int, expanded: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val streakDescription = stringResource(R.string.stats_streak, activity.streak)
        Row(Modifier.heightIn(min = 34.dp).clearAndSetSemantics { contentDescription = streakDescription },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(frogIcon(R.drawable.ic_fr_flame), null, Modifier.size(20.dp), tint = scheme.primary)
            OnePhrase {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(activity.streak.toString(), fontSize = 23.sp, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
                    Text(stringResource(if (activity.streak == 1) R.string.profile_day_in_row else R.string.profile_days_in_row),
                        fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scheme.onSurfaceVariant)
                }
            }
        }
        val actionLabel = stringResource(if (expanded) R.string.profile_goal_done else R.string.profile_goal_edit)
        val state = stringResource(if (expanded) R.string.profile_goal_expanded else R.string.profile_goal_collapsed)
        Row(
            Modifier.clip(CircleShape).background(scheme.surfaceContainerHigh)
                .clickable(role = Role.Button, onClickLabel = actionLabel, onClick = onToggle)
                .semantics { stateDescription = state }
                .heightIn(min = 34.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            OnePhrase {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(stringResource(R.string.profile_goal_short) + " ·", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = scheme.onSurfaceVariant)
                    Text("${goal}m", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
                }
            }
            Swapping(expanded) {
                Icon(frogIcon(if (it) R.drawable.ic_fr_check else R.drawable.ic_fr_pencil), null, Modifier.size(13.5.dp), tint = scheme.primary)
            }
        }
    }
}

@Composable
private fun TodayProgress(activity: ReadingActivity, goalMinutes: Int, fill: AnimationSpec<Float>) {
    val scheme = MaterialTheme.colorScheme
    val fraction = animateFloatAsState(activity.fraction, fill, label = "todayReadingProgress")
    val ink = animateColorAsState(if (activity.minutesLeft == 0L) scheme.goalMet else scheme.primary, FrogMotion.fade(), label = "todayReadingInk")
    val description = pluralStringResource(R.plurals.profile_today_reading, activity.minutes.toInt(), activity.minutes, goalMinutes)
    Column(Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = description
        progressBarRangeInfo = ProgressBarRangeInfo(activity.fraction, 0f..1f)
    }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                OnePhrase {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.stats_goal_minutes, activity.minutes), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.profile_today), Modifier.padding(start = 4.dp),
                            fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scheme.onSurfaceVariant)
                    }
                }
            }
            // The count follows the finger on the ruler at once; only the words change softly.
            Swapping(activity.minutesLeft, alignment = Alignment.CenterEnd, key = { it == 0L }) { left ->
                Text(if (left == 0L) stringResource(R.string.profile_goal_reached) else stringResource(R.string.profile_minutes_left, left),
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, color = scheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(scheme.surfaceContainerHigh).drawBehind {
            val width = size.width * fraction.value.coerceIn(0f, 1f)
            val start = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            drawRoundRect(ink.value, Offset(start, 0f), Size(width, size.height), CornerRadius(minOf(width, size.height) / 2f))
        })
    }
}

@Composable
private fun WeekReadingDays(days: List<ReadingDay>, compact: Boolean, today: LocalDate, fill: AnimationSpec<Float>) {
    val locale = Locale.ENGLISH
    val dateFormatter = remember(locale) { mediumDateFormatter(locale) }
    val scheme = MaterialTheme.colorScheme
    val partial = scheme.goalPartial
    Row(Modifier.fillMaxWidth()) {
        days.forEach { day ->
            val formattedDate = remember(day.date, dateFormatter) { day.date.format(dateFormatter) }
            val description = pluralStringResource(R.plurals.profile_day_reading, (day.seconds / 60).toInt(),
                formattedDate, day.seconds / 60, (day.fraction * 100).toInt())
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val met = day.fraction >= 1f
                Box(Modifier.size(if (compact) 28.dp else 32.dp)) {
                    val fraction = animateFloatAsState(day.fraction, fill, label = "dailyGoal")
                    // The ring stays under the check, which covers it once it has landed.
                    val ringShown = animateFloatAsState(if (met) 0f else 1f, FrogMotion.fadeAlpha, label = "dailyRing")
                    Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                        val alpha = ringShown.value
                        if (alpha == 0f) return@Canvas
                        val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(scheme.surfaceContainerHigh, style = stroke, alpha = alpha)
                        if (fraction.value > 0f) drawArc(partial, -90f, 360f * fraction.value.coerceAtMost(1f), false, style = stroke, alpha = alpha)
                    }
                    Popping(met, Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().background(scheme.goalMet, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(frogIcon(R.drawable.ic_fr_check), null, Modifier.size(16.dp), tint = scheme.onGoalMet)
                        }
                    }
                }
                Text(day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).uppercase(locale),
                    fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.2.sp,
                    fontWeight = if (day.date == today) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (day.date == today) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun WeekGoals(days: List<ReadingDay>, today: LocalDate, history: GoalHistory?, draft: Int) {
    val scheme = MaterialTheme.colorScheme
    val goals = days.map { if (it.date >= today) draft else history?.minutesOn(it.date) ?: draft }
    fun starts(goals: List<Int>) = goals.indices.filter { it == 0 || goals[it] != goals[it - 1] }
    Swapping(goals, Modifier.fillMaxWidth(), key = ::starts) { shown -> Row(Modifier.fillMaxWidth()) {
        val starts = starts(shown)
        starts.forEachIndexed { index, start ->
            val end = starts.getOrNull(index + 1) ?: days.size
            val current = days.subList(start, end).any { it.date == today }
            Column(Modifier.weight((end - start).toFloat()).padding(horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                    val ink = if (current) scheme.primary.copy(alpha = .65f) else scheme.outlineVariant
                    val line = 1.5.dp.toPx()
                    val edge = line / 2f
                    val corner = size.height - edge
                    drawPath(
                        Path().apply {
                            moveTo(edge, 0f)
                            quadraticTo(edge, corner, edge + corner, corner)
                            lineTo(size.width - edge - corner, corner)
                            quadraticTo(size.width - edge, corner, size.width - edge, 0f)
                        },
                        ink, style = Stroke(line),
                    )
                }
                Text(stringResource(R.string.stats_goal_minutes, shown[start]), fontSize = 11.5.sp, lineHeight = 15.sp,
                    modifier = Modifier.padding(top = 3.dp),
                    fontWeight = FontWeight.SemiBold, color = if (current) scheme.onSurface else scheme.onSurfaceVariant)
            }
        }
    } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalRuler(minutes: Int, onChange: (Int) -> Unit, onFinished: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(R.string.stats_goal_label)
    val valueLabel = stringResource(R.string.stats_goal_minutes, minutes)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val sliderState = remember { SliderState(steps = 34, trackRange = 5f..180f) }
    sliderState.value = minutes.toFloat()
    Column {
        Slider(
            state = sliderState,
            onValueChange = { onChange(readingGoalMinutes(it)) },
            onValueChangeFinished = onFinished,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label; stateDescription = valueLabel },
            thumb = {
                Box(Modifier.size(width = 12.dp, height = 32.dp)
                    .background(scheme.primary.copy(alpha = 0.18f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 3.dp, height = 24.dp).background(scheme.primary, RoundedCornerShape(2.dp)))
                }
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(28.dp)) {
                    for (minute in 5..180 step 5) {
                        val position = (minute - 5) / 175f
                        val x = size.width * if (rtl) 1f - position else position
                        val tickHeight = when {
                            minute % 60 == 0 -> 22.dp
                            minute % 30 == 0 -> 15.dp
                            else -> 8.dp
                        }.toPx()
                        drawLine(
                            color = if (minute <= minutes) scheme.primary.copy(alpha = 0.6f)
                                else scheme.onSurface.copy(alpha = if (minute % 60 == 0) 0.45f else 0.16f),
                            start = Offset(x, size.height),
                            end = Offset(x, size.height - tickHeight),
                            strokeWidth = 1.5.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
        )
        // Same 6dp inset as the custom thumb's half-width; pin the final label
        // inside the card instead of letting "3 h" extend beyond its edge.
        Layout(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            content = {
                listOf(30, 60, 120, 180).forEach { mark ->
                    Text(if (mark < 60) stringResource(R.string.stats_goal_minutes, mark)
                        else stringResource(R.string.profile_goal_hours, mark / 60),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (mark <= minutes) scheme.primary else scheme.onSurfaceVariant)
                }
            },
        ) { measurables, constraints ->
            val labels = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
            layout(constraints.maxWidth, labels.maxOfOrNull { it.height } ?: 0) {
                listOf(30, 60, 120, 180).forEachIndexed { index, mark ->
                    val placeable = labels[index]
                    val x = ((mark - 5) / 175f * constraints.maxWidth - placeable.width / 2f).roundToInt()
                        .coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                    placeable.placeRelative(x, 0)
                }
            }
        }
    }
}
