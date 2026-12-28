package com.example.frogreader.data.importing

import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.ImportMode
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.StoreFixture
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.testfixtures.testWorkspace
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.example.frogreader.testfixtures.EngineTestRunner

/** The list of a folder is read without copying the books, and must still say the same as adding them would. */
@RunWith(EngineTestRunner::class)
class PickedFileTest {
    private val root = testWorkspace("picked_file")
    private var copies = 0
    private var inPlace = true

    private inner class Repository : BookRepository(filesRootOverride = root) {
        override fun openStream(uri: Uri): InputStream = File(uri.path!!).inputStream()
        override fun displayNameFor(uri: Uri): String = File(uri.path!!).name
        override fun openDescriptor(uri: Uri): ParcelFileDescriptor? =
            if (inPlace) ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY) else null

        override suspend fun stageImport(uri: Uri): StagedImport {
            copies++
            return super.stageImport(uri)
        }
    }

    private val repository by lazy { Repository() }

    @Before fun setUp() = clear()

    @After fun tearDown() = clear()

    private fun clear() {
        StoreFixture.clear(root)
        root.listFiles()?.forEach { it.deleteRecursively() }
        root.mkdirs()
    }

    private fun file(name: String, write: (File) -> Unit) = File(root, name).also(write)

    private fun fb2(title: String = "Солярис") = """<?xml version="1.0" encoding="utf-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
        <description><title-info><author><first-name>Станислав</first-name><last-name>Лем</last-name></author>
        <book-title>$title</book-title><coverpage><image l:href="#c.jpg"/></coverpage></title-info></description>
        <body><section><p>Text.</p></section></body>
        <binary id="c.jpg" content-type="image/jpeg">/9j/4AAQSkZJRg==</binary></FictionBook>"""

    private fun zip(file: File, vararg entries: Pair<String, String>) = ZipOutputStream(file.outputStream()).use { out ->
        entries.forEach { (name, text) ->
            out.putNextEntry(ZipEntry(name))
            out.write(text.toByteArray())
            out.closeEntry()
        }
    }

    private fun epub(file: File, title: String = "Dune") = zip(
        file,
        "mimetype" to "application/epub+zip",
        "META-INF/container.xml" to """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="OPS/a.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
        "OPS/a.opf" to """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>$title</dc:title><dc:creator>Frank Herbert</dc:creator></metadata><manifest><item id="c" href="c.jpg" media-type="image/jpeg" properties="cover-image"/><item id="t" href="t.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="t"/></spine></package>""",
        "OPS/c.jpg" to "picture",
        "OPS/t.xhtml" to "<html xmlns=\"http://www.w3.org/1999/xhtml\"><body><p>One</p></body></html>",
    )

    private suspend fun sameAsAdding(file: File, format: BookFormat) {
        copies = 0
        val seen = repository.inspectFile(Uri.fromFile(file))
        assertEquals("${file.name} was copied to be listed", 0, copies)
        val staged = repository.stageImport(Uri.fromFile(file))
        try {
            assertEquals(format, seen.format)
            assertEquals(staged.format, seen.format)
            assertEquals(staged.title, seen.title)
            assertEquals(staged.author, seen.author)
            assertArrayEquals(staged.coverBytes, seen.coverBytes)
        } finally {
            repository.discardImport(staged)
        }
    }

    @Test fun `every format is listed in place and says what adding it says`() = runTest {
        sameAsAdding(file("dune.epub") { epub(it) }, BookFormat.EPUB)
        sameAsAdding(file("solaris.fb2") { it.writeText(fb2()) }, BookFormat.FB2)
        sameAsAdding(file("solaris2.fb2.zip") { zip(it, "a.fb2" to fb2()) }, BookFormat.FB2)
        sameAsAdding(file("My notes.txt") { it.writeText("Just text") }, BookFormat.TXT)
        sameAsAdding(file("note.md") { it.writeText("# Заметка\n\nТекст") }, BookFormat.MD)
        sameAsAdding(file("vault.mdzip") { zip(it, "a.md" to "# A") }, BookFormat.MD)
        sameAsAdding(file("paper.pdf") { it.writeText("%PDF-1.7\n%x\n") }, BookFormat.PDF)
    }

    @Test fun `real books are listed the same way`() = runTest {
        val books = listOf(File(".testbooks"), File("../.testbooks")).firstOrNull(File::isDirectory)?.listFiles().orEmpty()
        for (book in books) {
            val format = when (book.extension.lowercase()) {
                "epub" -> BookFormat.EPUB
                "fb2" -> BookFormat.FB2
                "mobi", "azw3" -> BookFormat.MOBI
                else -> continue
            }
            sameAsAdding(book, format)
        }
    }

    @Test fun `a zipped FB2 without a title loses its whole extension`() = runTest {
        val file = file("Book.fb2.zip") { zip(it, "a.fb2" to fb2(title = "")) }
        assertEquals("Book", repository.inspectFile(Uri.fromFile(file)).title)
    }

    @Test fun `a book already in the library is recognised without a copy`() = runTest {
        val file = file("dune.epub") { epub(it) }
        repository.commitImport(repository.stageImport(Uri.fromFile(file)), ImportMode.New)
        copies = 0
        assertEquals(DuplicateMatch.SAME_FILE, repository.inspectFile(Uri.fromFile(file)).duplicateOf?.match)
        val other = file("other.epub") { epub(it); it.appendText("") ; zip(it, *longer()) }
        assertEquals(DuplicateMatch.SAME_BOOK, repository.inspectFile(Uri.fromFile(other)).duplicateOf?.match)
        assertNull(repository.inspectFile(Uri.fromFile(file("new.epub") { epub(it, "Emma") })).duplicateOf)
        assertEquals(0, copies)
    }

    private fun longer(): Array<Pair<String, String>> {
        val source = file("source.epub") { epub(it) }
        return java.util.zip.ZipFile(source).use { zip ->
            zip.entries().toList().map { it.name to zip.getInputStream(it).reader().readText() } + ("OPS/more.xhtml" to "more")
        }.toTypedArray()
    }

    @Test fun `a plain FB2 is still told apart from its edition`() = runTest {
        val file = file("solaris.fb2") { it.writeText(fb2()) }
        repository.commitImport(repository.stageImport(Uri.fromFile(file)), ImportMode.New)
        assertEquals(DuplicateMatch.SAME_FILE, repository.inspectFile(Uri.fromFile(file)).duplicateOf?.match)
    }

    @Test fun `a provider with nothing but a stream still works`() = runTest {
        inPlace = false
        val seen = repository.inspectFile(Uri.fromFile(file("dune.epub") { epub(it) }))
        assertEquals("Dune", seen.title)
        assertEquals(1, copies)
        assertTrue(File(root, "staging").listFiles().orEmpty().isEmpty())
    }
}
