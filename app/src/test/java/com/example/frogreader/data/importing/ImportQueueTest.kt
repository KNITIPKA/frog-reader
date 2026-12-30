package com.example.frogreader.data.importing

import android.net.Uri
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ImportMode
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.StoreFixture
import com.example.frogreader.testfixtures.testWorkspace
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.example.frogreader.testfixtures.EngineTestRunner

@RunWith(EngineTestRunner::class)
class ImportQueueTest {
    private val root = testWorkspace("import_queue")
    private val picked = File(root, "picked")
    private val staging = File(root, "staging")
    private var gate: Pair<String, CompletableDeferred<Unit>>? = null

    private inner class Repository : BookRepository(filesRootOverride = root) {
        override fun openStream(uri: Uri): InputStream = File(uri.path!!).inputStream()
        override fun displayNameFor(uri: Uri): String =
            File(uri.path!!).name.also { check(it != "Odd.fb2") { "nobody expected this" } }

        override suspend fun stageImport(uri: Uri): StagedImport {
            gate?.let { (name, open) -> if (uri.path!!.endsWith(name)) open.await() }
            return super.stageImport(uri)
        }
    }

    private lateinit var repository: BookRepository

    @Before
    fun setUp() {
        clear()
        picked.mkdirs()
        repository = Repository()
    }

    @After
    fun tearDown() = clear()

    private fun clear() {
        StoreFixture.clear(root)
        root.deleteRecursively()
        root.mkdirs()
    }

    private fun file(title: String, body: String = "Text.", name: String = "$title.fb2") = File(picked, name).apply {
        writeText("""<?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info>
            <author><first-name>Stanislaw</first-name><last-name>Lem</last-name></author><book-title>$title</book-title>
            </title-info></description><body><section><p>$body</p></section></body></FictionBook>""")
    }

    private fun item(file: File, onlyIfNew: Boolean = false) =
        ImportItem(ImportSource.File(Uri.fromFile(file)), file.name, onlyIfNew)

    private suspend fun inLibrary(title: String, body: String = "Text.") =
        repository.commitImport(repository.stageImport(Uri.fromFile(file(title, body))), ImportMode.New)

    private fun queueTest(test: suspend CoroutineScope.(ImportQueue) -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            withTimeout(30_000) { test(ImportQueue(repository, scope)) }
        } finally {
            scope.cancel()
        }
    }

    private fun titles() = repository.books.value.map { it.title }

    private fun assertNothingStaged() = assertEquals(emptyList<String>(), staging.list().orEmpty().toList())

    @Test
    fun `a pile of files is added in order with one report`() = queueTest { queue ->
        val names = (1..20).map { "Book %02d".format(it) }
        queue.add(names.map { item(file(it)) })
        assertEquals(20, queue.state.first { it != null }!!.total)

        val report = queue.reports.first() as ImportReport.Many

        assertEquals(20, report.added)
        assertTrue(report.failures.isEmpty())
        assertEquals("the library keeps the order of the folder", names, titles())
        assertEquals(repository.books.value.map { it.id }.toSet(), queue.arrival.value!!.ids)
        assertFalse(queue.arrival.value!!.single)
        queue.state.first { it == null }
        assertNothingStaged()
        assertEquals("written to the disk, not only shown", names.toSet(), Repository().books.value.map { it.title }.toSet())
    }

    private fun archive(name: String, vararg entries: Pair<String, ByteArray>) = File(picked, name).apply {
        ZipOutputStream(outputStream()).use { zip ->
            entries.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    @Test
    fun `every book of an archive is added`() = queueTest { queue ->
        val books = listOf("One", "Two", "Three").map { "Lem/$it.fb2" to file(it).readBytes() }
        val zip = archive("Lem.zip", *books.toTypedArray(), "__MACOSX/Lem/._One.fb2" to ByteArray(40), "Lem/Bad.fb2" to ByteArray(40))
        queue.offer(Uri.fromFile(zip))

        val report = queue.reports.first() as ImportReport.Many

        assertEquals(3, report.added)
        assertEquals(listOf("Bad.fb2"), report.failures.map { it.fileName })
        assertEquals(listOf("One", "Two", "Three"), titles())
        queue.state.first { it == null }
        assertNothingStaged()
        repository.books.value.forEach { assertTrue(repository.bookFileFor(it)!!.length() < zip.length()) }

        queue.add(listOf(item(zip, onlyIfNew = true), item(file("Four"))))
        val again = queue.reports.first() as ImportReport.Many
        assertEquals("the library has the other three", listOf(1, 3), listOf(again.added, again.known))
    }

    @Test
    fun `an archive with one book is still offered by itself`() = queueTest { queue ->
        val zip = archive("One.fb2.zip", "One.fb2" to file("One").readBytes(), "._One.fb2" to ByteArray(40), "readme.txt" to ByteArray(9))
        queue.offer(Uri.fromFile(zip))
        assertEquals("One", queue.offered.first { it != null }!!.title)
        queue.answerOffer(true)
        assertEquals(ImportReport.Added("One"), queue.reports.first())
    }

    @Test
    fun `a broken file is named and does not take its neighbours with it`() = queueTest { queue ->
        val broken = File(picked, "broken.epub").apply { writeBytes(ByteArray(500) { 7 }) }
        queue.add(listOf(item(file("One")), item(broken), item(file("Two")), item(File(picked, "gone.fb2"))))

        val report = queue.reports.first() as ImportReport.Many

        assertEquals(2, report.added)
        assertEquals(
            listOf("broken.epub" to ImportFailure.Reason.UNREADABLE, "gone.fb2" to ImportFailure.Reason.UNAVAILABLE),
            report.failures.map { it.fileName to it.reason },
        )
        assertEquals(setOf("One", "Two"), titles().toSet())
        queue.state.first { it == null }
        assertNothingStaged()
    }

    @Test
    fun `stop keeps what was added and throws the rest away`() = queueTest { queue ->
        val open = CompletableDeferred<Unit>()
        gate = "Slow.fb2" to open
        queue.add(listOf(item(file("First")), item(file("Slow")), item(file("Never"))))
        // The ready book does not wait for the slow one behind it.
        repository.books.first { it.size == 1 }

        queue.stop()
        val report = queue.reports.first() as ImportReport.Many

        assertEquals(1, report.added)
        queue.state.first { it == null }
        assertEquals(listOf("First"), titles())
        assertNothingStaged()

        // And the queue works on.
        gate = null
        queue.add(listOf(item(file("Later")), item(file("Later still"))))
        assertEquals(2, (queue.reports.first() as ImportReport.Many).added)
    }

    @Test
    fun `questions come after everything else and wait for the library`() = queueTest { queue ->
        inLibrary("Solaris")
        queue.add(listOf(item(file("Solaris", "Another translation.")), item(file("Eden")), item(file("Fiasco"))))

        repository.books.first { it.size == 3 }
        repeat(20) { yield() }
        assertNull("nobody is looking at the library", queue.conflict.value)

        queue.mayAsk.value = true
        assertEquals("Solaris", queue.conflict.first { it != null }!!.existing.title)
        queue.answerConflict(ConflictChoice.CANCEL)

        assertEquals(2, (queue.reports.first() as ImportReport.Many).added)
        queue.state.first { it == null }
        assertEquals(3, repository.books.value.size)
        assertNothingStaged()
    }

    @Test
    fun `books ticked in bulk that the library turns out to have are left alone`() = queueTest { queue ->
        inLibrary("Solaris")
        queue.add(listOf(item(file("Solaris"), onlyIfNew = true), item(file("Eden"), onlyIfNew = true)))

        val report = queue.reports.first() as ImportReport.Many

        assertEquals(1, report.added)
        assertEquals(1, report.known)
        assertEquals(setOf("Eden", "Solaris"), titles().toSet())
        assertNull(queue.conflict.value)
    }

    @Test
    fun `the same book twice in one folder is added once and asked about once`() = queueTest { queue ->
        queue.mayAsk.value = true
        queue.add(listOf(item(file("Solaris", name = "a.fb2")), item(file("Solaris", name = "b.fb2"))))

        assertNotNull(queue.conflict.first { it != null })
        assertEquals(1, repository.books.value.size)
        queue.answerConflict(ConflictChoice.CANCEL)

        assertEquals(1, (queue.reports.first() as ImportReport.Many).added)
        assertEquals(1, repository.books.value.size)
    }

    @Test
    fun `everything goes to the chosen folder and a familiar file moves there without a copy`() = queueTest { queue ->
        val known = inLibrary("Solaris")
        val before = repository.createShelf(listOf(known.id), "Before")
        queue.add(listOf(item(file("Solaris")), item(file("Eden"))), ImportShelfDestination.New(" Lem "))

        assertEquals(2, (queue.reports.first() as ImportReport.Many).added)

        val shelf = repository.shelves.value.single { it.name == "Lem" }
        assertEquals(repository.books.value.map { it.id }.toSet(), shelf.bookIds.toSet())
        assertEquals(2, repository.books.value.size)
        assertTrue(repository.shelves.value.none { it.id == before.id && known.id in it.bookIds })
        queue.state.first { it == null }
        assertNothingStaged()
    }

    @Test
    fun `a single file is shown first and added only when accepted`() = queueTest { queue ->
        queue.offer(Uri.fromFile(file("Solaris")))
        assertEquals("Solaris", queue.offered.first { it != null }!!.title)
        queue.answerOffer(false)
        queue.state.first { it == null }
        assertTrue(repository.books.value.isEmpty())
        assertNothingStaged()

        queue.offer(Uri.fromFile(file("Solaris")))
        queue.offered.first { it != null }
        queue.answerOffer(true)
        assertEquals(ImportReport.Added("Solaris"), queue.reports.first())
        assertTrue(queue.arrival.value!!.single)
    }

    @Test
    fun `the cover is made ready while the book is being looked at`() = queueTest { queue ->
        val cover = java.util.Base64.getEncoder().encodeToString(ByteArray(300) { it.toByte() })
        val book = file("Solaris").apply {
            writeText(readText().replace("</book-title>", "</book-title><coverpage><image xmlns:l=\"http://www.w3.org/1999/xlink\" l:href=\"#c\"/></coverpage>")
                .replace("</FictionBook>", "<binary id=\"c\" content-type=\"image/jpeg\">$cover</binary></FictionBook>"))
        }
        queue.offer(Uri.fromFile(book))
        val offered = queue.offered.first { it != null }!!
        assertNotNull(offered.coverBytes)

        while (offered.readyCover == null) yield()

        assertEquals("nothing is added before the answer", emptyList<String>(), titles())
        queue.answerOffer(true)
        assertEquals(ImportReport.Added("Solaris"), queue.reports.first())
        assertNotNull(repository.books.value.single().coverFileName)
    }

    @Test
    fun `a single file does not wait behind a folder`() = queueTest { queue ->
        val open = CompletableDeferred<Unit>()
        gate = "Slow.fb2" to open
        queue.add(listOf(item(file("Slow")), item(file("Slower"))))
        queue.offer(Uri.fromFile(file("Mine")))

        assertEquals("Mine", queue.offered.first { it != null }!!.title)
        queue.answerOffer(true)
        assertEquals(ImportReport.Added("Mine"), queue.reports.first())
        open.complete(Unit)
        assertEquals(2, (queue.reports.first() as ImportReport.Many).added)
    }

    @Test
    fun `a file opened by itself that is no book is reported at once`() = queueTest { queue ->
        queue.offer(Uri.fromFile(File(picked, "photo.epub").apply { writeBytes(ByteArray(64)) }))
        assertEquals(ImportFailure("photo.epub", ImportFailure.Reason.UNREADABLE), queue.problems.first())
        queue.state.first { it == null }
        assertNothingStaged()
    }

    @Test
    fun `a folder of the library deleted meanwhile leaves the books in the library`() = queueTest { queue ->
        val shelf = repository.createShelf(emptyList(), "Gone")
        repository.deleteShelf(shelf.id)
        queue.add(listOf(item(file("Eden")), item(file("Fiasco"))), ImportShelfDestination.Existing(shelf.id))

        assertEquals(2, (queue.reports.first() as ImportReport.Many).added)
        assertEquals(2, repository.books.value.size)
    }

    @Test
    fun `a group whose write fails leaves no files behind`() = queueTest { _ ->
        val staged = listOf(repository.stageImport(Uri.fromFile(file("Eden"))), repository.stageImport(Uri.fromFile(file("Fiasco"))))
        val shelf = repository.createShelf(emptyList(), "Gone")
        repository.deleteShelf(shelf.id)

        val result = repository.commitNewBooks(staged, ImportShelfDestination.Existing(shelf.id))

        assertTrue(result.books.all { it.isFailure })
        assertTrue(repository.books.value.isEmpty())
        assertEquals(0, File(root, "books").list().orEmpty().size)
        assertEquals(0, File(root, "covers").list().orEmpty().size)
    }

    @Test
    fun `an error nobody foresaw costs one request and not the queue`() = queueTest { queue ->
        queue.add(listOf(ImportItem(ImportSource.File(Uri.fromFile(file("Odd"))))))
        queue.add(listOf(item(file("Next")), item(file("Last"))))

        repository.books.first { books -> books.map { it.title }.containsAll(listOf("Next", "Last")) }
        queue.state.first { it == null }
        assertNothingStaged()
    }

    @Test
    fun `a title of megabytes is cut and a book cannot write the app's own notes`() = queueTest { _ ->
        val huge = File(picked, "huge.fb2").apply {
            writeText("""<?xml version="1.0" encoding="utf-8"?>
                <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info>
                <book-title>${"Long ".repeat(400_000)}</book-title></title-info>
                <custom-info info-type="frogreader.markdown.source_tree_uri">content://elsewhere</custom-info>
                <custom-info info-type="shop">Corner</custom-info>
                </description><body><section><p>Text.</p></section></body></FictionBook>""")
        }
        val book = repository.commitImport(repository.stageImport(Uri.fromFile(huge)), ImportMode.New)

        assertTrue(book.title.startsWith("Long Long"))
        assertTrue("was ${book.title.length}", book.title.length <= MAX_LINE_CHARS)
        assertEquals(mapOf("shop" to "Corner"), book.additionalMetadata)
    }

    @Test
    fun `a book that waited long to be added is not taken for a forgotten file`() = queueTest { _ ->
        val staged = repository.stageImport(Uri.fromFile(file("Patience")))
        staged.file.setLastModified(System.currentTimeMillis() - 5L * 60 * 60 * 1000)

        repository.commitNewBooks(listOf(staged), null)

        val stored = File(root, "books").listFiles()!!.single()
        assertTrue(System.currentTimeMillis() - stored.lastModified() < 60_000)
    }
}
