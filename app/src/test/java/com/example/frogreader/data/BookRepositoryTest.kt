package com.example.frogreader.data

import com.example.frogreader.testfixtures.testWorkspace
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.ReadingProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File

class BookRepositoryTest {

    private val testDir = testWorkspace("test_files")

    private fun createSampleBook(id: String = "book-1", title: String = "Test Title"): Book {
        return Book(
            id = id,
            title = title,
            author = "Test Author",
            format = BookFormat.EPUB,
            fileName = "$id.epub",
            addedAtMillis = System.currentTimeMillis(),
        )
    }

    @Before
    fun setUp() {
        testDir.mkdirs()
        StoreFixture.clear(testDir)
    }

    @After
    fun tearDown() {
        StoreFixture.clear(testDir)
    }

    @Test
    fun testNormalSqliteWriteAndPersistenceAcrossReopen() = runTest {
        val initialBook = createSampleBook("book-1", "Initial Book")
        StoreFixture.seed(testDir, listOf(initialBook))

        val repository = BookRepository(filesRootOverride = testWorkspace("test_files"))
        assertEquals(1, repository.books.value.size)

        repository.markStarted("book-1")
        val afterStart = StoreFixture.bookEntityOnDisk(testDir, "book-1")
        assertNotNull(afterStart?.startedAtMillis)
        assertNotNull(afterStart?.lastOpenedAtMillis)
        assertNull(afterStart?.finishedAtMillis)

        repository.markFinished("book-1")
        val afterFinish = StoreFixture.bookEntityOnDisk(testDir, "book-1")
        assertEquals(afterStart?.startedAtMillis, afterFinish?.startedAtMillis)
        assertNotNull(afterFinish?.finishedAtMillis)

        val reopened = BookRepository(filesRootOverride = testWorkspace("test_files"))
        assertEquals(afterFinish?.finishedAtMillis, reopened.bookById("book-1")?.finishedAtMillis)
    }

    @Test
    fun testSavingProgressDoesNotRewriteQuotesOrBookDocId() = runTest {
        val book = createSampleBook("book-1", "Initial Book")
        StoreFixture.seed(testDir, listOf(book))

        val repository = BookRepository(filesRootOverride = testWorkspace("test_files"))
        repository.addQuote("book-1", Quote("q1", "a line worth keeping", 0, 1_000L))

        val docIdBefore = StoreFixture.bookEntityOnDisk(testDir, "book-1")?.docId
        val quoteStampBefore = StoreFixture.quotesOnDisk(testDir, "book-1").single().updatedAtMillis

        repository.saveProgress("book-1", ReadingProgress(chapterIndex = 3, fraction = 0.4f))
        repository.saveProgress("book-1", ReadingProgress(chapterIndex = 4, fraction = 0.5f))

        assertEquals(docIdBefore, StoreFixture.bookEntityOnDisk(testDir, "book-1")?.docId)
        assertEquals(4, StoreFixture.progressEntityOnDisk(testDir, "book-1")?.chapterIndex)
        val quotesAfter = StoreFixture.quotesOnDisk(testDir, "book-1")
        assertEquals("the quote is still there", 1, quotesAfter.size)
        assertEquals(quoteStampBefore, quotesAfter.single().updatedAtMillis)
    }

    @Test
    fun testDamagedDatabaseRefusesToWriteRatherThanLoseQuotes() = runTest {
        val damaged = ">>> CORRUPTED SQLITE DATABASE <<<"
        StoreFixture.corruptDatabase(testDir, damaged)

        val reopened = BookRepository(filesRootOverride = testWorkspace("test_files"))
        try {
            reopened.addQuote("book-1", Quote("q2", "another", 0, 2_000L))
            fail("Expected a write to be refused while database is unreadable")
        } catch (_: LibraryIndexCorruptedException) {
            // Expected: an unreadable SQLite file must never be replaced with an empty DB.
        }
        assertEquals("the damaged file is left alone", damaged, StoreFixture.databaseFile(testDir).readText())
    }

    @Test
    fun testOpeningSqliteDoesNotReadOrDeleteUnrelatedJsonArtifacts() = runTest {
        val jsonArtifact = File(testDir, "library.json").apply { writeText("retained file, not a supported store") }
        val userArtifact = File(testDir, "userdata.json").apply { writeText("retained user artifact") }
        StoreFixture.corruptDatabase(testDir, ">>> CORRUPTED <<<")
        try {
            DatabaseManager.getDatabase(testDir)
            fail("Expected open to fail on a corrupt SQLite file")
        } catch (_: LibraryIndexCorruptedException) {
            // An open failure must not trigger cleanup of other files.
        }
        assertEquals("retained file, not a supported store", jsonArtifact.readText())
        assertEquals("retained user artifact", userArtifact.readText())

        DatabaseManager.closeAndDeleteForFilesRoot(testDir)
        val repository = BookRepository(filesRootOverride = testWorkspace("test_files"))
        assertTrue(repository.books.value.isEmpty())
        assertEquals("retained file, not a supported store", jsonArtifact.readText())
        assertEquals("retained user artifact", userArtifact.readText())
    }

    @Test
    fun testProtectionAgainstOverwritingCorruptedIndexWithEmptyList() = runTest {
        val corruptedContent = ">>> CORRUPTED DATA NOT SQLITE <<<"
        StoreFixture.corruptDatabase(testDir, corruptedContent)

        val repository = BookRepository(filesRootOverride = testWorkspace("test_files"))

        try {
            repository.readIndex()
            fail("Expected LibraryIndexCorruptedException when reading corrupt database")
        } catch (_: LibraryIndexCorruptedException) {
            // Expected
        }

        try {
            repository.addReadingSeconds("nonexistent-book", 10)
            fail("Expected LibraryIndexCorruptedException when attempting to update corrupt database")
        } catch (_: LibraryIndexCorruptedException) {
            // Expected
        }

        assertEquals(corruptedContent, StoreFixture.databaseFile(testDir).readText())

        val orphanDir = File(testDir, "images/orphan-id")
        orphanDir.mkdirs()
        val agedOrphanBook = File(testDir, "books/keep-on-corrupt.epub").apply {
            parentFile!!.mkdirs()
            writeText("orphan")
            setLastModified(System.currentTimeMillis() - 2L * 60 * 60 * 1000)
        }
        val orphanSourceIndex = File(testDir, "reader-source-index/orphan-id/index.frb").apply {
            parentFile!!.mkdirs()
            writeText("index")
        }
        repository.cleanOrphanCaches()
        assertTrue("Orphan cache should NOT be wiped when database is corrupted", orphanDir.exists())
        assertTrue("Orphan books should NOT be wiped when database is corrupted", agedOrphanBook.exists())
        assertTrue("Orphan source indexes should NOT be wiped when database is corrupted", orphanSourceIndex.exists())
        orphanDir.deleteRecursively()
        agedOrphanBook.delete()
        orphanSourceIndex.parentFile?.deleteRecursively()
    }

    @Test
    fun testCleanOrphanCachesPrunesOrphansAndTempFilesWhileProtectingLiveFreshAndUndoAssets() = runTest {
        val now = System.currentTimeMillis()
        val oldMillis = now - 2L * 60 * 60 * 1000 // 2 hours ago (> 30 min grace)
        val oldShareMillis = now - 8L * 24 * 60 * 60 * 1000 // 8 days ago (> 7 days)
        val oldCameraMillis = now - 25L * 60 * 60 * 1000 // 25 hours ago (> 24 hours)

        val liveBook = createSampleBook("live-book", "Live").copy(coverFileName = "live-book.img")
        StoreFixture.seed(testDir, listOf(liveBook))

        val liveFile = File(testDir, "books/live-book.epub").apply { parentFile!!.mkdirs(); writeText("live"); setLastModified(oldMillis) }
        val liveCover = File(testDir, "covers/live-book.img").apply { parentFile!!.mkdirs(); writeText("cover"); setLastModified(oldMillis) }
        val liveSourceIndex = File(testDir, "reader-source-index/live-book/index.frb").apply { parentFile!!.mkdirs(); writeText("idx") }

        val orphanBook = File(testDir, "books/leaked.epub").apply { writeText("leaked"); setLastModified(oldMillis) }
        val orphanCover = File(testDir, "covers/leaked.img").apply { writeText("leaked"); setLastModified(oldMillis) }
        val orphanSourceIndex = File(testDir, "reader-source-index/deleted-book/index.frb").apply { parentFile!!.mkdirs(); writeText("stale") }
        val freshDraftBook = File(testDir, "books/in-flight.epub").apply { writeText("draft") }
        val freshDraftCover = File(testDir, "covers/in-flight.img").apply { writeText("draft") }

        val cacheRoot = File(testDir, "cache").apply { mkdirs() }
        val oldImportTmp = File(cacheRoot, "import-123.tmp").apply { writeText("old"); setLastModified(oldMillis) }
        val oldAttachTmp = File(cacheRoot, "attach-456.tmp").apply { writeText("old"); setLastModified(oldMillis) }
        val freshImportTmp = File(cacheRoot, "import-live.tmp").apply { writeText("live") }
        val oldScanCover = File(cacheRoot, "scan-covers/old.img").apply { parentFile!!.mkdirs(); writeText("old"); setLastModified(oldMillis) }
        val freshScanCover = File(cacheRoot, "scan-covers/fresh.img").apply { parentFile!!.mkdirs(); writeText("fresh") }
        val oldShareDir = File(cacheRoot, "shared-books/old-share").apply { mkdirs() }
        val oldShareFile = File(oldShareDir, "book.epub").apply { writeText("old") }
        oldShareDir.setLastModified(oldShareMillis)
        val freshShareDir = File(cacheRoot, "shared-books/fresh-share").apply { mkdirs() }
        val freshShareFile = File(freshShareDir, "book.epub").apply { writeText("fresh") }
        val oldCamera = File(cacheRoot, "reading-log-camera/cover-old.jpg").apply { parentFile!!.mkdirs(); writeText("old"); setLastModified(oldCameraMillis) }
        val freshCamera = File(cacheRoot, "reading-log-camera/cover-fresh.jpg").apply { parentFile!!.mkdirs(); writeText("fresh") }

        val repository = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val undoBookFile = File(testDir, "books/reading-list-undo.epub").apply { writeText("undo"); setLastModified(oldMillis) }
        val undoCoverFile = File(testDir, "covers/reading-list-undo.img").apply { writeText("undo"); setLastModified(oldMillis) }
        val queuedId = repository.saveReadingQueueEntry(
            id = null,
            title = "Queued",
            author = "Author",
            note = "",
            attachment = Book(
                id = "reading-list-undo",
                title = "Queued",
                format = BookFormat.EPUB,
                fileName = undoBookFile.name,
                coverFileName = undoCoverFile.name,
                addedAtMillis = oldMillis,
            ),
        )
        repository.deleteReadingQueueEntry(queuedId)

        repository.cleanOrphanCaches()

        assertTrue(liveFile.exists())
        assertTrue(liveCover.exists())
        assertTrue(liveSourceIndex.exists())
        assertFalse("Aged orphan book should be reclaimed", orphanBook.exists())
        assertFalse("Aged orphan cover should be reclaimed", orphanCover.exists())
        assertFalse("Orphan EPUB source index should be pruned", orphanSourceIndex.exists())
        assertTrue("Fresh unreferenced draft book must be protected", freshDraftBook.exists())
        assertTrue("Fresh unreferenced draft cover must be protected", freshDraftCover.exists())
        assertTrue("Recently deleted queue attachment must stay intact during Undo", undoBookFile.exists())
        assertTrue("Recently deleted queue cover must stay intact during Undo", undoCoverFile.exists())
        assertFalse("Abandoned import temp file should be deleted", oldImportTmp.exists())
        assertFalse("Abandoned attach temp file should be deleted", oldAttachTmp.exists())
        assertTrue("Fresh import temp file must be protected", freshImportTmp.exists())
        assertFalse("Abandoned scan cover should be deleted", oldScanCover.exists())
        assertTrue("Fresh scan cover must be protected", freshScanCover.exists())
        assertFalse("Expired share snapshot should be deleted", oldShareFile.exists())
        assertTrue("Recent share snapshot must be protected", freshShareFile.exists())
        assertFalse("Expired camera temp file should be deleted", oldCamera.exists())
        assertTrue("Fresh camera temp file must be protected", freshCamera.exists())
    }

    @Test
    fun testReaderCachesLiveInCacheDirAndCleanOrphanCachesSweepsLegacyFilesDirCaches() = runTest {
        val separateFiles = File(testDir, "separate-files").apply { mkdirs() }
        val separateCache = File(testDir, "separate-cache").apply { mkdirs() }
        try {
            val ctx = org.mockito.Mockito.mock(android.content.Context::class.java).apply {
                org.mockito.Mockito.`when`(filesDir).thenReturn(separateFiles)
                org.mockito.Mockito.`when`(cacheDir).thenReturn(separateCache)
            }
            val liveBook = createSampleBook("live", "Live").copy(coverFileName = "live.img")
            StoreFixture.seed(separateFiles, listOf(liveBook))
            val liveFile = File(separateFiles, "books/live.epub").apply { parentFile!!.mkdirs(); writeText("book") }
            val liveCover = File(separateFiles, "covers/live.img").apply { parentFile!!.mkdirs(); writeText("cover") }

            val legacyDirs = listOf(
                "images/live/img.png",
                "reader-content/live/content.frb",
                "pagination/live/layout.frb",
                "reader-source-index/live/index.frb",
                "reader-cache-usage/live",
                "reader-cache-trash/tx/content-0",
            ).map { File(separateFiles, it).apply { parentFile!!.mkdirs(); writeText("legacy") } }

            val cacheSourceIndex = File(separateCache, "reader-source-index/live/index.frb").apply {
                parentFile!!.mkdirs()
                writeText("current")
            }

            val repository = BookRepository(ctx)
            assertEquals(separateCache, repository.readerCacheRoot)
            assertEquals(File(separateCache, "pagination"), repository.paginationCacheDir)

            repository.cleanOrphanCaches()

            legacyDirs.forEach { file ->
                assertFalse("Legacy cache ${file.path} should be reclaimed from filesDir", file.exists())
            }
            assertTrue(liveFile.exists())
            assertTrue(liveCover.exists())
            assertTrue(cacheSourceIndex.exists())
        } finally {
            DatabaseManager.closeAndDeleteForFilesRoot(separateFiles)
            separateFiles.deleteRecursively()
            separateCache.deleteRecursively()
        }
    }

    @Test
    fun testThreadSafeConcurrentUpdatesAndReads() = runTest {
        val initialBook = createSampleBook("concurrent-book", "Concurrent Book")
        StoreFixture.seed(testDir, listOf(initialBook))

        val repository = BookRepository(filesRootOverride = testWorkspace("test_files"))
        val iterations = 30

        withContext(Dispatchers.IO) {
            val jobs = (1..iterations).map {
                async {
                    repository.addReadingSeconds("concurrent-book", 1L)
                    repository.readIndex()
                }
            }
            jobs.awaitAll()
        }

        val finalBook = repository.bookById("concurrent-book")
        assertNotNull(finalBook)
        assertEquals(iterations.toLong(), finalBook?.readingSeconds)

        assertEquals(
            iterations.toLong(),
            StoreFixture.bookEntityOnDisk(testDir, "concurrent-book")?.readingSeconds,
        )
    }
}
