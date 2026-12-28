package com.example.frogreader.screens

import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.LibraryViewMode
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.testfixtures.TracedReader
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * The mockup's demo library, written through the real repositories so that
 * rendered screens exercise the same queries and mappers as the app.
 * Covers come from the local mockup folder and are never committed.
 */
internal class SampleLibrary(private val app: FrogReaderApp, private val coverSource: File) {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now(zone)

    private class Sample(
        val id: String, val title: String, val author: String, val percent: Int, val startedDaysAgo: Int,
        val openedDaysAgo: Int, val halfStars: Int? = null, val review: String? = null, val series: String? = null,
        val seriesNumber: Float? = null, val genres: List<String> = emptyList(), val pages: Int = 300,
        val format: BookFormat = BookFormat.EPUB, val description: String? = null, val year: String = "2020",
        val publisher: String = "", val translators: List<String> = emptyList(),
    )

    private val samples = listOf(
        Sample(
            "dune", "Dune", "Frank Herbert", 64, 31, 0, 9,
            "The ecology and political tension hold up remarkably well. A second read makes the quiet scenes matter more.",
            "Dune Chronicles", 1f,
            listOf("Science Fiction", "Space Opera", "Political Intrigue", "Classic", "Philosophy"), 658,
            description = "Set on the desert planet Arrakis, Dune follows young Paul Atreides as his noble family takes " +
                "stewardship of the universe’s most vital resource, the spice melange. Caught between imperial politics, " +
                "ancient prophecy, and the fierce Fremen who call the deep desert home, Paul must survive betrayal and " +
                "confront a destiny that could reshape humanity.",
            year = "1965", publisher = "Chilton Books", translators = listOf("Anatolii Pityk", "Kateryna Hrytsaichuk"),
        ),
        Sample("piranesi", "Piranesi", "Susanna Clarke", 42, 14, 1, 10, "Quiet, luminous, and hypnotic. The House feels as alive as any character."),
        Sample("literature", "How to Read Literature Like a Professor: A Lively and Entertaining Guide", "Thomas C. Foster", 100, 45, 2, 8),
        Sample("karamazov", "The Brothers Karamazov: A Novel in Four Parts with Epilogue (Annotated Edition)", "Fyodor Mikhailovich Dostoevsky", 37, 54, 3, 9, "Dense, electric dialogue."),
        Sample("hailmary", "Project Hail Mary", "Andy Weir", 81, 31, 4, 9),
        Sample("atomichabits", "Atomic Habits", "James Clear", 28, 24, 5, format = BookFormat.PDF),
        Sample("sapiens", "Sapiens", "Yuval Noah Harari", 15, 20, 6),
        Sample("1984", "1984", "George Orwell", 0, 8, 8),
        Sample("solaris", "Solaris", "Stanisław Lem", 53, 37, 9, 8, format = BookFormat.FB2),
        Sample("secrethistory", "The Secret History", "Donna Tartt", 100, 41, 10, 9, "Atmospheric, razor-sharp, and impossible to put down."),
        Sample("littleprince", "The Little Prince", "Antoine de Saint-Exupéry", 100, 17, 16, 10),
        Sample("earthsea", "A Wizard of Earthsea", "Ursula K. Le Guin", 100, 50, 30, 10, "Spare, wise, and deeply human fantasy.", "Earthsea Cycle", 1f),
        Sample("neverletmego", "Never Let Me Go", "Kazuo Ishiguro", 0, 19, 19),
        Sample("invisiblecities", "Invisible Cities", "Italo Calvino", 100, 58, 45, 9),
    )

    suspend fun populate(theme: AppTheme, columns: Int = 3, mode: LibraryViewMode = LibraryViewMode.GRID) {
        val repo = app.bookRepository
        val stats = app.statsRepository
        repo.awaitLoaded()
        stats.awaitLoaded()
        app.settingsRepository.updateApp {
            it.copy(
                theme = theme, followSystemTheme = false, profileName = "Alex", dailyGoalMinutes = 30,
                libraryColumns = columns, viewMode = mode, backgroundTexture = true,
            )
        }
        samples.asReversed().forEach { sample ->
            repo.addBookForRestore(book(sample))
            if (sample.percent > 0) repo.saveReadingLogEntry(reading(sample))
        }
        // Remembered by hand: a paper book put aside.
        fun date(ago: Long) = today.minusDays(ago).let { ReadingLogDate(it.year, it.monthValue, it.dayOfMonth) }
        repo.saveReadingLogEntry(ReadingLogEntry("log-paper", "Infinite Jest", "David Foster Wallace",
            source = com.example.frogreader.data.model.ReadingLogSource.PAPER, status = ReadingLogStatus.ABANDONED,
            startedOn = date(70), finishedOn = date(61), progressFraction = .22f, createdAtMillis = millis(70)))
        repo.createShelf(listOf("solaris", "secrethistory", "littleprince", "earthsea", "invisiblecities"), "Classics & Sci-Fi")
        refreshCoverIndex()
        recordSessions()
        recordTraces()
        queue()
    }

    /** Covers are copied after warm-up, so the repository's in-memory index has to be read again. */
    private fun refreshCoverIndex() {
        com.example.frogreader.data.BookRepository::class.java.getDeclaredMethod("refreshCoverFileIndex")
            .apply { isAccessible = true }.invoke(app.bookRepository)
    }

    private fun millis(daysAgo: Int, hour: Int = 20, minute: Int = 0) =
        today.minusDays(daysAgo.toLong()).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun cover(id: String): String? {
        val source = File(coverSource, "$id.jpg").takeIf(File::isFile) ?: return null
        val name = "sample-$id.jpg"
        source.copyTo(File(File(app.filesDir, "covers").apply(File::mkdirs), name), overwrite = true)
        return name
    }

    private fun book(sample: Sample): Book {
        val name = "sample-${sample.id}.${sample.format.name.lowercase()}"
        File(File(app.filesDir, "books").apply(File::mkdirs), name).writeText("sample")
        return Book(
            id = sample.id, title = sample.title, author = sample.author, format = sample.format,
            fileName = name, coverFileName = cover(sample.id), addedAtMillis = millis(sample.startedDaysAgo),
            sizeBytes = 3_565_158, lastOpenedAtMillis = if (sample.percent > 0) millis(sample.openedDaysAgo, 1) else null,
            progress = ReadingProgress(
                fraction = sample.percent / 100f, totalPages = sample.pages,
                pagesLeftInChapter = if (sample.percent in 1..99 && sample.format != BookFormat.PDF) 3 + sample.percent % 11 else -1,
                documentLocation = DocumentLocation.Pdf(pageIndex = sample.pages * sample.percent / 100).takeIf { sample.format == BookFormat.PDF },
            ),
            startedAtMillis = millis(sample.startedDaysAgo).takeIf { sample.percent > 0 },
            finishedAtMillis = millis(sample.openedDaysAgo).takeIf { sample.percent == 100 },
            status = when (sample.percent) {
                0 -> ReadingStatus.NONE
                100 -> ReadingStatus.FINISHED
                else -> ReadingStatus.READING
            },
            activeReadingLogId = "log-${sample.id}".takeIf { sample.percent > 0 },
            ratingHalfStars = sample.halfStars, review = sample.review, series = sample.series,
            seriesNumber = sample.seriesNumber, genres = sample.genres, year = sample.year,
            publisher = sample.publisher.ifEmpty { null }, translators = sample.translators,
            description = sample.description, language = "en-US",
            quotes = passages[sample.id].orEmpty().mapIndexed { i, (text, note) ->
                Quote("q-${sample.id}-$i", text, i * 2, millis(sample.openedDaysAgo + i * 9), startItem = 10 + i * 40,
                    startChar = 0, endItem = 10 + i * 40, endChar = text.length, note = note)
            },
            bookmarks = passages[sample.id].orEmpty().mapIndexed { i, (text, _) ->
                Bookmark("b-${sample.id}-$i", 20 + i * 60, 1 + i * 3, text.take(90), millis(sample.openedDaysAgo + i * 6))
            },
        )
    }

    /** Saved text with the reader's own note, or null. */
    private val passages = mapOf(
        "dune" to listOf(
            "A beginning is the time for taking the most delicate care that the balances are correct." to
                "Herbert puts politics and care in the very first line. Everything after this is about balance.",
            "The mystery of life isn’t a problem to solve, but a reality to experience." to null,
            "Deep in the human unconscious is a pervasive need for a logical universe that makes sense." to "Come back to this one.",
            "There is no escape: we pay for the violence of our ancestors." to null,
        ),
        "piranesi" to listOf(
            "The Beauty of the House is immeasurable; its Kindness infinite." to "The whole book in one sentence.",
            "Perhaps even people you like and admire immensely can make you see the World in ways you would rather not." to null,
        ),
        "karamazov" to listOf(
            "Above all, don’t lie to yourself." to null,
            "The awful thing is that beauty is mysterious as well as terrible." to "Mitya, before the storm.",
            "Love in action is a harsh and dreadful thing compared with love in dreams." to null,
        ),
    )

    private fun reading(sample: Sample): ReadingLogEntry {
        fun date(daysAgo: Int) = today.minusDays(daysAgo.toLong()).let { ReadingLogDate(it.year, it.monthValue, it.dayOfMonth) }
        val done = sample.percent == 100
        return ReadingLogEntry(
            id = "log-${sample.id}", title = sample.title, author = sample.author,
            source = com.example.frogreader.data.model.ReadingLogSource.FROGREADER,
            status = if (done) ReadingLogStatus.FINISHED else ReadingLogStatus.entries.first { it != ReadingLogStatus.FINISHED },
            startedOn = date(sample.startedDaysAgo), finishedOn = if (done) date(sample.openedDaysAgo) else null,
            linkedBookId = sample.id, coverFileName = cover(sample.id), ratingHalfStars = sample.halfStars,
            review = sample.review.orEmpty(), createdAtMillis = millis(sample.startedDaysAgo),
            lastOpenedAtMillis = millis(sample.openedDaysAgo, 1), progressFraction = sample.percent / 100f,
        )
    }

    private suspend fun recordSessions() {
        val plan = samples.filter { it.percent > 0 }
        plan.forEachIndexed { index, sample ->
            val days = (sample.startedDaysAgo downTo maxOf(1, sample.openedDaysAgo)).filter { (it + index) % 3 != 0 }.takeLast(19)
            val step = sample.percent / 100f / days.size.coerceAtLeast(1)
            days.forEachIndexed { i, ago ->
                val hour = listOf(21, 23, 8, 13, 18, 22)[index % 6]
                app.bookRepository.recordReadingTimeForReading(
                    sample.id, (6 + (ago * 5 + index * 3) % 23) * 60L, "log-${sample.id}",
                    today.minusDays(ago.toLong()), null, app.statsRepository, millis(ago, hour, 35 + index),
                    step * i, step * (i + 1), "sample-$index-$ago",
                )
            }
        }
        app.bookRepository.recordReadingTimeForReading(
            "dune", 24 * 60L, "log-dune", today, millis(0, 1), app.statsRepository, millis(0, 1), .62f, .64f, "sample-today",
        )
    }

    /** The finer trail of the same sessions, for the cards about pace and habits. */
    private suspend fun recordTraces() {
        val reader = TracedReader(1)
        val traces = samples.filter { it.percent > 0 && it.format != BookFormat.PDF }.flatMapIndexed { index, sample ->
            val hour = listOf(21, 23, 8, 13, 18, 22)[index % 6]
            (minOf(sample.startedDaysAgo, 24) downTo maxOf(1, sample.openedDaysAgo)).filter { it % 3 != 0 }.flatMapIndexed { i, ago ->
                reader.sitting(
                    sample.id, millis(ago, hour, 35 + index), 9 + (ago * 5 + index * 3) % 20, if (sample.id == "karamazov") 176.0 else 243.0,
                    firstPage = i * 12, pages = sample.pages, cold = .84, endAtChapter = (i + index) % 4 != 0,
                    backs = if (sample.id == "piranesi") 3 else 0, lookups = if (sample.id == "karamazov") 2 else 0,
                )
            }
        }.sortedBy { it.at }
        app.readingTraces.record { traces }.join()
    }

    private suspend fun queue() {
        listOf(
            Triple("Solaris", "Stanisław Lem", "Slow-burn sci-fi for a quiet weekend — ready to start next."),
            Triple("The Odyssey", "Homer", "Continue right after finishing The Iliad."),
            Triple("Invisible Cities", "Italo Calvino", ""),
            Triple("A Wizard of Earthsea", "Ursula K. Le Guin", "Classic short fantasy before jumping into a long series."),
            Triple("The Trial", "Franz Kafka", "Compare the quiet bureaucratic dread with Metamorphosis on a rainy evening."),
            Triple("The Secret History", "Donna Tartt", ""),
        ).forEach { (title, author, note) ->
            val file = samples.find { it.title == title }?.let { sample ->
                val name = "queue-${sample.id}.epub"
                File(File(app.filesDir, "books").apply(File::mkdirs), name).writeText(sample.id)
                Book("queue-${sample.id}", title, author, BookFormat.EPUB, name, cover(sample.id), millis(3))
            }
            app.bookRepository.saveReadingQueueEntry(null, title, author, note, file)
        }
    }
}
