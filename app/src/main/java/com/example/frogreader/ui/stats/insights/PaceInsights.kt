package com.example.frogreader.ui.stats.insights

import com.example.frogreader.R
import com.example.frogreader.data.db.TraceKind
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** How fast the reader reads, and what they do with the text. */
internal val paceInsights: List<ReaderFacts.() -> Insight?> = listOf(
    ReaderFacts::speed, ReaderFacts::speedByBook, ReaderFacts::speedByHour, ReaderFacts::warmUp, ReaderFacts::lastFifth,
    ReaderFacts::heldChapter, ReaderFacts::wordsRead, ReaderFacts::chapterEdge, ReaderFacts::unbroken,
    ReaderFacts::turningBack, ReaderFacts::lookedUp,
)

internal fun wordsPerMinute(pace: Double) = Phrase(R.string.insight_wpm, pace.roundToInt())

internal fun grouped(number: Long): String = "%,d".format(Locale.ENGLISH, number)

/** Two and three digits are all that is honest about a count of words. */
internal fun roundedWords(words: Long): Long {
    var step = 1L
    while (words / step >= 1_000) step *= 10
    return words / step * step
}

private fun ReaderFacts.speed(): Insight? {
    val words = pages.sumOf { it.trace.words.toLong() }
    if (words < 5_000 || pages.size < 30) return null
    val pace = words / pages.sumOf { it.minutes }
    return Insight(
        InsightKind.SPEED, .6 * confidence(words, 8_000), R.string.insight_speed_eyebrow,
        Phrase(R.string.insight_speed_title, pace.roundToInt()), Phrase(R.string.insight_speed_note, grouped(roundedWords(words))),
        Figure.Dial(pace.roundToInt()),
    )
}

private fun ReaderFacts.speedByBook(): Insight? {
    val known = paceByBook.filterKeys { it in books }
    val slow = known.minByOrNull { it.value } ?: return null
    val fast = known.maxByOrNull { it.value } ?: return null
    val ratio = fast.value / slow.value
    if (known.size < 2 || ratio < 1.2) return null
    val words = listOf(slow.key, fast.key).minOf { id -> pages.filter { it.trace.bookId == id }.sumOf { it.trace.words } }
    return Insight(
        InsightKind.SPEED_BY_BOOK, surprise(ratio, 1.8) * confidence(words, 3_000), R.string.insight_book_speed_eyebrow,
        Phrase(R.string.insight_book_speed_title, title(slow.key).orEmpty()),
        Phrase(R.string.insight_book_speed_note, times(ratio), title(fast.key).orEmpty()),
        Figure.Race(Figure.Race.Runner(slow.key, slow.value), Figure.Race.Runner(fast.key, fast.value)), slow.key,
    )
}

private fun times(ratio: Double): String = "%.1f".format(Locale.ENGLISH, ratio)

private fun ReaderFacts.speedByHour(): Insight? {
    val parts = relativePace.groupBy({ DayPart.of(it.first.hour) }, { it.second }).filterValues { it.size >= 25 }
    if (parts.size < 2) return null
    val fast = parts.maxBy { it.value.average() }
    val slow = parts.minBy { it.value.average() }
    val difference = clearDifference(fast.value, slow.value) ?: return null
    val percent = ((exp(difference) - 1) * 100).roundToInt()
    if (percent < 8) return null
    val usual = paceByBook.values.average()
    fun view(part: Map.Entry<DayPart, List<Double>>) =
        Figure.Sky.View(part.key.middle, wordsPerMinute(usual * exp(part.value.average())), Phrase(part.key.label))
    return Insight(
        InsightKind.SPEED_BY_HOUR, surprise(exp(difference), 1.35) * confidence(minOf(fast.value.size, slow.value.size), 25),
        R.string.insight_hour_speed_eyebrow, Phrase(R.string.insight_hour_speed_title, percent, Phrase(fast.key.within)),
        Phrase(R.string.insight_hour_speed_note), Figure.Sky(listOf(slow, fast).sortedBy { it.key }.map(::view)),
    )
}

private fun ReaderFacts.warmUp(): Insight? {
    val (first, later) = relativePace.partition { it.first.sinceStart < WarmUpMillis }
    if (first.size < 25 || later.size < 25) return null
    val difference = clearDifference(later.map { it.second }, first.map { it.second }) ?: return null
    val percent = ((exp(abs(difference)) - 1) * 100).roundToInt()
    if (percent < 8) return null
    val usual = paceByBook.values.average()
    fun pace(label: Int, pages: List<Pair<ReadPage, Double>>) =
        (usual * exp(pages.map { it.second }.average())).let { Figure.Amount(Phrase(label), wordsPerMinute(it), it) }
    return Insight(
        InsightKind.WARM_UP, surprise(exp(difference), 1.35) * confidence(minOf(first.size, later.size), 25), R.string.insight_speed_eyebrow,
        Phrase(if (difference > 0) R.string.insight_warm_faster else R.string.insight_warm_slower, percent), null,
        Figure.Paces(pace(R.string.insight_warm_first, first), pace(R.string.insight_warm_later, later)),
    )
}

private const val WarmUpMillis = 5 * 60_000L

/** Needs no traces: the reading time has always been kept together with the progress. */
private fun ReaderFacts.lastFifth(): Insight? {
    val profiles = steady.filterKeys { books[it]?.hasFinishedReading == true }.values.mapNotNull { slices ->
        val whole = slices.progressMade() / slices.sumOf { it.seconds }
        val fifths = (0 until 5).map { fifth ->
            val part = slices.filter { (((it.initial + it.final) / 2) * 5).toInt().coerceIn(0, 4) == fifth }
            part.sumOf { it.seconds }.takeIf { it >= 120 }?.let { part.progressMade() / it / whole }
        }
        fifths.filterNotNull().takeIf { it.size == 5 }
    }
    if (profiles.size < 2) return null
    val pace = (0 until 5).map { fifth -> profiles.map { it[fifth] }.median() ?: return null }
    val ratio = pace[4] / pace.take(4).average()
    // The same way in nearly every book, otherwise it is chance.
    val agree = profiles.count { (it[4] > it.take(4).average()) == (ratio > 1) }.toDouble() / profiles.size
    if (ratio in .87..1.15 || agree < .7) return null
    return Insight(
        InsightKind.LAST_FIFTH, surprise(ratio, 1.7) * confidence(profiles.size, 2) * agree, R.string.insight_end_eyebrow,
        Phrase(if (ratio > 1) R.string.insight_end_faster else R.string.insight_end_slower),
        Phrase.count(R.plurals.insight_end_note, profiles.size),
        Figure.Fifths(pace, ratio > 1, Phrase(R.string.insight_times, times(if (ratio > 1) ratio else 1 / ratio))),
    )
}

private fun ReaderFacts.heldChapter(): Insight? {
    val titles = traces.filter { it.kind == TraceKind.CHAPTER.name && it.detail != null }.associateBy({ it.bookId to it.chapter }, { it.detail!! })
    val held = pages.groupBy { it.trace.bookId to it.trace.chapter }.mapNotNull { (key, read) ->
        val words = read.sumOf { it.trace.words }
        val usual = paceByBook[key.first] ?: return@mapNotNull null
        if (key !in titles || key.first !in books || read.size < 6 || words < 1_200) null
        else Triple(key, usual / (words / read.sumOf { it.minutes }), words)
    }
    val (key, ratio, words) = held.maxByOrNull { it.second } ?: return null
    if (ratio < 1.35 || held.count { it.first.first == key.first } < 3) return null
    return Insight(
        InsightKind.HELD_CHAPTER, surprise(ratio, 2.0) * confidence(words, 1_500), R.string.insight_chapter_eyebrow,
        Phrase(R.string.insight_chapter_title, titles.getValue(key)),
        Phrase(R.string.insight_chapter_note, times(ratio), title(key.first).orEmpty()),
        Figure.ChapterPage(titles.getValue(key)), key.first,
    )
}

/** A novel of some three hundred pages. */
private const val NovelWords = 90_000L

private fun ReaderFacts.wordsRead(): Insight? {
    val novels = (history.wordsRead / NovelWords).toInt()
    if (novels < 2) return null
    return Insight(
        InsightKind.WORDS_READ, .7 * confidence(history.wordsRead, 60_000), R.string.insight_words_eyebrow,
        Phrase(R.string.insight_words_title, grouped(roundedWords(history.wordsRead))),
        Phrase(R.string.insight_words_novels, novels, grouped(NovelWords)),
        if (novels < 8) Figure.Shelf(novels) else Figure.LongShelf(novels),
    )
}

private fun ReaderFacts.chapterEdge(): Insight? {
    val stops = visits.filter { it.millis >= 3 * 60_000 }.mapNotNull { visit ->
        when (visit.left?.detail) {
            TraceKind.LEFT_AT_EDGE -> true
            TraceKind.LEFT_MIDWAY -> false
            else -> null
        }
    }
    val edge = stops.count { it }
    val share = edge.toDouble() / stops.size.coerceAtLeast(1)
    val percent = (share * 100).roundToInt()
    // A chapter of ten pages gives a careless stop about one chance in six to fall on its edge.
    if (stops.size < 8 || percent < 60 || !standsOut(share, .17, stops.size)) return null
    return Insight(
        InsightKind.CHAPTER_EDGE, surprise(share / .17, 5.0) * confidence(stops.size, 8), R.string.insight_edge_eyebrow,
        Phrase(R.string.insight_edge_title), Phrase(R.string.insight_edge_note, edge, stops.size),
        Figure.ChapterBreak,
    )
}

private fun ReaderFacts.unbroken(): Insight? {
    val long = visits.filter { it.millis >= 8 * 60_000 }
    val whole = long.filter { it.absences == 0 }
    val share = whole.size.toDouble() / long.size.coerceAtLeast(1)
    if (long.size < 6 || share < .6) return null
    val longest = whole.maxBy { it.millis }
    return Insight(
        InsightKind.UNBROKEN, (share - .3) * confidence(long.size, 6), R.string.insight_unbroken_eyebrow,
        Phrase(R.string.insight_unbroken_title, whole.size, long.size),
        Phrase(R.string.insight_unbroken_note, Phrase.Time(longest.millis / 1000), title(longest.bookId) ?: return null),
        Figure.Ring(share.toFloat()),
    )
}

private fun ReaderFacts.turningBack(): Insight? {
    val turned = traces.filter { it.kind in setOf(TraceKind.BACK.name, TraceKind.PAGE.name) }.groupBy { it.bookId }
        .mapValues { (_, rows) -> rows.count { it.kind == TraceKind.BACK.name } to rows.count { it.kind == TraceKind.PAGE.name } }
        .filterValues { (_, read) -> read >= 40 }.filterKeys { it in books }
    val (bookId, counts) = turned.maxByOrNull { (_, count) -> count.first.toDouble() / count.second } ?: return null
    val others = turned.filterKeys { it != bookId }.values
    if (counts.first < 8 || others.isEmpty()) return null
    val rate = counts.first.toDouble() / counts.second
    val usual = (others.sumOf { it.first } + 1.0) / others.sumOf { it.second }
    val ratio = rate / usual
    if (ratio < 1.7) return null
    return Insight(
        InsightKind.TURNING_BACK, surprise(ratio, 4.0) * confidence(counts.first, 8), R.string.insight_back_eyebrow,
        Phrase(R.string.insight_back_title, title(bookId).orEmpty()),
        Phrase(R.string.insight_back_note, (rate * 100).roundToInt(), (others.sumOf { it.first } * 100.0 / others.sumOf { it.second }).roundToInt()),
        Figure.TurnedBack, bookId,
    )
}

private fun ReaderFacts.lookedUp(): Insight? {
    val asked = traces.filter { it.kind == TraceKind.DEFINE.name || it.kind == TraceKind.TRANSLATE.name }
    if (asked.size < 5) return null
    val (bookId, times) = asked.groupingBy { it.bookId }.eachCount().maxBy { it.value }
    val name = title(bookId) ?: return null
    return Insight(
        InsightKind.LOOKED_UP, (.4 + .6 * times / asked.size) * confidence(asked.size, 10), R.string.insight_words_up_eyebrow,
        Phrase.count(R.plurals.insight_words_up_title, asked.size),
        if (times == asked.size) Phrase(R.string.insight_words_up_all, name) else Phrase(R.string.insight_words_up_note, times, name),
        Figure.Lens, bookId,
    )
}
