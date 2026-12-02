package com.example.frogreader.data

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room3.useWriterConnection
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.File
import java.time.LocalDate

/** Verifies cold-start data-layer optimizations without regressing SQLite/DataStore invariants. */
class StartupOptimizationDataTest {
    @get:Rule val directory = TemporaryFolder()

    private val root: File get() = directory.root
    private val preferencesScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val day = LocalDate.of(2026, 11, 27)

    private fun fakePrefs(backing: MutableMap<String, Any?> = LinkedHashMap()): SharedPreferences {
        val prefs = mock<SharedPreferences>()
        val editor = mock<SharedPreferences.Editor>()
        whenever(prefs.all).thenAnswer { LinkedHashMap(backing) }
        whenever(prefs.getString(org.mockito.kotlin.any(), org.mockito.kotlin.anyOrNull())).thenAnswer { inv ->
            val key = inv.getArgument<String>(0)
            val def = inv.getArgument<String?>(1)
            (backing[key] as? String) ?: def
        }
        whenever(prefs.getBoolean(org.mockito.kotlin.any(), org.mockito.kotlin.any())).thenAnswer { inv ->
            val key = inv.getArgument<String>(0)
            val def = inv.getArgument<Boolean>(1)
            (backing[key] as? Boolean) ?: def
        }
        whenever(prefs.edit()).thenReturn(editor)
        whenever(editor.putString(org.mockito.kotlin.any(), org.mockito.kotlin.anyOrNull())).thenAnswer { inv ->
            backing[inv.getArgument<String>(0)] = inv.getArgument<String?>(1)
            editor
        }
        whenever(editor.putBoolean(org.mockito.kotlin.any(), org.mockito.kotlin.any())).thenAnswer { inv ->
            backing[inv.getArgument<String>(0)] = inv.getArgument<Boolean>(1)
            editor
        }
        return prefs
    }

    private fun context(bootPrefsMap: MutableMap<String, Any?> = LinkedHashMap()): Context =
        mock<Context>().also { ctx ->
            val hints = fakePrefs(bootPrefsMap)
            whenever(ctx.applicationContext).thenReturn(ctx)
            whenever(ctx.filesDir).thenReturn(root)
            whenever(ctx.cacheDir).thenReturn(root)
            whenever(ctx.getSharedPreferences("boot_hints", Context.MODE_PRIVATE)).thenReturn(hints)
        }

    private fun book(
        id: String,
        coverFileName: String? = null,
        format: BookFormat = BookFormat.EPUB,
        status: ReadingStatus = ReadingStatus.NONE,
        startedAtMillis: Long? = null,
        contentHash: String? = "hash-$id",
    ) = Book(
        id = id,
        title = "Book $id",
        author = "Author",
        format = format,
        fileName = "$id.${format.name.lowercase()}",
        coverFileName = coverFileName,
        addedAtMillis = 1_000L,
        status = status,
        startedAtMillis = startedAtMillis,
        contentHash = contentHash,
    )

    @After
    fun tearDown() {
        preferencesScope.cancel()
        DatabaseManager.closeForFilesRoot(root)
    }

    @Test
    fun `settings recovery fast-path does not block on DatabaseManager swapMutex on normal launch`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(scope = preferencesScope) {
            File(root, "datastore/fast_path.preferences_pb")
        }
        val settingsRepo = SettingsRepository(context(), dataStore)
        assertFalse(DatabaseManager.hasPendingRestoreArtifacts(root))

        val lockAcquired = CompletableDeferred<Unit>()
        val releaseLock = CompletableDeferred<Unit>()
        val holder = async(Dispatchers.IO) {
            DatabaseManager.withSwapLock(root) {
                lockAcquired.complete(Unit)
                releaseLock.await()
            }
        }
        lockAcquired.await()
        try {
            val loaded = withContext(Dispatchers.IO) {
                withTimeout(2_000) { settingsRepo.appSettings.first() }
            }
            assertEquals(AppSettings(), loaded)
        } finally {
            releaseLock.complete(Unit)
            holder.await()
        }
    }

    @Test
    fun `hasPendingRestoreArtifacts detects any interrupted restore artifact`() {
        assertFalse(DatabaseManager.hasPendingRestoreArtifacts(root))
        val bak = DatabaseManager.restoreDatabaseBackupFileFor(root)
        bak.parentFile!!.mkdirs()
        bak.writeText("pending")
        assertTrue(DatabaseManager.hasPendingRestoreArtifacts(root))
        bak.delete()

        val marker = DatabaseManager.restoreSettingsRollbackMarkerFileFor(root)
        marker.writeText("")
        assertTrue(DatabaseManager.hasPendingRestoreArtifacts(root))
        marker.delete()

        val prev = DatabaseManager.restoreSettingsBackupFileFor(root)
        prev.writeText("{}")
        assertTrue(DatabaseManager.hasPendingRestoreArtifacts(root))
        prev.delete()
        assertFalse(DatabaseManager.hasPendingRestoreArtifacts(root))
    }

    @Test
    fun `async BookRepository never blocks Main thread and publishes once warmup completes`() = runTest {
        StoreFixture.seed(root, listOf(book("b1")))
        val repo = BookRepository(context = context(), asyncInitialLoad = true).apply {
            isOnMainThreadForTests = { true }
        }
        assertFalse(repo.isLoaded.value)

        val lockAcquired = CompletableDeferred<Unit>()
        val releaseLock = CompletableDeferred<Unit>()
        val holder = async(Dispatchers.IO) {
            DatabaseManager.withSwapLock(root) {
                lockAcquired.complete(Unit)
                releaseLock.await()
            }
        }
        lockAcquired.await()
        try {
            // Accessing flows on Main thread while swapMutex is held must return immediately.
            assertTrue(repo.books.value.isEmpty())
            assertTrue(repo.shelves.value.isEmpty())
            assertTrue(repo.readingQueue.value.isEmpty())
            assertTrue(repo.readingLog.value.isEmpty())
            assertFalse(repo.isLoaded.value)
        } finally {
            releaseLock.complete(Unit)
            holder.await()
        }

        repo.awaitLoaded()
        assertTrue(repo.isLoaded.value)
        assertEquals(listOf("b1"), repo.books.value.map { it.id })
    }

    @Test
    fun `async BookRepository publishes read-only initial snapshot without blocking on repair write`() = runTest {
        StoreFixture.seed(root, listOf(book("reading", status = ReadingStatus.READING, startedAtMillis = 1L)))
        StoreFixture.blockWrites(root)
        val repo = BookRepository(context = context(), asyncInitialLoad = true)
        val readingId = try {
            repo.awaitLoaded()
            assertTrue(repo.isLoaded.value)
            repo.books.value.single().activeReadingLogId.also { assertNotNull(it) }
        } finally {
            StoreFixture.unblockWrites(root)
        }

        // Subsequent write persists the reconciled reading log row atomically if not already persisted.
        repo.saveProgress("reading", ReadingProgress(fraction = 0.5f))
        val restarted = BookRepository(context())
        assertEquals(readingId, restarted.books.value.single().activeReadingLogId)
        assertEquals(readingId, restarted.readingLog.value.single().id)
    }

    @Test
    fun `async StatsRepository never blocks Main thread and loads asynchronously`() = runTest {
        StatsRepository(filesRootOverride = root).addSeconds(day, 42L, lastReadAtMillis = 5_000L)
        val statsRepo = StatsRepository(filesRootOverride = root, asyncInitialLoad = true).apply {
            isOnMainThreadForTests = { true }
        }
        assertFalse(statsRepo.isLoaded.value)

        val lockAcquired = CompletableDeferred<Unit>()
        val releaseLock = CompletableDeferred<Unit>()
        val holder = async(Dispatchers.IO) {
            DatabaseManager.withSwapLock(root) {
                lockAcquired.complete(Unit)
                releaseLock.await()
            }
        }
        lockAcquired.await()
        try {
            assertEquals(0L, statsRepo.stats.value.secondsOn(day))
            assertFalse(statsRepo.isLoaded.value)
        } finally {
            releaseLock.complete(Unit)
            holder.await()
        }

        statsRepo.awaitLoaded()
        assertTrue(statsRepo.isLoaded.value)
        assertEquals(42L, statsRepo.stats.value.secondsOn(day))
        assertEquals(5_000L, statsRepo.stats.value.lastReadAtMillis)
    }

    @Test
    fun `BookRepository coverFileFor uses in-memory cover index and tracks updates`() = runTest {
        val coversDir = File(root, "covers").apply { mkdirs() }
        val existingCover = File(coversDir, "b1.img").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val b1 = book("b1", coverFileName = "b1.img")
        val b2 = book("b2", coverFileName = "missing.img")
        val pdf = book("pdf1", coverFileName = null, format = BookFormat.PDF)
        StoreFixture.seed(root, listOf(b1, b2, pdf))

        val repo = BookRepository(context = context(), asyncInitialLoad = true)
        repo.awaitLoaded()

        assertEquals(existingCover, repo.coverFileFor(b1))
        assertNull(repo.coverFileFor(b2))

        // Deleting behind the repository's back proves coverFileFor does not stat disk on read.
        assertTrue(existingCover.delete())
        assertEquals(existingCover, repo.coverFileFor(b1))

        // Reloading refreshes the cover index from disk.
        repo.reloadFromDatabase()
        assertNull(repo.coverFileFor(b1))

        // Writing a new PDF cover immediately updates the in-memory cover index.
        repo.savePdfCoverIfMissing("pdf1", byteArrayOf(9, 8, 7), expectedContentHash = "hash-pdf1")
        val updatedPdf = repo.bookById("pdf1")!!
        val pdfCover = repo.coverFileFor(updatedPdf)
        assertNotNull(pdfCover)
        assertTrue(pdfCover!!.exists())
    }

    @Test
    fun `SettingsRepository mirrors libraryViewMode into boot hints`() = runTest {
        val prefsMap = LinkedHashMap<String, Any?>()
        val ctx = context(prefsMap)
        val dataStore = PreferenceDataStoreFactory.create(scope = preferencesScope) {
            File(root, "datastore/view_mode.preferences_pb")
        }
        val settingsRepo = SettingsRepository(ctx, dataStore)

        // Default GRID does not pollute boot_hints on fresh install.
        assertEquals(LibraryViewMode.GRID, SettingsRepository.bootLibraryViewMode(ctx))
        assertEquals(LibraryViewMode.GRID, settingsRepo.libraryViewMode.first())
        assertTrue(prefsMap.isEmpty())

        settingsRepo.setLibraryViewMode(LibraryViewMode.LIST)
        assertEquals(LibraryViewMode.LIST, SettingsRepository.bootLibraryViewMode(ctx))

        settingsRepo.setLibraryViewMode(LibraryViewMode.GRID)
        assertEquals(LibraryViewMode.GRID, SettingsRepository.bootLibraryViewMode(ctx))
    }

    @Test
    fun `DatabaseManager enables WAL synchronous NORMAL and rejects corrupt headers`() = runTest {
        val db = DatabaseManager.getDatabase(root)
        db.useWriterConnection { connection ->
            connection.usePrepared("PRAGMA journal_mode") { stmt ->
                assertTrue(stmt.step())
                assertEquals("wal", stmt.getText(0))
            }
            connection.usePrepared("PRAGMA synchronous") { stmt ->
                assertTrue(stmt.step())
                assertEquals(1L, stmt.getLong(0)) // 1 == NORMAL
            }
        }
        DatabaseManager.closeAndDeleteForFilesRoot(root)

        val dbFile = DatabaseManager.databaseFileFor(root)
        dbFile.parentFile!!.mkdirs()
        dbFile.writeText("short")
        try {
            DatabaseManager.getDatabase(root)
            fail("Truncated header should throw LibraryIndexCorruptedException")
        } catch (_: LibraryIndexCorruptedException) {
            // Expected
        }
    }
}
