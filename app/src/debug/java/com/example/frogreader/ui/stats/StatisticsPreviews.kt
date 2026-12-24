package com.example.frogreader.ui.stats

import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.frogreader.data.AppSettings
import com.example.frogreader.ui.profile.ProfileDashboard
import kotlin.random.Random
import androidx.compose.ui.tooling.preview.Preview
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.data.model.GoalHistory
import java.time.LocalDate

// Advance the preview clock only. No repository or device clock changes.
private val today = LocalDate.of(2027, 12, 31)
private val history = GoalHistory(30, LocalDate.of(2026, 12, 12).toEpochDay())
    .withGoal(today.minusDays(14), 60)
    .withGoal(today.minusDays(1), 15)
private val stats = run {
    val random = Random(2027)
    val peaks = listOf(40, 85, 50, 115, 90, 25, 0, 30, 60, 130, 75, 80)
    val lastWeek = listOf(18, 145, 0, 31, 45)
    ReadingStats((0L..383L).associate { offset ->
        val day = today.minusDays(offset)
        val peak = peaks[day.monthValue - 1]
        val minutes = when {
            offset < 5 -> lastWeek[4 - offset.toInt()]
            peak == 0 || random.nextInt(5) == 0 -> 0
            else -> random.nextInt(1, peak)
        }
        day.toString() to minutes * 60L
    })
}
private val log = stats.dailySeconds.entries.filter { it.value >= 1800 }.filterIndexed { i, _ -> i % 5 == 0 }.map {
    val date = LocalDate.parse(it.key)
    ReadingLogEntry(it.key, "Example", finishedOn = ReadingLogDate(date.year, date.monthValue, date.dayOfMonth))
}

@Preview
@Composable
fun ProfilePreview() {
    var showStats by remember { mutableStateOf(false) }
    FrogReaderTheme(AppTheme.WHITE) {
        if (showStats) Statistics(stats, log, today, history, { showStats = false })
        else Surface(Modifier.systemBarsPadding()) {
            ProfileDashboard(AppSettings(dailyGoalMinutes = 15, goalHistory = history), emptyList(), stats, today, null,
                readingLogCount = log.size, onOpenStats = { showStats = true })
        }
    }
}

@Composable
private fun Example(theme: AppTheme, period: Period) {
    FrogReaderTheme(theme) { Statistics(stats, log, today, history, {}, period) }
}

@Preview
@Composable
fun WeekPreview() = Example(AppTheme.WHITE, Period.WEEK)

@Preview(widthDp = 320, fontScale = 1.4f)
@Composable
fun MonthPreview() = Example(AppTheme.SEPIA, Period.MONTH)

@Preview
@Composable
fun YearPreview() = Example(AppTheme.DUSK, Period.YEAR)
