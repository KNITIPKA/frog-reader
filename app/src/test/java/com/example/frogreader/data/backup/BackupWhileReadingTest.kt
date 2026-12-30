package com.example.frogreader.data.backup

import android.content.Context
import com.example.frogreader.data.AssetHold
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.StatsRepository
import com.example.frogreader.data.StoreFixture
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.db.DbJson
import com.example.frogreader.data.model.BackupMode
import com.example.frogreader.data.model.BackupSettings
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import org.mockito.kotlin.whenever
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream

/** Backups made and restored while the library is in use, or going wrong halfway. */
class BackupWhileReadingTest {
    @get:Rule val temporary = TemporaryFolder()
    private val roots = mutableListOf<File>()

    private fun newRoot(): File = temporary.newFolder().also { roots += it }

    @After fun closeDatabases() = roots.forEach(DatabaseManager::closeForFilesRoot)

    private fun library(vararg ids: String): File = newRoot().also { root ->
        StoreFixture.seed(root, ids.map { Book(id = it, title = it, format = BookFormat.TXT, fileName = "$it.txt", addedAtMillis = 1L) })
        ids.forEach { File(root, "books/$it.txt").apply { parentFile!!.mkdirs(); writeText("text of $it") } }
    }

    private fun context(root: File): Context = mock(Context::class.java).also {
        whenever(it.filesDir).thenReturn(root)
        whenever(it.cacheDir).thenReturn(File(root, "cache"))
        whenever(it.applicationContext).thenReturn(it)
    }

    private fun archive(root: File, mode: BackupMode): ByteArray = runBlocking {
        ByteArrayOutputStream().also { BackupArchive.write(it, root, BackupSettings(), mode, "test", 1L) }.toByteArray()
    }

    private class Target(val during: suspend () -> Unit) : BackupTarget {
        val files = LinkedHashMap<String, ByteArray>()
        override suspend fun write(name: String, body: suspend (OutputStream) -> Unit): BackupRef {
            during()
            files[name] = ByteArrayOutputStream().also { body(it) }.toByteArray()
            return BackupRef(name, name)
        }
        // A folder that gives no dates, oldest name first.
        override suspend fun list() = files.keys.map { BackupRef(it, it) }
        override suspend fun open(ref: BackupRef): InputStream = ByteArrayInputStream(files.getValue(ref.id))
        override suspend fun delete(ref: BackupRef) { files.remove(ref.id) }
    }

    private fun backups(root: File, books: BookRepository): BackupRepository = runBlocking {
        val settings = mock(SettingsRepository::class.java)
        whenever(settings.snapshotForBackup()).thenReturn(BackupSettings())
        BackupRepository(context(root), books, mock(StatsRepository::class.java), settings)
    }

    @Test fun `books can be renamed and deleted while a slow folder takes the backup, which stays complete`() = runBlocking {
        val root = library("a", "b")
        val books = BookRepository(context(root), writePdfAnnotations = null)
        val target = Target {
            withTimeout(5_000) {
                books.renameBook("a", "Renamed meanwhile")
                books.deleteBook("b")
            }
        }
        backups(root, books).export(target, BackupMode.FULL)
        val entries = ZipInputStream(ByteArrayInputStream(target.files.values.single())).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name to zip.readBytes().decodeToString() }.toMap()
        }
        assertEquals("text of b", entries["books/b.txt"])
        assertEquals("Renamed meanwhile", books.bookById("a")!!.title)
        assertTrue(File(root, "books/a.txt").isFile)
    }

    @Test fun `the backup just made survives a folder without dates`() = runBlocking {
        val root = library("a")
        val target = Target {}
        val repository = backups(root, BookRepository(context(root), writePdfAnnotations = null))
        // The newest name sorts last, where an order by missing dates would cut it off.
        (1..7).forEach { day -> repository.exportToFolder(target, BackupMode.DATA, "frogreader-2026-08-0$day.zip", keep = 3); Thread.sleep(3) }
        assertEquals(setOf("frogreader-2026-08-05.zip", "frogreader-2026-08-06.zip", "frogreader-2026-08-07.zip"), target.files.keys)
    }

    @Test fun `a restore that fails takes its files away again`() = runBlocking {
        val backup = archive(library("new"), BackupMode.FULL)
        val root = library("old")
        val result = runCatching {
            BackupArchive.restore(ByteArrayInputStream(backup), root, beforeCommit = { throw IOException("settings") })
        }
        assertTrue(result.isFailure)
        assertEquals(listOf("old.txt"), File(root, "books").list()!!.toList())
        assertEquals(listOf("old"), StoreFixture.booksOnDisk(root).map { it.id })
    }

    @Test fun `restoring the same backup again adds no second copy of its files`() = runBlocking {
        val source = library("a")
        File(source, "fonts").mkdirs()
        File(source, "fonts/Mine.ttf").writeText("font")
        val backup = archive(source, BackupMode.FULL)
        val root = library("other")
        repeat(3) { BackupArchive.restore(ByteArrayInputStream(backup), root) }
        assertEquals(listOf("Mine.ttf"), File(root, "fonts").list()!!.toList())
        assertEquals(setOf("a.txt", "other.txt"), File(root, "books").list()!!.toSet())
        assertEquals("a.txt", StoreFixture.booksOnDisk(root).single().fileName)
    }

    @Test fun `a file written anew while it waits for deletion stays`() = runBlocking {
        val hold = AssetHold()
        val gone = temporary.newFile("gone").apply { writeText("1") }
        val again = temporary.newFile("again").apply { writeText("1") }
        hold.during {
            hold.delete(gone)
            hold.delete(again)
            assertTrue(gone.isFile)
            again.writeText("another cover")
        }
        assertFalse(gone.exists())
        assertTrue(again.exists())
    }

    @Test fun `leftovers of killed backups are swept, fresh ones are not`() = runBlocking {
        val root = library("a")
        val cache = File(root, "cache").apply { mkdirs() }
        val old = System.currentTimeMillis() - 3L * 24 * 60 * 60 * 1000
        val stage = File(cache, "frogreader-restore-stage-1").apply { mkdirs(); File(this, "x").writeText("x"); setLastModified(old) }
        val snapshot = File(cache, "frogreader-backup-snapshot-1.db").apply { writeText("x"); setLastModified(old) }
        val running = File(cache, "frogreader-restore-stage-2").apply { mkdirs() }
        BookRepository(context(root), writePdfAnnotations = null).cleanOrphanCaches()
        assertFalse(stage.exists())
        assertFalse(snapshot.exists())
        assertTrue(running.exists())
    }

    @Test fun `sizes the reader cannot draw are brought back into range`() {
        val read = DbJson.decodeReaderSettings(DbJson.encodeReaderSettings(ReaderSettings(fontSizeSp = 900f, lineHeight = -1f, paragraphSpacing = -5)))!!
        assertEquals(32f, read.fontSizeSp)
        assertEquals(1.2f, read.lineHeight)
        assertEquals(0, read.paragraphSpacing)
        assertEquals(1.5f, ReaderSettings(lineHeight = Float.NaN).withinBounds().lineHeight)
    }

    @Test fun `only what the backup lists waits for its end`() = runBlocking {
        val hold = AssetHold()
        val listed = temporary.newFile("listed")
        val early = temporary.newFile("early")
        val late = temporary.newFile("late")
        hold.during { mine ->
            hold.delete(early)
            assertTrue(early.isFile)
            mine.only(listOf(listed))
            assertFalse(early.exists())
            hold.delete(late)
            assertFalse(late.exists())
            hold.delete(listed)
            assertTrue(listed.isFile)
        }
        assertFalse(listed.exists())
    }

    @Test fun `a book highlighted after the backup keeps its file when the backup without files comes back`() = runBlocking {
        val root = newRoot()
        fun pdf(name: String) = Book(id = "p", title = "p", format = BookFormat.PDF, fileName = name, addedAtMillis = 1L)
        StoreFixture.seed(root, listOf(pdf("p.pdf")))
        File(root, "books").mkdirs()
        File(root, "books/p.pdf").writeText("before")
        val backup = archive(root, BackupMode.DATA)
        File(root, "books/p.pdf").delete()
        File(root, "books/p-edit-1.pdf").writeText("highlighted")
        BackupArchive.restore(ByteArrayInputStream(backup), root)
        val restored = StoreFixture.booksOnDisk(root).single()
        assertEquals("p-edit-1.pdf", restored.fileName)
        assertEquals(File(root, "books/p-edit-1.pdf").length(), restored.sizeBytes)
        assertEquals("?", restored.pdfAnnotationFingerprint)
    }
}
