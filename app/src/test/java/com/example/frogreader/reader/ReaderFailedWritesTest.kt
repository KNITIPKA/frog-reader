package com.example.frogreader.reader

import android.content.Context
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.viewModelScope
import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.StatsRepository
import com.example.frogreader.data.StoreFixture
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.ui.reader.QuoteNoteDraft
import com.example.frogreader.ui.reader.ReaderState
import com.example.frogreader.ui.reader.ReaderViewModel
import com.example.frogreader.ui.reader.selection.BookAnchor
import com.example.frogreader.ui.reader.selection.BookSelection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock

/** A phone without free space, and a book closed while the library is busy. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderFailedWritesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var repository: BookRepository
    private lateinit var model: ReaderViewModel
    private val words = BookSelection.of(BookAnchor(2, 0), BookAnchor(2, 6))

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        context = mock(Context::class.java)
        given(context.filesDir).willReturn(temporary.root)
        given(context.cacheDir).willReturn(temporary.root)
    }

    @After fun cleanup() = runTest(dispatcher) {
        try { model.viewModelScope.coroutineContext[Job]?.cancelAndJoin() } finally { Dispatchers.resetMain() }
    }

    private suspend fun open() {
        val settings = mock(SettingsRepository::class.java)
        given(settings.settings).willReturn(MutableStateFlow(ReaderSettings()))
        given(settings.appSettings).willReturn(MutableStateFlow(AppSettings()))
        StoreFixture.seed(temporary.root, listOf(Book("book", "A book", format = BookFormat.EPUB, addedAtMillis = 1)))
        repository = object : BookRepository(context) {
            override suspend fun loadContent(book: Book) = BookContent(listOf(Chapter("Chapter", List(5) {
                ContentElement.Paragraph(AnnotatedString("Page $it"))
            })))
        }
        model = ReaderViewModel(repository, settings, StatsRepository(context), "book", temporary.root)
        assertTrue(model.state.first { it is ReaderState.Ready || it is ReaderState.Error } is ReaderState.Ready)
        // The first page stores the reading itself, so that later ones take the ordinary way.
        model.saveProgress(1, 0)
        repository.books.first { books -> books.single().let { it.progress.elementIndex == 1 && it.activeReadingLogId != null } }
    }

    private suspend fun sql(statement: String) = withContext(Dispatchers.IO) {
        DatabaseManager.getDatabase(temporary.root).useWriterConnection { it.executeSQL(statement) }
    }

    private suspend fun fillDisk(table: String) {
        for (event in listOf("INSERT", "UPDATE")) sql(
            "CREATE TRIGGER full_$event BEFORE $event ON $table BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END",
        )
    }

    private suspend fun freeDisk() = listOf("INSERT", "UPDATE").forEach { sql("DROP TRIGGER full_$it") }

    @Test fun `a page turned on a full phone is reported and stored once there is room`() = runTest(dispatcher) {
        open()
        fillDisk("book_progress")
        model.saveProgress(2, 0)
        model.readingSaveError.first { it }
        freeDisk()
        model.retryReadingSave()
        assertEquals(2, repository.books.first { it.single().progress.elementIndex == 2 }.single().progress.elementIndex)
    }

    @Test fun `a passage saved on a full phone is reported and stored once there is room`() = runTest(dispatcher) {
        open()
        fillDisk("quotes")
        model.addQuote("Page 2", 0, words)
        model.readingSaveError.first { it }
        freeDisk()
        model.retryReadingSave()
        assertEquals("Page 2", repository.books.first { it.single().quotes.isNotEmpty() }.single().quotes.single().text)
    }

    @Test fun `what was marked while the library is busy survives closing the book`() = runTest(dispatcher) {
        open()
        val held = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val busy = launch { repository.withBackupLock { held.complete(Unit); release.await() } }
        held.await()
        model.addQuote("Page 2", 0, words)
        val note = QuoteNoteDraft("Page 2", note = "Mine", chapterIndex = 0, range = words)
        val saving = launch { model.saveNote(note) }
        runCurrent()
        saving.cancel()
        model.viewModelScope.coroutineContext[Job]?.cancel()
        runCurrent()
        release.complete(Unit)
        busy.join()
        withContext(Dispatchers.Default) {
            kotlinx.coroutines.withTimeoutOrNull(5_000) { repository.books.first { it.single().quotes.size == 2 } }
        }
        assertEquals(listOf(null, "Mine"), BookRepository(context).bookById("book")!!.quotes.map { it.note })
    }
}
