package com.example.frogreader.ui.library

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.FolderScanner
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.ImportMode
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.data.model.ShelfSortMode
import com.example.frogreader.data.parser.BookTooLargeException
import com.example.frogreader.data.parser.mobi.MobiDrmException
import com.example.frogreader.data.search.LibrarySearchRepository
import com.example.frogreader.data.search.RankedLibraryBook
import com.example.frogreader.data.search.SearchTextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

import com.example.frogreader.data.LibraryViewMode
import com.example.frogreader.data.SettingsRepository

sealed interface LibraryMessage {
    data class Removed(val receipt: BookRepository.Removal) : LibraryMessage
    data class Imported(val title: String) : LibraryMessage
    data class Replaced(val title: String) : LibraryMessage
    data class Returned(val title: String) : LibraryMessage
    data class ImportedMany(val added: Int, val failed: Int) : LibraryMessage
    data object ImportCancelled : LibraryMessage
    data object ImportFailed : LibraryMessage
    data object ImportFailedDrm : LibraryMessage
    data object ImportFailedTooLarge : LibraryMessage
    data object ShelfUpdateFailed : LibraryMessage
    data class BundleRefreshed(val title: String, val noteCount: Int) : LibraryMessage
    data class BundleUpToDate(val title: String) : LibraryMessage
    data class BundleRefreshAccessLost(val bookId: String) : LibraryMessage
    data object BundleRefreshFailed : LibraryMessage
}

/** A failed search may use the Kotlin path; a superseded search must stop immediately. */
internal suspend fun searchLibraryWithFallback(
    engine: LibrarySearchRepository?,
    query: String,
    currentBooks: List<Book>,
): List<RankedLibraryBook> = engine?.let {
    try {
        it.searchBooks(query, currentBooks)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
} ?: withContext(Dispatchers.IO) {
    val tokens = SearchTextNormalizer.tokenize(query)
    currentBooks.mapNotNull { book ->
        currentCoroutineContext().ensureActive()
        LibrarySearchRepository.rankBook(book, tokens)
    }
}

@Stable
class LibraryViewModel(
    private val repository: BookRepository,
    private val settingsRepository: SettingsRepository? = null,
    /** Null in unit tests, which have no Context and need none of what it is for. */
    private val application: Application? = null,
) : ViewModel() {

    /** Guards Mockito mocks where unstubbed StateFlow properties return null at runtime. */
    @Suppress("USELESS_ELVIS")
    val isLoaded: StateFlow<Boolean> = repository.isLoaded ?: MutableStateFlow(true)
    val books: StateFlow<List<Book>> = repository.books
    val readingQueue = repository.readingQueue

    /**
     * The grid's single source of truth: loose books and shelves in one order.
     * Kept separate from [books], which the widget and stats still read raw.
     */
    val entries: StateFlow<List<LibraryEntry>> =
        combine(repository.books, repository.shelves, ::buildEntries)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = if (isLoaded.value) {
                    buildEntries(repository.books.value, repository.shelves.value)
                } else {
                    emptyList()
                },
            )

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val librarySearch: LibrarySearchRepository? =
        runCatching { repository.filesRoot }.getOrNull()?.let(::LibrarySearchRepository)

    /**
     * Native SQLite FTS5 (`books_fts`) word-prefix library search results
     * paired with the exact query string they correspond to, or `null` when [query] is blank.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val searchedBooks: StateFlow<Pair<String, List<RankedLibraryBook>>?> =
        combine(_query, repository.books) { q, currentBooks -> q to currentBooks }
            .mapLatest { (q, currentBooks) ->
                if (q.isBlank()) {
                    null
                } else {
                    val hits = searchLibraryWithFallback(librarySearch, q, currentBooks)
                    q to hits
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = null,
            )

    fun setQuery(value: String) {
        _query.value = value
    }

    private val _viewMode = MutableStateFlow(
        application?.let { runCatching { SettingsRepository.bootLibraryViewMode(it) }.getOrNull() }
            ?: LibraryViewMode.GRID,
    )
    val viewMode: StateFlow<LibraryViewMode> = _viewMode.asStateFlow()

    fun setViewMode(mode: LibraryViewMode) {
        if (_viewMode.value == mode) return
        _viewMode.value = mode
        settingsRepository?.let { settings ->
            viewModelScope.launch {
                runCatching { settings.setLibraryViewMode(mode) }
            }
        }
    }

    fun toggleViewMode() {
        setViewMode(if (_viewMode.value == LibraryViewMode.GRID) LibraryViewMode.LIST else LibraryViewMode.GRID)
    }

    init {
        // Every cover is looked up on disk once, before a tile asks for it while scrolling.
        if (application != null) viewModelScope.launch(Dispatchers.IO) {
            repository.books.collect { books -> books.forEach { runCatching { coverFileFor(it) } } }
        }
        // Defer recursive cache-trim walks and legacy folder-grant cleanup until
        // after initial data loads and cold startup settles so they never contend
        // with SQLite, DataStore, or cover decoding I/O.
        application?.let { app ->
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    isLoaded.first { it }
                    delay(POST_STARTUP_HOUSEKEEPING_DELAY_MS)
                    repository.cleanOrphanCaches()
                }
                runCatching { FolderScanner.releaseLegacyGrants(app) }
            }
        }
        if (settingsRepository != null) {
            viewModelScope.launch {
                runCatching {
                    settingsRepository.libraryViewMode.collect { mode ->
                        _viewMode.value = mode
                    }
                }
            }
        }
    }

    private val _importing = MutableStateFlow(false)
    val importing = _importing.asStateFlow()

    private val _messages = Channel<LibraryMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /**
     * `bookId -> (coverFileName, resolved file)`. The repository's own
     * `coverFileFor` ends in `File.exists()`, a disk stat, and the grid calls it
     * during composition once per tile — plus four more times inside every shelf
     * tile. Caching it keeps the main thread off the filesystem while scrolling.
     *
     * The file name is part of the cached value, not just the key: a new cover
     * always gets a fresh `<id>-<timestamp>.img` name (BookRepository.kt:250),
     * so a changed name is exactly the signal to look again.
     *
     * Only resolved entries are stored. A name that does not resolve yet — an
     * import whose index write beat its cover write — must stay retryable.
     */
    private val coverCache = ConcurrentHashMap<String, Pair<String, File?>>()

    private var knownChapter: Pair<String, String?>? = null

    private fun chapterKey(book: Book) = "${book.id}|${book.fileName}|${book.progress.chapterIndex}"

    /** The chapter found on the last visit, so the card above the dock does not change its words each time. */
    fun knownChapterTitle(book: Book): String? = knownChapter?.takeIf { it.first == chapterKey(book) }?.second

    suspend fun currentChapterTitle(book: Book): String? {
        if (book.lastOpenedAtMillis == null) return null
        knownChapter?.let { (key, title) -> if (key == chapterKey(book)) return title }
        return try {
            val session = repository.openIndexedContent(book, buildCache = false) ?: return null
            try {
                session.index.chapters.getOrNull(book.progress.chapterIndex)?.title
                    ?.trim()?.takeIf { it.isNotEmpty() && it != book.title }
                    .also { knownChapter = chapterKey(book) to it }
            } finally {
                repository.closeIndexedContent(session)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    fun coverFileFor(book: Book): File? {
        val name = book.coverFileName ?: return null
        coverCache[book.id]?.let { (cachedName, cachedFile) ->
            if (cachedName == name) return cachedFile
        }
        val file = repository.coverFileFor(book)
        if (file != null) coverCache[book.id] = name to file
        return file
    }

    /** Prepare a bounded first viewport while Welcome is still covering the library. */
    suspend fun prepareWelcomeExit() {
        val context = application ?: return
        withContext(Dispatchers.IO) {
            repository.awaitLoaded()
            val currentBooks = repository.books.value
            val currentEntries = buildEntries(currentBooks, repository.shelves.value)
            prepareLibraryCovers(context, welcomeCoverBooks(currentBooks, currentEntries).mapNotNull(::coverFileFor))
        }
    }

    /** Questions this import needs answered before it can finish. */
    val conflicts = ConflictPrompt()

    /** A book from outside the app, waiting to be looked at before it is kept. */
    val offers = ImportOffer()

    private val _arrived = MutableStateFlow<String?>(null)

    /**
     * The book that has just been added, for the library to grow into place.
     *
     * An id rather than a flag: the grid has to know WHICH tile is the new one,
     * and by the time the library sees it the book is already just another
     * entry in a sorted list.
     */
    val arrived: StateFlow<String?> = _arrived.asStateFlow()

    fun consumeArrival() {
        _arrived.value = null
    }

    private val _dismissedHeroKey = MutableStateFlow(
        application?.let { app ->
            runCatching {
                app.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_DISMISSED_HERO, null)
            }.getOrNull()
        },
    )

    /**
     * Key (`"${book.id}:${book.lastOpenedAtMillis ?: 0L}"`) of a hero book the user
     * swiped away from the bottom dock. Automatically stops matching as soon as the
     * user opens this or any other book (updating `lastOpenedAtMillis`).
     */
    val dismissedHeroKey: StateFlow<String?> = _dismissedHeroKey.asStateFlow()

    fun dismissHero(book: Book) {
        val key = heroDismissKey(book)
        _dismissedHeroKey.value = key
        application?.let { app ->
            runCatching {
                app.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_DISMISSED_HERO, key)
                    .apply()
            }
        }
    }

    fun answerConflict(choice: ConflictChoice, applyToRest: Boolean = false) {
        conflicts.answer(choice, applyToRest)
    }

    fun answerOffer(add: Boolean) {
        offers.answer(add)
    }

    /**
     * Reports a folder scan's batch. The scan screen runs its own import loop —
     * it needs per-row results, which a shared one could not give it — but the
     * library owns the snackbar, so the outcome comes back here.
     */
    fun reportBatchImport(added: Int, failed: Int) {
        if (added == 0 && failed == 0) return
        viewModelScope.launch { _messages.send(LibraryMessage.ImportedMany(added, failed)) }
    }

    fun importBook(uri: Uri?) {
        importBooks(listOfNotNull(uri))
    }

    /**
     * Adds every picked file, one at a time.
     *
     * Sequential because a conflict can only be put to the user one at a time,
     * and because every commit serializes on the repository's index lock
     * anyway — running them together would buy nothing and interleave the
     * questions.
     */
    fun importBooks(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _importing.value = true
            var added = 0
            var failed = 0
            try {
                uris.forEachIndexed { index, uri ->
                    runCatching {
                        addOne(
                            uri = uri,
                            remaining = uris.size - index - 1,
                            // One file is a decision still being made, and the
                            // book gets shown before it is kept. Several is a
                            // decision already taken in bulk — a preview each
                            // would be ten screens to dismiss.
                            offerPreview = uris.size == 1,
                        )
                    }
                        .onSuccess { message ->
                            if (message !is LibraryMessage.ImportCancelled) added++
                            // One file gets a name; a batch gets a count, sent
                            // once at the end rather than as a queue of
                            // snackbars nobody can read.
                            if (uris.size == 1) _messages.send(message)
                        }
                        .onFailure { error ->
                            failed++
                            if (uris.size == 1) _messages.send(error.toMessage())
                        }
                }
                if (uris.size > 1) _messages.send(LibraryMessage.ImportedMany(added, failed))
            } finally {
                _importing.value = false
                conflicts.reset()
                offers.reset()
            }
        }
    }

    /**
     * Stage, ask if there is anything to ask, then commit or throw away.
     *
     * The discard is NonCancellable because the alternative is a book-sized
     * file left in staging every time someone backs out mid-question. It would
     * be swept eventually; "eventually" is half an hour of the user's storage.
     */
    private suspend fun addOne(
        uri: Uri,
        remaining: Int,
        offerPreview: Boolean = false,
    ): LibraryMessage {
        val staged = repository.stageImport(uri)
        var committed = false
        try {
            val duplicate = staged.duplicateOf
            val mode = when {
                duplicate == null -> if (offerPreview && !offers.ask(staged)) null else ImportMode.New
                // In a batch the very same file simply comes back: nothing can go wrong, so there is nothing to ask.
                !offerPreview && duplicate.book.archived && duplicate.match == DuplicateMatch.SAME_FILE ->
                    ImportMode.Replace(duplicate.book.id)
                else -> when (conflicts.ask(repository.conflictFor(staged, duplicate, remaining))) {
                    ConflictChoice.CANCEL -> null
                    ConflictChoice.CLONE -> ImportMode.Clone
                    ConflictChoice.REPLACE -> ImportMode.Replace(duplicate.book.id)
                }
            } ?: return LibraryMessage.ImportCancelled

            val book = repository.commitImport(staged, mode)
            committed = true
            _arrived.value = book.id
            return when {
                mode !is ImportMode.Replace -> LibraryMessage.Imported(book.title)
                duplicate?.book?.archived == true -> LibraryMessage.Returned(book.title)
                else -> LibraryMessage.Replaced(book.title)
            }
        } finally {
            if (!committed) withContext(NonCancellable) { repository.discardImport(staged) }
        }
    }

    /**
     * "Open with Frog Reader" from a browser, a messenger, a file manager.
     *
     * The same path as one file picked in the app, because it is the same act:
     * a book the user has not seen yet, offered before it is kept. It used to
     * be added on the spot and opened, so a mis-tap silently became a library
     * entry and a book they wanted to look at first was decided for them.
     */
    fun importFromIntent(uri: Uri) {
        importBooks(listOf(uri))
    }

    private fun Throwable.toMessage(): LibraryMessage = when (this) {
        is MobiDrmException -> LibraryMessage.ImportFailedDrm
        is BookTooLargeException -> LibraryMessage.ImportFailedTooLarge
        else -> LibraryMessage.ImportFailed
    }

    fun deleteBook(book: Book) {
        coverCache.remove(book.id)
        deleteBooks(listOf(book.id))
    }

    fun deleteBooks(bookIds: Collection<String>, shelfIds: Collection<String> = emptyList()) {
        val ids = bookIds.toSet()
        val shelves = shelfIds.toSet()
        if (ids.isEmpty() && shelves.isEmpty()) return
        ids.forEach { coverCache.remove(it) }
        viewModelScope.launch {
            try {
                _messages.send(LibraryMessage.Removed(repository.archive(ids, shelves)))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _messages.send(LibraryMessage.ShelfUpdateFailed)
            }
        }
    }

    suspend fun resolveRemoval(receipt: BookRepository.Removal, undo: Boolean) =
        withContext(NonCancellable) {
            try {
                repository.resolveRemoval(receipt, undo)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _messages.trySend(LibraryMessage.ShelfUpdateFailed)
            }
            Unit
        }

    private val _openShelfRequest = MutableStateFlow<String?>(null)

    /**
     * A shelf the screen should open, asked for from somewhere that cannot open
     * it itself — the FAB lives in MainActivity, outside the library composable,
     * and "add to a brand-new shelf" only learns the id once the write lands.
     *
     * Same shape as [arrived], and for the same reason: an id, consumed once.
     */
    val openShelfRequest: StateFlow<String?> = _openShelfRequest.asStateFlow()

    fun consumeOpenShelfRequest() {
        _openShelfRequest.value = null
    }

    /**
     * Makes a shelf out of [bookIds] — none of them, for the empty shelf the
     * FAB creates — and asks the screen to open it so the user can name it.
     */
    fun createShelf(bookIds: List<String> = emptyList()) {
        viewModelScope.launch {
            runCatching { repository.createShelf(bookIds) }
                .getOrNull()
                ?.let { _openShelfRequest.value = it.id }
        }
    }

    fun addToShelf(shelfId: String, bookIds: List<String>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch { runCatching { repository.addToShelf(shelfId, bookIds) } }
    }

    fun removeFromShelf(shelfId: String, bookIds: List<String>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch { runCatching { repository.removeFromShelf(shelfId, bookIds) } }
    }

    fun renameBook(bookId: String, title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { runCatching { repository.renameBook(bookId, trimmed) } }
    }

    fun refreshMarkdownBundle(bookId: String, overrideTreeUri: Uri? = null) {
        viewModelScope.launch {
            val result = repository.refreshMarkdownBundleFromFolder(
                bookId = bookId,
                overrideTreeUri = overrideTreeUri,
            )
            when (result) {
                is BookRepository.MarkdownBundleRefreshResult.Updated ->
                    _messages.trySend(LibraryMessage.BundleRefreshed(result.book.title, result.noteCount))
                is BookRepository.MarkdownBundleRefreshResult.UpToDate ->
                    _messages.trySend(LibraryMessage.BundleUpToDate(result.book.title))
                BookRepository.MarkdownBundleRefreshResult.AccessLost ->
                    _messages.trySend(LibraryMessage.BundleRefreshAccessLost(bookId))
                is BookRepository.MarkdownBundleRefreshResult.Failed ->
                    _messages.trySend(LibraryMessage.BundleRefreshFailed)
            }
        }
    }

    fun renameShelf(shelfId: String, name: String) {
        viewModelScope.launch { runCatching { repository.renameShelf(shelfId, name) } }
    }

    fun setFolderColor(id: String, color: FolderColor) = updateFolder { repository.setFolderColor(id, color) }

    fun setShelfSortMode(shelfId: String, mode: ShelfSortMode) = updateFolder {
        repository.setShelfSortMode(shelfId, mode)
    }

    fun queueBooks(bookIds: List<String>) = updateFolder { repository.addLibraryBooksToReadingQueue(bookIds) }

    fun unqueueBooks(bookIds: List<String>) = updateFolder { repository.removeLibraryBooksFromReadingQueue(bookIds) }

    /** Dissolves the folder with Undo; its books stay in the library. */
    fun removeFolder(shelfId: String) = deleteBooks(emptyList(), listOf(shelfId))

    private fun updateFolder(save: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                save()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _messages.send(LibraryMessage.ShelfUpdateFailed)
            }
        }
    }

    /** Dissolves the shelf; the books it held go back on the grid. */

    /** Dissolves the shelf and removes every book in it from the library. */
    fun deleteShelfWithBooks(shelfId: String) {
        val ids = repository.shelves.value.firstOrNull { it.id == shelfId }?.bookIds.orEmpty()
        ids.forEach { coverCache.remove(it) }
        deleteBooks(ids, listOf(shelfId))
    }

    companion object {
        /** Long enough for the library to have drawn itself first. */
        private const val POST_STARTUP_HOUSEKEEPING_DELAY_MS = 2_500L
        private const val UI_PREFS_NAME = "frogreader_ui_prefs"
        private const val KEY_DISMISSED_HERO = "library_dismissed_hero"

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as FrogReaderApp
                LibraryViewModel(app.bookRepository, app.settingsRepository, app)
            }
        }
    }
}
