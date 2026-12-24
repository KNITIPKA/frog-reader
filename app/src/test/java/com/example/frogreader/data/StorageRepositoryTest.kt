package com.example.frogreader.data

import android.content.Context
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.data.model.Shelf
import com.example.frogreader.data.parser.BookParsers
import com.example.frogreader.data.parser.ReaderResourceLimits
import com.example.frogreader.data.parser.ResourceLimitException
import com.example.frogreader.data.parser.ResourceLimitKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.File
import java.nio.file.Files

class StorageRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var filesDir: File
    private lateinit var cacheDir: File
    private lateinit var outsideDir: File
    private lateinit var context: Context

    @Before
    fun setUp() {
        filesDir = tempFolder.newFolder("files")
        cacheDir = tempFolder.newFolder("cache")
        outsideDir = tempFolder.newFolder("outside")
        context = mock(Context::class.java).also {
            `when`(it.filesDir).thenReturn(filesDir)
            `when`(it.cacheDir).thenReturn(cacheDir)
        }
    }

    @After
    fun tearDown() {
        DatabaseManager.closeAndDeleteForFilesRoot(filesDir)
    }

    private fun sampleFb2Xml(title: String = "Compressible Novel", repeatCount: Int = 250): String {
        val body = "The quick brown fox jumps over the lazy dog. ".repeat(repeatCount)
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
            <description><title-info>
              <author><first-name>Jane</first-name><last-name>Doe</last-name></author>
              <book-title>$title</book-title>
              <lang>en</lang>
            </title-info></description>
            <body><section><title><p>Chapter 1</p></title><p>$body</p></section></body>
            </FictionBook>
        """.trimIndent()
    }

    private fun jpegLikeBytes(size: Int): ByteArray = ByteArray(size) { index ->
        when (index) {
            0 -> 0xFF.toByte()
            1 -> 0xD8.toByte()
            2 -> 0xFF.toByte()
            else -> ((index * 31) and 0xFF).toByte()
        }
    }

    private fun svgBytes(minSize: Int): ByteArray {
        val prefix = "<svg xmlns=\"http://www.w3.org/2000/svg\"><!-- "
        val suffix = " --></svg>"
        val padding = "a".repeat((minSize - prefix.length - suffix.length).coerceAtLeast(1))
        return (prefix + padding + suffix).toByteArray(Charsets.UTF_8)
    }

    private fun gifBytes(size: Int): ByteArray = ByteArray(size).apply {
        "GIF89a".toByteArray(Charsets.ISO_8859_1).copyInto(this)
    }

    @Test
    fun `plain fb2 import auto-compresses deterministically and enforces size limit`() {
        val targetDir = tempFolder.newFolder("imported-books")
        val xml = sampleFb2Xml("Auto Zipped", repeatCount = 300)
        val xmlBytes = xml.toByteArray(Charsets.UTF_8)

        val firstSource = File(outsideDir, "first-name.fb2").apply { writeBytes(xmlBytes) }
        val (firstFormat, firstStored) = BookParsers.detectAndStore(firstSource, targetDir, "book-1")
        assertEquals(BookFormat.FB2, firstFormat)
        assertEquals("book-1.fb2.zip", firstStored.name)
        assertTrue(BookParsers.isZippedFb2(firstStored))
        assertFalse("Source temp file should be deleted after compression", firstSource.exists())
        assertTrue("Compressed FB2 must be much smaller than raw XML", firstStored.length() < xmlBytes.size / 3)
        assertEquals("Auto Zipped", BookParsers.parseMetadata(firstStored, BookFormat.FB2).title)
        assertArrayEquals(xmlBytes, BookParsers.openFb2InputStream(firstStored).use { it.readBytes() })

        val secondSource = File(outsideDir, "renamed-copy.fb2").apply { writeBytes(xmlBytes) }
        val (_, secondStored) = BookParsers.detectAndStore(secondSource, targetDir, "book-2")
        assertEquals(
            "Compressing identical FB2 bytes must produce identical hashes for duplicate detection",
            ContentHash.of(firstStored),
            ContentHash.of(secondStored),
        )

        val oversized = File(outsideDir, "too-big.fb2").apply { writeBytes(xmlBytes) }
        val error = assertThrows(ResourceLimitException::class.java) {
            BookParsers.detectAndStore(
                oversized,
                targetDir,
                "too-big",
                ReaderResourceLimits.DEFAULT.copy(maxFb2Bytes = 512L),
            )
        }
        assertEquals(ResourceLimitKind.ENTRY_SIZE, error.kind)
        assertTrue("Rejected source file must stay intact", oversized.exists())
        assertFalse(File(targetDir, "too-big.fb2.zip").exists())
        assertTrue(targetDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun `measure reports accurate category sizes counts optimization candidates and ignores symlinks`() = runTest {
        val booksDir = File(filesDir, "books").apply { mkdirs() }
        val coversDir = File(filesDir, "covers").apply { mkdirs() }
        val fontsDir = File(filesDir, "fonts").apply { mkdirs() }

        val plainFb2 = File(booksDir, "legacy.fb2").apply { writeText(sampleFb2Xml("Legacy Plain")) }
        val zippedSource = File(outsideDir, "src.fb2").apply { writeText(sampleFb2Xml("Already Zipped")) }
        val zippedFb2 = File(booksDir, "modern.fb2.zip").also { BookParsers.compressPlainFb2ToZip(zippedSource, it) }

        val bigCover = File(coversDir, "legacy.img").apply {
            writeBytes(jpegLikeBytes(BookCoverOptimizer.SKIP_REENCODE_BELOW_BYTES + 4096))
        }
        val smallCover = File(coversDir, "modern.img").apply { writeBytes(jpegLikeBytes(1024)) }
        val svgCover = File(coversDir, "vector.img").apply {
            writeBytes(svgBytes(BookCoverOptimizer.SKIP_REENCODE_BELOW_BYTES + 2048))
        }
        val gifCover = File(coversDir, "anim.img").apply {
            writeBytes(gifBytes(BookCoverOptimizer.SKIP_REENCODE_BELOW_BYTES + 2048))
        }
        val fontFile = File(fontsDir, "custom.ttf").apply { writeBytes(ByteArray(12_345) { 7 }) }

        val books = listOf(
            Book(
                id = "legacy",
                title = "Legacy Plain",
                format = BookFormat.FB2,
                fileName = plainFb2.name,
                coverFileName = bigCover.name,
                addedAtMillis = 1L,
            ),
            Book(
                id = "modern",
                title = "Already Zipped",
                format = BookFormat.FB2,
                fileName = zippedFb2.name,
                coverFileName = smallCover.name,
                addedAtMillis = 2L,
            ),
            Book(
                id = "svg-book",
                title = "Vector Book",
                format = BookFormat.EPUB,
                fileName = null,
                coverFileName = svgCover.name,
                addedAtMillis = 3L,
            ),
            Book(
                id = "gif-book",
                title = "Gif Book",
                format = BookFormat.EPUB,
                fileName = null,
                coverFileName = gifCover.name,
                addedAtMillis = 4L,
            ),
        )
        StoreFixture.seed(filesDir, books)

        val cacheFiles = listOf(
            File(cacheDir, "images/legacy/img.png") to 1100,
            File(cacheDir, "reader-content/legacy/content.frb") to 2200,
            File(cacheDir, "pagination/legacy/layout.frb") to 3300,
            File(cacheDir, "reader-source-index/legacy/index.frb") to 4400,
            File(cacheDir, "reader-cache-usage/legacy") to 0,
            File(cacheDir, "reader-cache-trash/tx1/content-0") to 500,
            File(cacheDir, "svg_raster_cache/a.png") to 600,
            File(cacheDir, "pdf-outlines/a.json") to 700,
            File(cacheDir, "scan-covers/a.img") to 800,
            File(cacheDir, "shared-books/tx/book.epub") to 900,
            File(cacheDir, "reading-log-camera/cover-1.jpg") to 1000,
            File(filesDir, "staging/pending.tmp") to 1200,
        ).onEach { (file, size) ->
            file.parentFile!!.mkdirs()
            file.writeBytes(ByteArray(size) { 1 })
        }

        // Symlink inside cache pointing to a huge outside file must never be followed or counted.
        val outsideHuge = File(outsideDir, "huge.bin").apply { writeBytes(ByteArray(500_000) { 9 }) }
        Files.createSymbolicLink(File(cacheDir, "images/escape-link").toPath(), outsideHuge.toPath())

        val bookRepo = BookRepository(context).apply { coverOptimizerForTests = { it.copyOf(it.size / 4) } }
        val storageRepo = StorageRepository(context, bookRepo)
        val snapshot = storageRepo.measure()

        val expectedBooksBytes = plainFb2.length() + zippedFb2.length()
        val expectedCoversBytes = bigCover.length() + smallCover.length() + svgCover.length() + gifCover.length()
        val expectedCacheBytes = cacheFiles.sumOf { it.second.toLong() }

        assertEquals(expectedBooksBytes, snapshot.breakdown.booksBytes)
        assertEquals(2, snapshot.breakdown.booksCount)
        assertEquals(expectedCoversBytes, snapshot.breakdown.coversBytes)
        assertEquals(4, snapshot.breakdown.coversCount)
        assertEquals(fontFile.length(), snapshot.breakdown.fontsBytes)
        assertEquals(1, snapshot.breakdown.fontsCount)
        assertEquals(expectedCacheBytes, snapshot.breakdown.readerCacheBytes)
        assertTrue("Database size should be positive", snapshot.breakdown.databaseBytes > 0L)
        assertEquals(
            snapshot.breakdown.booksBytes + snapshot.breakdown.coversBytes +
                snapshot.breakdown.fontsBytes + snapshot.breakdown.readerCacheBytes +
                snapshot.breakdown.databaseBytes,
            snapshot.breakdown.totalBytes,
        )

        assertEquals(1, snapshot.optimization.plainFb2Count)
        assertEquals(plainFb2.length(), snapshot.optimization.plainFb2Bytes)
        assertEquals(1, snapshot.optimization.oversizedCoverCount)
        assertEquals(bigCover.length(), snapshot.optimization.oversizedCoverBytes)
        assertEquals(2, snapshot.optimization.totalItems)
        assertTrue(snapshot.optimization.hasWork)
    }

    @Test
    fun `clearReaderCache frees unpinned caches while preserving user data pinned reader and symlink targets`() = runTest {
        val booksDir = File(filesDir, "books").apply { mkdirs() }
        val coversDir = File(filesDir, "covers").apply { mkdirs() }
        val fontsDir = File(filesDir, "fonts").apply { mkdirs() }

        val bookFile = File(booksDir, "b1.epub").apply { writeText("book-bytes") }
        val coverFile = File(coversDir, "b1.img").apply { writeText("cover-bytes") }
        val fontFile = File(fontsDir, "f1.ttf").apply { writeText("font-bytes") }

        val unpinnedBook = Book("b1", "Unpinned", format = BookFormat.EPUB, fileName = bookFile.name, coverFileName = coverFile.name, addedAtMillis = 1L)
        val pinnedBook = Book("b2", "Pinned", format = BookFormat.EPUB, fileName = null, addedAtMillis = 2L)
        StoreFixture.seed(filesDir, listOf(unpinnedBook, pinnedBook))

        val unpinnedCaches = listOf(
            File(cacheDir, "images/b1/pic.png"),
            File(cacheDir, "reader-content/b1/content.frb"),
            File(cacheDir, "pagination/b1/layout.frb"),
            File(cacheDir, "reader-source-index/b1/index.frb"),
            File(cacheDir, "svg_raster_cache/raster.png"),
            File(cacheDir, "pdf-outlines/outline.json"),
            File(cacheDir, "scan-covers/scan.img"),
            File(cacheDir, "shared-books/tx/share.epub"),
            File(cacheDir, "reading-log-camera/cover-1.jpg"),
            File(filesDir, "images/legacy-old/pic.png"),
        ).onEach {
            it.parentFile!!.mkdirs()
            it.writeBytes(ByteArray(4096) { 3 })
        }

        val pinnedCaches = listOf(
            File(cacheDir, "images/b2/pic.png"),
            File(cacheDir, "reader-content/b2/content.frb"),
            File(cacheDir, "pagination/b2/layout.frb"),
            File(cacheDir, "reader-source-index/b2/index.frb"),
        ).onEach {
            it.parentFile!!.mkdirs()
            it.writeBytes(ByteArray(2048) { 5 })
        }

        val outsideSentinel = File(outsideDir, "do-not-delete.txt").apply { writeText("safe") }
        Files.createSymbolicLink(
            File(cacheDir, "svg_raster_cache/outside-link").toPath(),
            outsideSentinel.toPath(),
        )

        val bookRepo = BookRepository(context)
        val storageRepo = StorageRepository(context, bookRepo)
        val pin = bookRepo.retainReaderResources("b2")
        try {
            val result = storageRepo.clearReaderCache()

            assertEquals(unpinnedCaches.size * 4096L, result.freedBytes)
            assertEquals(pinnedCaches.size * 2048L, result.snapshot.breakdown.readerCacheBytes)

            unpinnedCaches.forEach { file ->
                assertFalse("Unpinned cache ${file.path} should be deleted", file.exists())
            }
            pinnedCaches.forEach { file ->
                assertTrue("Pinned active reader cache ${file.path} must survive", file.exists())
            }
            assertTrue("Original book file must survive", bookFile.exists())
            assertTrue("Cover file must survive", coverFile.exists())
            assertTrue("Custom font must survive", fontFile.exists())
            assertTrue("SQLite database must survive", StoreFixture.databaseFile(filesDir).exists())
            assertTrue("Symlink target outside cache must survive", outsideSentinel.exists())
        } finally {
            pin.close()
        }
    }

    @Test
    fun `optimizeExistingLibrary compresses legacy plain fb2 and shrinks covers while preserving user data`() = runTest {
        val booksDir = File(filesDir, "books").apply { mkdirs() }
        val coversDir = File(filesDir, "covers").apply { mkdirs() }

        val legacyXml = sampleFb2Xml("War and Peace", repeatCount = 400)
        val legacyFile = File(booksDir, "legacy-book.fb2").apply { writeText(legacyXml) }
        val corruptFile = File(booksDir, "corrupt-book.fb2").apply { writeText("<<< not valid xml >>>") }
        val bigCoverFile = File(coversDir, "legacy-book.img").apply {
            writeBytes(jpegLikeBytes(BookCoverOptimizer.SKIP_REENCODE_BELOW_BYTES + 20_000))
        }
        val smallCoverFile = File(coversDir, "small.img").apply { writeBytes(jpegLikeBytes(2048)) }

        val quote = Quote(
            id = "q-1",
            text = "All happy families are alike",
            chapterIndex = 0,
            createdAtMillis = 100L,
            bookId = "legacy-book",
            updatedAtMillis = 100L,
            note = "Keep this note",
        )
        val bookmark = Bookmark(
            id = "bm-1",
            flatIndex = 1,
            chapterIndex = 0,
            preview = "Chapter 1",
            createdAtMillis = 200L,
            bookId = "legacy-book",
            updatedAtMillis = 200L,
        )
        val progress = ReadingProgress(chapterIndex = 0, elementIndex = 1, scrollOffset = 42, fraction = 0.65f)
        val logEntry = ReadingLogEntry(
            id = "log-1",
            title = "War and Peace",
            author = "Jane Doe",
            source = ReadingLogSource.FROGREADER,
            bookFormat = BookFormat.FB2,
            status = ReadingLogStatus.IN_PROGRESS,
            linkedBookId = "legacy-book",
            coverFileName = bigCoverFile.name,
            readingSeconds = 1200L,
            createdAtMillis = 10L,
        )
        val legacyBook = Book(
            id = "legacy-book",
            title = "War and Peace",
            author = "Jane Doe",
            format = BookFormat.FB2,
            fileName = legacyFile.name,
            coverFileName = bigCoverFile.name,
            addedAtMillis = 10L,
            startedAtMillis = 20L,
            status = ReadingStatus.READING,
            activeReadingLogId = logEntry.id,
            readingSeconds = 1200L,
            rating = 5,
            ratingHalfStars = 10,
            review = "Timeless classic",
            progress = progress,
            quotes = listOf(quote),
            bookmarks = listOf(bookmark),
            contentHash = ContentHash.of(legacyFile),
            sizeBytes = legacyFile.length(),
        )
        val corruptBook = Book(
            id = "corrupt-book",
            title = "Corrupt",
            format = BookFormat.FB2,
            fileName = corruptFile.name,
            coverFileName = smallCoverFile.name,
            addedAtMillis = 5L,
            contentHash = ContentHash.of(corruptFile),
            sizeBytes = corruptFile.length(),
        )
        val shelf = Shelf(id = "shelf-1", name = "Favorites", bookIds = listOf("legacy-book"), createdAtMillis = 1L)
        StoreFixture.seed(
            filesDir,
            books = listOf(legacyBook, corruptBook),
            shelves = listOf(shelf),
            readingLog = listOf(logEntry),
        )

        val derivedImage = File(cacheDir, "images/legacy-book/img.png").apply { parentFile!!.mkdirs(); writeText("img") }
        val derivedContent = File(cacheDir, "reader-content/legacy-book/content.frb").apply { parentFile!!.mkdirs(); writeText("frb") }
        val derivedPagination = File(cacheDir, "pagination/legacy-book/layout.frb").apply { parentFile!!.mkdirs(); writeText("pag") }

        val bookRepo = BookRepository(context).apply {
            coverOptimizerForTests = { input ->
                // Return a deterministic compact payload smaller than SKIP_REENCODE_BELOW_BYTES.
                ByteArray(minOf(4096, input.size / 4)) { 0x42 }
            }
        }
        val quoteStampBefore = StoreFixture.quotesOnDisk(filesDir, "legacy-book").single().updatedAtMillis
        val progressStampBefore = StoreFixture.progressEntityOnDisk(filesDir, "legacy-book")?.updatedAtMillis

        val storageRepo = StorageRepository(context, bookRepo)
        val progressEvents = mutableListOf<Pair<Int, Int>>()
        val result = storageRepo.optimizeExistingLibrary { done, total ->
            progressEvents += done to total
        }

        assertEquals("The damaged book is not part of the work", listOf(1 to 2, 2 to 2), progressEvents)
        assertEquals(1, result.fb2Compressed)
        assertEquals(1, result.coversOptimized)
        assertTrue("Optimization must report positive freed bytes", result.freedBytes > 0L)

        // Legacy plain FB2 was atomically migrated to .fb2.zip and old file removed.
        val updatedBook = bookRepo.bookById("legacy-book")
        assertNotNull(updatedBook)
        assertTrue(updatedBook!!.fileName!!.startsWith("legacy-book-opt-"))
        assertTrue(updatedBook.fileName.endsWith(".fb2.zip"))
        assertFalse("Old plain FB2 file must be deleted", legacyFile.exists())
        val newFile = bookRepo.bookFileFor(updatedBook)!!
        assertTrue(BookParsers.isZippedFb2(newFile))
        assertEquals(ContentHash.of(newFile), updatedBook.contentHash)
        assertEquals(newFile.length(), updatedBook.sizeBytes)
        assertEquals("War and Peace", BookParsers.parseMetadata(newFile, BookFormat.FB2).title)
        assertTrue(bookRepo.loadContent(updatedBook).chapters.isNotEmpty())

        // Derived caches for optimized book were purged.
        assertFalse(derivedImage.exists())
        assertFalse(derivedContent.exists())
        assertFalse(derivedPagination.exists())

        // Oversized cover shrunk in place cleanly with no temp files left behind.
        assertEquals(4096L, bigCoverFile.length())
        assertEquals(2048L, smallCoverFile.length())
        assertTrue(coversDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        assertEquals(0, result.snapshot.optimization.oversizedCoverCount)

        // Corrupt FB2 was skipped cleanly without losing its file or DB record.
        assertTrue(corruptFile.exists())
        assertEquals("corrupt-book.fb2", bookRepo.bookById("corrupt-book")?.fileName)
        assertEquals("Nothing is left to offer", 0, result.snapshot.optimization.totalItems)

        // All user data survived byte-identically across database reopen.
        val reopened = BookRepository(context)
        val persisted = reopened.bookById("legacy-book")!!
        assertEquals(updatedBook.fileName, persisted.fileName)
        assertEquals(progress, persisted.progress)
        assertEquals(listOf(quote), persisted.quotes)
        assertEquals(listOf(bookmark), persisted.bookmarks)
        assertEquals(1200L, persisted.readingSeconds)
        assertEquals(5, persisted.rating)
        assertEquals("Timeless classic", persisted.review)
        assertEquals(listOf("legacy-book"), reopened.shelves.value.single().bookIds)
        assertEquals("log-1", reopened.readingLog.value.single().id)
        assertEquals(quoteStampBefore, StoreFixture.quotesOnDisk(filesDir, "legacy-book").single().updatedAtMillis)
        assertEquals(progressStampBefore, StoreFixture.progressEntityOnDisk(filesDir, "legacy-book")?.updatedAtMillis)
    }

    @Test
    fun `corrupt database reports breakdown safely and skips optimization mutations`() = runTest {
        val booksDir = File(filesDir, "books").apply { mkdirs() }
        val plainFb2 = File(booksDir, "legacy.fb2").apply { writeText(sampleFb2Xml()) }
        val damaged = ">>> CORRUPTED SQLITE DB <<<"
        StoreFixture.corruptDatabase(filesDir, damaged)

        val bookRepo = BookRepository(context)
        val storageRepo = StorageRepository(context, bookRepo)

        val snapshot = storageRepo.measure()
        assertEquals(plainFb2.length(), snapshot.breakdown.booksBytes)
        assertEquals(1, snapshot.breakdown.booksCount)
        assertFalse(snapshot.optimization.hasWork)

        val optResult = storageRepo.optimizeExistingLibrary()
        assertEquals(0, optResult.fb2Compressed)
        assertEquals(0, optResult.coversOptimized)
        assertEquals(0L, optResult.freedBytes)
        assertTrue(plainFb2.exists())
        assertEquals(damaged, StoreFixture.databaseFile(filesDir).readText())
    }

    @Test
    fun `optimizeExistingLibrary skips pinned legacy plain fb2 while optimizing unpinned work`() = runTest {
        val booksDir = File(filesDir, "books").apply { mkdirs() }
        val coversDir = File(filesDir, "covers").apply { mkdirs() }

        val pinnedFile = File(booksDir, "pinned.fb2").apply { writeText(sampleFb2Xml("Pinned Book", repeatCount = 300)) }
        val unpinnedFile = File(booksDir, "unpinned.fb2").apply { writeText(sampleFb2Xml("Unpinned Book", repeatCount = 300)) }
        val bigCover = File(coversDir, "unpinned.img").apply {
            writeBytes(jpegLikeBytes(BookCoverOptimizer.SKIP_REENCODE_BELOW_BYTES + 16_384))
        }

        val pinnedBook = Book(
            id = "pinned-fb2",
            title = "Pinned Book",
            format = BookFormat.FB2,
            fileName = pinnedFile.name,
            addedAtMillis = 1L,
            contentHash = ContentHash.of(pinnedFile),
            sizeBytes = pinnedFile.length(),
        )
        val unpinnedBook = Book(
            id = "unpinned-fb2",
            title = "Unpinned Book",
            format = BookFormat.FB2,
            fileName = unpinnedFile.name,
            coverFileName = bigCover.name,
            addedAtMillis = 2L,
            contentHash = ContentHash.of(unpinnedFile),
            sizeBytes = unpinnedFile.length(),
        )
        StoreFixture.seed(filesDir, listOf(pinnedBook, unpinnedBook))

        val pinnedImage = File(cacheDir, "images/pinned-fb2/img.png").apply { parentFile!!.mkdirs(); writeText("keep") }
        val pinnedContent = File(cacheDir, "reader-content/pinned-fb2/content.frb").apply { parentFile!!.mkdirs(); writeText("keep") }

        val bookRepo = BookRepository(context).apply {
            coverOptimizerForTests = { input ->
                ByteArray(minOf(4096, input.size / 4)) { 0x42 }
            }
        }
        val storageRepo = StorageRepository(context, bookRepo)

        val pin = bookRepo.retainReaderResources("pinned-fb2")
        try {
            val result = storageRepo.optimizeExistingLibrary()

            assertEquals(1, result.fb2Compressed)
            assertEquals(1, result.coversOptimized)
            assertTrue(result.freedBytes > 0L)

            assertTrue("Pinned legacy FB2 must stay untouched while active", pinnedFile.exists())
            assertEquals(pinnedFile.name, bookRepo.bookById("pinned-fb2")?.fileName)
            assertTrue("Pinned reader image cache must survive", pinnedImage.exists())
            assertTrue("Pinned reader content cache must survive", pinnedContent.exists())
            assertTrue(booksDir.listFiles().orEmpty().none { it.name.startsWith("pinned-fb2-opt-") })

            assertFalse("Unpinned legacy FB2 should be compressed and deleted", unpinnedFile.exists())
            assertTrue(bookRepo.bookById("unpinned-fb2")?.fileName?.endsWith(".fb2.zip") == true)
            assertEquals(4096L, bigCover.length())
        } finally {
            pin.close()
        }

        val afterRelease = storageRepo.optimizeExistingLibrary()
        assertEquals(1, afterRelease.fb2Compressed)
        assertEquals(0, afterRelease.coversOptimized)
        assertFalse(pinnedFile.exists())
        assertTrue(bookRepo.bookById("pinned-fb2")?.fileName?.endsWith(".fb2.zip") == true)
    }

    @Test
    fun `only covers that become smaller are offered and each is tried once`() = runTest {
        val coversDir = File(filesDir, "covers").apply { mkdirs() }
        val compact = File(coversDir, "compact.img").apply { writeBytes(jpegLikeBytes(200_000)) }
        val heavy = File(coversDir, "heavy.img").apply { writeBytes(jpegLikeBytes(300_000)) }
        StoreFixture.seed(filesDir, listOf(compact, heavy).mapIndexed { index, cover ->
            Book(id = "b$index", title = "Book $index", format = BookFormat.EPUB, fileName = "b$index.epub",
                coverFileName = cover.name, addedAtMillis = index.toLong())
        })
        var tried = 0
        val bookRepo = BookRepository(context).apply {
            // The first cover loses 5 percent, which is not worth another lossy pass.
            coverOptimizerForTests = { tried++; if (it.size == 200_000) it.copyOf(190_000) else it.copyOf(40_000) }
        }

        val offered = StorageRepository(context, bookRepo).measure().optimization
        assertEquals(1, offered.oversizedCoverCount)
        assertEquals(300_000L, offered.oversizedCoverBytes)
        assertEquals(2, tried)

        val afterRestart = StorageRepository(context, bookRepo)
        assertEquals(offered, afterRestart.measure().optimization)
        assertEquals("The answer is remembered", 2, tried)

        val result = afterRestart.optimizeExistingLibrary()
        assertEquals(1, result.coversOptimized)
        assertEquals(260_000L, result.freedBytes)
        assertEquals(0, result.snapshot.optimization.totalItems)
        assertEquals(200_000L, compact.length())
        assertEquals(40_000L, heavy.length())
    }

    @Test
    fun `a damaged fb2 is not offered`() = runTest {
        val file = File(filesDir, "books").apply { mkdirs() }.resolve("broken.fb2").apply { writeText("<<< not valid xml >>>") }
        StoreFixture.seed(filesDir, listOf(Book(id = "broken", title = "Broken", format = BookFormat.FB2,
            fileName = file.name, addedAtMillis = 1L)))

        assertEquals(0, StorageRepository(context, BookRepository(context)).measure().optimization.totalItems)
    }
}
