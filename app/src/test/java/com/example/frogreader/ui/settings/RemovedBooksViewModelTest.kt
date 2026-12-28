package com.example.frogreader.ui.settings

import android.net.Uri
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.DuplicateOf
import com.example.frogreader.data.ImportMode
import com.example.frogreader.data.PassagesFound
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.data.importing.ConflictChoice
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class RemovedBooksViewModelTest {
    private val book = Book("a", "Dune", format = BookFormat.EPUB, addedAtMillis = 1, contentHash = "old", archived = true)
    private val uri = mock<Uri>()
    private val repository = mock<BookRepository>()

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun reset() = Dispatchers.resetMain()

    private suspend fun picked(hash: String, duplicate: DuplicateOf? = null): StagedImport {
        val staged = StagedImport(File("picked"), BookMetadata("Emma", null, null), BookFormat.EPUB, "Emma", null, hash, 1, null, duplicate)
        whenever(repository.removedBook("a")).thenReturn(book)
        whenever(repository.stageImport(uri)).thenReturn(staged)
        whenever(repository.commitImport(any(), any())).thenReturn(book.copy(archived = false))
        return staged
    }

    @Test fun sameFileSaysEverythingComesBackAndThenDoesIt() = runTest {
        val staged = picked("old")
        val model = RemovedBooksViewModel(repository)
        model.returnWithFile("a", uri)
        val asked = model.pickedFile.first { it != null }
        assertEquals(DuplicateMatch.SAME_FILE, asked?.match)
        verify(repository, never()).commitImport(any(), any())
        model.answerPickedFile(ConflictChoice.REPLACE)
        model.busy.first { !it }
        assertEquals(RemovedBooksEvent.Returned("Dune"), model.eventFlow.first())
        verify(repository).commitImport(staged, ImportMode.Replace("a"))
        verify(repository, never()).discardImport(any())
        assertNull(model.pickedFile.value)
    }

    @Test fun anotherFileShowsWhatWasFoundInIt() = runTest {
        val staged = picked("new")
        whenever(repository.passagesIn(staged, book)).thenReturn(PassagesFound(2, 1))
        val model = RemovedBooksViewModel(repository)
        model.returnWithFile("a", uri)
        val asked = model.pickedFile.first { it != null }
        assertEquals(DuplicateMatch.SAME_BOOK, asked?.match)
        assertEquals(PassagesFound(2, 1), asked?.found)
        model.answerPickedFile(ConflictChoice.REPLACE)
        model.busy.first { !it }
        verify(repository).commitImport(staged, ImportMode.Replace("a"))
    }

    @Test fun refusedFileIsDiscarded() = runTest {
        val staged = picked("new")
        val model = RemovedBooksViewModel(repository)
        model.returnWithFile("a", uri)
        model.pickedFile.first { it != null }
        model.answerPickedFile(ConflictChoice.CANCEL)
        model.busy.first { !it }
        verify(repository, never()).commitImport(any(), any())
        verify(repository).discardImport(staged)
    }

    @Test fun fileOfALibraryBookIsNotAddedTwice() = runTest {
        val staged = picked("live", DuplicateOf(book.copy(id = "b", title = "Emma", archived = false), DuplicateMatch.SAME_FILE))
        val model = RemovedBooksViewModel(repository)
        model.returnWithFile("a", uri)
        assertEquals(RemovedBooksEvent.AlreadyInLibrary("Emma"), model.eventFlow.first())
        verify(repository, never()).commitImport(any(), any())
        verify(repository).discardImport(staged)
    }
}
