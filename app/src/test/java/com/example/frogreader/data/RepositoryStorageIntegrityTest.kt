package com.example.frogreader.data

import android.content.Context
import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.backup.BackupArchive
import com.example.frogreader.data.model.BackupMode
import com.example.frogreader.data.model.BackupSettings
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.ReadingQueueEntry
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.data.model.Shelf
import com.example.frogreader.ui.reader.ReaderReadingWriteQueue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Exercises repositories against native bundled SQLite, including fault injection and hot swap. */
class RepositoryStorageIntegrityTest {
    @get:Rule val directory = TemporaryFolder()

    private val root: File get() = directory.root
    private val day = LocalDate.of(2026, 10, 29)

    private fun context(): Context = mock<Context>().also {
        whenever(it.filesDir).thenReturn(root)
    }

    private fun book(id: String, addedAt: Long = 1L) = Book(
        id = id,
        title = "Book $id",
        author = "Author",
        format = BookFormat.EPUB,
        fileName = "$id.epub",
        addedAtMillis = addedAt,
    )

    @Test
    fun beta5IntervalsAndArchive() = runTest {
        StoreFixture.seed(root, listOf(book("reading").copy(quotes = listOf(Quote("q","quote",0,1234)))))
        val repo = BookRepository(context())
        val stats = StatsRepository(filesRootOverride = root)
        repo.markStarted("reading")
        val log = repo.bookById("reading")!!.activeReadingLogId
        val start = day.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        suspend fun record(offset: Long) = repo.recordReadingTimeForReading("reading", 30, log,
            day, start + offset, stats, intervalId = offset.toString())
        repo.toggleBookmark("reading", com.example.frogreader.data.model.Bookmark("b", 1, 0, "passage", start + 12000))
        record(30000)
        record(30000)
        record(359000)
        record(689000)
        val history = repo.readingIntervals()
        assertEquals(history.first().session, repo.sessionMarks().single().session)
        assertEquals(3, history.size)
        assertEquals(2, history.distinctBy { it.session }.size)
        assertEquals(90L, stats.stats.value.secondsOn(day))
        assertEquals(90L, repo.mostRead(day).single().seconds)
        assertTrue(repo.mostRead(day.minusDays(1)).isEmpty())
        assertEquals(repo.sessionMarks(), repo.sessionMarksOn(day))
        val receipt = repo.archive(setOf("reading"), emptySet())
        assertTrue(repo.books.value.isEmpty())
        assertEquals("quote", BookRepository(context()).booksIncludingArchived.value.single().quotes.single().text)
        repo.resolveRemoval(receipt, true)
        assertEquals("reading.epub", repo.books.value.single().fileName)
        repo.archive(setOf("reading"), emptySet())
        repo.eraseArchivedBook("reading")
        assertTrue(repo.readingIntervals().isEmpty())
        assertTrue(repo.booksIncludingArchived.value.isEmpty())
    }

    @Test
    fun archivedShelfSurvivesReopenUndoSearchAndIdenticalImport() = runTest {
        val a = book("a").copy(contentHash = "same", quotes = listOf(Quote("q", "galactic", 0, 1234)))
        val b = book("b")
        val shelf = Shelf("s", "Series", listOf("b", "a"), createdAtMillis = 1L)
        StoreFixture.seed(root, listOf(a, b), listOf(shelf), listOf(ReadingQueueEntry("queued", "Book a", attachment = a)))
        val repo = BookRepository(context())
        val receipt = repo.archive(setOf("a", "b"), setOf("s"))
        assertTrue(repo.books.value.isEmpty())
        assertTrue(repo.shelves.value.isEmpty())
        val reopened = BookRepository(context())
        val hits = com.example.frogreader.data.search.ProfileSearchRepository(root)
            .search("galactic", reopened.booksIncludingArchived.value)
        assertEquals("q", hits.quotes.single().quoteId)
        assertFalse(hits.quotes.single().hasBookFile)
        assertEquals("a.epub", reopened.readingQueue.value.single().attachment?.fileName)
        repo.resolveRemoval(receipt, true)
        assertEquals(shelf.bookIds, repo.shelves.value.single().bookIds)
        assertEquals("a", DatabaseManager.getDatabase(root).readingListsDao().getAllQueueEntries().single().linkedBookId)
        repo.resolveRemoval(repo.archive(setOf("a"), emptySet()), false)
        val file = File(root, "new.epub").apply { writeText("fixture") }
        val staged = StagedImport(file, com.example.frogreader.data.model.BookMetadata("Book a", "Author", null),
            BookFormat.EPUB, "Book a", "Author", "same", file.length(), null, null)
        val returned = repo.commitImport(staged, ImportMode.New)
        assertEquals("a", returned.id)
        assertEquals("q", returned.quotes.single().id)
        assertEquals(2, BookRepository(context()).books.value.size)
        repo.eraseArchivedBook("a")
        assertEquals(2, repo.books.value.size)
    }

    @Test
    fun removedBookReturnsWithAnotherFileAndKeepsItsReading() = runTest {
        val a = book("a").copy(contentHash = "old", progress = ReadingProgress(fraction = .4f), readingSeconds = 900,
            quotes = listOf(Quote("q", "galactic", 0, 1234)), bookmarks = listOf(Bookmark("m", 1, 0, "place", 1234)))
        StoreFixture.seed(root, listOf(a, book("b")))
        val repo = BookRepository(context())
        repo.resolveRemoval(repo.archive(setOf("a"), emptySet()), false)
        assertEquals("a", repo.removedBook("a")?.id)
        assertEquals(null, repo.removedBook("b"))
        val file = File(root, "other.epub").apply { writeText("another edition") }
        val staged = StagedImport(file, com.example.frogreader.data.model.BookMetadata("Book a", "Author", null),
            BookFormat.EPUB, "Book a", "Author", "new", file.length(), null, null)
        repo.commitImport(staged, ImportMode.Replace("a"))
        assertEquals(null, repo.removedBook("a"))
        val back = BookRepository(context()).books.value.single { it.id == "a" }
        assertEquals("q", back.quotes.single().id)
        assertEquals("m", back.bookmarks.single().id)
        assertEquals(.4f, back.progress.fraction)
        assertEquals(900L, back.readingSeconds)
        assertTrue(File(root, "books/${back.fileName}").isFile)
    }

    @Test
    fun midnightSplitsOnlyActiveSeconds() = runTest {
        StoreFixture.seed(root, listOf(book("night")))
        val repo = BookRepository(context())
        val stats = StatsRepository(filesRootOverride = root)
        repo.markStarted("night")
        val end = day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() + 10000
        repo.recordReadingTimeForReading("night", 30, repo.bookById("night")!!.activeReadingLogId, day, end, stats,
            initialProgress = .1f, finalProgress = .4f)
        val parts = repo.readingIntervals()
        assertEquals(2, parts.size)
        assertEquals(parts.first().session, parts.last().session)
        assertEquals(parts.first().final, parts.last().initial)
        assertEquals(20L, stats.stats.value.secondsOn(day.minusDays(1)))
        assertEquals(10L, stats.stats.value.secondsOn(day))
    }

    @Test
    fun beta4AndBeta5Archives() = runTest {
        StoreFixture.seed(root, listOf(book("legacy")), listOf(
            Shelf("s", "Series", listOf("legacy"), 1L, color = FolderColor.VIOLET),
        ))
        File(root,"books/legacy.epub").apply { parentFile!!.mkdirs(); writeText("fixture") }
        val repo = BookRepository(context())
        repo.markStarted("legacy")
        val stats = StatsRepository(filesRootOverride = root)
        val noon = day.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        repo.recordReadingTimeForReading("legacy", 60, repo.bookById("legacy")!!.activeReadingLogId, day, noon, stats)
        for (mode in BackupMode.entries) {
            val bytes = ByteArrayOutputStream().also { out ->
                BackupArchive.write(out, root, BackupSettings(), mode, "test", 1L)
            }.toByteArray()
            for (legacy in listOf(false, true)) {
                val dest = File(root, "restore-$mode-$legacy").apply { mkdirs() }
                val archive = if (!legacy) bytes else legacyZip(bytes, dest)
                BackupArchive.restore(archive.inputStream(), dest)
                try {
                    val restored = DatabaseManager.getDatabase(dest)
                    val folder = restored.shelfDao().getAllShelves().single()
                    assertEquals(if (legacy) "DEFAULT" else "VIOLET", folder.folderColor)
                    assertEquals(folder.id, restored.bookDao().getAllBooks().single().shelfId)
                    assertEquals(60L, restored.bookDao().getAllBooks().single().readingSeconds)
                    assertEquals(if (legacy) 0 else 1, restored.intervalDao().history().size)
                    assertEquals(60L, StatsRepository(filesRootOverride = dest).stats.value.secondsOn(day))
                    assertEquals(mode == BackupMode.FULL, restored.bookDao().getAllBooks().single().fileName != null)
                } finally { DatabaseManager.closeForFilesRoot(dest) }
            }
        }
    }

    // Reconstruct the v3 schema inside the existing format-4 zip, preserving FTS and fixture data.
    private fun legacyZip(bytes: ByteArray, dest: File): ByteArray {
        val result = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(result).use { out ->
            java.util.zip.ZipInputStream(bytes.inputStream()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    out.putNextEntry(java.util.zip.ZipEntry(entry.name))
                    if (entry.name == "database/frogreader.db") {
                        val db = File(dest,"v3.db").apply { writeBytes(input.readBytes()) }
                        androidx.sqlite.driver.bundled.BundledSQLiteDriver().open(db.path).use { sqlite ->
                            for (sql in listOf("ALTER TABLE reading_log DROP COLUMN page_count", "ALTER TABLE shelves DROP COLUMN folder_color",
                                "DROP TABLE reading_traces", "DROP TABLE insight_views",
                                "DROP TABLE session_marks", "DROP TABLE reading_intervals","ALTER TABLE books DROP COLUMN archived",
                                "DROP TABLE IF EXISTS room_master_table", "PRAGMA user_version=3")) {
                                sqlite.prepare(sql).use { it.step() }
                            }
                        }
                        out.write(db.readBytes())
                    } else input.copyTo(out)
                    out.closeEntry()
                }
            }
        }
        return result.toByteArray()
    }

    @After
    fun closeDatabase() {
        DatabaseManager.closeForFilesRoot(root)
    }

    @Test
    fun `first statistics write publishes its seconds exactly once`() = runTest {
        val stats = StatsRepository(filesRootOverride = root)
        stats.addSeconds(day, 9, lastReadAtMillis = 1_000L)
        assertEquals(9L, stats.stats.value.secondsOn(day))
        assertEquals(stats.stats.value, StatsRepository(filesRootOverride = root).stats.value)
    }

    @Test
    fun `statistics increment refreshes an older repository snapshot`() = runTest {
        val first = StatsRepository(filesRootOverride = root)
        val second = StatsRepository(filesRootOverride = root)
        assertEquals(0L, first.stats.value.secondsOn(day))
        assertEquals(0L, second.stats.value.secondsOn(day))
        first.addSeconds(day, 10, lastReadAtMillis = 2_000L)
        second.addSeconds(day, 20, lastReadAtMillis = 1_000L)
        assertEquals(30L, second.stats.value.secondsOn(day))
        assertEquals(2_000L, second.stats.value.lastReadAtMillis)
        first.addSeconds(day, 5)
        assertEquals(35L, first.stats.value.secondsOn(day))
        assertEquals(first.stats.value, StatsRepository(filesRootOverride = root).stats.value)
    }

    @Test
    fun `failed statistics transaction leaves the visible state unchanged`() = runTest {
        val stats = StatsRepository(filesRootOverride = root)
        stats.addSeconds(day, 9, lastReadAtMillis = 1_000L)
        val before = stats.stats.value
        StoreFixture.blockWrites(root)
        try {
            try {
                stats.addSeconds(day, 5, lastReadAtMillis = 2_000L)
                fail("SQLite trigger should reject this write")
            } catch (_: Exception) {
                assertEquals(before, stats.stats.value)
                assertEquals(before, StatsRepository(filesRootOverride = root).stats.value)
            }
        } finally {
            StoreFixture.unblockWrites(root)
        }
    }

    @Test
    fun `corrupt statistics database is reported rather than replaced by empty history`() {
        StoreFixture.corruptDatabase(root)
        try {
            StatsRepository(filesRootOverride = root).stats.value
            fail("A corrupt database must be reported")
        } catch (_: LibraryIndexCorruptedException) {
            assertTrue(StoreFixture.databaseFile(root).readText().contains("CORRUPTED"))
        }
    }

    @Test
    fun `shelf deletion rolls back all books passages queue links and assets if a later delete fails`() = runTest {
        val first = book("a", 3L).copy(
            quotes = listOf(Quote("quote-a", "Atomic quote", 0, 1L)),
            bookmarks = listOf(Bookmark("bookmark-a", 1, 0, "Atomic bookmark", 1L)),
        )
        val second = book("b", 2L)
        val outside = book("c")
        val shelf = Shelf("shelf", "Shelf", listOf(first.id, second.id), createdAtMillis = 1L)
        val queue = ReadingQueueEntry("queue", "Queued", attachment = first)
        StoreFixture.seed(root, listOf(first, second, outside), listOf(shelf), listOf(queue))
        val assets = listOf(first, second).map { value ->
            File(root, "books/${value.fileName}").apply { parentFile!!.mkdirs(); writeText(value.id) }
        }
        val repository = BookRepository(context())
        val beforeBooks = repository.books.value
        val beforeShelves = repository.shelves.value
        val beforeQueue = repository.readingQueue.value
        val db = DatabaseManager.getDatabase(root)
        db.useWriterConnection {
            it.executeSQL("""
                CREATE TRIGGER fail_second_book_delete BEFORE DELETE ON books
                WHEN OLD.id = 'b'
                BEGIN SELECT RAISE(ABORT, 'Injected failure on the second book'); END
            """.trimIndent())
        }
        try {
            repository.deleteShelfWithBooks(shelf.id)
            fail("The second book deletion should fail")
        } catch (_: IOException) {
            assertEquals(beforeBooks, repository.books.value)
            assertEquals(beforeShelves, repository.shelves.value)
            assertEquals(beforeQueue, repository.readingQueue.value)
            assertEquals(beforeBooks, StoreFixture.booksOnDisk(root))
            assertEquals(beforeShelves, StoreFixture.shelvesOnDisk(root))
            assertEquals(first.id, db.readingListsDao().getAllQueueEntries().single().linkedBookId)
            assertTrue(assets.all { it.exists() })
        } finally {
            db.useWriterConnection { it.executeSQL("DROP TRIGGER fail_second_book_delete") }
        }
        repository.deleteShelfWithBooks(shelf.id)
        assertEquals(listOf(outside.id), repository.books.value.map { it.id })
        assertTrue(repository.shelves.value.isEmpty())
        assertTrue(StoreFixture.quotesOnDisk(root, first.id).isEmpty())
        assertTrue(StoreFixture.bookmarksOnDisk(root, first.id).isEmpty())
        assertEquals(first.fileName, repository.readingQueue.value.single().attachment?.fileName)
        assertTrue(assets[0].exists()) // The queue still owns this file.
        assertFalse(assets[1].exists())
    }

    @Test
    fun `fast write persists pending reading reconciliation before publishing its baseline`() = runTest {
        StoreFixture.seed(root, listOf(book("reading").copy(status = ReadingStatus.READING, startedAtMillis = 1L)))
        StoreFixture.blockWrites(root)
        val books = BookRepository(context())
        val readingId = try {
            books.books.value.single().activeReadingLogId.also { assertTrue(it != null) }
        } finally {
            StoreFixture.unblockWrites(root)
        }
        assertTrue(DatabaseManager.getDatabase(root).readingListsDao().getAllLogEntries().isEmpty())
        books.saveProgress("reading", ReadingProgress(fraction = 0.25f))
        val restarted = BookRepository(context())
        assertEquals(readingId, restarted.books.value.single().activeReadingLogId)
        assertEquals(readingId, restarted.readingLog.value.single().id)
        assertEquals(readingId, StoreFixture.bookEntityOnDisk(root, "reading")!!.activeReadingLogId)
    }

    @Test
    fun `reading interval rolls back book log and daily counters together and retries once`() = runTest {
        StoreFixture.seed(root, listOf(book("reading")))
        val books = BookRepository(context())
        val stats = StatsRepository(filesRootOverride = root)
        books.markStarted("reading")
        stats.addSeconds(day, 7L, lastReadAtMillis = 100L)
        val beforeBook = books.bookById("reading")!!
        val beforeLog = books.readingLog.value
        val beforeStats = stats.stats.value
        val db = DatabaseManager.getDatabase(root)
        db.useWriterConnection {
            it.executeSQL("""
                CREATE TRIGGER fail_daily_update BEFORE UPDATE ON daily_reading_stats
                BEGIN SELECT RAISE(ABORT, 'Injected failure after book and log increments'); END
            """.trimIndent())
        }
        var finished = false
        val queue = ReaderReadingWriteQueue()
        queue.add {
            books.recordReadingTimeForReading("reading", 30L, beforeBook.activeReadingLogId, day, 1_000L, stats)
        }
        queue.add { finished = true }
        try {
            queue.drain()
            fail("The daily counter trigger should abort the shared transaction")
        } catch (_: IOException) {
            assertEquals(beforeBook, books.bookById("reading"))
            assertEquals(beforeLog, books.readingLog.value)
            assertEquals(beforeStats, stats.stats.value)
            assertEquals(beforeBook, StoreFixture.booksOnDisk(root).single())
            assertEquals(beforeStats, StatsRepository(filesRootOverride = root).stats.value)
            assertFalse(finished)
        } finally {
            db.useWriterConnection { it.executeSQL("DROP TRIGGER fail_daily_update") }
        }
        queue.drain()
        queue.drain()
        assertEquals(30L, books.bookById("reading")!!.readingSeconds)
        assertEquals(30L, books.readingLog.value.single().readingSeconds)
        assertEquals(37L, stats.stats.value.secondsOn(day))
        assertEquals(1_000L, stats.stats.value.lastReadAtMillis)
        assertEquals(books.bookById("reading"), StoreFixture.booksOnDisk(root).single())
        assertEquals(stats.stats.value, StatsRepository(filesRootOverride = root).stats.value)
        assertTrue(finished)
        assertTrue(queue.isEmpty)
    }

    @Test
    fun `full backup keeps a snapshotted asset while book deletion waits`() = runTest {
        val value = book("exported")
        StoreFixture.seed(root, listOf(value))
        val asset = File(root, "books/${value.fileName}").apply {
            parentFile!!.mkdirs()
            writeText("irreplaceable book bytes")
        }
        val books = BookRepository(context())
        assertEquals(1, books.books.value.size)
        val backupEntered = CompletableDeferred<Unit>()
        val beginExport = CompletableDeferred<Unit>()
        val deleteStarted = CompletableDeferred<Unit>()
        val export = async(Dispatchers.IO) {
            books.withBackupLock {
                backupEntered.complete(Unit)
                beginExport.await()
                ByteArrayOutputStream().also { out ->
                    BackupArchive.write(out, root, BackupSettings(), BackupMode.FULL, "test", 1L)
                }.toByteArray()
            }
        }
        backupEntered.await()
        val deletion = async(Dispatchers.IO) {
            deleteStarted.complete(Unit)
            books.deleteBook(value.id)
        }
        deleteStarted.await()
        assertFalse(deletion.isCompleted)
        beginExport.complete(Unit)
        val bytes = export.await()
        deletion.await()
        assertFalse(asset.exists())
        assertTrue(books.books.value.isEmpty())
        val stagedRoot = File(root, "archive-check")
        val staged = BackupArchive.read(bytes.inputStream(), stagedRoot)
        assertEquals(1, staged.manifest.bookCount)
        assertEquals("irreplaceable book bytes", File(stagedRoot, "books/${value.fileName}").readText())
    }

    @Test
    fun `writers waiting for restore use restored snapshots before applying their mutations`() = runTest {
        StoreFixture.seed(root, listOf(book("restored")))
        StatsRepository(filesRootOverride = root).replaceAll(ReadingStats(mapOf(day.toString() to 100L)))
        val staged = File(root, "restore.db")
        DatabaseManager.vacuumInto(root, staged)
        StoreFixture.seed(root, listOf(book("old")))
        val books = BookRepository(context())
        val stats = StatsRepository(filesRootOverride = root)
        stats.replaceAll(ReadingStats(mapOf(day.toString() to 20L)))
        assertEquals(listOf("old"), books.books.value.map { it.id })
        val restoreEntered = CompletableDeferred<Unit>()
        val releaseRestore = CompletableDeferred<Unit>()
        val restore = async(Dispatchers.IO) {
            books.withRestoreLock {
                stats.withRestoreLock {
                    restoreEntered.complete(Unit)
                    releaseRestore.await()
                    DatabaseManager.replaceDatabaseFromStaged(root, staged)
                }
            }
        }
        restoreEntered.await()
        val added = async(Dispatchers.IO) { books.addWishlistBook("Queued write") }
        val increment = async(Dispatchers.IO) { stats.addSeconds(day, 5L) }
        releaseRestore.complete(Unit)
        restore.await()
        val newBook = added.await()
        increment.await()
        assertEquals(setOf("restored", newBook.id), books.books.value.map { it.id }.toSet())
        assertEquals(105L, stats.stats.value.secondsOn(day))
        assertEquals(books.books.value, StoreFixture.booksOnDisk(root))
        assertEquals(stats.stats.value, StatsRepository(filesRootOverride = root).stats.value)
    }
}
