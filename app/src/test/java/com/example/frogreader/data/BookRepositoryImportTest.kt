package com.example.frogreader.data

import com.example.frogreader.testfixtures.testWorkspace
import android.net.Uri
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.anchorText
import com.example.frogreader.data.parser.BookTooLargeException
import com.example.frogreader.data.parser.TextBookParser
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.ui.library.ScanFolderState
import com.example.frogreader.ui.library.ScanRow
import com.example.frogreader.ui.library.ScanRowState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Staging exists so the "you already have this book" question can be asked
 * before anything is written. These tests are mostly about that word BEFORE:
 * that a stage leaves the library untouched, that a discard leaves nothing
 * behind, and that a replace keeps everything the user made.
 */
class BookRepositoryImportTest {

    private val testDir = testWorkspace("test_files")
    private val booksDir = File(testDir, "books")
    private val coversDir = File(testDir, "covers")
    private val stagingDir = File(testDir, "staging")

    /** Feeds [stageImport] from a real file instead of a ContentResolver. */
    private class ImportRepository(private val pick: () -> File) : BookRepository(filesRootOverride = testWorkspace("test_files")) {
        override fun openStream(uri: Uri): InputStream = pick().inputStream()
        override fun displayNameFor(uri: Uri): String = pick().name
    }

    private var picked: File = File("unset")
    private fun repository() = ImportRepository { picked }
    private val anyUri: Uri = mock(Uri::class.java)

    @Before
    fun setUp() {
        testDir.mkdirs()
        StoreFixture.clear(testDir)
        listOf(booksDir, coversDir, stagingDir).forEach { it.deleteRecursively() }
    }

    @After
    fun tearDown() {
        StoreFixture.clear(testDir)
        listOf(booksDir, coversDir, stagingDir).forEach { it.deleteRecursively() }
    }

    private fun fb2(
        title: String = "War and Peace",
        author: String = "Leo Tolstoy",
        body: String = "Some text.",
        name: String = "book.fb2",
    ): File {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
            <description><title-info>
              <author><first-name>${author.substringBefore(' ')}</first-name><last-name>${author.substringAfter(' ')}</last-name></author>
              <book-title>$title</book-title>
            </title-info></description>
            <body><section><title><p>One</p></title><p>$body</p></section></body>
            </FictionBook>
        """.trimIndent()
        return File(testDir, name).apply { writeText(xml) }
    }

    @Test
    fun `text imports preserve names bytes and format after library reload`() = runTest {
        data class TextCase(val name: String, val body: String, val title: String, val format: BookFormat)
        for ((name, body, expectedTitle, format) in listOf(
            TextCase("My Notes.TXT", "Literal **text**", "My Notes", BookFormat.TXT),
            TextCase("notes.md", "# Книжка\n\nТекст", "Книжка", BookFormat.MD),
            TextCase("No heading.md", "Just text", "No heading", BookFormat.MD),
        )) {
            picked = File(testDir, name).apply { writeText(body) }
            val original = picked.readBytes()
            val repository = repository()
            val staged = repository.stageImport(anyUri)
            assertEquals(format, staged.format)
            assertEquals(expectedTitle, staged.title)
            val book = repository.commitImport(staged, ImportMode.New)
            val reloaded = repository().books.value.single { it.id == book.id }
            assertEquals(format, reloaded.format)
            assertEquals(expectedTitle, reloaded.title)
            assertTrue(repository.loadContent(book).chapters.isNotEmpty())
            assertTrue(original.contentEquals(repository.bookFileFor(reloaded)!!.readBytes()))
            assertEquals(book.contentHash, reloaded.contentHash)
        }
    }

    @Test
    fun `a text file of gigabytes is refused with its own error after reading only the limit`() = runTest {
        var served = 0L
        val endless = object : InputStream() {
            override fun read(): Int = 'a'.code.also { served++ }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = length.also {
                buffer.fill('a'.code.toByte(), offset, offset + length)
                served += length
            }
        }
        val repository = object : BookRepository(filesRootOverride = testWorkspace("test_files")) {
            override fun openStream(uri: Uri): InputStream = endless
            override fun displayNameFor(uri: Uri): String = "endless.txt"
        }
        val error = runCatching { repository.stageImport(anyUri) }.exceptionOrNull()
        assertTrue("$error", error is BookTooLargeException)
        assertEquals(TextBookParser.MAX_TXT_BYTES + 1, served)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `places saved in a text book by an older version move once and only once`() = runTest {
        val lines = (1..30).map { "“$it”他站在窗前，望着远处的山峦，心中涌起一阵惆怅。" }
        picked = File(testDir, "novel.txt").apply { writeText(lines.joinToString("\n")) }
        val repository = repository()
        val fresh = repository.commitImport(repository.stageImport(anyUri), ImportMode.New)
        assertFalse("a new book has nothing to move", fresh.needsTxtPositions)

        val at = picked.readText().indexOf(lines[11])
        val quote = Quote("q", lines[11], 0, 1, startItem = 0, startChar = at, endItem = 0, endChar = at + lines[11].length)
        val old = fresh.copy(additionalMetadata = emptyMap(), quotes = listOf(quote), progress = ReadingProgress(fraction = .5f, scrollOffset = 900))
        StoreFixture.clear(testDir)
        StoreFixture.seed(testDir, listOf(old))
        val reopened = repository()
        val moved = reopened.withCurrentPositions(reopened.books.value.single { it.id == old.id })
        assertEquals(11, moved.quotes.single().startItem)
        assertEquals(lines[11].length, moved.quotes.single().endChar)
        assertEquals(15f, moved.progress.elementIndex.toFloat(), 1f)
        val stored = repository().books.value.single { it.id == old.id }
        assertEquals(moved.quotes, stored.quotes)
        assertEquals(moved.progress, stored.progress)
        assertFalse(stored.needsTxtPositions)
    }

    // ------------------------------------------------------------- staging

    @Test
    fun `staging identifies the file without touching the library`() = runTest {
        picked = fb2()
        val repository = repository()

        val staged = repository.stageImport(anyUri)

        assertEquals("War and Peace", staged.title)
        assertEquals("Leo Tolstoy", staged.author)
        assertEquals(BookFormat.FB2, staged.format)
        assertTrue("the staged file is parked on disk", staged.file.exists())
        assertEquals(staged.file.length(), staged.sizeBytes)
        assertEquals(64, staged.contentHash.length)
        assertNull(staged.duplicateOf)

        assertTrue("nothing was added to the library", repository.books.value.isEmpty())
        assertTrue("no book rows exist in SQLite", StoreFixture.booksOnDisk(testDir).isEmpty())
    }

    @Test
    fun `discarding leaves nothing behind`() = runTest {
        picked = fb2()
        val repository = repository()

        val staged = repository.stageImport(anyUri)
        repository.discardImport(staged)

        assertFalse(staged.file.exists())
        assertTrue(repository.books.value.isEmpty())
    }

    @Test
    fun `committing stores the file, the hash and the size`() = runTest {
        picked = fb2()
        val repository = repository()

        val staged = repository.stageImport(anyUri)
        val hash = staged.contentHash
        val size = staged.sizeBytes
        val book = repository.commitImport(staged, ImportMode.New)

        assertEquals("War and Peace", book.title)
        assertEquals(hash, book.contentHash)
        assertEquals(size, book.sizeBytes)
        assertTrue(File(booksDir, book.fileName!!).exists())
        assertFalse("the staged copy is gone, not duplicated", staged.file.exists())
        assertEquals(listOf(book.id), repository.books.value.map { it.id })
    }

    @Test
    fun `simultaneous imports to the same named shelf create one shelf and persist all members`() = runTest {
        val repository = repository()
        picked = fb2(title = "First book")
        val first = repository.stageImport(anyUri)
        picked = fb2(title = "Second book", name = "second.fb2")
        val second = repository.stageImport(anyUri)

        val shelf = coroutineScope {
            val firstCommit = async {
                repository.commitImportToShelf(first, ImportMode.New, ImportShelfDestination.New(" Fantasy "))
            }
            val secondCommit = async {
                repository.commitImportToShelf(second, ImportMode.New, ImportShelfDestination.New("fantasy"))
            }
            firstCommit.await().also { assertEquals(it, secondCommit.await()) }
        }

        val reopened = repository()
        assertEquals(shelf.shelfId, reopened.shelves.value.single().id)
        assertEquals(2, reopened.shelves.value.single().bookIds.size)
        assertEquals(reopened.books.value.map { it.id }.toSet(), reopened.shelves.value.single().bookIds.toSet())
    }

    @Test
    fun `folder scan moves a selected identical file to the target shelf without importing another copy`() = runTest {
        picked = fb2()
        val repository = repository()
        val book = repository.commitImport(repository.stageImport(anyUri), ImportMode.New)
        val previous = repository.createShelf(listOf(book.id), "Previous")
        val scan = ScanFolderState(repository, this, testDir)
        try {
            scan.chooseShelf(ImportShelfDestination.New(" Fantasy "))
            scan.rows += ScanRow(
                id = "duplicate",
                uri = anyUri,
                name = picked.name,
                format = BookFormat.FB2,
                sizeBytes = picked.length(),
                lastModifiedMillis = 0L,
                title = book.title,
                state = ScanRowState.IN_LIBRARY,
                match = DuplicateMatch.SAME_FILE,
                selected = true,
            )
            val finished = CompletableDeferred<Pair<Int, Int>>()
            scan.addSelected { added, failed -> finished.complete(added to failed) }

            assertEquals(1 to 0, finished.await())
            assertEquals(listOf(book.id), repository.books.value.map { it.id })
            assertTrue(repository.shelves.value.single { it.id == previous.id }.bookIds.isEmpty())
            val target = repository.shelves.value.single { it.name == "Fantasy" }
            assertEquals(listOf(book.id), target.bookIds)
            assertEquals(ImportShelfDestination.Existing(target.id), scan.shelfDestination)
            assertFalse(scan.rows.single().selected)
            assertEquals(1, booksDir.listFiles()?.size)
            assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
        } finally {
            scan.dispose()
        }
    }

    @Test
    fun `import to a removed shelf fails without leaving a book or its file behind`() = runTest {
        picked = fb2()
        val repository = repository()
        val shelf = repository.createShelf(emptyList(), "Gone")
        repository.deleteShelf(shelf.id)
        val staged = repository.stageImport(anyUri)

        val failure = runCatching {
            repository.commitImportToShelf(staged, ImportMode.New, ImportShelfDestination.Existing(shelf.id))
        }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertTrue(repository.books.value.isEmpty())
        assertTrue(StoreFixture.booksOnDisk(testDir).isEmpty())
        assertTrue(booksDir.listFiles().orEmpty().isEmpty())
        assertTrue(repository.shelves.value.isEmpty())
    }

    // ---------------------------------------------------------- duplicates

    @Test
    fun `the same bytes are recognised as the same file`() = runTest {
        picked = fb2()
        val repository = repository()
        repository.commitImport(repository.stageImport(anyUri), ImportMode.New)

        picked = fb2(name = "copy.fb2")
        val second = repository.stageImport(anyUri)

        assertEquals(DuplicateMatch.SAME_FILE, second.duplicateOf?.match)
        assertEquals("War and Peace", second.duplicateOf?.book?.title)
    }

    @Test
    fun `a different file of the same book is recognised as the same book`() = runTest {
        picked = fb2(body = "First conversion.")
        val repository = repository()
        repository.commitImport(repository.stageImport(anyUri), ImportMode.New)

        picked = fb2(body = "A different typesetting entirely.", name = "other.fb2")
        val second = repository.stageImport(anyUri)

        assertEquals(DuplicateMatch.SAME_BOOK, second.duplicateOf?.match)
    }

    @Test
    fun `an unrelated book is not a duplicate`() = runTest {
        picked = fb2()
        val repository = repository()
        repository.commitImport(repository.stageImport(anyUri), ImportMode.New)

        picked = fb2(title = "Anna Karenina", name = "anna.fb2")
        assertNull(repository.stageImport(anyUri).duplicateOf)
    }

    @Test
    fun `a record written before hashes existed is backfilled and matched`() = runTest {
        // A library.json from an older build: a real file, no hash recorded.
        val source = fb2()
        booksDir.mkdirs()
        val stored = File(booksDir, "legacy.fb2").apply { writeBytes(source.readBytes()) }
        StoreFixture.seed(
            testDir,
            listOf(
                Book(
                    id = "legacy",
                    title = "War and Peace",
                    format = BookFormat.FB2,
                    fileName = stored.name,
                    addedAtMillis = 1,
                ),
            ),
        )

        picked = source
        val repository = repository()
        val staged = repository.stageImport(anyUri)

        assertEquals(DuplicateMatch.SAME_FILE, staged.duplicateOf?.match)
        assertEquals("legacy", staged.duplicateOf?.book?.id)
        assertEquals(
            "the backfilled hash was written back, so the next check is free",
            ContentHash.of(stored),
            repository.books.value.single().contentHash,
        )
    }

    @Test
    fun `books of a different size are never hashed`() = runTest {
        val other = fb2(title = "Anna Karenina", body = "A".repeat(500), name = "anna.fb2")
        booksDir.mkdirs()
        val stored = File(booksDir, "other.fb2").apply { writeBytes(other.readBytes()) }
        StoreFixture.seed(
            testDir,
            listOf(
                Book(
                    id = "other",
                    title = "Anna Karenina",
                    format = BookFormat.FB2,
                    fileName = stored.name,
                    addedAtMillis = 1,
                ),
            ),
        )

        picked = fb2()
        val repository = repository()
        repository.stageImport(anyUri)

        // Reading it would have produced a hash. Its absence is the proof that
        // the size gate held and the library's bytes were left alone.
        assertNull(repository.books.value.single { it.id == "other" }.contentHash)
    }

    @Test
    fun `a removed book is recognised by an ordinary import`() = runTest {
        picked = fb2(body = "Alpha said a few words here.")
        val repository = repository()
        val book = repository.commitImport(repository.stageImport(anyUri), ImportMode.New)
        repository.addQuote(book.id, Quote("q", "a few words", 0, 1, startItem = 1, startChar = 11, endItem = 1, endChar = 22))
        repository.resolveRemoval(repository.archive(setOf(book.id), emptySet()), undo = false)

        val same = repository.stageImport(anyUri)
        assertEquals(DuplicateMatch.SAME_FILE, same.duplicateOf?.match)
        assertTrue(same.duplicateOf!!.book.archived)
        repository.discardImport(same)

        picked = fb2(body = "A new preface.</p><p>Alpha said “a few words” here.", name = "other.fb2")
        val other = repository.stageImport(anyUri)
        assertEquals(DuplicateMatch.SAME_BOOK, other.duplicateOf?.match)
        assertEquals(PassagesFound(1, 0), repository.passagesIn(other, other.duplicateOf!!.book))
        val back = repository.commitImport(other, ImportMode.Replace(book.id))
        assertFalse(back.archived)
        val quote = back.quotes.single()
        val text = repository.loadContent(back).chapters.flatMap { it.elements }[quote.startItem].anchorText()!!
        assertEquals("a few words", text.substring(quote.startChar, quote.endChar))
    }

    @Test
    fun `a book from an early version keeps its fingerprint when removed`() = runTest {
        booksDir.mkdirs()
        val file = File(booksDir, "old.fb2").apply { writeBytes(fb2().readBytes()) }
        StoreFixture.seed(testDir, listOf(Book("old", "War and Peace", format = BookFormat.FB2, fileName = file.name, addedAtMillis = 1)))
        val repository = repository()
        val hash = ContentHash.of(file)
        repository.archive(setOf("old"), emptySet())
        assertEquals(hash, repository.removedBook("old")?.contentHash)
    }

    // ------------------------------------------------------------- replace

    @Test
    fun `replacing keeps the id and everything the user made`() = runTest {
        val original = fb2(body = "The first conversion.")
        booksDir.mkdirs()
        val oldFile = File(booksDir, "keep.fb2").apply { writeBytes(original.readBytes()) }
        val existing = Book(
            id = "keep",
            title = "War and Peace",
            author = "Leo Tolstoy",
            format = BookFormat.FB2,
            fileName = oldFile.name,
            addedAtMillis = 1,
            progress = ReadingProgress(chapterIndex = 3, fraction = 0.42f),
            readingSeconds = 900,
            rating = 5,
            review = "Long, but worth it.",
            quotes = listOf(Quote(id = "q1", text = "All happy families", chapterIndex = 1, createdAtMillis = 2)),
        )
        StoreFixture.seed(testDir, listOf(existing))

        picked = fb2(body = "A better conversion.", name = "better.fb2")
        val repository = repository()
        val staged = repository.stageImport(anyUri)
        assertEquals(DuplicateMatch.SAME_BOOK, staged.duplicateOf?.match)

        val replaced = repository.commitImport(staged, ImportMode.Replace("keep"))

        assertEquals("keep", replaced.id)
        assertEquals("how far in survives a re-typeset file", 0.42f, replaced.progress.fraction, 0.0001f)
        assertEquals(
            "the chapter is recomputed against the new file, which has one",
            0,
            replaced.progress.chapterIndex,
        )
        assertEquals(900L, replaced.readingSeconds)
        assertEquals(5, replaced.rating)
        assertEquals("Long, but worth it.", replaced.review)
        assertEquals(listOf("q1"), replaced.quotes.map { it.id })
        assertEquals(staged.contentHash, replaced.contentHash)

        assertNotNull(replaced.fileName)
        assertFalse("the old file is gone", oldFile.exists())
        assertTrue("the new one is in its place", File(booksDir, replaced.fileName!!).exists())
        assertEquals(
            "exactly one book file, not two",
            1,
            booksDir.listFiles()?.size ?: 0,
        )
    }

    @Test
    fun `replacing a record that never had a file attaches one`() = runTest {
        StoreFixture.seed(
            testDir,
            listOf(
                Book(
                    id = "wishlist",
                    title = "War and Peace",
                    author = "Leo Tolstoy",
                    format = BookFormat.FB2,
                    fileName = null,
                    addedAtMillis = 1,
                ),
            ),
        )

        picked = fb2()
        val repository = repository()
        val replaced = repository.commitImport(
            repository.stageImport(anyUri),
            ImportMode.Replace("wishlist"),
        )

        assertEquals("wishlist", replaced.id)
        assertNotNull("the record now has a file", replaced.fileName)
        assertTrue(File(booksDir, replaced.fileName!!).exists())
    }

    @Test
    fun `cloning leaves the original alone`() = runTest {
        picked = fb2()
        val repository = repository()
        val first = repository.commitImport(repository.stageImport(anyUri), ImportMode.New)

        picked = fb2(name = "copy.fb2")
        val staged = repository.stageImport(anyUri)
        val clone = repository.commitImport(staged, ImportMode.Clone)

        assertEquals(2, repository.books.value.size)
        assertTrue("a clone is its own book", clone.id != first.id)
        assertEquals(0f, clone.progress.fraction, 0.0001f)
        assertEquals(2, booksDir.listFiles()?.size)
    }
}
