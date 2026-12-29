package com.example.frogreader.ui.stats.insights

import com.example.frogreader.R
import com.example.frogreader.data.TraceHistory
import com.example.frogreader.data.db.InsightView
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
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightFinderTest {
    private val zone = ZoneId.of("Europe/Kyiv")
    private val today = LocalDate.of(2026, 12, 27)
    private fun at(daysAgo: Int, hour: Int, minute: Int = 0) =
        today.minusDays(daysAgo.toLong()).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun book(id: String, title: String = id, progress: Float = .5f, status: ReadingStatus = ReadingStatus.READING, quotes: List<Quote> = emptyList()) =
        Book(id, title, format = BookFormat.EPUB, addedAtMillis = 0, progress = ReadingProgress(fraction = progress), status = status, quotes = quotes)

    private fun slice(bookId: String, start: Long, minutes: Int, from: Float = .1f, to: Float = .12f) = ReadingInterval(
        "$bookId-$start", "$bookId-$start", bookId, "log", start, start + minutes * 60_000L,
        java.time.Instant.ofEpochMilli(start).atZone(zone).toLocalDate().toString(), minutes * 60L, from, to,
    )

    private fun facts(
        intervals: List<ReadingInterval> = emptyList(), traces: List<ReadingTrace> = emptyList(), log: List<ReadingLogEntry> = emptyList(),
        vararg books: Book,
    ) = ReaderFacts(intervals, TraceHistory(traces, traces.sumOf { it.words.toLong() }), books.associateBy { it.id }, log, today, zone)

    /** Without the safety net of the page, so a broken detector fails here. */
    private fun ReaderFacts.all() = everyDetector.mapNotNull { it() }.associateBy { it.kind }

    // ------------------------------------------------------------ habits put in are found

    @Test fun `a reader who warms up and is faster in the morning is told so`() {
        val reader = TracedReader(1)
        val traces = (30 downTo 1).flatMap { day ->
            reader.sitting("dune", at(day, 8), 16, pace = 276.0, cold = .8, firstPage = day * 3) +
                reader.sitting("dune", at(day, 21), 16, pace = 230.0, cold = .8, firstPage = day * 3)
        }
        val found = facts(traces = traces, books = arrayOf(book("dune", "Dune"))).all()
        val hour = found.getValue(InsightKind.SPEED_BY_HOUR)
        assertEquals("close to the 20% that were put in", 20.0, (hour.title.args[0] as Int).toDouble(), 6.0)
        assertEquals(DayPart.MORNING.within, (hour.title.args[1] as Phrase).res)
        assertEquals(25.0, (found.getValue(InsightKind.WARM_UP).title.args[0] as Int).toDouble(), 8.0)
        assertEquals(245.0, (found.getValue(InsightKind.SPEED).title.args[0] as Int).toDouble(), 20.0)
    }

    @Test fun `a slow book and its slowest chapter are found`() {
        val reader = TracedReader(2)
        val traces = (20 downTo 1).flatMap { day ->
            reader.sitting("karamazov", at(day, 20), 20, pace = 170.0, firstPage = (20 - day) * 14, chapterPace = mapOf(4 to .55)) +
                reader.sitting("piranesi", at(day, 21), 20, pace = 260.0, firstPage = (20 - day) * 20)
        }
        val found = facts(traces = traces, books = arrayOf(book("karamazov", "The Brothers Karamazov: A Novel"), book("piranesi"))).all()
        val slow = found.getValue(InsightKind.SPEED_BY_BOOK)
        assertEquals("The Brothers Karamazov", slow.title.args[0])
        assertEquals("karamazov", slow.bookId)
        assertEquals("Chapter 5", found.getValue(InsightKind.HELD_CHAPTER).title.args[0])
    }

    @Test fun `stopping at chapter breaks, long looks back and lookups are found`() {
        val reader = TracedReader(3)
        val traces = (14 downTo 1).flatMap { day ->
            reader.sitting("a", at(day, 20), 12, 240.0, endAtChapter = true, backs = 3, lookups = 1) +
                reader.sitting("b", at(day, 22), 12, 240.0, endAtChapter = true)
        }
        val found = facts(traces = traces, books = arrayOf(book("a"), book("b"))).all()
        assertEquals(listOf<Any>(28, 28), found.getValue(InsightKind.CHAPTER_EDGE).note?.args)
        assertEquals("a", found.getValue(InsightKind.TURNING_BACK).bookId)
        assertEquals(14, found.getValue(InsightKind.LOOKED_UP).title.quantity)
        assertNotNull(found[InsightKind.UNBROKEN])
    }

    @Test fun `the hour, the sitting and nights are read from the time that was always kept`() {
        val rows = (40 downTo 1).map { day -> if (day % 5 == 0) slice("a", at(day - 1, 0, 40), 30) else slice("a", at(day, 21, 30 + day % 20), 24) }
        val facts = facts(rows, books = arrayOf(book("a", "Dune")))
        val found = facts.all()
        assertEquals(8, found.getValue(InsightKind.PAST_MIDNIGHT).title.quantity)
        assertEquals("01:10", found.getValue(InsightKind.PAST_MIDNIGHT).note?.args?.first())
        assertEquals(32, found.getValue(InsightKind.USUAL_HOUR).note?.args?.first())
        assertEquals(Phrase.Time(24 * 60), found.getValue(InsightKind.USUAL_SITTING).title.args.single())
    }

    @Test fun `an hour that reaches over midnight is one hour`() {
        val rows = (20 downTo 1).map { day -> if (day % 2 == 0) slice("a", at(day, 23, 45), 10) else slice("a", at(day, 0, 15), 10) }
        val card = facts(rows, books = arrayOf(book("a"))).all().getValue(InsightKind.USUAL_HOUR)
        assertEquals(listOf(20, 20), card.note?.args)
        val view = (card.figure as Figure.Sky).views.single()
        assertEquals(Phrase(R.string.insight_time_range, "23:40", "00:40"), view.value)
    }

    @Test fun `a book finished in a rush shows in the pace of its last pages`() {
        val rows = listOf("a", "b", "c").flatMapIndexed { index, id ->
            (0 until 20).map { step -> slice(id, at(60 - step, 18 + index), if (step < 16) 30 else 18, step / 20f, (step + 1) / 20f) }
        }
        val books = listOf("a", "b", "c").map { book(it, progress = 1f, status = ReadingStatus.FINISHED) }.toTypedArray()
        val end = facts(rows, books = books).all().getValue(InsightKind.LAST_FIFTH)
        val chart = end.figure as Figure.Fifths
        assertEquals(5, chart.speeds.size)
        assertTrue(chart.faster)
        assertEquals(30.0 / 18.0, chart.speeds.last() / chart.speeds.first(), .001)
        assertEquals(Phrase(R.string.insight_times, "1.7"), chart.times)
    }

    @Test fun `books read side by side are counted by calendar weeks`() {
        val saturdays = (55 downTo 0).filter { today.minusDays(it.toLong()).dayOfWeek.value == 6 }
        val rows = saturdays.flatMapIndexed { index, ago -> listOf("a", "b", "c").take(if (index < 2) 2 else 3).mapIndexed { n, id -> slice(id, at(ago, 10 + n * 2), 50) } }
        val found = facts(rows, books = arrayOf(book("a"), book("b"), book("c"))).all()
        val card = found.getValue(InsightKind.BOOKS_AT_ONCE)
        assertEquals(3, card.title.args.single())
        assertEquals("the most read come first", setOf("a", "b"), (card.figure as Figure.Covers).bookIds.take(2).toSet())
    }

    @Test fun `a book left just before its end is remembered after two weeks`() {
        fun left(ago: Int) = facts((0..9).map { slice("a", at(ago + 9 - it, 20), 20, it * .09f, (it + 1) * .09f) }, books = arrayOf(book("a", progress = .9f))).all()
        assertNull(left(5)[InsightKind.NEARLY_THERE])
        val near = left(20).getValue(InsightKind.NEARLY_THERE)
        assertEquals(10, near.title.args.first())
        assertEquals("a tenth of the book at the pace of the rest", 1333.0, (near.note!!.args.first() as Phrase.Time).seconds.toDouble(), 5.0)
    }

    @Test fun `memories are about the very day`() {
        val year = java.time.temporal.ChronoUnit.DAYS.between(today.minusYears(1), today).toInt()
        val rows = listOf(slice("a", at(year, 20), 35, .3f, .36f), slice("a", at(120, 20), 30), slice("a", at(3, 20), 40))
        val found = facts(rows, books = arrayOf(book("a", "Dune"))).all()
        assertEquals(1, found.getValue(InsightKind.ON_THIS_DAY).title.quantity)
        assertEquals(listOf("Dune", Phrase.Time(35 * 60)), found.getValue(InsightKind.ON_THIS_DAY).note?.args)
        assertEquals(year - 120, (found.getValue(InsightKind.COMEBACK).figure as Figure.Return).days.quantity)
        assertNull(facts(rows.drop(1), books = arrayOf(book("a"))).all()[InsightKind.ON_THIS_DAY])
    }

    @Test fun `the log and highlights tell their part`() {
        fun day(ago: Int) = today.minusDays(ago.toLong()).let { ReadingLogDate(it.year, it.monthValue, it.dayOfMonth) }
        fun entry(id: String, start: Int, end: Int, author: String = id) = ReadingLogEntry(
            id, id, author, source = ReadingLogSource.FROGREADER, startedOn = day(start), finishedOn = day(end), linkedBookId = id, readingSeconds = 7_200,
        )
        val log = listOf(entry("a", 200, 180, "Le Guin"), entry("b", 179, 160, "le guin "), entry("c", 159, 157, "Le Guin"), entry("d", 156, 135), entry("e", 134, 110)) +
            listOf(.2f, .24f, .22f).mapIndexed { i, place ->
                ReadingLogEntry("x$i", "x$i", status = ReadingLogStatus.ABANDONED, progressFraction = place, startedOn = ReadingLogDate(2020))
            }
        val quotes = (1..10).map { Quote("q$it", "text", 0, at(it, 23)) }
        val rows = (1..10).flatMap { listOf(slice("a", at(it, 23), 10), slice("b", at(it, 13), 40)) }
        val found = facts(rows, log = log, books = arrayOf(book("a", quotes = quotes), book("b"), book("c"))).all()
        assertEquals("c", found.getValue(InsightKind.QUICKEST_OR_LONGEST).bookId)
        assertEquals(Figure.Days(3, 21), found.getValue(InsightKind.QUICKEST_OR_LONGEST).figure)
        assertEquals(Figure.Gap(1), found.getValue(InsightKind.BETWEEN_BOOKS).figure)
        assertEquals(Figure.LeftAt(.22f), found.getValue(InsightKind.WHERE_DROPPED).figure)
        assertEquals(3, found.getValue(InsightKind.MOST_READ_AUTHOR).title.args.first())
        assertEquals(DayPart.NIGHT.within, (found.getValue(InsightKind.MARKING_HOURS).title.args.single() as Phrase).res)
    }

    @Test fun `the author shelf grows beyond seven books`() {
        val log = (1..37).map { ReadingLogEntry("a$it", "Book $it", "A Writer", readingSeconds = 4_000) }
        val card = facts(listOf(slice("a1", at(1, 10), 30)), log = log, books = arrayOf(book("a1"))).all()
            .getValue(InsightKind.MOST_READ_AUTHOR)
        assertEquals(Figure.LongShelf(37), card.figure)
    }

    @Test fun `books only opened and marked as finished tell nothing about days`() {
        fun day(ago: Int) = today.minusDays(ago.toLong()).let { ReadingLogDate(it.year, it.monthValue, it.dayOfMonth) }
        fun entry(id: String, start: Int, end: Int, seconds: Long, source: ReadingLogSource = ReadingLogSource.FROGREADER) = ReadingLogEntry(
            id, id, id, source = source, startedOn = day(start), finishedOn = day(end), linkedBookId = id, readingSeconds = seconds,
        )
        fun kinds(log: List<ReadingLogEntry>) = facts(listOf(slice("a", at(3, 21), 40)), log = log, books = arrayOf(book("a"))).all().keys
        val days = setOf(InsightKind.QUICKEST_OR_LONGEST, InsightKind.BETWEEN_BOOKS)
        val read = entry("a", 40, 19, 7_200)
        assertEquals(emptySet<InsightKind>(), kinds((1..9).map { entry("o$it", it * 4, it * 4, 60) } + read) intersect days)
        assertEquals(emptySet<InsightKind>(), kinds((1..9).map { entry("e$it", it * 4, it * 4, 0, ReadingLogSource.EXTERNAL) } + read) intersect days)
        // Really read in a day each, a week apart: a book is not the one after itself.
        val apart = facts(listOf(slice("a", at(3, 21), 40)), log = (1..6).map { entry("r$it", it * 7, it * 7, 7_200) }, books = arrayOf(book("a"))).all()
        assertEquals(Figure.Gap(7), apart.getValue(InsightKind.BETWEEN_BOOKS).figure)
    }

    @Test fun `dialogue, languages and the most talkative book are told apart`() {
        val reader = TracedReader(11)
        val traces = (20 downTo 1).flatMap { day ->
            reader.sitting("a", at(day, 20), 20, 240.0, firstPage = day * 5, talk = .5, talkPace = 1.3, longPace = .8) +
                reader.sitting("b", at(day, 22), 20, 240.0, firstPage = day * 5, talk = .15, talkPace = 1.3, longPace = .8)
        }
        val found = facts(traces = traces, books = arrayOf(book("a").copy(language = "en-US"), book("b").copy(language = "uk"))).all()
        val dialogue = found.getValue(InsightKind.DIALOGUE_SPEED)
        // 1.3 against a mix of 1 and .8.
        assertEquals(45.0, (dialogue.title.args.single() as Int).toDouble(), 10.0)
        assertEquals("a", found.getValue(InsightKind.MOST_TALKATIVE).bookId)
        assertEquals(setOf("English", "Ukrainian"), found.getValue(InsightKind.LANGUAGES).title.args.toSet())
    }

    @Test fun `a new hour replaces the old one and is not mixed with it`() {
        val rows = (100 downTo 1 step 2).map { slice("a", at(it, if (it >= 30) 20 else 23, it % 20), 25) }
        val found = facts(rows, books = arrayOf(book("a"))).all()
        assertEquals(listOf(20 * 60, 23 * 60), (found.getValue(InsightKind.HOUR_SHIFT).figure as Figure.Sky).views.map { it.minute })
        assertNull(found[InsightKind.USUAL_HOUR])
    }

    @Test fun `a record is news for two days and comes first`() {
        fun told(ago: Int) = facts((40 downTo 1).map { slice("a", at(it + ago, 20), 25) } + slice("a", at(ago, 15), 150), books = arrayOf(book("a")))
        assertEquals(150.0 * 60, (told(1).all().getValue(InsightKind.NEW_RECORD).figure as Figure.Peaks).now.size, .0)
        assertEquals(InsightKind.NEW_RECORD, told(1).findInsights().first().kind)
        assertNull(told(3).all()[InsightKind.NEW_RECORD])
    }

    @Test fun `a slow start and a quick rest are found in one finished book`() {
        // A fifth in ten days, everything else in three.
        val rows = (0..9).map { slice("a", at(40 - it, 20), 20, it * .02f, (it + 1) * .02f) } +
            (0..2).map { slice("a", at(30 - it, 20), 120, .2f + it * .267f, .2f + (it + 1) * .267f) }
        val off = facts(rows, books = arrayOf(book("a", progress = 1f, status = ReadingStatus.FINISHED))).all().getValue(InsightKind.BOOK_TOOK_OFF)
        assertEquals(20, off.title.args[1])
        val even = (0..19).map { slice("a", at(40 - it, 20), 20, it * .05f, (it + 1) * .05f) }
        assertNull(facts(even, books = arrayOf(book("a", progress = 1f, status = ReadingStatus.FINISHED))).all()[InsightKind.BOOK_TOOK_OFF])
    }

    @Test fun `sittings to the end follow the pace of this book`() {
        val rows = (0..5).map { slice("a", at(6 - it, 20), 30, it * .1f, (it + 1) * .1f) }
        val left = facts(rows, books = arrayOf(book("a", progress = .6f))).all().getValue(InsightKind.SITTINGS_LEFT)
        assertEquals(4, left.note?.quantity)
        assertEquals(Figure.Finish(.6f, listOf(30, 30, 30, 30)), left.figure)
        val partial = facts(rows, books = arrayOf(book("a", progress = .72f))).all().getValue(InsightKind.SITTINGS_LEFT)
        assertEquals(Figure.Finish(.72f, listOf(30, 30, 24)), partial.figure)
        assertEquals(Phrase.Time(84 * 60L), partial.note?.args?.last())
        val last = facts(rows, books = arrayOf(book("a", progress = .96f))).all().getValue(InsightKind.SITTINGS_LEFT)
        assertEquals(Figure.Finish(.96f, listOf(12)), last.figure)
    }

    @Test fun `a half minute median does not add an extra sitting or lose minutes`() {
        val rows = (0..5).map { slice("a", at(6 - it, 20), 30 + it % 2, it * .1f, (it + 1) * .1f) }
        val forecast = facts(rows, books = arrayOf(book("a", progress = .6f))).all().getValue(InsightKind.SITTINGS_LEFT)
        val minutes = (forecast.figure as Figure.Finish).minutes
        assertEquals(listOf(31, 30, 31, 30), minutes)
        assertEquals(Phrase.Time(minutes.sum() * 60L), forecast.note?.args?.last())
    }

    // ------------------------------------------------------------ habits not put in are not invented

    @Test fun `an even reader is not told of differences that are only chance`() {
        var told = 0
        for (seed in 1..60) {
            val reader = TracedReader(seed)
            val traces = (20 downTo 1).flatMap { day ->
                reader.sitting("a", at(day, 8), 14, 240.0, firstPage = day * 4) + reader.sitting("b", at(day, 21), 14, 240.0, firstPage = day * 4)
            }
            val found = facts(traces = traces, books = arrayOf(book("a"), book("b"))).all()
            if (InsightKind.SPEED_BY_HOUR in found || InsightKind.WARM_UP in found || InsightKind.SPEED_BY_BOOK in found || InsightKind.HELD_CHAPTER in found ||
                InsightKind.DIALOGUE_SPEED in found || InsightKind.MOST_TALKATIVE in found) told++
        }
        assertTrue("$told of 60 even readers were told something", told <= 4)
    }

    @Test fun `sittings scattered over the day have no hour`() {
        val random = Random(5)
        val rows = (40 downTo 1).map { slice("a", at(it, 6 + random.nextInt(17), random.nextInt(60)), 5 + random.nextInt(60)) }
        val found = facts(rows, books = arrayOf(book("a"))).all()
        assertNull(found[InsightKind.USUAL_HOUR])
    }

    @Test fun `little reading says little`() {
        assertEquals(emptyMap<InsightKind, Insight>(), facts().all())
        val one = facts(listOf(slice("a", at(0, 0, 30), 30)), TracedReader(1).sitting("a", at(0, 0), 30, 240.0), books = arrayOf(book("a")))
        assertEquals("one night is not a habit, only a night", setOf(InsightKind.LAST_SITTING), one.all().keys)
    }

    @Test fun `a page left open and pages flown over do not count as reading`() {
        val base = TracedReader(7).sitting("a", at(1, 20), 120, 240.0, firstPage = 0)
        val odd = base + (1..200).map { base.first().copy(at = base.last().at + it * 400L, millis = 400) } +
            base.first().copy(at = base.last().at + 3_000_000, millis = 2_900_000)
        fun speed(traces: List<ReadingTrace>) = facts(traces = traces, books = arrayOf(book("a"))).all().getValue(InsightKind.SPEED).title.args[0]
        assertEquals(speed(base), speed(odd))
    }

    @Test fun `a leap through a book is not a day of reading`() {
        val rows = (30 downTo 1).map { slice("a", at(it, 20), 25, it * .001f, it * .001f + .01f) } + slice("a", at(0, 10), 25, .05f, .95f)
        assertNull(facts(rows, books = arrayOf(book("a"))).all()[InsightKind.BEST_DAY_WITH_BOOK])
    }

    // ------------------------------------------------------------ what is chosen

    private fun card(kind: InsightKind, strength: Double = .8, bookId: String? = null, figure: Figure = Figure.Ring(1f)) =
        Insight(kind, strength, 0, Phrase(0), null, figure, bookId)

    private fun view(kind: InsightKind, days: Int, last: LocalDate, opened: Int = 0) = kind.name to InsightView(kind.name, days, last.toString(), opened)

    @Test fun `a small card never leads and is joined by the next small one`() {
        val wide = Figure.ChapterBreak
        val chosen = listOf(card(InsightKind.SPEED), card(InsightKind.LAST_FIFTH, figure = wide), card(InsightKind.CHAPTER_EDGE, figure = wide), card(InsightKind.LOOKED_UP), card(InsightKind.UNBROKEN))
        val rows = insightRows(chosen).map { row -> row.map { it.kind } }
        assertEquals(
            listOf(listOf(InsightKind.LAST_FIFTH), listOf(InsightKind.SPEED, InsightKind.LOOKED_UP), listOf(InsightKind.CHAPTER_EDGE), listOf(InsightKind.UNBROKEN)), rows,
        )
    }

    @Test fun `of two cards with one picture the second waits`() {
        val sky = Figure.Sky(emptyList())
        val chosen = chooseInsights(listOf(card(InsightKind.USUAL_HOUR, .9, figure = sky), card(InsightKind.MARKING_HOURS, .8, figure = sky), card(InsightKind.MOST_MARKED, .7)), emptyMap(), today, 2)
        assertEquals(listOf(InsightKind.USUAL_HOUR, InsightKind.MOST_MARKED), chosen.map { it.kind })
    }

    @Test fun `no more than two cards of a topic`() {
        val pace = InsightKind.entries.filter { it.topic == InsightTopic.PACE }.map { card(it, 1.0) }
        val chosen = chooseInsights(pace + card(InsightKind.USUAL_SITTING, .3) + card(InsightKind.MOST_MARKED, .3), emptyMap(), today, 6)
        assertEquals(2, chosen.count { it.kind.topic == InsightTopic.PACE })
        assertEquals(4, chosen.size)
    }

    @Test fun `what was seen for days gives way, comes back after a rest and stays put during a day`() {
        val two = listOf(card(InsightKind.USUAL_HOUR, .8), card(InsightKind.CHAPTER_EDGE, .6))
        fun first(vararg views: Pair<String, InsightView>) = chooseInsights(two, views.toMap(), today, 1).single().kind
        assertEquals(InsightKind.USUAL_HOUR, first())
        assertEquals(InsightKind.USUAL_HOUR, first(view(InsightKind.USUAL_HOUR, 1, today)))
        assertEquals(InsightKind.CHAPTER_EDGE, first(view(InsightKind.USUAL_HOUR, 4, today.minusDays(1))))
        assertEquals(InsightKind.CHAPTER_EDGE, first(view(InsightKind.USUAL_HOUR, 5, today)))
        assertEquals(InsightKind.USUAL_HOUR, first(view(InsightKind.USUAL_HOUR, 5, today.minusDays(20))))
    }

    @Test fun `topics the reader follows come forward a little`() {
        val two = listOf(card(InsightKind.LONGEST_SITTING, .8), card(InsightKind.QUICKEST_OR_LONGEST, .75))
        assertEquals(InsightKind.LONGEST_SITTING, chooseInsights(two, emptyMap(), today, 1).single().kind)
        val liked = mapOf(view(InsightKind.BETWEEN_BOOKS, 1, today.minusDays(30), opened = 3))
        assertEquals(InsightKind.QUICKEST_OR_LONGEST, chooseInsights(two, liked, today, 1).single().kind)
    }

    @Test fun `half a year of traces is worked through quickly`() {
        val reader = TracedReader(9)
        val traces = (180 downTo 1).flatMap { reader.sitting("a", at(it, 21), 30, 240.0, firstPage = it, spread = .3) }.takeLast(20_000)
        val started = System.nanoTime()
        facts((1..180).reversed().map { slice("a", at(it, 21), 30) }, traces, books = arrayOf(book("a"))).findInsights()
        assertFalse("took too long", System.nanoTime() - started > 2_000_000_000L)
    }
}
