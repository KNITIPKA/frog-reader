package com.example.frogreader

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.frogreader.data.model.ReadingStatus
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Manual fixture for a disposable debug library. Never runs as part of the regular suite. */
@RunWith(AndroidJUnit4::class)
class Beta5DemoTest {
    @Test
    fun populateDebugLibrary() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("populateDebugLibrary") == "beta5")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "knitipka.frogreader.debug")
        val app = context.applicationContext as FrogReaderApp
        val repo = app.bookRepository
        val stats = app.statsRepository
        runBlocking {
            repo.awaitLoaded()
            stats.awaitLoaded()
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val existing = repo.readingIntervals()
            check(existing.none { it.id.startsWith("beta5-demo-") }) { "Demo already present" }
            val tracked = existing.mapTo(hashSetOf()) { it.bookId }
            val books = repo.books.value.filter {
                it.id !in tracked && it.status == ReadingStatus.READING && !it.hasFinishedReading &&
                    !it.suppressReadingLog && it.activeReadingLogId != null && it.progress.fraction > 0f
            }.sortedBy { it.startedAtMillis ?: it.addedAtMillis }.take(4)
            check(books.isNotEmpty())
            var added = 0
            var expected = 0L
            val before = stats.stats.value.dailySeconds.values.sum()
            books.forEachIndexed { i, book ->
                val start = book.startedAtMillis ?: book.addedAtMillis
                val days = (18 downTo 1).filter { offset ->
                    (offset + i) % 3 != 0 && today.minusDays(offset.toLong()).atStartOfDay(zone).toInstant().toEpochMilli() >= start
                }
                days.forEachIndexed { step, offset ->
                    val day = today.minusDays(offset.toLong())
                    val hour = listOf(7, 12, 17, 21)[i]
                    val end = day.atTime(hour, 12 + (offset * 7 + i) % 44).atZone(zone).toInstant().toEpochMilli()
                    val duration = (6 + (offset * 5 + i * 3) % 17) * 60L
                    val delta = book.progress.fraction / days.size
                    repo.recordReadingTimeForReading(book.id, duration, book.activeReadingLogId,
                        day, null, stats, end, delta * step, delta * (step + 1), "beta5-demo-$i-$offset")
                    expected += duration
                    added++
                }
            }
            val fixtures = listOf(
                "The Left Hand of Darkness" to "Ursula K. Le Guin",
                "The Time Machine" to "H. G. Wells",
                "Piranesi" to "Susanna Clarke",
                "The Dispossessed" to "Ursula K. Le Guin",
                "The Martian Chronicles" to "Ray Bradbury",
                "Invisible Cities" to "Italo Calvino",
                "The Master and Margarita" to "Mikhail Bulgakov",
                "Beloved" to "Toni Morrison",
                "Solaris" to "Stanisław Lem",
                "The Book of Disquiet" to "Fernando Pessoa",
                "Frankenstein" to "Mary Shelley",
                "The Long Way to a Small, Angry Planet" to "Becky Chambers",
                "Jane Eyre" to "Charlotte Brontë",
                "North and South" to "Elizabeth Gaskell",
                "The Waves" to "Virginia Woolf",
                "Emma" to "Jane Austen",
                "The Moonstone" to "Wilkie Collins",
                "The Island of Doctor Moreau" to "H. G. Wells",
                "The Age of Innocence" to "Edith Wharton",
                "If on a winter’s night a traveler" to "Italo Calvino",
            )
            fixtures.forEachIndexed { index, (title, author) ->
                if (repo.readingQueue.value.size < 20 && repo.readingQueue.value.none { it.title == title }) {
                    val note = when (index % 3) {
                        0 -> "Read the first chapter on the train, then compare notes with the others at our next book club."
                        1 -> "Weekend reading."
                        else -> ""
                    }
                    repo.saveReadingQueueEntry(null, title, author, note)
                }
            }
            check(added > 0 && repo.readingIntervals().size == existing.size + added)
            check(stats.stats.value.dailySeconds.values.sum() - before == expected)
            check(repo.readingQueue.value.size >= 20)
            println("Demo sessions=$added seconds=$expected queue=${repo.readingQueue.value.size}")
        }
    }
}
