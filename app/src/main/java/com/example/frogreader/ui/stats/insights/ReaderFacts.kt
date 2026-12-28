package com.example.frogreader.ui.stats.insights

import com.example.frogreader.data.TraceHistory
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.db.ReadingTrace
import com.example.frogreader.data.db.TraceKind
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.ln
import kotlin.math.sqrt

/** One stay with one book; breaks under five minutes belong to it. */
internal class Sitting(val bookId: String, val parts: List<ReadingInterval>, zone: ZoneId) {
    val seconds = parts.sumOf { it.seconds }
    val start: ZonedDateTime = Instant.ofEpochMilli(parts.first().started).atZone(zone)
    val end: ZonedDateTime = Instant.ofEpochMilli(parts.last().ended).atZone(zone)
    val startMinute = start.hour * 60 + start.minute
    val day: LocalDate = start.toLocalDate()
}

/** What the traces tell about one stay with one book. */
internal class Visit(val bookId: String, val traces: List<ReadingTrace>) {
    val pages = traces.filter { it.kind == TraceKind.PAGE.name }
    val millis = pages.sumOf { it.millis }
    /** Where the book was put down for good. */
    val left = traces.lastOrNull { it.kind == TraceKind.LEFT.name }
    val chapters = traces.count { it.kind == TraceKind.CHAPTER.name }
    /** Times the reader went elsewhere and came back, a word sent to a dictionary aside. */
    val absences: Int = run {
        var forWord = false
        traces.count { trace ->
            if (trace.kind == TraceKind.LEFT.name) forWord = trace.detail == TraceKind.LEFT_FOR_WORD
            trace.kind == TraceKind.CAME.name && !forWord && trace.millis > 3_000
        }
    }
}

/** A stretch of text that was really read, not flown over or left open on a table. */
internal class ReadPage(val trace: ReadingTrace, val hour: Int, val sinceStart: Long) {
    val minutes = trace.millis / 60_000.0
    val pace = trace.words / minutes
}

/** Everything the detectors look at, prepared once. */
internal class ReaderFacts(
    intervals: List<ReadingInterval>,
    val history: TraceHistory,
    val books: Map<String, Book>,
    val log: List<ReadingLogEntry>,
    val today: LocalDate,
    val zone: ZoneId,
) {
    val sittings: List<Sitting> = intervals.groupBy { it.session }.values
        .map { parts -> Sitting(parts.first().bookId, parts.sortedBy { it.started }, zone) }
        .filter { it.seconds >= 60 }.sortedBy { it.start.toInstant() }

    /** Slices in which the book moved on at a believable rate, so leaps through it are not taken for reading. */
    val steady: Map<String, List<ReadingInterval>> = intervals.groupBy { it.bookId }.mapValues { (_, rows) ->
        val moving = rows.filter { it.seconds >= 10 && it.final > it.initial }
        val usual = moving.map { it.rate }.median() ?: return@mapValues emptyList()
        moving.filter { it.rate <= usual * 5 }
    }

    val traces: List<ReadingTrace> = history.traces

    val visits: List<Visit> = traces.groupBy { it.bookId }.flatMap { (bookId, rows) ->
        rows.splitWhen { previous, next -> next.at - previous.at - next.millis > VisitGap || next.kind == TraceKind.CAME.name && next.millis > VisitGap }
            .map { Visit(bookId, it) }
    }

    val pages: List<ReadPage> = visits.flatMap { visit ->
        val start = visit.traces.first().let { if (it.kind == TraceKind.PAGE.name) it.at - it.millis else it.at }
        visit.pages.mapNotNull { page ->
            if (page.words < 40 || page.millis < 2_000 || page.words * 60_000L / page.millis !in ReadingPace) null
            else ReadPage(page, Instant.ofEpochMilli(page.at).atZone(zone).hour, page.at - page.millis - start)
        }
    }

    /** Words a minute in each book, from enough text to mean something. */
    val paceByBook: Map<String, Double> = pages.groupBy { it.trace.bookId }
        .mapValues { (_, read) -> read.sumOf { it.trace.words } to read.sumOf { it.minutes } }
        .filterValues { (words, _) -> words >= 1_500 }.mapValues { (_, sum) -> sum.first / sum.second }

    /** How each page compares with the usual pace of its own book: hard and easy books weigh the same. */
    val relativePace: List<Pair<ReadPage, Double>> = pages.mapNotNull { page -> paceByBook[page.trace.bookId]?.let { page to ln(page.pace / it) } }

    fun recentSittings(days: Long) = today.minusDays(days).let { since -> sittings.filter { it.day > since } }

    fun daysAgo(day: LocalDate): Long = ChronoUnit.DAYS.between(day, today)

    /** The name without its subtitle, which does not fit into a sentence. */
    fun title(bookId: String): String? = books[bookId]?.title?.let(::shortTitle)

    private companion object {
        const val VisitGap = 10 * 60_000L
        val ReadingPace = 50L..900L
    }
}

internal val ReadingInterval.rate: Double get() = (final - initial).toDouble() / seconds

internal fun shortTitle(title: String): String {
    val whole = title.trim()
    val short = whole.substringBefore(" (").substringBefore(':').substringBefore(';').trim()
    return if (short.length >= 3) short else whole
}

/** Null when only a year or a month is remembered. */
internal fun ReadingLogDate.exactDay(): LocalDate? = if (month != null && day != null && isValid()) LocalDate.of(year, month, day) else null

internal fun <T> List<T>.splitWhen(apart: (T, T) -> Boolean): List<List<T>> {
    if (isEmpty()) return emptyList()
    val parts = mutableListOf(mutableListOf(first()))
    for (index in 1 until size) if (apart(this[index - 1], this[index])) parts += mutableListOf(this[index]) else parts.last() += this[index]
    return parts
}

internal fun Collection<Double>.median(): Double? {
    if (isEmpty()) return null
    val sorted = sorted()
    return if (size % 2 == 1) sorted[size / 2] else (sorted[size / 2 - 1] + sorted[size / 2]) / 2
}

/** 0..1, growing with the amount of reading behind a fact; half at [half]. */
internal fun confidence(amount: Number, half: Number): Double = amount.toDouble().let { it / (it + half.toDouble()) }

/** 0..1, how far a value is from the usual; 1 once it is [full] times off in either direction. */
internal fun surprise(ratio: Double, full: Double): Double =
    if (ratio <= 0.0) 1.0 else (kotlin.math.abs(ln(ratio)) / ln(full)).coerceIn(0.0, 1.0)

/** A share seen in [n] cases that chance would hardly give when [expected] is the usual one. */
internal fun standsOut(share: Double, expected: Double, n: Int): Boolean {
    val error = sqrt(expected.coerceIn(.02, .98) * (1 - expected.coerceIn(.02, .98)) / n.coerceAtLeast(1))
    return kotlin.math.abs(share - expected) > 2 * error
}

/** Difference between the means of two samples when it is clearly more than noise, otherwise null. */
internal fun clearDifference(a: List<Double>, b: List<Double>): Double? {
    if (a.size < 2 || b.size < 2) return null
    fun spread(values: List<Double>) = values.average().let { mean -> values.sumOf { (it - mean) * (it - mean) } / (values.size - 1) / values.size }
    val difference = a.average() - b.average()
    return difference.takeIf { kotlin.math.abs(it) > 2.2 * sqrt(spread(a) + spread(b)) }
}
