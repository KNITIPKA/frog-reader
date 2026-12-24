package com.example.frogreader.ui.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.profile.profileReadingStyle
import com.example.frogreader.ui.theme.cardInsetSurface
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Four complete occurrences of each weekday, consistent with the profile. */
internal fun weekdayTotals(stats: ReadingStats, today: LocalDate): List<Long> {
    val seconds = MutableList(7) { 0L }
    for (offset in 1L..28L) {
        val day = today.minusDays(offset)
        seconds[day.dayOfWeek.ordinal] += stats.secondsOn(day).coerceAtLeast(0)
    }
    return seconds
}

internal data class Rhythm(val hours: List<Long>, val count: Int, val longest: Long)

internal fun readingRhythm(rows: List<ReadingInterval>, zone: ZoneId): Rhythm {
    val hours = MutableList(24) { 0L }
    val sessions = mutableMapOf<String, Long>()
    for (part in hourSlices(rows, zone)) {
        hours[part.hour] += part.seconds
        sessions[part.session] = sessions.getOrDefault(part.session, 0L) + part.seconds
    }
    return Rhythm(hours, sessions.size, sessions.values.maxOrNull() ?: 0L)
}

internal data class WindowModeSummary(
    val windowRes: Int,
    val isDaylight: Boolean,
    val avgSessionSeconds: Long,
)

internal data class DaySplitRhythm(
    val weekday: WindowModeSummary?,
    val weekend: WindowModeSummary?,
)

internal fun computeDaySplitRhythm(rows: List<ReadingInterval>, zone: ZoneId): DaySplitRhythm {
    fun summarize(subset: List<ReadingInterval>): WindowModeSummary? {
        if (subset.isEmpty()) return null
        val slices = hourSlices(subset, zone)
        val total = slices.sumOf { it.seconds }
        if (total <= 0L) return null
        val buckets = longArrayOf(0L, 0L, 0L, 0L) // Morning 5..11, Afternoon 12..16, Evening 17..21, Late night 22..4
        for (slice in slices) {
            val idx = when (slice.hour) {
                in 5..11 -> 0
                in 12..16 -> 1
                in 17..21 -> 2
                else -> 3
            }
            buckets[idx] += slice.seconds
        }
        val bestIdx = buckets.indices.maxBy { buckets[it] }
        val windowRes = when (bestIdx) {
            0 -> R.string.stats_window_morning
            1 -> R.string.stats_window_afternoon
            2 -> R.string.stats_window_evening
            else -> R.string.stats_window_late_night
        }
        val sessionCount = subset.mapTo(hashSetOf()) { it.session }.size.coerceAtLeast(1)
        return WindowModeSummary(
            windowRes = windowRes,
            isDaylight = bestIdx <= 1,
            avgSessionSeconds = (total / sessionCount).coerceAtLeast(60L),
        )
    }
    val (weekends, weekdays) = rows.partition { row ->
        val date = runCatching { LocalDate.parse(row.day) }.getOrNull()
            ?: Instant.ofEpochMilli(row.started).atZone(zone).toLocalDate()
        date.dayOfWeek.value >= 6
    }
    return DaySplitRhythm(
        weekday = summarize(weekdays),
        weekend = summarize(weekends),
    )
}

@Composable
internal fun ReadingPortrait(stats: ReadingStats, today: LocalDate, rhythm: Rhythm? = null, ready: Boolean = true) {
    val hasAnyReading = remember(stats, today) {
        weekdayTotals(stats, today).sum() > 0L || stats.dailySeconds.any { (k, v) -> v > 0L && k <= today.toString() }
    }
    if (!hasAnyReading) return
    val style = remember(stats, today) { profileReadingStyle(stats, today) }
    val peakHour = remember(rhythm) {
        val peak = rhythm?.hours?.maxOrNull() ?: 0L
        if (peak > 0L) rhythm?.hours?.indexOf(peak) else null
    }
    val noteRes = when (style) {
        R.string.profile_style_weekend -> R.string.stats_style_note_weekend
        R.string.profile_style_sprint -> R.string.stats_style_note_sprint
        else -> when {
            peakHour != null && (peakHour >= 21 || peakHour <= 2) -> R.string.stats_style_note_chapter_night
            peakHour != null && peakHour in 5..11 -> R.string.stats_style_note_chapter_morning
            else -> R.string.stats_style_note_chapter_steady
        }
    }
    PersonaCard(style, noteRes, showNote = ready)
}

@Composable
internal fun PersonaCard(styleRes: Int, noteRes: Int, showNote: Boolean = true) {
    val art = remember(styleRes) { PersonaArt.of(styleRes) }
    val noteAlpha = animateFloatAsState(if (showNote) 1f else 0f, FrogMotion.fadeAlpha, label = "personaNote")
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 164.dp)
            .clip(RoundedCornerShape(24.dp))
            .then(remember(art) { art.background() })
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Text(
            stringResource(R.string.fr_style).uppercase(Locale.ENGLISH),
            fontSize = 11.sp,
            lineHeight = 15.sp,
            letterSpacing = 1.15.sp,
            fontWeight = FontWeight.Bold,
            color = art.eyebrow,
        )
        Text(
            stringResource(styleRes),
            fontFamily = FontFamily.Serif,
            fontSize = 32.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.9).sp,
            fontWeight = FontWeight.Medium,
            color = art.ink,
            modifier = Modifier.fillMaxWidth(0.66f),
        )
        Text(
            stringResource(noteRes),
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium,
            color = art.ink,
            modifier = Modifier.padding(top = 2.dp).graphicsLayer { alpha = noteAlpha.value },
        )
    }
}

private fun shortWeekdayDuration(seconds: Long): String {
    val mins = (seconds + 30L) / 60L
    if (mins <= 0L) return if (seconds > 0L) "1m" else "0m"
    if (mins < 60L) return "${mins}m"
    val h = mins / 60L
    val rem = mins % 60L
    return if (rem == 0L) "${h}h" else "${h}h ${rem}m"
}

@Composable
internal fun WeekdayPattern(stats: ReadingStats, today: LocalDate) {
    val totals = remember(stats, today) { weekdayTotals(stats, today) }
    val peak = totals.max()
    if (peak == 0L) return
    val bestIdx = totals.indexOf(peak)
    val bestDayName = DayOfWeek.of(bestIdx + 1).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val colors = MaterialTheme.colorScheme
    StatsCard {
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.stats_favorite_day, bestDayName),
                    fontSize = 17.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.stats_avg_short, shortWeekdayDuration(peak / 4L)),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                totals.forEachIndexed { index, seconds ->
                    val day = DayOfWeek.of(index + 1)
                    val label = day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                    val avgSeconds = seconds / 4L
                    val isBest = index == bestIdx
                    val description = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + readingTime(avgSeconds)
                    val barFraction = if (seconds > 0L) (seconds.toFloat() / peak).coerceIn(0.16f, 1f) else 0f
                    val barColor = if (isBest) {
                        colors.primary
                    } else {
                        lerp(colors.cardInsetSurface, colors.primary, 0.62f)
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) { contentDescription = description },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            shortWeekdayDuration(avgSeconds),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (seconds > 0L) colors.onSurface else colors.onSurfaceVariant,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        )
                        Box(
                            Modifier
                                .width(24.dp)
                                .height(62.dp)
                                .clip(CircleShape)
                                .background(colors.cardInsetSurface),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            if (barFraction > 0f) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(barFraction)
                                        .clip(CircleShape)
                                        .background(barColor),
                                )
                            }
                        }
                        Text(
                            label,
                            fontSize = 11.5.sp,
                            fontWeight = if (isBest) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isBest) colors.primary else colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HourlyPattern(
    rhythm: Rhythm,
    daySplit: DaySplitRhythm? = null,
) {
    val peak = rhythm.hours.max()
    if (peak <= 0L) return
    val peakHour = rhythm.hours.indexOf(peak)
    val colors = MaterialTheme.colorScheme
    StatsCard {
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.fr_rhythm),
                    fontSize = 17.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Text(
                    stringResource(R.string.stats_rhythm_peak, String.format(Locale.ENGLISH, "%02d:00", peakHour)),
                    color = colors.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                )
            }
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                rhythm.hours.forEachIndexed { hour, seconds ->
                    val frac = seconds.toFloat() / peak
                    val barHeight = if (seconds > 0L) (52f * frac).coerceAtLeast(7f).dp else 4.dp
                    val barColor = when {
                        hour == peakHour -> colors.primary
                        frac >= 0.55f -> lerp(colors.cardInsetSurface, colors.primary, 0.72f)
                        seconds > 0L -> lerp(colors.cardInsetSurface, colors.primary, 0.42f)
                        else -> colors.cardInsetSurface
                    }
                    val description = LocalTime.of(hour, 0).toString() + " " + readingTime(seconds)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(barHeight)
                            .semantics { contentDescription = description }
                            .background(barColor, CircleShape),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                for (hour in listOf("00", "06", "12", "18", "23")) {
                    Text(
                        hour,
                        color = colors.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
            if (daySplit != null && (daySplit.weekday != null || daySplit.weekend != null)) {
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    RhythmWindowTile(
                        label = stringResource(R.string.fr_weekdays),
                        summary = daySplit.weekday,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    RhythmWindowTile(
                        label = stringResource(R.string.fr_weekend),
                        summary = daySplit.weekend,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    Stat(R.string.fr_sessions, rhythm.count.toString())
                    Stat(R.string.fr_longest, readingTime(rhythm.longest))
                }
            }
        }
    }
}

@Composable
private fun RhythmWindowTile(
    label: String,
    summary: WindowModeSummary?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val iconRes = if (summary?.isDaylight == true) R.drawable.ic_fr_sun else R.drawable.ic_fr_moon_star
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(colors.cardInsetSurface)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
            )
            if (summary != null) {
                Icon(
                    frogIcon(iconRes),
                    null,
                    Modifier.size(16.dp),
                    tint = colors.primary,
                )
            }
        }
        Text(
            summary?.let { stringResource(it.windowRes) } ?: "—",
            fontSize = 18.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            summary?.let { stringResource(R.string.stats_avg_sessions, readingTime(it.avgSessionSeconds)) }
                ?: stringResource(R.string.stats_no_reading_recorded),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        )
    }
}
