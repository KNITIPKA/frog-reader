package com.example.frogreader.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.BookSharing
import com.example.frogreader.data.ReadingLogDeletion
import com.example.frogreader.data.SharedBookFile
import com.example.frogreader.data.metadata.MetadataFileInfo
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.parser.MarkdownBundleInventory
import com.example.frogreader.ui.profile.readingLogActiveProgress
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal sealed interface BookInfoRefreshFeedback {
    data class Updated(val noteCount: Int) : BookInfoRefreshFeedback
    data object UpToDate : BookInfoRefreshFeedback
    data object Failed : BookInfoRefreshFeedback
}

internal data class BookInfoState(
    val book: Book? = null,
    val cover: File? = null,
    val loading: Boolean = true,
    val fileLoading: Boolean = true,
    val fileAvailable: Boolean = false,
    val fileInfo: MetadataFileInfo? = null,
    val bundleInventory: MarkdownBundleInventory? = null,
    val bundleRefreshing: Boolean = false,
    val bundleRefreshFeedback: BookInfoRefreshFeedback? = null,
    val bundleRefreshAccessLost: Boolean = false,
    val sizeBytes: Long = 0,
    val sharing: Boolean = false,
    val preparedShare: SharedBookFile? = null,
    val shareError: String? = null,
    val readingLogEntry: ReadingLogEntry? = null,
    val readingHistory: List<ReadingLogEntry> = emptyList(),
    val activeProgressFraction: Float? = null,
    val logOnly: Boolean = false,
    val reviewSaving: Boolean = false,
    val reviewError: Boolean = false,
    val reviewSavedGeneration: Int = 0,
    val removingReading: Boolean = false,
    val readingRemovalError: Boolean = false,
    val readingRemoved: Boolean = false,
    val removedReading: ReadingLogDeletion? = null,
)

internal class BookInfoViewModel(private val app: FrogReaderApp, private val bookId: String, private val readingLogId: String? = null) : ViewModel() {
    private val repository = app.bookRepository
    // The repository already holds all of this, so the page has its data in the first frame it is drawn.
    private val _state = MutableStateFlow(
        resolve(repository.booksIncludingArchived.value, repository.readingLog.value).let { found ->
            BookInfoState(
                book = found.book,
                cover = found.cover(),
                loading = found.book == null,
                fileLoading = found.book != null,
                fileAvailable = !found.logOnly && found.book?.fileName != null,
                sizeBytes = found.book?.sizeBytes ?: 0L,
                readingLogEntry = found.entry,
                readingHistory = found.history,
                activeProgressFraction = found.activeProgressFraction,
                logOnly = found.logOnly,
            )
        },
    )
    val state = _state.asStateFlow()
    private val ratingGate = Mutex()

    init {
        viewModelScope.launch {
            combine(repository.booksIncludingArchived, repository.readingLog, ::resolve)
                .distinctUntilChanged().collectLatest { resolved ->
                val book = resolved.book
                _state.update {
                    it.copy(
                        readingLogEntry = resolved.entry,
                        readingHistory = resolved.history,
                        activeProgressFraction = resolved.activeProgressFraction,
                        logOnly = resolved.logOnly,
                    )
                }
                val previous = _state.value
                if (book == null) {
                    _state.update {
                        it.copy(
                            book = null,
                            cover = null,
                            loading = false,
                            fileLoading = false,
                            fileAvailable = false,
                            fileInfo = null,
                            bundleInventory = null,
                            sizeBytes = 0,
                        )
                    }
                    return@collectLatest
                }
                val fileMismatch = previous.book?.fileName != book.fileName
                val changedFile = previous.loading || previous.fileLoading || fileMismatch
                val optimisticAvailable = !resolved.logOnly && book.fileName != null

                _state.update {
                    val resolvedSize = when {
                        book.sizeBytes > 0L -> book.sizeBytes
                        !fileMismatch && it.sizeBytes > 0L -> it.sizeBytes
                        else -> book.sizeBytes
                    }
                    it.copy(
                        book = book,
                        cover = resolved.cover(),
                        loading = false,
                        fileLoading = changedFile,
                        fileAvailable = if (changedFile) optimisticAvailable else it.fileAvailable,
                        sizeBytes = resolvedSize,
                    )
                }

                if (changedFile) {
                    val loaded = withContext(Dispatchers.IO) {
                        val f = if (resolved.logOnly) null else repository.bookFileFor(book)?.takeIf { it.isFile }
                        val s = f?.length() ?: book.sizeBytes
                        val i = if (f == null) null else try {
                            repository.metadataFileInfo(book)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null // Stored metadata is still useful even if the file header is damaged.
                        }
                        val inv = if (f != null && book.isMarkdownBundle) {
                            try {
                                repository.markdownBundleInventory(book, includeAllImageRefs = true)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                null
                            }
                        } else {
                            null
                        }
                        LoadedFileDetails(f, s, i, inv)
                    }
                    _state.update {
                        it.copy(
                            fileLoading = false,
                            fileAvailable = loaded.file != null,
                            fileInfo = loaded.info,
                            bundleInventory = loaded.bundleInventory,
                            sizeBytes = loaded.sizeBytes,
                        )
                    }
                }
            }
        }
    }

    private fun resolve(books: List<Book>, log: List<ReadingLogEntry>): ResolvedBook {
        val selected = readingLogId?.let { id -> log.firstOrNull { it.id == id } }
        val libraryBook = if (readingLogId == null) books.firstOrNull { it.id == bookId }
            else selected?.linkedBookId?.let { id -> books.firstOrNull { it.id == id } }
        val book = if (selected == null) libraryBook else libraryBook?.copy(title = selected.title,
            author = selected.author, series = selected.series.takeIf { it.isNotBlank() }) ?: Book(
            "reading-log:${selected.id}", selected.title, selected.author, BookFormat.EPUB,
            addedAtMillis = selected.createdAtMillis, series = selected.series.takeIf { it.isNotBlank() })
        val historyId = libraryBook?.id ?: selected?.linkedBookId
        return ResolvedBook(
            book = book,
            entry = selected,
            history = log.filter { historyId != null && it.linkedBookId == historyId },
            logOnly = libraryBook == null && selected != null,
            activeProgressFraction = selected?.let { readingLogActiveProgress(books)[it.id] },
        )
    }

    private fun ResolvedBook.cover(): File? =
        if (entry != null) repository.coverFileFor(entry) else book?.let(repository::coverFileFor)

    fun share() {
        if (_state.value.sharing || !_state.value.fileAvailable) return
        val sharedBookId = _state.value.book?.id ?: return
        _state.update { it.copy(sharing = true, shareError = null) }
        viewModelScope.launch {
            try {
                val file = BookSharing.prepare(repository, app.cacheDir, sharedBookId)
                _state.update { it.copy(preparedShare = file) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                shareFinished(error.message ?: "Could not prepare the book file.")
            }
        }
    }

    fun shareFinished(error: String? = null) {
        _state.update { it.copy(sharing = false, preparedShare = null, shareError = error) }
    }

    fun renameBook(title: String) {
        val trimmed = title.trim()
        if (bookId.isBlank() || trimmed.isEmpty()) return
        viewModelScope.launch { runCatching { repository.renameBook(bookId, trimmed) } }
    }

    fun dismissError() { _state.update { it.copy(shareError = null) } }

    /** Return to the Log only after its record and the current-reading reset are durable. */
    fun removeReading(target: String? = readingLogId) {
        val id = target ?: return
        val current = _state.value
        if (current.removingReading || current.readingRemoved || (current.readingLogEntry?.id != id && current.readingHistory.none { it.id == id })) return
        _state.update { it.copy(removingReading = true, readingRemovalError = false) }
        viewModelScope.launch {
            try {
                val deletion = repository.deleteReadingLogEntry(id)
                _state.update { it.copy(readingRemoved = true, removedReading = deletion) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { _state.update { it.copy(readingRemovalError = true) } }
            finally { _state.update { it.copy(removingReading = false) } }
        }
    }

    fun readingRemovalHandled() {
        _state.update { it.copy(readingRemoved = false, removedReading = null) }
    }

    fun saveBookRating(ratingHalfStars: Int?) {
        if (bookId.isBlank()) return
        saveRating {
            if (_state.value.book?.effectiveRatingHalfStars != ratingHalfStars) repository.setRatingHalfStars(bookId, ratingHalfStars)
        }
    }

    fun refreshBundleFromFolder(overrideTreeUri: Uri? = null) {
        if (bookId.isBlank() || _state.value.bundleRefreshing) return
        _state.update {
            it.copy(
                bundleRefreshing = true,
                bundleRefreshFeedback = null,
                bundleRefreshAccessLost = false,
            )
        }
        viewModelScope.launch {
            try {
                when (val result = repository.refreshMarkdownBundleFromFolder(bookId, overrideTreeUri)) {
                    is BookRepository.MarkdownBundleRefreshResult.Updated -> {
                        val inv = withContext(Dispatchers.IO) {
                            runCatching { repository.markdownBundleInventory(result.book, includeAllImageRefs = true) }.getOrNull()
                        }
                        _state.update {
                            it.copy(
                                bundleInventory = inv ?: it.bundleInventory,
                                bundleRefreshFeedback = BookInfoRefreshFeedback.Updated(result.noteCount),
                            )
                        }
                    }

                    is BookRepository.MarkdownBundleRefreshResult.UpToDate -> {
                        _state.update {
                            it.copy(bundleRefreshFeedback = BookInfoRefreshFeedback.UpToDate)
                        }
                    }

                    BookRepository.MarkdownBundleRefreshResult.AccessLost -> {
                        _state.update { it.copy(bundleRefreshAccessLost = true) }
                    }

                    is BookRepository.MarkdownBundleRefreshResult.Failed -> {
                        _state.update { it.copy(bundleRefreshFeedback = BookInfoRefreshFeedback.Failed) }
                    }
                }
            } finally {
                _state.update { it.copy(bundleRefreshing = false) }
            }
        }
    }

    fun clearBundleRefreshFeedback() {
        _state.update { it.copy(bundleRefreshFeedback = null) }
    }

    fun dismissBundleAccessLost() {
        _state.update { it.copy(bundleRefreshAccessLost = false) }
    }

    fun saveReview(review: String, target: String? = readingLogId) {
        if (readingLogId == null && bookId.isBlank()) return
        saveFeedback {
            if (target != null) repository.setReadingLogReview(target, review)
            else repository.setReview(bookId, review.trim())
        }
    }

    fun saveReadingLogRating(ratingHalfStars: Int?, target: String? = readingLogId) {
        val id = target ?: return
        saveRating {
            val entry = repository.readingLog.value.firstOrNull { it.id == id }
            if (entry != null && entry.ratingHalfStars != ratingHalfStars) repository.setReadingLogRating(id, ratingHalfStars)
        }
    }

    /** Stars are tapped faster than they are written: every tap counts, in its order. */
    private fun saveRating(save: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                ratingGate.withLock { save() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(reviewError = true) }
            }
        }
    }

    private fun saveFeedback(save: suspend () -> Unit) {
        if (_state.value.reviewSaving) return
        _state.update { it.copy(reviewSaving = true, reviewError = false) }
        viewModelScope.launch {
            try {
                save()
                _state.update { it.copy(reviewSavedGeneration = it.reviewSavedGeneration + 1) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(reviewError = true) }
            } finally {
                _state.update { it.copy(reviewSaving = false) }
            }
        }
    }

    private data class LoadedFileDetails(
        val file: File?,
        val sizeBytes: Long,
        val info: MetadataFileInfo?,
        val bundleInventory: MarkdownBundleInventory?,
    )

    private data class ResolvedBook(
        val book: Book?,
        val entry: ReadingLogEntry?,
        val history: List<ReadingLogEntry>,
        val logOnly: Boolean,
        val activeProgressFraction: Float? = null,
    )

    companion object {
        fun factory(bookId: String, readingLogId: String? = null) = viewModelFactory {
            initializer { BookInfoViewModel(this[APPLICATION_KEY] as FrogReaderApp, bookId, readingLogId) }
        }
    }
}
