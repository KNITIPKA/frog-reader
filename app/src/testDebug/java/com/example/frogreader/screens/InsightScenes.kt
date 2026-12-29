package com.example.frogreader.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.TraceHistory
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.db.ReadingTrace
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.testfixtures.TracedReader
import com.example.frogreader.ui.stats.HourlyPattern
import com.example.frogreader.ui.stats.PersonaCard
import com.example.frogreader.ui.stats.WeekdayPattern
import com.example.frogreader.ui.stats.computeDaySplitRhythm
import com.example.frogreader.ui.stats.readingRhythm
import com.example.frogreader.ui.stats.ReadingStyle
import com.example.frogreader.ui.stats.StyleOfReader
import com.example.frogreader.ui.stats.insights.Figure
import com.example.frogreader.ui.stats.insights.Insight
import com.example.frogreader.ui.stats.insights.InsightGroup
import com.example.frogreader.ui.stats.insights.InsightKind
import com.example.frogreader.ui.stats.insights.Phrase
import com.example.frogreader.ui.stats.insights.ReaderFacts
import com.example.frogreader.ui.stats.insights.everyDetector
import com.example.frogreader.ui.stats.insights.insightRows
import com.example.frogreader.ui.theme.FrogReaderTheme
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.robolectric.RuntimeEnvironment

/** Every card Statistics can draw, not only the six of the day. */
internal fun AppDriver.allInsights(theme: AppTheme) {
    val readers = listOf(devotedReader(), weekendReader(), changedReader())
    val books = readers.flatMap { it.books.entries }.associate { it.key to it.value }
    val cards = readers.flatMap { reader -> everyDetector.mapNotNull { reader.it() } }.distinctBy { it.kind }
    check(cards.size == InsightKind.entries.size) { "Not drawn: ${InsightKind.entries - cards.map(Insight::kind).toSet()}" }
    fun page(name: String, some: List<Insight>, rtl: Boolean = false, covers: Map<String, File?> = emptyMap()) {
        show {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                FrogReaderTheme(theme) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(12.dp)) {
                        InsightGroup(some, books, covers, {}, { _, _ -> })
                    }
                }
            }
        }
        shot("15_insights_$name")
    }
    // Arranged once here, so that rows stay together on a page.
    val rows = insightRows(cards).chunked(3)
    rows.forEachIndexed { index, some -> page("$index", some.flatten()) }
    rows.forEachIndexed { index, some -> page("rtl_$index", some.flatten(), rtl = true) }
    val estimate = cards.first { it.kind == InsightKind.SITTINGS_LEFT }
    fun forecast(progress: Float, vararg minutes: Int) = estimate.copy(
        figure = Figure.Finish(progress, minutes.toList()),
        note = Phrase.count(R.plurals.insight_time_left, minutes.size, Phrase.Time(minutes.sum() * 60L)),
    )
    // The regular pages exercise the cloth covers. Here also check a full-colour jacket.
    val library = (RuntimeEnvironment.getApplication() as FrogReaderApp).bookRepository
    val covers = books.keys.associateWith { id -> library.bookById(id)?.let { library.coverFileFor(it) } }
    page("forecast", listOf(estimate, forecast(.96f, 16), forecast(.9f, 32, 4), forecast(.8f, 20, 20, 20, 20, 20, 10)),
        covers = covers)
    val usual = RuntimeEnvironment.getQualifiers()
    RuntimeEnvironment.setQualifiers("+w320dp-h2400dp")
    RuntimeEnvironment.setFontScale(1.5f)
    restart()
    cards.chunked(7).forEachIndexed { index, some -> page("large_$index", some) }
    fun example(kind: InsightKind) = cards.first { it.kind == kind }
    val many = listOf(
        estimate.copy(
            bookId = "karamazov", figure = Figure.Finish(.37f, List(12) { 30 }),
            title = Phrase(R.string.insight_value, "The Brothers Karamazov"),
            note = Phrase.count(R.plurals.insight_time_left, 12, Phrase.Time(21_600)),
        ),
        example(InsightKind.MOST_MARKED).copy(figure = Figure.Tabs(48), title = Phrase(R.string.insight_marked_title, 48, "Dune")),
        example(InsightKind.MOST_READ_AUTHOR).copy(figure = Figure.LongShelf(37), title = Phrase(R.string.insight_author_title, 37, "Ursula K. Le Guin")),
        example(InsightKind.BOOKS_AT_ONCE).copy(figure = Figure.Covers(books.keys.take(6)), title = Phrase(R.string.insight_once_many, 6)),
        example(InsightKind.LONGEST_SITTING).copy(figure = Figure.OneGo(23 * 60, 150)),
    )
    page("many", many)
    page("many_rtl", many, rtl = true)
    val intervals = readers.first().sittings.flatMap { it.parts }
    val daily = intervals.groupBy { it.day }.mapValues { (_, slices) -> slices.sumOf { it.seconds } }
    show {
        FrogReaderTheme(theme) {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                val zone = ZoneId.systemDefault()
                HourlyPattern(readingRhythm(intervals, zone), computeDaySplitRhythm(intervals, zone))
                WeekdayPattern(ReadingStats(daily), LocalDate.now())
                InsightGroup(emptyList(), emptyMap(), emptyMap(), {}, null)
            }
        }
    }
    shot("15_insights_rhythm_large")
    RuntimeEnvironment.setFontScale(1f)
    RuntimeEnvironment.setQualifiers(usual)
    restart()
}

/** Examples of the different explanations, including the first visit with an empty history. */
internal fun AppDriver.personas(theme: AppTheme) {
    fun note(style: ReadingStyle) = when (style) {
        ReadingStyle.FIRST_PAGES -> Phrase(R.string.style_new_note)
        ReadingStyle.NIGHT_OWL -> Phrase(R.string.style_night_note, 71)
        ReadingStyle.EARLY_BIRD -> Phrase(R.string.style_early_note, 54)
        ReadingStyle.WEEKEND_VOYAGER -> Phrase(R.string.style_weekend_note, 69)
        ReadingStyle.DEEP_DIVER -> Phrase(R.string.style_deep_note, 64)
        ReadingStyle.STEADY_FLAME -> Phrase(R.string.style_steady_note, 26, 28)
        ReadingStyle.MANY_WORLDS -> Phrase(R.string.style_many_note, 4)
        ReadingStyle.SPRINT_READER -> Phrase(R.string.style_sprint_note, 73)
        ReadingStyle.ONE_AT_A_TIME -> Phrase(R.string.style_one_note, 92, "The Brothers Karamazov")
        ReadingStyle.ONE_MORE_CHAPTER -> Phrase(R.string.style_evening_note, 56)
        ReadingStyle.ANYTIME_READER -> Phrase(R.string.style_anytime_note, Phrase.Time(1_440))
    }
    fun pages(prefix: String, direction: LayoutDirection) = ReadingStyle.entries.chunked(4).forEachIndexed { page, some ->
        show {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                FrogReaderTheme(theme) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                        some.forEach { PersonaCard(StyleOfReader(it, note(it))) }
                    }
                }
            }
        }
        shot("14_personas_$prefix$page")
    }
    pages("", LayoutDirection.Ltr)
    val usual = RuntimeEnvironment.getQualifiers()
    RuntimeEnvironment.setQualifiers("+w320dp-h1700dp")
    RuntimeEnvironment.setFontScale(1.5f)
    restart()
    pages("large_rtl_", LayoutDirection.Rtl)
    RuntimeEnvironment.setFontScale(1f)
    RuntimeEnvironment.setQualifiers(usual)
    restart()
}

/** Somebody with a habit for nearly every detector. */
private fun devotedReader(): ReaderFacts {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    fun at(ago: Long, hour: Int, minute: Int = 0) = today.minusDays(ago).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    fun slice(book: String, start: Long, minutes: Int, from: Float, to: Float) = ReadingInterval(
        "$book-$start", "$book-$start", book, "log", start, start + minutes * 60_000L,
        Instant.ofEpochMilli(start).atZone(zone).toLocalDate().toString(), minutes * 60L, from, to,
    )
    fun date(ago: Long) = today.minusDays(ago).let { ReadingLogDate(it.year, it.monthValue, it.dayOfMonth) }
    fun book(id: String, title: String, part: Float, quotes: Int = 0) = Book(
        id, title, format = BookFormat.EPUB, addedAtMillis = 0, progress = ReadingProgress(fraction = part),
        status = if (part == 1f) ReadingStatus.FINISHED else ReadingStatus.READING, quotes = List(quotes) { Quote("$id$it", "text", 0, at(it + 1L, 23)) },
    )
    val books = listOf(
        book("dune", "Dune", .92f, quotes = 11), book("karamazov", "The Brothers Karamazov: A Novel in Four Parts with Epilogue", .37f, quotes = 3),
        book("piranesi", "Piranesi", 1f), book("prince", "The Little Prince", 1f), book("earthsea", "A Wizard of Earthsea", 1f),
    )
    val year = java.time.temporal.ChronoUnit.DAYS.between(today.minusYears(1), today)
    val intervals = buildList {
        add(slice("dune", at(year, 20), 35, .3f, .36f))
        for (ago in 24L downTo 1L) {
            add(slice("dune", at(ago, 22, (ago % 9).toInt() * 5), 32, .9f - ago * .02f, .92f - ago * .02f))
            if (ago % 2 == 0L) add(slice("karamazov", at(ago, 8, 10), 26, .3f, .31f))
            if (ago % 6 == 0L) add(slice("dune", at(ago, 0, 20), 41, .5f, .52f))
        }
        for (ago in 120L downTo 40L step 4) add(slice("dune", at(ago, 21, 40), 14, .2f, .21f))
        listOf("piranesi", "prince", "earthsea").forEachIndexed { index, id ->
            for (step in 0 until 20) add(slice(id, at(170L - index * 22 - step, 19), if (step < 16) 30 else 18, step / 20f, (step + 1) / 20f))
        }
        add(slice("prince", at(33, 12), 150, .1f, .7f))
    }.sortedBy { it.started }
    val traced = TracedReader(4)
    val traces = (24L downTo 1L).flatMap { ago ->
        traced.sitting("karamazov", at(ago, 8, 10), 22, 190.0, firstPage = (24 - ago).toInt() * 14, cold = .8, chapterPace = mapOf(4 to .55), endAtChapter = ago % 2 == 0L, backs = 3, lookups = 1, theme = AppTheme.WHITE.name, talk = .12, talkPace = 1.3, longPace = .8) +
            traced.sitting("dune", at(ago, 22), 30, 245.0, firstPage = (24 - ago).toInt() * 12, cold = .8, endAtChapter = true, theme = AppTheme.OLED.name, talk = .5, talkPace = 1.3, longPace = .8)
    }
    val log = listOf("piranesi" to (200L to 170L), "prince" to (169L to 167L), "earthsea" to (166L to 140L)).map { (id, days) ->
        ReadingLogEntry(id, books.first { it.id == id }.title, "Ursula K. Le Guin", source = ReadingLogSource.FROGREADER, startedOn = date(days.first), finishedOn = date(days.second), linkedBookId = id, readingSeconds = 7_200)
    } + listOf(.2f, .24f, .22f).mapIndexed { index, place ->
        ReadingLogEntry("x$index", "x$index", status = ReadingLogStatus.ABANDONED, progressFraction = place)
    }
    return ReaderFacts(intervals, TraceHistory(traces, 1_283_400), books.associateBy { it.id }, log, today, zone)
}

/** Many books at once, long Saturdays, and one of them left just before its end. */
private fun weekendReader(): ReaderFacts {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    fun date(ago: Long) = today.minusDays(ago).let { ReadingLogDate(it.year, it.monthValue, it.dayOfMonth) }
    val books = listOf("solaris" to "Solaris", "sapiens" to "Sapiens", "odyssey" to "The Odyssey").map { (id, title) ->
        Book(id, title, format = BookFormat.EPUB, addedAtMillis = 0, progress = ReadingProgress(fraction = .93f), status = ReadingStatus.READING)
    } + (1..5).map { Book("done$it", if (it == 3) "The Trial" else "Book $it", format = BookFormat.EPUB, addedAtMillis = 0, status = ReadingStatus.FINISHED) }
    val traced = TracedReader(6)
    val saturdays = (55L downTo 0L).filter { today.minusDays(it).dayOfWeek.value == 6 }
    fun at(ago: Long, hour: Int) = today.minusDays(ago).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    val intervals = saturdays.flatMapIndexed { index, ago ->
        books.take(3).mapIndexedNotNull { place, book ->
            // Solaris was left weeks ago, a little before the end.
            if (place == 0 && ago < 20) return@mapIndexedNotNull null
            val start = at(ago, 10 + place * 3)
            ReadingInterval("$place-$ago", "$place-$ago", book.id, "log", start, start + 40 * 60_000L, today.minusDays(ago).toString(), 2_400, .1f + index * .1f, .2f + index * .1f)
        }
    } + (1L..3L).map { ago ->
        ReadingInterval("day$ago", "day$ago", "sapiens", "log", at(ago, 12), at(ago, 12) + 300_000, today.minusDays(ago).toString(), 300, .9f, .901f)
    }
    val traces = saturdays.dropLast(1).flatMapIndexed { index, ago ->
        traced.sitting("sapiens", at(ago, 10), 20, 280.0, firstPage = index * 8, spread = .15) +
            traced.sitting("odyssey", at(ago, 21), if (index == 3) 120 else 20, 220.0, firstPage = index * 8, spread = .15) +
            traced.sitting("sapiens", at(ago, 20), 30, 220.0, firstPage = index * 8, spread = .15) +
            List(3) { ReadingTrace(bookId = "odyssey", at = at(ago, 22), kind = "NOTE", place = .4f, chapter = 2, words = 0, millis = 0) }
    }
    val log = listOf(150L to 130L, 129L to 110L, 109L to 107L, 106L to 85L, 84L to 60L).mapIndexed { index, (start, end) ->
        ReadingLogEntry("l$index", "The Trial", source = ReadingLogSource.FROGREADER, startedOn = date(start), finishedOn = date(end), linkedBookId = "done${index + 1}", readingSeconds = 7_200)
    }
    return ReaderFacts(intervals.sortedBy { it.started }, TraceHistory(traces), books.associateBy { it.id }, log, today, zone)
}

/** A later hour, a record yesterday, a book that took off and another close to its end. */
private fun changedReader(): ReaderFacts {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    fun slice(book: String, ago: Long, hour: Int, minutes: Int, from: Float, to: Float): ReadingInterval {
        val start = today.minusDays(ago).atTime(hour, 5).atZone(zone).toInstant().toEpochMilli()
        return ReadingInterval("$book$ago$hour", "$book$ago$hour", book, "log", start, start + minutes * 60_000L, today.minusDays(ago).toString(), minutes * 60L, from, to)
    }
    val books = listOf(
        Book("goldfinch", "The Goldfinch", format = BookFormat.EPUB, addedAtMillis = 0, language = "en", progress = ReadingProgress(fraction = 1f), status = ReadingStatus.FINISHED),
        Book("tygrolovy", "Тигролови", format = BookFormat.EPUB, addedAtMillis = 0, language = "uk", progress = ReadingProgress(fraction = .72f), status = ReadingStatus.READING),
    )
    val intervals = (0L..13L).map { slice("goldfinch", 80 - it, 20, 25, it * .018f, (it + 1) * .018f) } +
        (0L..2L).map { slice("goldfinch", 66 - it, 20, 140, .25f + it * .25f, .25f + (it + 1) * .25f) } +
        (1L..24L).map { slice("tygrolovy", 25 - it, 23, 30, it * .028f, (it + 1) * .028f) } + slice("tygrolovy", 1, 14, 170, .7f, .72f)
    val traced = TracedReader(8)
    val traces = (12L downTo 1L).flatMap { ago ->
        val start = today.minusDays(ago).atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        traced.sitting("goldfinch", start, 15, 245.0, firstPage = ago.toInt() * 5) + traced.sitting("tygrolovy", start + 3 * 3_600_000, 15, 205.0, firstPage = ago.toInt() * 5)
    }
    return ReaderFacts(intervals.sortedBy { it.started }, TraceHistory(traces), books.associateBy { it.id }, emptyList(), today, zone)
}
