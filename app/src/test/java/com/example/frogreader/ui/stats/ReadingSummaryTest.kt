package com.example.frogreader.ui.stats

import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.GoalHistory
import com.example.frogreader.ui.profile.readingActivity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingSummaryTest {
    private val today = LocalDate.of(2025, 1, 2)
    private val history = GoalHistory(30, today.toEpochDay())
    private val stats = ReadingStats(mapOf(
        "2024-12-27" to 3600L, "2024-12-30" to 1800L, "2024-12-31" to 1800L,
        "2025-01-01" to 1900L, "2025-01-02" to 1799L, "2025-01-03" to 9000L,
    ))

    @Test fun weekCrossesYearAndSkipsFuture() {
        val week = readingSummary(Period.WEEK, today, today, stats, history, emptyList())
        assertEquals(LocalDate.of(2024, 12, 30), week.start)
        assertEquals(LocalDate.of(2025, 1, 5), week.end)
        assertEquals(7299L, week.seconds)
        assertEquals(4, week.activeDays)
        assertEquals(3, week.goalDays)
    }

    @Test fun streakSurvivesUnfinishedTodayAndResetsAfterGap() {
        assertEquals(ReadingRecords(10899L, 3, 3, LocalDate.of(2024, 12, 27)), readingRecords(stats, today, history))
        assertEquals(0, readingRecords(stats, today.plusDays(3), history).currentStreak)
        assertEquals(ReadingRecords(0, 0, 0, null), readingRecords(ReadingStats(), today, history))
    }

    @Test fun partialDatesOnlyCountAtKnownPrecision() {
        val log = listOf(
            ReadingLogEntry("1", "A", finishedOn = ReadingLogDate(2025)),
            ReadingLogEntry("2", "B", finishedOn = ReadingLogDate(2025, 1)),
            ReadingLogEntry("3", "C", finishedOn = ReadingLogDate(2025, 1, 1)),
            ReadingLogEntry("4", "D", finishedOn = ReadingLogDate(2025, 1, 1), status = ReadingLogStatus.ABANDONED),
            ReadingLogEntry("5", "E"),
        )
        assertEquals(listOf(1, 2, 3), Period.entries.map {
            readingSummary(it, today, today, stats, history, log).finished
        })
    }

    @Test fun leapDayIsInFebruaryAndYear() {
        val leap = LocalDate.of(2024, 2, 29)
        val data = ReadingStats(mapOf(leap.toString() to 90L))
        assertEquals(leap, readingSummary(Period.MONTH, leap, today, data, history, emptyList()).end)
        assertEquals(90L, readingSummary(Period.YEAR, leap, today, data, history, emptyList()).months[1])
    }

    @Test fun swipeRequiresIntentionalMovement() {
        assertEquals(0L, swipeOffset(7f, 900f))
        assertEquals(0L, swipeOffset(-25f, 0f))
        assertEquals(1L, swipeOffset(-20f, -900f))
        assertEquals(-1L, swipeOffset(55f, 0f))
    }

    @Test fun compareElapsedDaysOnlyAcrossYearBoundary() {
        val reading = ReadingStats(mapOf("2024-12-23" to 60L, "2024-12-26" to 60L, "2024-12-27" to 90L))
        val week = readingSummary(Period.WEEK, today, today, reading, history, emptyList())
        assertEquals(LocalDate.of(2024, 12, 23), week.previousStart)
        assertEquals(LocalDate.of(2024, 12, 26), week.previousEnd)
        assertEquals(120L, week.previousSeconds)
    }

    @Test fun completeFebruaryComparesWithAllOfJanuary() {
        val feb = LocalDate.of(2024, 2, 1)
        val summary = readingSummary(Period.MONTH, feb, today, ReadingStats(mapOf("2024-01-31" to 321L)), history, emptyList())
        assertEquals(321L, summary.previousSeconds)
        assertEquals(feb.minusDays(1), summary.previousEnd)
    }

    @Test fun goalChangesPreserveYesterdayAcrossProfileCalendarAndRecords() {
        val goals = GoalHistory(60, today.minusDays(30).toEpochDay()).withGoal(today.minusDays(1), 15)
        val data = ReadingStats(mapOf(
            "2024-12-30" to 2700L, "2024-12-31" to 3600L,
            "2025-01-01" to 900L, "2025-01-02" to 1200L,
        ))
        val profile = readingActivity(data, 15, today, goals)
        assertEquals(0.75f, profile.weekDays.first().fraction, 0.001f)
        assertEquals(3, profile.streak)
        assertEquals(3, readingSummary(Period.WEEK, today, today, data, goals, emptyList()).goalDays)
        assertEquals(3, readingRecords(data, today, goals).bestStreak)
        val raised = goals.withGoal(today, 60)
        assertEquals(2, readingActivity(data, 60, today, goals).streak)
        assertEquals(2, readingRecords(data, today, raised).currentStreak)
        assertEquals(1, readingSummary(Period.YEAR, today, today, data, raised, emptyList()).goalDays)
        assertEquals(goals, raised.withGoal(today, 15))
    }
}
