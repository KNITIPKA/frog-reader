package com.example.frogreader.data.backup

import com.example.frogreader.testfixtures.EngineTestRunner
import android.content.Context
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.LibraryProblem
import com.example.frogreader.data.StoreFixture
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.BackupMode
import com.example.frogreader.data.model.BackupSettings
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.Shelf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Backups and database files that are not what the app wrote. */
@RunWith(EngineTestRunner::class)
@Config(sdk = [36])
class BackupHostileDatabaseTest {
    @get:Rule val temporary = TemporaryFolder()
    private val roots = mutableListOf<File>()

    private fun newRoot(): File = temporary.newFolder().also { roots += it }

    @After fun closeDatabases() = roots.forEach(DatabaseManager::closeForFilesRoot)

    private fun book(id: String, vararg quotes: Quote) =
        Book(id = id, title = "Book $id", format = BookFormat.EPUB, addedAtMillis = 1L, quotes = quotes.toList())

    /** A backup of [seeded], changed by [sql] the way only somebody else would. */
    private fun archive(seeded: Book, shelves: List<Shelf> = emptyList(), vararg sql: String): ByteArray = runBlocking {
        val source = newRoot()
        StoreFixture.seed(source, listOf(seeded), shelves)
        DatabaseManager.closeForFilesRoot(source)
        BundledSQLiteDriver().open(DatabaseManager.databaseFileFor(source).absolutePath).use { db -> sql.forEach { db.execSQL(it) } }
        val output = ByteArrayOutputStream()
        BackupArchive.write(output, source, BackupSettings(), BackupMode.DATA, "test", 1L)
        output.toByteArray()
    }

    private fun library(vararg books: Book): File = newRoot().also { StoreFixture.seed(it, books.toList()) }

    private fun restore(archive: ByteArray, target: File) =
        runBlocking { runCatching { BackupArchive.restore(ByteArrayInputStream(archive), target) } }

    private fun repository(root: File): BookRepository {
        val context = mock(Context::class.java)
        given(context.filesDir).willReturn(root)
        given(context.cacheDir).willReturn(root)
        return BookRepository(context, asyncInitialLoad = true)
    }

    @Test fun `a trigger inside a backup is refused and the library stays`() {
        val target = library(book("old"))
        val result = restore(archive(book("new"), sql = arrayOf(
            "CREATE TRIGGER evil AFTER UPDATE ON books BEGIN DELETE FROM quotes; END",
        )), target)
        assertTrue(result.exceptionOrNull() is BackupFormatException)
        assertEquals(listOf("old"), StoreFixture.booksOnDisk(target).map { it.id })
    }

    @Test fun `a folder color this version does not know becomes the usual one`() {
        val target = library(book("old"))
        restore(archive(book("new"), listOf(Shelf(id = "shelf", name = "Folder", bookIds = listOf("new"), createdAtMillis = 1L)),
            "UPDATE shelves SET folder_color = 'TEAL', sort_mode = 'BY_WEIGHT'"), target).getOrThrow()
        assertEquals(FolderColor.DEFAULT, StoreFixture.shelvesOnDisk(target).single().color)
        assertEquals(listOf("new"), StoreFixture.booksOnDisk(target).map { it.id })
    }

    @Test fun `a book id that is a path is refused and the library stays`() {
        val target = library(book("old"))
        val result = restore(archive(book("a/b")), target)
        assertTrue(result.exceptionOrNull() is BackupFormatException)
        assertEquals(listOf("old"), StoreFixture.booksOnDisk(target).map { it.id })
    }

    @Test fun `text that another device folds differently does not lock the backup`() {
        val target = library(book("old"))
        val quote = Quote("q", "remembered passage", 0, 5)
        restore(archive(book("new", quote), sql = arrayOf("UPDATE quotes_fts SET text = 'something else'")), target).getOrThrow()
        val found = runBlocking {
            BundledSQLiteDriver().open(DatabaseManager.databaseFileFor(target).absolutePath).use { db ->
                db.prepare("SELECT count(*) FROM quotes_fts WHERE quotes_fts MATCH 'remembered'").use { it.step(); it.getLong(0) }
            }
        }
        assertEquals(1L, found)
    }

    @Test fun `a passage that begins with a byte order mark can be restored`() {
        val target = library(book("old"))
        restore(archive(book("new", Quote("q", "\uFFFEtion of the garden", 0, 5))), target).getOrThrow()
        assertEquals("tion of the garden", StoreFixture.booksOnDisk(target).single().quotes.single().text)
    }

    @Test fun `a damaged library says so and is replaced by a good backup`() = runBlocking {
        val good = archive(book("new"))
        val damages = listOf<(File) -> Unit>(
            { file -> file.writeBytes(ByteArray(9_000) { 7 }) },
            { file -> file.writeBytes(file.readBytes().let { it.copyOf(it.size / 2) }) },
            { file -> file.writeBytes(file.readBytes().also { bytes -> bytes.fill(0, 4_096, bytes.size) }) },
        )
        damages.forEachIndexed { index, damage ->
            val target = library(book("old"))
            DatabaseManager.closeForFilesRoot(target)
            val file = DatabaseManager.databaseFileFor(target)
            damage(file)
            val broken = file.readBytes()
            val repository = repository(target)
            repository.startWarmup().await()
            assertEquals("damage $index", LibraryProblem.DAMAGED, repository.libraryProblem.value)

            repository.withRestoreLock { BackupArchive.restore(ByteArrayInputStream(good), target) }
            assertNull(repository.libraryProblem.value)
            assertEquals(listOf("new"), repository.books.value.map { it.id })
            val kept = file.parentFile!!.listFiles()!!.single { ".damaged-" in it.name && !it.name.endsWith("-shm") && !it.name.endsWith("-wal") }
            assertEquals(broken.size, kept.readBytes().size)
        }
    }

    @Test fun `a library of a newer version is not shown as an empty one and opens once it can`() = runBlocking {
        val target = library(book("old"))
        DatabaseManager.closeForFilesRoot(target)
        fun version(number: Int) = BundledSQLiteDriver().open(DatabaseManager.databaseFileFor(target).absolutePath)
            .use { it.execSQL("PRAGMA user_version = $number") }
        val current = BundledSQLiteDriver().open(DatabaseManager.databaseFileFor(target).absolutePath)
            .use { db -> db.prepare("PRAGMA user_version").use { it.step(); it.getLong(0).toInt() } }
        version(current + 1)
        val repository = repository(target)
        val books = repository.books
        assertTrue(runCatching { repository.awaitLoaded() }.isFailure)
        assertEquals(LibraryProblem.UNAVAILABLE, repository.libraryProblem.value)
        assertFalse(repository.isLoaded.value)
        assertFalse(repository.canMutateStorage())
        assertTrue(runCatching { repository.renameBook("old", "Other") }.isFailure)

        DatabaseManager.closeForFilesRoot(target)
        version(current)
        // The books are published before the library counts as loaded: wait for all of it.
        withTimeout(10_000) {
            repository.startWarmup().await()
            assertEquals(listOf("old"), books.first { it.isNotEmpty() }.map { it.id })
        }
        assertNull(repository.libraryProblem.value)
        assertTrue(repository.isLoaded.value)
    }
}
