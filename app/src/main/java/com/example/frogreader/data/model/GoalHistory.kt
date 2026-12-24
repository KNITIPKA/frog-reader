package com.example.frogreader.data.model

import java.time.LocalDate
import java.util.TreeMap
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Local calendar days, independent of time zone offsets. Older readings retain the initial estimate. */
@Serializable
data class GoalHistory(
    val initialMinutes: Int,
    val startedOn: Long,
    val changes: Map<Long, Int> = emptyMap(),
) {
    init {
        require(startedOn in LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay())
        require(initialMinutes in 1..180 && changes.values.all { it in 1..180 })
    }

    @Transient
    private val timeline = TreeMap(changes)

    fun minutesOn(day: LocalDate): Int =
        timeline.floorEntry(day.toEpochDay())?.value ?: initialMinutes

    fun withGoal(day: LocalDate, minutes: Int): GoalHistory {
        val key = day.toEpochDay()
        val before = timeline.lowerEntry(key)?.value ?: initialMinutes
        val updated = if (minutes == before) changes - key else changes + (key to minutes)
        return copy(changes = updated)
    }
}
