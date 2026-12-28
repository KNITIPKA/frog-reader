package com.example.frogreader.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.DuplicateOf
import com.example.frogreader.data.ImportMode
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.importing.ConflictChoice
import com.example.frogreader.data.importing.ConflictPrompt
import com.example.frogreader.data.importing.ImportConflict
import com.example.frogreader.data.importing.conflictFor
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface RemovedBooksEvent {
    data class Returned(val title: String) : RemovedBooksEvent
    data class AlreadyInLibrary(val title: String) : RemovedBooksEvent
    data object ReturnFailed : RemovedBooksEvent
    data object Erased : RemovedBooksEvent
    data object EraseFailed : RemovedBooksEvent
}

/** Books taken out of the library whose reading data is still kept. */
internal class RemovedBooksViewModel(private val repository: BookRepository) : ViewModel() {
    val books = repository.booksIncludingArchived

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val prompt = ConflictPrompt()
    /** What the picked file will bring back, shown before it is used. */
    val pickedFile: StateFlow<ImportConflict?> = prompt.current

    private val events = Channel<RemovedBooksEvent>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    fun coverOf(book: Book): File? = repository.coverFileFor(book)

    fun answerPickedFile(choice: ConflictChoice) = prompt.answer(choice)

    /** Puts the book back with a freshly picked file. Its reading data is still attached to the record. */
    fun returnWithFile(bookId: String, uri: Uri) = run(RemovedBooksEvent.ReturnFailed) {
        val book = repository.removedBook(bookId) ?: return@run null
        val staged = repository.stageImport(uri)
        var committed = false
        try {
            val live = staged.duplicateOf?.takeIf { it.match == DuplicateMatch.SAME_FILE && !it.book.archived }
            if (live != null) return@run RemovedBooksEvent.AlreadyInLibrary(live.book.title)
            val same = staged.contentHash == book.contentHash ||
                staged.duplicateOf?.let { it.book.id == bookId && it.match == DuplicateMatch.SAME_FILE } == true
            val match = if (same) DuplicateMatch.SAME_FILE else DuplicateMatch.SAME_BOOK
            val answer = prompt.ask(repository.conflictFor(staged, DuplicateOf(book, match), remaining = 0))
            if (answer != ConflictChoice.REPLACE) return@run null
            val returned = repository.commitImport(staged, ImportMode.Replace(bookId))
            committed = true
            RemovedBooksEvent.Returned(returned.title)
        } finally {
            if (!committed) withContext(NonCancellable) { repository.discardImport(staged) }
        }
    }

    /** A Vault or a collection was packed from a folder, so it comes back from a folder. */
    fun returnWithFolder(bookId: String, tree: Uri) = run(RemovedBooksEvent.ReturnFailed) {
        if (repository.removedBook(bookId) == null) return@run null
        when (val result = repository.refreshMarkdownBundleFromFolder(bookId, overrideTreeUri = tree)) {
            is BookRepository.MarkdownBundleRefreshResult.Updated -> RemovedBooksEvent.Returned(result.book.title)
            else -> RemovedBooksEvent.ReturnFailed
        }
    }

    fun erase(bookId: String) = run(RemovedBooksEvent.EraseFailed) {
        repository.eraseArchivedBook(bookId)
        RemovedBooksEvent.Erased
    }

    private fun run(failure: RemovedBooksEvent, work: suspend () -> RemovedBooksEvent?) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                work()?.let { events.send(it) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                events.send(failure)
            } finally {
                _busy.value = false
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { RemovedBooksViewModel((this[APPLICATION_KEY] as FrogReaderApp).bookRepository) }
        }
    }
}
