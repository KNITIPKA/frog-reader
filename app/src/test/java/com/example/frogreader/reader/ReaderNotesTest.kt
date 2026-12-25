package com.example.frogreader.reader

import android.content.Context
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.viewModelScope
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.StatsRepository
import com.example.frogreader.data.StoreFixture
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.reader.QuoteNoteDraft
import com.example.frogreader.ui.reader.ReaderState
import com.example.frogreader.ui.reader.ReaderViewModel
import com.example.frogreader.ui.reader.selection.BookAnchor
import com.example.frogreader.ui.reader.selection.BookSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock

/** Notes on the quotes of a book, written from the selection menu and from the Quotes tab. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderNotesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var repository: BookRepository
    private lateinit var model: ReaderViewModel
    private val saved = Quote("saved", "Page 1", 0, 5, startItem = 1, startChar = 0, endItem = 1, endChar = 6, color = QuoteColor.VIOLET)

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
        StoreFixture.seed(temporary.root, listOf(Book("book", "A book", format = BookFormat.EPUB, addedAtMillis = 1, quotes = listOf(saved))))
        repository = object : BookRepository(context) {
            override suspend fun loadContent(book: Book) = BookContent(listOf(Chapter("Chapter", List(3) {
                ContentElement.Paragraph(AnnotatedString("Page $it"))
            })))
            override fun noteOpened(bookId: String) = Unit
        }
        model = ReaderViewModel(repository, settings, StatsRepository(context), "book", temporary.root)
        assertTrue(model.state.first { it is ReaderState.Ready || it is ReaderState.Error } is ReaderState.Ready)
    }

    private fun stored() = BookRepository(context).bookById("book")!!.quotes

    @Test fun `a note on new words saves the quote, its place, note and color together, and a retry adds nothing`() = runTest(dispatcher) {
        open()
        val draft = QuoteNoteDraft("Page 2", note = "  Чим сподобалось  ", color = QuoteColor.BLUE, chapterIndex = 0,
            range = BookSelection.of(BookAnchor(2, 0), BookAnchor(2, 6)))
        assertTrue(model.saveNote(draft))
        assertTrue(model.saveNote(draft))
        assertEquals(listOf("saved", draft.saveId), stored().map { it.id })
        val quote = stored().last()
        assertEquals("Чим сподобалось", quote.note)
        assertEquals(QuoteColor.BLUE, quote.color)
        assertEquals(listOf(2, 0, 2, 6), listOf(quote.startItem, quote.startChar, quote.endItem, quote.endChar))
    }

    @Test fun `a note on a saved quote joins it, keeps its place and color, and an empty one takes the note away`() = runTest(dispatcher) {
        open()
        assertTrue(model.saveNote(QuoteNoteDraft.of(saved).copy(note = "Mine")))
        val noted = stored().single()
        assertEquals(saved.copy(note = "Mine"), noted.copy(updatedAtMillis = saved.updatedAtMillis, bookId = saved.bookId))
        val edit = QuoteNoteDraft.of(noted)
        assertTrue(edit.hadNote)
        assertTrue(model.saveNote(edit.copy(note = " ", color = QuoteColor.ROSE)))
        assertNull(stored().single().note)
        assertEquals(QuoteColor.ROSE, stored().single().color)
    }

    @Test fun `a note for a quote deleted meanwhile is refused, so the draft stays`() = runTest(dispatcher) {
        open()
        repository.removeQuote("book", "saved")
        assertFalse(model.saveNote(QuoteNoteDraft.of(saved).copy(note = "Mine")))
        assertTrue(stored().isEmpty())
    }
}
