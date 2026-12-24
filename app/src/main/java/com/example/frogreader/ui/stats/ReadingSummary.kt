package com.example.frogreader.ui.stats

import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.streakDays
import com.example.frogreader.data.model.GoalHistory
import java.time.LocalDate

internal enum class Period { WEEK, MONTH, YEAR }

internal fun Period.start(date: LocalDate): LocalDate = when (this) {
    Period.WEEK -> date.minusDays(date.dayOfWeek.value - 1L)
    Period.MONTH -> date.withDayOfMonth(1)
    Period.YEAR -> date.withDayOfYear(1)
}

internal fun Period.shift(date: LocalDate, offset: Long): LocalDate = when (this) {
    Period.WEEK -> date.plusWeeks(offset)
    Period.MONTH -> date.plusMonths(offset)
    Period.YEAR -> date.plusYears(offset)
}

internal data class ReadingSummary(
    val start: LocalDate,
    val end: LocalDate,
    val seconds: Long,
    val activeDays: Int,
    val goalDays: Int,
    val finished: Int,
    val months: List<Long>,
    val previousSeconds: Long,
    val previousStart: LocalDate,
    val previousEnd: LocalDate,
)

internal fun finishedIn(period: Period, start: LocalDate, today: LocalDate, log: List<ReadingLogEntry>): Int {
    val end = period.shift(start, 1).minusDays(1)
    return log.count { entry ->
        val finish = entry.finishedOn ?: return@count false
        if (entry.status != ReadingLogStatus.FINISHED || !finish.isValid()) return@count false
        // Never assign a year-only or month-only finish to an invented day.
        when (period) {
            Period.YEAR -> finish.year == start.year
            Period.MONTH -> finish.year == start.year && finish.month == start.monthValue
            Period.WEEK -> finish.day != null && finish.toLocalDate() in start..end
        } && finish.toLocalDate() <= today
    }
}

internal fun readingSummary(
    period: Period,
    date: LocalDate,
    today: LocalDate,
    stats: ReadingStats,
    history: GoalHistory,
    log: List<ReadingLogEntry>,
): ReadingSummary {
    val start = period.start(date)
    val end = period.shift(start, 1).minusDays(1)
    val days = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= minOf(end, today) }
    var active = 0
    var goals = 0
    val months = MutableList(12) { 0L }
    for (day in days) {
        val seconds = stats.secondsOn(day)
        if (seconds <= 0) continue
        months[day.monthValue - 1] += seconds
        active++
        if (seconds >= history.minutesOn(day) * 60L) goals++
    }
    val finished = finishedIn(period, start, today, log)
    val previousStart = period.shift(start, -1)
    val partial = end > today
    // Compare a running period with the same number of elapsed calendar days.
    val previousEnd = if (partial) {
        minOf(start.minusDays(1), previousStart.plusDays(today.toEpochDay() - start.toEpochDay()))
    } else start.minusDays(1)
    val previousSeconds = generateSequence(previousStart) { it.plusDays(1) }
        .takeWhile { it <= previousEnd }.sumOf { stats.secondsOn(it).coerceAtLeast(0) }
    return ReadingSummary(start, end, months.sum(), active, goals, finished, months, previousSeconds, previousStart, previousEnd)
}

internal data class ReadingRecords(
    val seconds: Long,
    val currentStreak: Int,
    val bestStreak: Int,
    val bestDate: LocalDate?,
)

internal fun readingRecords(stats: ReadingStats, today: LocalDate, history: GoalHistory): ReadingRecords {
    val days = stats.dailySeconds.mapNotNull { (key, seconds) ->
        if (seconds <= 0) return@mapNotNull null
        runCatching { LocalDate.parse(key) }.getOrNull()?.takeIf { it <= today }
    }.sorted()
    var previous: LocalDate? = null
    var run = 0
    var best = 0
    for (day in days) {
        if (stats.secondsOn(day) < history.minutesOn(day) * 60L) continue
        run = if (previous == day.minusDays(1)) run + 1 else 1
        best = maxOf(best, run)
        previous = day
    }
    return ReadingRecords(
        days.sumOf(stats::secondsOn), stats.streakDays(history, today),
        best, days.maxByOrNull(stats::secondsOn),
    )
}

// Short flicks and deliberate drags both move one period. Ignore small corrections.
internal fun swipeOffset(distanceDp: Float, velocityDp: Float): Long = when {
    distanceDp <= -48 || (distanceDp < -8 && velocityDp < -550) -> 1
    distanceDp >= 48 || (distanceDp > 8 && velocityDp > 550) -> -1
    else -> 0
}
