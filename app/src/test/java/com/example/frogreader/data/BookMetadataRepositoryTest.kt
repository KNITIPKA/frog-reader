package com.example.frogreader.data

import android.content.Context
import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import com.example.frogreader.data.model.*
import com.example.frogreader.data.metadata.CoverEdit
import com.example.frogreader.data.parser.BookParsers
import com.example.frogreader.ui.library.searchBooks
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.*
import java.io.File

class BookMetadataRepositoryTest {
    @get:Rule val temp = TemporaryFolder()
    private fun context(): Context = mock(Context::class.java).also {
        `when`(it.filesDir).thenReturn(temp.root)
        `when`(it.cacheDir).thenReturn(File(temp.root, "cache").apply { mkdirs() })
    }
    private fun source(): File = File(temp.root, "books/original.fb2").apply {
        parentFile!!.mkdirs()
        writeText("""<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><book-title>Original</book-title><annotation><p>old-search-word</p></annotation><lang>en</lang></title-info></description><body><section><p>Unchanged text</p></section></body></FictionBook>""")
    }
    private fun book(file: File) = Book(
        "book", "Original", format = BookFormat.FB2, fileName = file.name, addedAtMillis = 42L,
        description = "old-search-word", language = "en", contentHash = ContentHash.of(file), sizeBytes = file.length(),
        progress = ReadingProgress(chapterIndex = 0, elementIndex = 0, fraction = .5f),
        quotes = listOf(Quote("quote", "Unchanged text", 0, 1, note = "Private note")),
        bookmarks = listOf(Bookmark("mark", 0, 0, "Unchanged text", 1)), rating = 4, review = "Private review",
    )

    @Test fun `file library search and cache update together while personal records stay byte identical`() = runTest {
        val ctx = context()
        val repository = BookRepository(ctx)
        val file = source()
        repository.addBookForRestore(book(file))
        val before = repository.books.value.single()
        val content = repository.loadContent(before)
        val quoteStampBefore = StoreFixture.quotesOnDisk(temp.root, before.id).single().updatedAtMillis
        val progressStampBefore = StoreFixture.progressEntityOnDisk(temp.root, before.id)?.updatedAtMillis
        val draft = repository.editableMetadata(before.id).second.copy(title = "Edited title", description = "new-search-word", language = "uk")
        val saved = repository.saveBookMetadata(before.id, before.fileName, draft)
        assertNotEquals(before.fileName, saved.fileName)
        assertNotEquals(before.contentHash, saved.contentHash)
        val stored = repository.bookFileFor(saved)!!
        assertEquals(ContentHash.of(stored), saved.contentHash)
        assertEquals(stored.length(), saved.sizeBytes)
        assertEquals("new-search-word", BookParsers.parseMetadata(stored, BookFormat.FB2).description)
        val destination = mock(Uri::class.java)
        val resolver = mock(ContentResolver::class.java)
        val exported = ByteArrayOutputStream()
        `when`(ctx.contentResolver).thenReturn(resolver)
        `when`(resolver.openOutputStream(destination, "wt")).thenReturn(exported)
        repository.exportBook(saved.id, destination)
        assertArrayEquals(stored.readBytes(), exported.toByteArray())
        assertEquals(listOf(saved), searchBooks(repository.books.value, "new-search-word"))
        assertTrue(searchBooks(repository.books.value, "old-search-word").isEmpty())
        assertEquals(saved, BookRepository(ctx).books.value.single())
        assertEquals(quoteStampBefore, StoreFixture.quotesOnDisk(temp.root, before.id).single().updatedAtMillis)
        assertEquals(progressStampBefore, StoreFixture.progressEntityOnDisk(temp.root, before.id)?.updatedAtMillis)
        assertEquals(before.quotes, saved.quotes)
        assertEquals(before.bookmarks, saved.bookmarks)
        assertEquals(before.progress, saved.progress)
        val reopened = repository.loadContent(saved)
        assertNotSame(content, reopened)
        assertEquals("uk", reopened.language)
        assertFalse("Superseded original book file must be removed after SQLite commit", file.exists())
        assertEquals(listOf(saved.fileName), File(temp.root, "books").list()!!.toList())
    }

    @Test fun `editing metadata removes superseded cover and derived caches`() = runTest {
        val repository = BookRepository(context())
        val file = source()
        val oldCover = File(temp.root, "covers/book.img").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        val oldImage = File(repository.readerCacheRoot, "images/book/original/illustration.png").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(4, 5, 6))
        }
        val oldContent = File(repository.readerCacheRoot, "reader-content/book/content.frb").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(7, 8, 9))
        }
        val oldSourceIndex = File(repository.readerCacheRoot, "reader-source-index/book/index.frb").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(10, 11, 12))
        }
        val oldPagination = File(repository.readerCacheRoot, "pagination/book/layout.frb").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(13, 14, 15))
        }
        repository.addBookForRestore(book(file).copy(coverFileName = oldCover.name))
        val (before, draft) = repository.editableMetadata("book")

        val saved = repository.saveBookMetadata("book", before.fileName, draft.copy(title = "Updated"), CoverEdit.Remove)

        assertFalse(file.exists())
        assertFalse(oldCover.exists())
        assertFalse(oldImage.exists())
        assertFalse(oldContent.exists())
        assertFalse(oldSourceIndex.exists())
        assertFalse(oldPagination.exists())
        assertEquals(listOf(saved.fileName), File(temp.root, "books").list()!!.toList())
        assertTrue(File(temp.root, "covers").list().orEmpty().isEmpty())
    }

    @Test fun `editing metadata and sharing preserve compressed fb2 zip storage`() = runTest {
        val ctx = context()
        val repository = BookRepository(ctx)
        val xml = """<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><book-title>Zipped Original</book-title><lang>ru</lang></title-info></description><body><section><p>${"Repeated paragraph text. ".repeat(200)}</p></section></body></FictionBook>"""
        val zippedSource = File(temp.root, "books/zipped.fb2.zip").apply {
            parentFile!!.mkdirs()
            java.util.zip.ZipOutputStream(outputStream()).use { zip ->
                zip.putNextEntry(java.util.zip.ZipEntry("inner.fb2"))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
        }
        repository.addBookForRestore(book(zippedSource).copy(id = "zip-book", title = "Zipped Original"))

        val (before, draft) = repository.editableMetadata("zip-book")
        val saved = repository.saveBookMetadata("zip-book", before.fileName, draft.copy(title = "Zipped Edited"))
        val stored = repository.bookFileFor(saved)!!

        assertTrue(saved.fileName!!.endsWith(".fb2.zip"))
        assertTrue(BookParsers.isZippedFb2(stored))
        assertTrue("Edited .fb2.zip must stay compressed", stored.length() < xml.toByteArray().size)
        assertFalse(zippedSource.exists())
        assertEquals("Zipped Edited", BookParsers.parseMetadata(stored, BookFormat.FB2).title)

        val opened = repository.openIndexedContent(saved)
        assertNotNull(opened)
        opened!!.use { session ->
            assertEquals(1, session.index.chapters.size)
        }

        val shared = BookSharing.prepare(repository, File(temp.root, "cache"), saved.id)
        assertEquals("Zipped Edited.fb2.zip", shared.file.name)
        assertEquals("application/zip", shared.mimeType)
    }

    @Test fun `failed index write leaves original file library and draft usable`() = runTest {
        val repository = BookRepository(context())
        val source = source()
        repository.addBookForRestore(book(source))
        val before = repository.books.value.single()
        val diskBefore = StoreFixture.booksOnDisk(temp.root)
        StoreFixture.blockWrites(temp.root)
        val result = try {
            runCatching {
                repository.saveBookMetadata(before.id, before.fileName, repository.editableMetadata(before.id).second.copy(title = "Must not appear"))
            }
        } finally {
            StoreFixture.unblockWrites(temp.root)
        }
        assertTrue(result.isFailure)
        assertEquals(before, repository.books.value.single())
        assertEquals(diskBefore, StoreFixture.booksOnDisk(temp.root))
        assertEquals(listOf("original.fb2"), File(temp.root, "books").list()!!.toList())
        assertEquals("Original", BookParsers.parseMetadata(source, BookFormat.FB2).title)
    }

    @Test fun `stale editor cannot overwrite a newer save and clearing description removes search hits`() = runTest {
        val repository = BookRepository(context())
        repository.addBookForRestore(book(source()))
        val (before, draft) = repository.editableMetadata("book")
        val saved = repository.saveBookMetadata("book", before.fileName, draft.copy(description = ""), CoverEdit.Remove)
        assertNull(saved.description)
        assertTrue(searchBooks(repository.books.value, "old-search-word").isEmpty())
        assertTrue(runCatching { repository.saveBookMetadata("book", before.fileName, draft.copy(title = "Stale")) }.isFailure)
        assertEquals(saved, repository.books.value.single())
    }
}
