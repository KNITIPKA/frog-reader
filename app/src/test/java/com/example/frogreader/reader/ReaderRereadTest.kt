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
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.ui.reader.EarlierReading
import com.example.frogreader.ui.reader.ReaderReturnLocation
import com.example.frogreader.ui.reader.ReaderState
import com.example.frogreader.ui.reader.ReaderViewModel
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderRereadTest {
    @get:Rule val temporary = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    private val models = mutableListOf<ReaderViewModel>()
    private var now = 0L
    private lateinit var context: Context
    private lateinit var settings: SettingsRepository

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        context = mock(Context::class.java)
        given(context.filesDir).willReturn(temporary.root)
        given(context.cacheDir).willReturn(temporary.root)
        settings = mock(SettingsRepository::class.java)
        given(settings.settings).willReturn(MutableStateFlow(ReaderSettings()))
        given(settings.appSettings).willReturn(MutableStateFlow(AppSettings()))
    }

    @After fun cleanup() = runTest(dispatcher) {
        try {
            // Reader writes deliberately outlive cancellation. Keep Main and the
            // temporary store available until these IO continuations finish.
            val jobs = models.mapNotNull { it.viewModelScope.coroutineContext[Job] }
            jobs.forEach { it.cancel() }
            jobs.joinAll()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun book(id: String = "book", status: ReadingStatus = ReadingStatus.FINISHED) = Book(
        id, "A completed book", author = "An Author", format = BookFormat.EPUB, addedAtMillis = 1,
        status = status, readingSeconds = 120, ratingHalfStars = 9, review = "The first reading",
        progress = ReadingProgress(elementIndex = 2, fraction = 1f),
    )

    private fun repository(beforeStart: suspend () -> Unit = {}): BookRepository = object : BookRepository(context) {
        override suspend fun loadContent(book: Book) = BookContent(listOf(Chapter("Chapter", List(3) {
            ContentElement.Paragraph(AnnotatedString("Page $it"))
        })))
        override suspend fun markStarted(bookId: String) {
            beforeStart()
            super.markStarted(bookId)
        }
        // Opening bookkeeping is exercised separately by the persistence tests.
        override fun noteOpened(bookId: String) = Unit
    }

    private suspend fun open(repo: BookRepository, id: String = "book", keepsPlace: Boolean = false): ReaderViewModel {
        val model = ReaderViewModel(repo, settings, StatsRepository(context), id, temporary.root, nowMillis = { now }, keepsPlace = keepsPlace)
        models += model
        model.state.first { it is ReaderState.Ready || it is ReaderState.Error }
        assertTrue(model.state.value is ReaderState.Ready)
        return model
    }

    @Test fun `completion review saves half stars and text together without altering reading dates or progress`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book().copy(ratingHalfStars = null, review = null)))
        val repo = repository()
        val model = open(repo)
        val before = repo.bookById("book")!!
        model.setCompletionRating(9)
        model.setCompletionReview("  My review\nwith a second line  ")
        var exits = 0
        model.saveCompletionReview {
            assertEquals("My review\nwith a second line", BookRepository(context).bookById("book")!!.review)
            exits++
        }
        model.completionReview.first { it.savedGeneration == 1 }
        assertEquals(1, exits)
        assertFalse(model.completionReview.value.dirty)
        val reopened = BookRepository(context)
        val saved = reopened.bookById("book")!!
        assertEquals(9, saved.ratingHalfStars)
        assertNull(saved.rating)
        assertEquals("My review\nwith a second line", saved.review)
        assertEquals(before.progress, saved.progress)
        assertEquals(before.startedAtMillis, saved.startedAtMillis)
        assertEquals(before.finishedAtMillis, saved.finishedAtMillis)
        assertEquals(before.readingSeconds, saved.readingSeconds)
        assertEquals(9, reopened.readingLog.value.single().ratingHalfStars)
        assertEquals(saved.review, reopened.readingLog.value.single().review)
    }

    @Test fun `failed review save keeps the draft and retries without discarding the existing review`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        val model = open(repo)
        val original = repo.readingLog.value.single()
        model.setCompletionRating(7)
        model.setCompletionReview("Keep this draft")
        StoreFixture.blockWrites(temporary.root)
        var exits = 0
        try {
            model.saveCompletionReview { exits++ }
            model.completionReview.first { it.error }
            assertEquals(0, exits)
            assertEquals(original, repo.readingLog.value.single())
            assertEquals(7, model.completionReview.value.draft.ratingHalfStars)
            assertEquals("Keep this draft", model.completionReview.value.draft.review)
            assertTrue(model.completionReview.value.dirty)
        } finally {
            StoreFixture.unblockWrites(temporary.root)
        }
        model.saveCompletionReview { exits++ }
        model.completionReview.first { it.savedGeneration == 1 }
        assertEquals(1, exits)
        assertFalse(model.completionReview.value.error)
        assertEquals("Keep this draft", BookRepository(context).bookById("book")!!.review)
    }

    @Test fun `save and exit with an unchanged review exits without rewriting user data`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        val model = open(repo)
        val stampBefore = StoreFixture.bookEntityOnDisk(temporary.root, "book")?.updatedAtMillis
        var exits = 0
        model.saveCompletionReview { exits++ }
        assertEquals(1, exits)
        assertEquals(stampBefore, StoreFixture.bookEntityOnDisk(temporary.root, "book")?.updatedAtMillis)
    }

    @Test fun `exit without a rating or review waits for completion and saves the finished book and log`() = runTest(dispatcher) {
        assertCompletionExit(rating = null, review = "")
    }

    @Test fun `exit automatically saves a rating alone after pending completion`() = runTest(dispatcher) {
        assertCompletionExit(rating = 7, review = "")
    }

    @Test fun `exit automatically saves a review alone after pending completion`() = runTest(dispatcher) {
        assertCompletionExit(rating = null, review = "  An optional review  ")
    }

    private suspend fun assertCompletionExit(rating: Int?, review: String) {
        StoreFixture.seed(temporary.root, listOf(book(status = ReadingStatus.READING).copy(
            ratingHalfStars = null, review = null, startedAtMillis = 1,
        )))
        val start = CompletableDeferred<Unit>()
        val repo = repository { start.await() }
        val model = open(repo)
        model.observeCompletionPosition(lastPage = false, completion = true)
        model.setCompletionRating(rating)
        model.setCompletionReview(review)
        val exited = CompletableDeferred<Unit>()
        var exits = 0
        val onExit = {
            exits++
            exited.complete(Unit)
            Unit
        }
        model.saveCompletionReview(onExit)
        model.saveCompletionReview(onExit)
        assertEquals(0, exits)
        assertTrue(model.completionReview.value.saving)
        start.complete(Unit)
        exited.await()
        assertEquals(1, exits)
        val reopened = BookRepository(context)
        val saved = reopened.bookById("book")!!
        // Statistics count finishedAtMillis independently of the optional form.
        assertEquals(ReadingStatus.FINISHED, saved.status)
        assertNotNull(saved.finishedAtMillis)
        assertEquals(1f, saved.progress.fraction)
        assertEquals(rating, saved.effectiveRatingHalfStars)
        assertEquals(review.trim().ifBlank { null }, saved.review)
        val entry = reopened.readingLog.value.single()
        assertEquals(ReadingLogStatus.FINISHED, entry.status)
        assertNotNull(entry.finishedOn)
        assertEquals(rating, entry.ratingHalfStars)
        assertEquals(review.trim(), entry.review)
    }

    @Test fun `exit saves clearing an existing rating and review`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        val model = open(repo)
        model.setCompletionRating(null)
        model.setCompletionReview("")
        val exited = CompletableDeferred<Unit>()
        model.saveCompletionReview { exited.complete(Unit) }
        exited.await()
        val reopened = BookRepository(context)
        assertNull(reopened.bookById("book")!!.effectiveRatingHalfStars)
        assertNull(reopened.bookById("book")!!.review)
        assertNull(reopened.readingLog.value.single().ratingHalfStars)
        assertEquals("", reopened.readingLog.value.single().review)
        assertEquals(ReadingLogStatus.FINISHED, reopened.readingLog.value.single().status)
    }

    @Test fun `a completion form from an older reading cannot overwrite a new reading review`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        val model = open(repo)
        val previous = repo.readingLog.value.single()
        repo.beginReadingAgain("book", addToLog = true)
        repo.saveBookReview("book", 6, "New reading review")
        val current = repo.readingLog.value.last()
        model.setCompletionRating(10)
        model.setCompletionReview("Stale form")
        model.saveCompletionReview()
        model.completionReview.first { it.error }
        assertEquals(listOf(previous, current), BookRepository(context).readingLog.value)
        assertEquals("New reading review", repo.bookById("book")!!.review)
        assertEquals("Stale form", model.completionReview.value.draft.review)
    }

    @Test fun `a finished or abandoned book opens at once and only knows what it was`() = runTest(dispatcher) {
        val books = listOf(ReadingStatus.NONE, ReadingStatus.READING, ReadingStatus.WANT_TO_READ,
            ReadingStatus.ABANDONED, ReadingStatus.FINISHED).map { book(it.name, it) } +
            book("timestamp", ReadingStatus.READING).copy(finishedAtMillis = 5)
        StoreFixture.seed(temporary.root, books)
        val repo = repository()
        books.forEach { book ->
            val model = open(repo, book.id)
            assertEquals(book.id, when {
                book.hasFinishedReading -> EarlierReading.Kind.FINISHED
                book.status == ReadingStatus.ABANDONED -> EarlierReading.Kind.ABANDONED
                else -> null
            }, model.earlier.kind.value)
            assertEquals(book.id, book.hasFinishedReading, model.startsAtEnd)
        }
    }

    @Test fun `browsing preserves the completed reading and does not restart the book`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        val completed = repo.readingLog.value.single()
        val model = open(repo)
        model.setReadingActive(true)
        model.addReadingTime(600)
        model.markFinished()
        model.saveProgress(1, 0)
        repo.books.first { it.single().progress.elementIndex == 1 }
        assertEquals(EarlierReading.Kind.FINISHED, model.earlier.kind.value)
        assertEquals(0, model.readingGeneration.value)
        assertEquals(120L, repo.bookById("book")!!.readingSeconds)
        assertNull(repo.bookById("book")!!.finishedAtMillis)
        assertEquals(listOf(completed), BookRepository(context).readingLog.value)
    }

    @Test fun `a finished book left in the middle opens on its last page and remembers the middle`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book().copy(progress = ReadingProgress(elementIndex = 1, fraction = .5f))))
        val repo = repository()
        val model = open(repo)
        assertTrue(model.startsAtEnd)
        assertEquals(2, model.currentFlatIndex)
        assertEquals(1, (model.navigationReturnLocation.value as ReaderReturnLocation.Main).flatItemIndex)
        // Coming there by itself it changes nothing on disk.
        model.observeCompletionPosition(lastPage = false, completion = true)
        model.saveProgress(2, 0)
        assertEquals(1, repo.bookById("book")!!.progress.elementIndex)
        // Turned to by the reader, the last page is where the book is.
        model.observeCompletionPosition(lastPage = true, completion = false)
        model.observeCompletionPosition(lastPage = false, completion = true)
        repo.books.first { it.single().progress.fraction == 1f }
        assertEquals(1, repo.readingLog.value.size)
    }

    @Test fun `a passage of a finished book is opened in its place`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book().copy(progress = ReadingProgress(elementIndex = 1, fraction = .5f))))
        val model = open(repository(), keepsPlace = true)
        assertFalse(model.startsAtEnd)
        assertEquals(1, model.currentFlatIndex)
    }

    @Test fun `a manual completion with unknown dates stays untouched`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book(status = ReadingStatus.READING).copy(startedAtMillis = 1)))
        val repo = repository()
        val entry = repo.readingLog.value.single()
        repo.saveReadingLogEntry(entry.copy(status = ReadingLogStatus.FINISHED, startedOn = null, finishedOn = null))
        val completed = repo.readingLog.value.single()
        val model = open(repo)
        assertEquals(EarlierReading.Kind.FINISHED, model.earlier.kind.value)
        model.observeCompletionPosition(lastPage = false, completion = true)
        assertEquals(listOf(completed), BookRepository(context).readingLog.value)
    }

    @Test fun `rereading resets progress once and the next opening resumes the new log entry`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        val previous = repo.readingLog.value.single()
        val model = open(repo)
        model.beginReadingAgain()
        model.beginReadingAgain()
        model.saveProgress(2, 50)
        model.observeVisiblePosition(2, 50, 30)
        model.readingGeneration.first { it == 1 }
        val fresh = repo.bookById("book")!!
        assertEquals(ReadingStatus.READING, fresh.status)
        assertEquals(ReadingProgress(), fresh.progress)
        assertEquals(0, model.currentFlatIndex)
        assertEquals(0, model.currentCharOffset)
        assertEquals(0L, fresh.readingSeconds)
        assertNull(fresh.finishedAtMillis)
        assertNull(fresh.effectiveRatingHalfStars)
        assertNull(fresh.review)
        assertNotNull(fresh.startedAtMillis)
        assertEquals(2, repo.readingLog.value.size)
        assertEquals(previous, repo.readingLog.value.first())
        assertEquals(ReadingLogStatus.IN_PROGRESS, repo.readingLog.value.last().status)
        assertEquals(fresh.activeReadingLogId, repo.readingLog.value.last().id)
        // Reader openings share the application's repository and its write lock.
        val reopened = open(repo)
        assertNull(reopened.earlier.kind.value)
        assertNull("The message belongs to the reader that began it", reopened.earlier.restart.value)
        // Completion writes to the new reading, retaining every field of the earlier one.
        repo.addReadingSeconds("book", 45)
        repo.markFinished("book")
        assertEquals(previous, BookRepository(context).readingLog.value.first())
        assertEquals(45L, repo.readingLog.value.last().readingSeconds)
        assertEquals(ReadingLogStatus.FINISHED, repo.readingLog.value.last().status)
    }

    @Test fun `failed reread save keeps the original reading and a retry creates just one new entry`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        val completed = repo.readingLog.value.single()
        val model = open(repo)
        StoreFixture.blockWrites(temporary.root)
        try {
            model.beginReadingAgain()
            model.earlier.failed.first { it }
            assertEquals(EarlierReading.Kind.FINISHED, model.earlier.kind.value)
            assertEquals(ReadingStatus.FINISHED, repo.bookById("book")!!.status)
            assertEquals(listOf(completed), repo.readingLog.value)
            assertEquals(0, model.readingGeneration.value)
        } finally {
            StoreFixture.unblockWrites(temporary.root)
        }
        model.restartingReading.first { !it }
        model.beginReadingAgain()
        model.readingGeneration.first { it == 1 }
        assertEquals(2, BookRepository(context).readingLog.value.size)
        assertEquals(completed, repo.readingLog.value.first())
    }

    @Test fun `another reading can be taken back with everything the first one had`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        val before = repo.bookById("book")!!
        val completed = repo.readingLog.value.single()
        val model = open(repo)
        model.beginReadingAgain()
        model.readingGeneration.first { it == 1 }
        model.restartingReading.first { !it }
        model.undoReadingAgain(checkNotNull(model.earlier.restart.value))
        model.restartingReading.first { !it }
        val after = repo.bookById("book")!!
        assertEquals(before.copy(lastOpenedAtMillis = null), after.copy(lastOpenedAtMillis = null))
        assertEquals(listOf(completed), BookRepository(context).readingLog.value)
        assertEquals(EarlierReading.Kind.FINISHED, model.earlier.kind.value)
        assertEquals(2, model.currentFlatIndex)
        assertTrue(model.startsAtEnd)
    }

    @Test fun `a reading begun in the library is announced by the reader once`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        repo.beginReadingAgain("book")
        val model = open(repo)
        assertNull(model.earlier.kind.value)
        assertFalse(model.startsAtEnd)
        assertEquals("book", model.earlier.restart.value?.previous?.id)
        assertNull(open(repo).earlier.restart.value)
    }

    @Test fun `a reading that is no longer the current one is not taken back`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book()))
        val repo = repository()
        repo.beginReadingAgain("book")
        val restart = checkNotNull(repo.takeReadingRestart("book"))
        repo.beginReadingAgain("book")
        val log = repo.readingLog.value
        assertFalse(repo.undoReadingRestart(restart))
        assertEquals(log, repo.readingLog.value)
    }

    @Test fun `counting a reading keeps its place and leaves the first one alone`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book().copy(progress = ReadingProgress(elementIndex = 1, fraction = .5f))))
        val repo = repository()
        val completed = repo.readingLog.value.single()
        val model = open(repo, keepsPlace = true)
        model.countReading()
        model.restartingReading.first { !it }
        val fresh = repo.bookById("book")!!
        assertEquals(1, fresh.progress.elementIndex)
        assertEquals(ReadingStatus.READING, fresh.status)
        assertEquals(0, model.readingGeneration.value)
        assertEquals(completed, repo.readingLog.value.first())
        model.addReadingTime(90)
        repo.readingLog.first { it.last().readingSeconds == 90L }
        assertEquals(120L, repo.readingLog.value.first().readingSeconds)
    }

    @Test fun `an abandoned book that is read on goes on with the same reading`() = runTest(dispatcher) {
        seedAbandoned()
        val repo = repository()
        val abandoned = repo.readingLog.value.single()
        val model = open(repo)
        // A glance leaves it abandoned.
        model.setReadingActive(true)
        now += 20_000
        model.setReadingActive(false)
        assertEquals(EarlierReading.Kind.ABANDONED, model.earlier.kind.value)
        assertEquals(listOf(abandoned), repo.readingLog.value)
        model.saveProgress(1, 0)
        model.setReadingActive(true)
        now += 50_000
        model.flushReadingTime()
        assertNull(model.earlier.kind.value)
        // The time of the glance belongs to it too.
        repo.readingLog.first { it.single().readingSeconds == 190L }
        assertEquals(ReadingStatus.READING, repo.bookById("book")!!.status)
        assertEquals(abandoned.id, repo.readingLog.value.single().id)
        // The place is written on its own, beside the queue of the reading.
        repo.books.first { it.single().progress.elementIndex == 1 }
        assertNull(open(repo).earlier.kind.value)
    }

    @Test fun `an abandoned book read to the end is finished, one opened there is not`() = runTest(dispatcher) {
        seedAbandoned()
        val repo = repository()
        val model = open(repo)
        model.observeCompletionPosition(lastPage = false, completion = true)
        assertEquals(EarlierReading.Kind.ABANDONED, model.earlier.kind.value)
        model.observeCompletionPosition(lastPage = true, completion = false)
        model.setReadingActive(true)
        now += 15_000
        model.observeCompletionPosition(lastPage = false, completion = true)
        repo.readingLog.first { it.single().status == ReadingLogStatus.FINISHED }
        assertEquals(135L, repo.readingLog.value.single().readingSeconds)
        model.finishSaved.first { it }
    }

    @Test fun `an abandoned reading can restart from zero while the abandoned history stays saved`() = runTest(dispatcher) {
        seedAbandoned()
        val repo = repository()
        val abandoned = repo.readingLog.value.single()
        val model = open(repo)
        model.beginReadingAgain()
        model.readingGeneration.first { it == 1 }
        assertEquals(0, model.currentFlatIndex)
        assertEquals(ReadingProgress(), repo.bookById("book")!!.progress)
        assertEquals(abandoned, repo.readingLog.value.first())
        assertEquals(ReadingLogStatus.IN_PROGRESS, repo.readingLog.value.last().status)
        assertEquals(0L, repo.readingLog.value.last().readingSeconds)
    }

    @Test fun `an old reader cannot bring back progress or a log after its reading is deleted`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(book(status = ReadingStatus.READING).copy(startedAtMillis = 1)))
        val repo = repository()
        val model = open(repo)
        repo.books.first { it.single().lastOpenedAtMillis != null }
        repo.deleteReadingLogEntry(repo.readingLog.value.single().id)
        model.saveProgress(2, 50)
        model.addReadingTime(500)
        model.markFinished()
        model.finishSaved.first { it }
        assertEquals(ReadingProgress(), repo.bookById("book")!!.progress)
        assertEquals(ReadingStatus.NONE, repo.bookById("book")!!.status)
        assertTrue(repo.readingLog.value.isEmpty())
        model.readingLogEntry.first { it == null }
    }

    @Test fun `the first position waits for a fresh reading id to be created`() = runTest(dispatcher) {
        StoreFixture.seed(temporary.root, listOf(Book("book", "A new book", format = BookFormat.EPUB, addedAtMillis = 1)))
        val start = CompletableDeferred<Unit>()
        val repo = repository { start.await() }
        val model = open(repo)
        assertNull(repo.bookById("book")!!.activeReadingLogId)
        model.saveProgress(1, 23, 4)
        start.complete(Unit)
        repo.books.first { it.single().progress.elementIndex == 1 }
        val saved = BookRepository(context).bookById("book")!!
        assertEquals(repo.readingLog.value.single().id, saved.activeReadingLogId)
        assertEquals(23, saved.progress.scrollOffset)
        assertEquals(4, model.currentCharOffset)
    }

    private fun seedAbandoned() = StoreFixture.seed(temporary.root,
        listOf(book(status = ReadingStatus.ABANDONED).copy(startedAtMillis = 1)))
}
