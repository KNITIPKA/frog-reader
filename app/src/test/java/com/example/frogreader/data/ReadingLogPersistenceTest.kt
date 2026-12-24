package com.example.frogreader.data

import com.example.frogreader.testfixtures.testWorkspace
import com.example.frogreader.data.backup.BackupArchive
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.*
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class ReadingLogPersistenceTest {
    private val directory = testWorkspace("test_files")
    private val cover = File(directory, "covers/reading-log-persistence-test.jpg")
    private fun book() = Book("log-book", "A lifetime book", author = "An Author", series = "Series",
        format = BookFormat.EPUB, addedAtMillis = 1L)
    @Before fun setup() { directory.mkdirs(); StoreFixture.clear(directory); cover.delete() }
    @After fun cleanup() { StoreFixture.clear(directory); cover.delete() }

    @Test fun `manual records preserve partial and unknown dates half stars review and ordering`() = runTest {
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val a = repo.saveReadingLogEntry(ReadingLogEntry("", " Paper ", author = " Author ", series = " Cycle ",
            source = ReadingLogSource.PAPER, startedOn = ReadingLogDate(2007), finishedOn = ReadingLogDate(2007, 5),
            ratingHalfStars = 9, review = "My own review"))
        val b = repo.saveReadingLogEntry(ReadingLogEntry("", "Remembered", status = ReadingLogStatus.ABANDONED))
        repo.reorderReadingLog(listOf(b, a))
        val reopened = BookRepository(filesRootOverride = testWorkspace("test_files"))
        assertEquals(listOf(b, a), reopened.readingLog.value.map { it.id })
        val paper = reopened.readingLog.value.last()
        assertEquals("Paper", paper.title)
        assertEquals(ReadingLogDate(2007), paper.startedOn)
        assertEquals(ReadingLogDate(2007, 5), paper.finishedOn)
        assertEquals(9, paper.ratingHalfStars)
        assertEquals("My own review", paper.review)
        assertEquals(ReadingLogSource.PAPER, paper.source)
        assertNull(reopened.readingLog.value.first().finishedOn)
        assertTrue(reopened.books.value.isEmpty())
        assertTrue(StoreFixture.booksOnDisk(directory).isEmpty())
    }

    @Test fun `invalid dates and impossible date ranges do not persist`() = runTest {
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        for (date in listOf(ReadingLogDate(2025, 2, 29), ReadingLogDate(2024, null, 1), ReadingLogDate(2024, 13))) {
            try { repo.saveReadingLogEntry(ReadingLogEntry("", "Invalid", startedOn = date)); fail("Invalid date") }
            catch (_: IllegalArgumentException) { }
        }
        try { repo.saveReadingLogEntry(ReadingLogEntry("", "Invalid range", startedOn = ReadingLogDate(2025, 3),
            finishedOn = ReadingLogDate(2025, 2))); fail("Impossible date range") }
        catch (_: IllegalArgumentException) { }
        assertTrue(repo.readingLog.value.isEmpty())
        repo.saveReadingLogEntry(ReadingLogEntry("", "Overlapping partial dates", startedOn = ReadingLogDate(2025, 3, 12),
            finishedOn = ReadingLogDate(2025)))
        assertEquals(1, repo.readingLog.value.size)
    }

    @Test fun `opening and completing create one durable record with actual reading time`() = runTest {
        StoreFixture.seed(directory, listOf(book()))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        repo.markStarted("log-book")
        assertEquals(1, repo.readingLog.value.size)
        assertEquals(ReadingLogStatus.IN_PROGRESS, repo.readingLog.value.single().status)
        repo.addReadingSeconds("log-book", 123)
        repo.markFinished("log-book")
        repo.markFinished("log-book")
        val entry = BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.single()
        assertEquals(ReadingLogStatus.FINISHED, entry.status)
        assertEquals(123L, entry.readingSeconds)
        assertNotNull(entry.startedOn)
        assertNotNull(entry.finishedOn)
        assertEquals(repo.bookById("log-book")!!.finishedAtMillis, entry.finishedAtMillis)
        assertNull(entry.ratingHalfStars)
        assertEquals(ReadingLogSource.FROGREADER, entry.source)
        assertEquals("Series", entry.series)
    }

    @Test fun `completion time survives review edits and is cleared for a remembered partial date`() = runTest {
        StoreFixture.seed(directory, listOf(book()))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        repo.markFinished("log-book")
        val completed = repo.readingLog.value.single()
        assertNotNull(completed.finishedAtMillis)
        repo.saveReadingLogEntry(completed.copy(review = "Edited later"))
        assertEquals(completed.finishedAtMillis, repo.bookById("log-book")!!.finishedAtMillis)
        assertEquals(completed.finishedAtMillis, BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.single().finishedAtMillis)
        repo.saveReadingLogEntry(repo.readingLog.value.single().copy(startedOn = null, finishedOn = ReadingLogDate(2020)))
        val remembered = BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.single()
        assertEquals(ReadingLogDate(2020), remembered.finishedOn)
        assertNull(remembered.finishedAtMillis)
    }

    @Test fun `legacy log records decode without a completion time`() {
        val entry = StoreFixture.json.decodeFromString<ReadingLogEntry>(
            """{"id":"legacy","title":"A remembered reading","finishedOn":{"year":2020}}""")
        assertEquals(ReadingLogDate(2020), entry.finishedOn)
        assertNull(entry.finishedAtMillis)
        assertNull(entry.startedDateOrder)
        assertNull(entry.finishedDateOrder)
        assertNull(entry.bookFormat)
    }

    @Test fun `opening refreshes active log last opened while page turns do not rewrite user data`() = runTest {
        StoreFixture.seed(directory, listOf(book().copy(startedAtMillis = 1, lastOpenedAtMillis = 2)))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        assertTrue(repo.readingLog.value.single().lastOpenedAtMillis!! > 2)
        val beforeEntry = BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.single()
        repo.saveProgress("log-book", ReadingProgress(fraction = .4f))
        assertEquals(beforeEntry, BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.single())
    }

    @Test fun `logged rereading starts a fresh instance and preserves the old review and time`() = runTest {
        StoreFixture.seed(directory, listOf(book()))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        repo.addReadingSeconds("log-book", 55)
        repo.markFinished("log-book")
        repo.setRatingHalfStars("log-book", 9)
        repo.setReview("log-book", "First reading")
        val old = repo.readingLog.value.single()
        val id = repo.beginReadingAgain("log-book", true)
        assertNotEquals(old.id, id)
        assertNull(repo.bookById("log-book")!!.finishedAtMillis)
        assertEquals(0L, repo.bookById("log-book")!!.readingSeconds)
        assertEquals(ReadingProgress(), repo.bookById("log-book")!!.progress)
        repo.addReadingSeconds("log-book", 100)
        repo.markFinished("log-book")
        repo.saveBookReview("log-book", 7, "Second reading")
        assertEquals(old, repo.readingLog.value.first())
        assertEquals(100L, repo.readingLog.value.last().readingSeconds)
        assertEquals(7, repo.readingLog.value.last().ratingHalfStars)
        assertEquals(2, BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.size)
    }

    @Test fun `unlogged rereading never changes previous history on page time rating or completion`() = runTest {
        StoreFixture.seed(directory, listOf(book()))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        repo.addReadingSeconds("log-book", 99)
        repo.markFinished("log-book")
        repo.setRatingHalfStars("log-book", 9)
        val old = repo.readingLog.value.single()
        assertNull(repo.beginReadingAgain("log-book", false))
        repo.markStarted("log-book")
        repo.saveProgress("log-book", ReadingProgress(fraction = .9f))
        repo.addReadingSeconds("log-book", 77)
        repo.saveBookReview("log-book", 3, "Unlogged review")
        repo.markFinished("log-book")
        assertEquals(listOf(old), BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value)
    }

    @Test fun `browsing a manually finished reading preserves unknown and partial dates and time`() = runTest {
        val books = (0..2).map { book().copy(id = "manual-$it", status = ReadingStatus.FINISHED,
            readingSeconds = 123, ratingHalfStars = 9, review = "Original review") }
        StoreFixture.seed(directory, books)
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val dates = listOf(null, ReadingLogDate(2020), ReadingLogDate(2020, 5))
        books.forEachIndexed { index, book ->
            val entry = repo.readingLogEntryFor(book.id)!!
            repo.saveReadingLogEntry(entry.copy(finishedOn = dates[index]))
            val completed = repo.readingLogEntryFor(book.id)!!
            repo.markStarted(book.id)
            repo.saveProgress(book.id, ReadingProgress(fraction = .3f))
            repo.addReadingSeconds(book.id, 600)
            repo.markFinished(book.id)
            val reopened = BookRepository(filesRootOverride = testWorkspace("test_files"))
            assertEquals(completed, reopened.readingLogEntryFor(book.id))
            assertNull(reopened.bookById(book.id)!!.startedAtMillis)
            assertNull(reopened.bookById(book.id)!!.finishedAtMillis)
            assertEquals(123L, reopened.bookById(book.id)!!.readingSeconds)
        }
    }

    @Test fun `editing earlier readings does not replace current library review`() = runTest {
        StoreFixture.seed(directory, listOf(book()))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        repo.markFinished("log-book")
        val old = repo.readingLog.value.single()
        repo.beginReadingAgain("log-book", true)
        repo.setReview("log-book", "Current")
        repo.saveReadingLogEntry(old.copy(review = "Historical", ratingHalfStars = 9))
        assertEquals("Current", repo.bookById("log-book")!!.review)
        assertEquals("Historical", BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.first().review)
    }

    @Test fun `rating and review edits preserve each other across current and past readings`() = runTest {
        StoreFixture.seed(directory, listOf(book()))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        repo.markFinished("log-book")
        val first = repo.readingLog.value.single()
        repo.setReadingLogRating(first.id, 9)
        repo.setReadingLogReview(first.id, "  First review  ")
        assertEquals(9, repo.bookById("log-book")!!.effectiveRatingHalfStars)
        assertEquals("First review", repo.bookById("log-book")!!.review)

        val currentId = requireNotNull(repo.beginReadingAgain("log-book", true))
        repo.setReadingLogRating(currentId, 7)
        repo.setReadingLogReview(currentId, "Current review")
        repo.setReadingLogRating(first.id, null)
        val reopened = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val updatedFirst = reopened.readingLog.value.first { it.id == first.id }
        assertNull(updatedFirst.ratingHalfStars)
        assertEquals("First review", updatedFirst.review)
        assertEquals(first.finishedAtMillis, updatedFirst.finishedAtMillis)
        assertEquals(7, reopened.bookById("log-book")!!.effectiveRatingHalfStars)
        assertEquals("Current review", reopened.bookById("log-book")!!.review)
    }

    @Test fun `changing completed status to abandoned survives subsequent reader mutations`() = runTest {
        StoreFixture.seed(directory, listOf(book()))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        repo.markFinished("log-book")
        repo.saveReadingLogEntry(repo.readingLog.value.single().copy(status = ReadingLogStatus.ABANDONED,
            startedOn = ReadingLogDate(2020), finishedOn = null))
        assertNull(repo.bookById("log-book")!!.finishedAtMillis)
        repo.saveProgress("log-book", ReadingProgress(fraction = .3f))
        repo.markStarted("log-book")
        val entry = BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.single()
        assertEquals(ReadingLogStatus.ABANDONED, entry.status)
        assertEquals(ReadingLogDate(2020), entry.startedOn)
        assertNull(entry.finishedOn)
    }

    @Test fun `library deletion retains log metadata cover and user review`() = runTest {
        cover.parentFile!!.mkdirs(); cover.writeBytes(byteArrayOf(1, 2, 3))
        StoreFixture.seed(directory, listOf(book().copy(coverFileName = cover.name)))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        repo.markFinished("log-book")
        repo.setReview("log-book", "Keep forever")
        val old = repo.readingLog.value.single()
        repo.deleteBook("log-book")
        val reopened = BookRepository(filesRootOverride = testWorkspace("test_files"))
        assertTrue(reopened.books.value.isEmpty())
        assertEquals(old, reopened.readingLog.value.single())
        assertEquals(cover, reopened.coverFileFor(old))
    }

    @Test fun `deleting a current log does not resurrect it and undo reattaches it`() = runTest {
        StoreFixture.seed(directory, listOf(book()))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.markStarted("log-book")
        val old = repo.readingLog.value.single()
        val previousReading = repo.deleteReadingLogEntry(old.id)?.previousReading
        repo.saveProgress("log-book", ReadingProgress(fraction = .2f))
        assertTrue(BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.isEmpty())
        assertNull(DatabaseManager.getDatabase(directory).readingListsDao().getLogEntryById(old.id))
        repo.restoreReadingLogEntry(old, 0, previousReading)
        assertEquals(old.id, repo.bookById("log-book")!!.activeReadingLogId)
        assertFalse(repo.bookById("log-book")!!.suppressReadingLog)
    }

    @Test fun `stale manual reorder preserves additions and cannot resurrect removed records`() = runTest {
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        for (title in listOf("A", "B", "C")) repo.saveReadingLogEntry(ReadingLogEntry(title, title))
        repo.deleteReadingLogEntry("B")
        repo.saveReadingLogEntry(ReadingLogEntry("D", "D"))
        repo.reorderReadingLog(listOf("C", "B", "C", "A", "missing"))
        assertEquals(listOf("C", "A", "D"), BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.map { it.id })
        assertNull(DatabaseManager.getDatabase(directory).readingListsDao().getLogEntryById("B"))
    }

    @Test fun `partial date chronology persists both axes without changing manual order or hidden peers`() = runTest {
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val year = ReadingLogDate(2010)
        val month = ReadingLogDate(2010, 5)
        for ((index, id) in listOf("a", "hidden", "b", "c").withIndex()) repo.saveReadingLogEntry(
            ReadingLogEntry(id, id, startedOn = year, finishedOn = month, createdAtMillis = index + 1L,
                review = "Keep $id", ratingHalfStars = 9, readingSeconds = 123))
        repo.reorderReadingLogDateGroup(listOf("b", "a", "c"), false, month)
        repo.reorderReadingLogDateGroup(listOf("c", "b", "a"), true, year)
        val reopened = BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value
        assertEquals(listOf("a", "hidden", "b", "c"), reopened.map { it.id })
        assertEquals(listOf("b", "hidden", "a", "c"), reopened.sortedBy { it.finishedDateOrder!!.rank }.map { it.id })
        assertEquals(listOf("c", "hidden", "b", "a"), reopened.sortedBy { it.startedDateOrder!!.rank }.map { it.id })
        assertTrue(reopened.all { it.review == "Keep ${it.id}" && it.ratingHalfStars == 9 && it.readingSeconds == 123L })
    }

    @Test fun `stale date reorder preserves additions excludes changed dates and never resurrects deletions`() = runTest {
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val month = ReadingLogDate(2010, 5)
        for ((index, id) in listOf("a", "b", "c", "changed").withIndex()) repo.saveReadingLogEntry(
            ReadingLogEntry(id, id, finishedOn = month, createdAtMillis = index + 1L))
        repo.deleteReadingLogEntry("b")
        repo.saveReadingLogEntry(repo.readingLog.value.first { it.id == "changed" }.copy(finishedOn = ReadingLogDate(2011)))
        repo.saveReadingLogEntry(ReadingLogEntry("new", "new", finishedOn = month, createdAtMillis = 5))
        repo.reorderReadingLogDateGroup(listOf("c", "b", "changed", "a", "missing", "c"), false, month)
        val reopened = BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value
        assertEquals(listOf("c", "a", "new"), reopened.filter { it.finishedDateOrder != null }
            .sortedBy { it.finishedDateOrder!!.rank }.map { it.id })
        assertNull(reopened.first { it.id == "changed" }.finishedDateOrder)
        assertFalse(reopened.any { it.id == "b" || it.id == "missing" })
    }

    @Test fun `stale editor preserves saved chronology and changed dates clear only their own axis`() = runTest {
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val year = ReadingLogDate(2010)
        val month = ReadingLogDate(2010, 5)
        for (id in listOf("a", "b")) repo.saveReadingLogEntry(ReadingLogEntry(id, id, startedOn = year, finishedOn = month))
        val stale = repo.readingLog.value.first()
        repo.reorderReadingLogDateGroup(listOf("b", "a"), false, month)
        repo.reorderReadingLogDateGroup(listOf("a", "b"), true, year)
        repo.saveReadingLogEntry(stale.copy(review = "Edited after ordering"))
        val saved = repo.readingLog.value.first()
        assertEquals(1, saved.finishedDateOrder!!.rank)
        assertEquals(0, saved.startedDateOrder!!.rank)
        repo.saveReadingLogEntry(saved.copy(finishedOn = ReadingLogDate(2011)))
        val changed = BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.first()
        assertNull(changed.finishedDateOrder)
        assertEquals(saved.startedDateOrder, changed.startedDateOrder)
        repo.saveReadingLogEntry(changed.copy(finishedOn = month))
        assertNull(BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.first().finishedDateOrder)
    }

    @Test fun `failed date order write publishes no partial chronology`() = runTest {
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val date = ReadingLogDate(2010)
        for (id in listOf("a", "b")) repo.saveReadingLogEntry(ReadingLogEntry(id, id, finishedOn = date))
        val old = repo.readingLog.value
        StoreFixture.blockWrites(directory)
        try {
            try { repo.reorderReadingLogDateGroup(listOf("b", "a"), false, date); fail("Must fail") }
            catch (_: IOException) { }
            assertEquals(old, repo.readingLog.value)
            assertEquals(old, BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value)
        } finally { StoreFixture.unblockWrites(directory) }
    }

    @Test fun `actual ebook format snapshots survive deletion and manual entries never inherit synthetic EPUB`() = runTest {
        StoreFixture.seed(directory, listOf(book().copy(format = BookFormat.FB2, status = ReadingStatus.READING, startedAtMillis = 100)))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        assertEquals(BookFormat.FB2, repo.readingLog.value.single().bookFormat)
        val original = repo.readingLog.value.single()
        repo.saveReadingLogEntry(original.copy(bookFormat = BookFormat.EPUB, review = "Format stays accurate"))
        repo.deleteBook("log-book")
        assertEquals(BookFormat.FB2, BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.single().bookFormat)
        repo.saveReadingLogEntry(ReadingLogEntry("manual", "Paper", source = ReadingLogSource.PAPER, bookFormat = BookFormat.EPUB))
        assertNull(BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.first { it.id == "manual" }.bookFormat)
    }

    @Test fun `legacy started and finished books migrate once and retain whole-star fallback`() = runTest {
        StoreFixture.seed(directory, listOf(book().copy(startedAtMillis = 1000, finishedAtMillis = 2000,
            status = ReadingStatus.FINISHED, rating = 4, review = "Legacy")))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        assertEquals(8, repo.bookById("log-book")!!.effectiveRatingHalfStars)
        assertEquals(8, repo.readingLog.value.single().ratingHalfStars)
        val id = repo.readingLog.value.single().id
        repo.setRatingHalfStars("log-book", 9)
        assertEquals(9, BookRepository(filesRootOverride = testWorkspace("test_files")).bookById("log-book")!!.effectiveRatingHalfStars)
        assertEquals(listOf(id), BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.map { it.id })
    }

    @Test fun `failed log write publishes nothing and corrupt database remains protected`() = runTest {
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repo.saveReadingLogEntry(ReadingLogEntry("", "A"))
        val old = repo.readingLog.value
        StoreFixture.blockWrites(directory)
        try {
            try { repo.saveReadingLogEntry(ReadingLogEntry("", "B")); fail("Must fail") }
            catch (_: IOException) { }
            assertEquals(old, repo.readingLog.value)
        } finally { StoreFixture.unblockWrites(directory) }
        StoreFixture.corruptDatabase(directory, ">>> CORRUPTED SQLITE <<<")
        try { BookRepository(filesRootOverride = testWorkspace("test_files")).saveReadingLogEntry(ReadingLogEntry("", "C")); fail("Must protect") }
        catch (_: LibraryIndexCorruptedException) { }
        assertEquals(">>> CORRUPTED SQLITE <<<", StoreFixture.databaseFile(directory).readText())
    }

    @Test fun `data and full backups retain log photos dates manual order and reviews`() = runTest {
        cover.parentFile!!.mkdirs(); cover.writeBytes(byteArrayOf(2, 4, 6))
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val finishedAt = java.time.LocalDate.of(2010, 5, 2).atTime(16, 30)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        repo.saveReadingLogEntry(ReadingLogEntry("photo", "Paper", source = ReadingLogSource.PAPER,
            coverFileName = cover.name, ratingHalfStars = 9, review = "Forever",
            finishedOn = ReadingLogDate.fromMillis(finishedAt), finishedAtMillis = finishedAt))
        repo.saveReadingLogEntry(ReadingLogEntry("unknown", "Unknown dates"))
        repo.reorderReadingLog(listOf("unknown", "photo"))
        val expected = repo.readingLog.value
        for (mode in BackupMode.entries) {
            val out = ByteArrayOutputStream()
            BackupArchive.write(out, directory, BackupSettings(), mode, "test", 1)
            cover.delete()
            val restored = BackupArchive.restore(out.toByteArray().inputStream(), directory, File(directory, "books"), cover.parentFile)
            assertTrue(cover.exists())
            assertEquals(2, restored.manifest.readingLogCount)
            repo.reloadAndSweepAfterRestore()
            assertEquals(expected.map { it.copy(updatedAtMillis = 0) },
                BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.map { it.copy(updatedAtMillis = 0) })
            assertEquals(cover.name, BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.last().coverFileName)
        }
    }

    @Test fun `backups retain both partial date orders and actual format without a format version change`() = runTest {
        val repo = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val year = ReadingLogDate(2010)
        val month = ReadingLogDate(2010, 5)
        for (id in listOf("a", "b")) repo.saveReadingLogEntry(ReadingLogEntry(id, id,
            source = ReadingLogSource.FROGREADER, bookFormat = BookFormat.FB2, startedOn = year, finishedOn = month))
        repo.reorderReadingLogDateGroup(listOf("b", "a"), false, month)
        repo.reorderReadingLogDateGroup(listOf("a", "b"), true, year)
        val expected = repo.readingLog.value.map { it.copy(updatedAtMillis = 0) }
        for (mode in BackupMode.entries) {
            val out = ByteArrayOutputStream()
            BackupArchive.write(out, directory, BackupSettings(), mode, "test", 1)
            BackupArchive.restore(out.toByteArray().inputStream(), directory, File(directory, "books"), cover.parentFile)
            repo.reloadAndSweepAfterRestore()
            assertEquals(expected, BookRepository(filesRootOverride = testWorkspace("test_files")).readingLog.value.map { it.copy(updatedAtMillis = 0) })
        }
    }
}
