package com.example.frogreader.ui.stats.insights

import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.ReadingStatus
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** What happens between the reader and particular books. */
internal val bookInsights: List<ReaderFacts.() -> Insight?> = listOf(
    ReaderFacts::bestDayWithBook, ReaderFacts::booksAtOnce, ReaderFacts::quickestOrLongest, ReaderFacts::betweenBooks,
    ReaderFacts::whereDropped, ReaderFacts::mostReadAuthor, ReaderFacts::markingHours, ReaderFacts::mostMarked,
    ReaderFacts::onThisDay, ReaderFacts::comeback, ReaderFacts::nearlyThere,
    ReaderFacts::tookOff, ReaderFacts::sittingsLeft,
)

internal val longDay: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)

private fun ReaderFacts.bestDayWithBook(): Insight? {
    val best = steady.filterKeys { it in books }.flatMap { (bookId, slices) ->
        slices.groupBy { it.day }.map { (day, parts) -> Triple(bookId, day, parts) }
    }.filter { (_, _, parts) -> parts.sumOf { it.seconds } >= 20 * 60 }.maxByOrNull { it.third.progressMade() } ?: return null
    val (bookId, day, parts) = best
    val percent = (parts.progressMade() * 100).roundToInt()
    if (percent < 20) return null
    return Insight(
        InsightKind.BEST_DAY_WITH_BOOK, (percent / 60.0).coerceAtMost(1.0) * confidence(sittings.size, 5), R.string.insight_day_eyebrow,
        Phrase(R.string.insight_day_title, percent, title(bookId).orEmpty()),
        Phrase(R.string.insight_day_note, Phrase.Time(parts.sumOf { it.seconds })), Figure.CoverDay(LocalDate.parse(day)), bookId,
    )
}

private fun ReaderFacts.booksAtOnce(): Insight? {
    val byWeek = recentSittings(56).groupBy { daysAgo(it.day) / 7 }
    val weeks = byWeek.values.map { week -> week.groupBy { it.bookId }.count { (_, read) -> read.sumOf { it.seconds } >= 300 } }.filter { it > 0 }
    if (weeks.size < 4) return null
    val usual = weeks.map { it.toDouble() }.median()!!.roundToInt()
    val same = weeks.count { it == usual }.toDouble() / weeks.size
    val single = usual == 1 && same >= .8
    if (!single && usual < 3) return null
    val shown = recentSittings(56).filter { it.bookId in books }.groupBy { it.bookId }.entries.sortedByDescending { (_, read) -> read.sumOf { it.seconds } }.map { it.key }.take(usual)
    if (shown.isEmpty()) return null
    return Insight(
        InsightKind.BOOKS_AT_ONCE, (if (single) .7 else surprise(usual.toDouble(), 6.0)) * confidence(weeks.size, 3), R.string.insight_once_eyebrow,
        if (single) Phrase(R.string.insight_once_one) else Phrase(R.string.insight_once_many, usual), Phrase(R.string.insight_last_weeks, 8),
        Figure.Covers(shown),
    )
}

/** Opened here and marked as finished, or added with one date for everything, is not yet read. */
private val ReadingLogEntry.isRead: Boolean
    get() = if (source == ReadingLogSource.FROGREADER) readingSeconds >= 30 * 60 else startedOn != finishedOn

/** Days from the first to the last one, for books read here from beginning to end. */
private fun ReaderFacts.finishedDays() = log.filter { it.isRead }.mapNotNull { entry ->
    val start = entry.startedOn?.exactDay() ?: return@mapNotNull null
    val end = entry.finishedOn?.exactDay() ?: return@mapNotNull null
    if (entry.status != ReadingLogStatus.FINISHED || entry.source != ReadingLogSource.FROGREADER || end < start) null
    else entry to ChronoUnit.DAYS.between(start, end).toInt() + 1
}

private fun ReaderFacts.quickestOrLongest(): Insight? {
    val finished = finishedDays()
    if (finished.size < 4) return null
    val usual = finished.map { it.second.toDouble() }.median()!!
    val quick = finished.minBy { it.second }
    val long = finished.maxBy { it.second }
    val quicker = usual / quick.second
    val longer = long.second / usual
    val (entry, days) = if (quicker >= longer) quick else long
    if (maxOf(quicker, longer) < 2) return null
    val name = shortTitle(entry.title)
    return Insight(
        InsightKind.QUICKEST_OR_LONGEST, surprise(maxOf(quicker, longer), 5.0) * confidence(finished.size, 4),
        if (quicker >= longer) R.string.insight_quick_eyebrow else R.string.insight_long_eyebrow,
        Phrase(R.string.insight_value, name), null,
        Figure.Days(days, usual.roundToInt()), entry.linkedBookId?.takeIf { it in books } ?: return null,
    )
}

private fun ReaderFacts.betweenBooks(): Insight? {
    val read = log.filter { it.isRead }
    val starts = read.mapNotNull { entry -> entry.startedOn?.exactDay()?.let { entry.id to it } }.sortedBy { it.second }
    val pauses = read.filter { it.status == ReadingLogStatus.FINISHED }.mapNotNull { entry ->
        val end = entry.finishedOn?.exactDay() ?: return@mapNotNull null
        starts.firstOrNull { (id, day) -> id != entry.id && day >= end }?.let { ChronoUnit.DAYS.between(end, it.second).toDouble() }
    }
    if (pauses.size < 4) return null
    val usual = pauses.median()!!.roundToInt()
    val near = pauses.count { kotlin.math.abs(it - usual) <= maxOf(1.0, usual * .5) }.toDouble() / pauses.size
    if (near < .5) return null
    return Insight(
        InsightKind.BETWEEN_BOOKS, near * confidence(pauses.size, 5), R.string.insight_between_eyebrow,
        if (usual == 0) Phrase(R.string.insight_between_same) else Phrase.count(R.plurals.insight_between_title, usual),
        Phrase.count(R.plurals.insight_between_note, pauses.size),
        Figure.Gap(usual),
    )
}

private fun ReaderFacts.whereDropped(): Insight? {
    val places = log.filter { it.status == ReadingLogStatus.ABANDONED }.mapNotNull { it.progressFraction }.filter { it in .01f.. .97f }.map { it.toDouble() }
    if (places.size < 3) return null
    val usual = places.median()!!
    val near = places.count { kotlin.math.abs(it - usual) <= .1 }.toDouble() / places.size
    if (near < .6) return null
    return Insight(
        InsightKind.WHERE_DROPPED, near * confidence(places.size, 3), R.string.insight_drop_eyebrow,
        Phrase(R.string.insight_drop_title), Phrase.count(R.plurals.insight_drop_note, places.size),
        Figure.LeftAt(usual.toFloat()),
    )
}

private fun ReaderFacts.mostReadAuthor(): Insight? {
    val byAuthor = log.filter { it.author.isNotBlank() && it.status != ReadingLogStatus.ABANDONED }.groupBy { it.author.trim().lowercase() }
        .mapValues { (_, all) -> all.distinctBy { it.title.trim().lowercase() } }.values.sortedByDescending { it.size }
    val most = byAuthor.firstOrNull() ?: return null
    val next = byAuthor.getOrNull(1)?.size ?: 0
    if (most.size < 3 || most.size == next) return null
    return Insight(
        InsightKind.MOST_READ_AUTHOR, surprise(most.size.toDouble() / maxOf(next, 1), 4.0).coerceAtLeast(.4) * confidence(most.size, 3),
        R.string.insight_author_eyebrow, Phrase(R.string.insight_author_title, most.size, most.first().author.trim()),
        Phrase(R.string.insight_author_note), if (most.size <= 7) Figure.Shelf(most.size) else Figure.LongShelf(most.size),
        most.firstNotNullOfOrNull { entry -> entry.linkedBookId?.takeIf { it in books } },
    )
}

private fun ReaderFacts.markingHours(): Insight? {
    val hours = books.values.flatMap { it.quotes }.map { Instant.ofEpochMilli(it.createdAtMillis).atZone(zone).hour }
    val seconds = sittings.groupBy { DayPart.of(it.start.hour) }.mapValues { (_, all) -> all.sumOf { it.seconds }.toDouble() }
    val total = seconds.values.sum()
    if (hours.size < 8 || total < 3600) return null
    val (part, marks) = hours.groupingBy(DayPart::of).eachCount().maxBy { (part, count) -> count - hours.size * (seconds[part] ?: 0.0) / total }
    val share = marks.toDouble() / hours.size
    val reading = (seconds[part] ?: 0.0) / total
    if (share < .35 || share < reading * 1.3 || !standsOut(share, reading, hours.size)) return null
    return Insight(
        InsightKind.MARKING_HOURS, surprise(share / reading.coerceAtLeast(.05), 3.0) * confidence(hours.size, 10), R.string.insight_marks_eyebrow,
        Phrase(R.string.insight_marks_title, Phrase(part.within)), Phrase(R.string.insight_marks_note, (reading * 100).roundToInt()),
        Figure.Sky(listOf(Figure.Sky.View(part.middle, Phrase(R.string.insight_percent, (share * 100).roundToInt()), Phrase(R.string.insight_marks_marks)))),
    )
}

private fun ReaderFacts.mostMarked(): Insight? {
    val marked = books.values.filter { it.quotes.isNotEmpty() }.sortedByDescending { it.quotes.size }
    val most = marked.firstOrNull() ?: return null
    val share = most.quotes.size.toDouble() / marked.sumOf { it.quotes.size }
    val minutes = sittings.filter { it.bookId == most.id }.sumOf { it.seconds } / 60
    if (most.quotes.size < 5 || marked.size < 2 || share < .4 || minutes < 20) return null
    return Insight(
        InsightKind.MOST_MARKED, share * confidence(most.quotes.size, 6), R.string.insight_marked_eyebrow,
        Phrase(R.string.insight_marked_title, most.quotes.size, shortTitle(most.title)),
        Phrase(R.string.insight_marked_note, Phrase.Time(minutes * 60 / most.quotes.size)),
        Figure.Tabs(most.quotes.size), most.id,
    )
}

private fun ReaderFacts.onThisDay(): Insight? {
    val anniversaries = (1L..10L).map { today.minusYears(it) to Phrase.count(R.plurals.insight_years_ago, it.toInt()) } +
        (today.minusMonths(6) to Phrase(R.string.insight_half_year_ago))
    for ((day, title) in anniversaries) {
        val read = sittings.filter { it.day == day && it.bookId in books }.groupBy { it.bookId }.maxByOrNull { (_, all) -> all.sumOf { it.seconds } } ?: continue
        val seconds = read.value.sumOf { it.seconds }
        if (seconds < 300) continue
        return Insight(
            InsightKind.ON_THIS_DAY, .95, R.string.insight_memory_eyebrow, title,
            Phrase(R.string.insight_memory_note, title(read.key).orEmpty(), Phrase.Time(seconds)), Figure.Photo(Phrase(R.string.insight_value, day.format(longDay))), read.key,
        )
    }
    return null
}

private fun ReaderFacts.comeback(): Insight? {
    val returns = sittings.groupBy { it.bookId }.filterKeys { it in books }.flatMap { (bookId, all) ->
        (1 until all.size).map { index -> Triple(bookId, ChronoUnit.DAYS.between(all[index - 1].day, all[index].day), all.drop(index)) }
    }.filter { (_, days, after) -> days >= 30 && after.sumOf { it.seconds } >= 20 * 60 }
    val (bookId, days, after) = returns.maxByOrNull { it.second } ?: return null
    return Insight(
        InsightKind.COMEBACK, surprise(days / 14.0, 12.0) * (if (daysAgo(after.first().day) <= 60) 1.0 else .6), R.string.insight_return_eyebrow,
        Phrase(R.string.insight_return_title, title(bookId).orEmpty()),
        Phrase(R.string.insight_return_note, after.first().day.format(longDay), Phrase.Time(after.sumOf { it.seconds })),
        Figure.Return(Phrase.count(R.plurals.insight_days, days.toInt())), bookId,
    )
}

private fun ReaderFacts.nearlyThere(): Insight? {
    val close = books.values.filter { book ->
        book.status == ReadingStatus.READING && !book.hasFinishedReading && !book.archived && book.progress.fraction in .8f.. .985f
    }.mapNotNull { book ->
        val last = sittings.lastOrNull { it.bookId == book.id }?.day ?: return@mapNotNull null
        val slices = steady[book.id].orEmpty()
        val seconds = slices.sumOf { it.seconds }
        if (daysAgo(last) < 14 || seconds < 15 * 60) null
        else Triple(book, last, ((1 - book.progress.fraction) * seconds / slices.progressMade()).toLong())
    }
    val (book, last, rest) = close.maxByOrNull { it.first.progress.fraction } ?: return null
    if (rest < 120) return null
    return Insight(
        InsightKind.NEARLY_THERE, .8 * confidence(daysAgo(last), 10), R.string.insight_near_eyebrow,
        Phrase(R.string.insight_near_title, ((1 - book.progress.fraction) * 100).roundToInt().coerceAtLeast(1), shortTitle(book.title)),
        Phrase(R.string.insight_near_note, Phrase.Time(rest), last.format(longDay)), Figure.CoverBar(book.progress.fraction), book.id,
    )
}

/** A book that went slowly for days and was then finished in a few. */
private fun ReaderFacts.tookOff(): Insight? {
    class Turn(val bookId: String, val percent: Int, val slowDays: Int, val fastDays: Int)
    val turns = steady.filterKeys { books[it]?.hasFinishedReading == true }.mapNotNull { (bookId, slices) ->
        val rows = slices.sortedBy { it.started }
        // Only a book read here from beginning to end, once.
        if (rows.first().initial > .05f || rows.maxOf { it.final } < .9f || rows.progressMade() > 1.3) return@mapNotNull null
        val first = LocalDate.parse(rows.first().day)
        val last = LocalDate.parse(rows.last().day)
        (15..50 step 5).mapNotNull { percent ->
            val crossed = LocalDate.parse(rows.first { it.final >= percent / 100f }.day)
            val slow = ChronoUnit.DAYS.between(first, crossed).toInt()
            val fast = ChronoUnit.DAYS.between(crossed, last).toInt() + 1
            Turn(bookId, percent, slow, fast).takeIf { slow >= 7 && slow >= fast * 2 }
        }.maxByOrNull { it.slowDays.toDouble() / it.percent / (it.fastDays.toDouble() / (100 - it.percent)) }
    }
    val best = turns.maxByOrNull { it.slowDays.toDouble() / it.fastDays } ?: return null
    return Insight(
        InsightKind.BOOK_TOOK_OFF, surprise(best.slowDays.toDouble() / best.fastDays, 5.0).coerceAtLeast(.5) * .8, R.string.insight_off_eyebrow,
        Phrase(R.string.insight_off_title, title(best.bookId).orEmpty(), best.percent), null,
        Figure.Stretches(
            Figure.Amount(Phrase(R.string.insight_off_first, best.percent), Phrase.count(R.plurals.insight_days, best.slowDays), best.slowDays.toDouble()),
            Figure.Amount(Phrase(R.string.insight_off_rest), Phrase.count(R.plurals.insight_days, best.fastDays), best.fastDays.toDouble()),
        ), best.bookId,
    )
}

private fun ReaderFacts.sittingsLeft(): Insight? {
    val last = sittings.lastOrNull { daysAgo(it.day) <= 7 && books[it.bookId]?.let { book ->
        book.status == ReadingStatus.READING && !book.hasFinishedReading && book.progress.fraction in .3f.. .97f
    } == true } ?: return null
    val book = books.getValue(last.bookId)
    val own = sittings.filter { it.bookId == book.id && it.seconds >= 180 }
    val slices = steady[book.id].orEmpty()
    val seconds = slices.sumOf { it.seconds }
    if (own.size < 4 || seconds < 45 * 60) return null
    // Match the rest of Statistics, which shows elapsed whole minutes.
    val secondsLeft = ((1 - book.progress.fraction) * seconds / slices.progressMade()).roundToInt()
    val minutes = (secondsLeft / 60).coerceAtLeast(1)
    val usual = own.takeLast(10).map { it.seconds / 60.0 }.median() ?: return null
    // Round the boundaries, so the bookmarks add up to the headline even for a half-minute median.
    fun boundary(n: Int) = (n * usual).roundToInt().coerceAtMost(minutes)
    val left = (1..12).firstOrNull { boundary(it) == minutes } ?: return null
    val sessions = List(left) { boundary(it + 1) - boundary(it) }
    return Insight(
        InsightKind.SITTINGS_LEFT, .75 * confidence(own.size, 4), R.string.insight_left_eyebrow,
        Phrase(R.string.insight_value, shortTitle(book.title)),
        Phrase.count(R.plurals.insight_time_left, left, Phrase.Time(minutes * 60L)),
        Figure.Finish(book.progress.fraction, sessions), book.id,
    )
}
