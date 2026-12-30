package com.example.frogreader.ui.reader

import android.app.ActivityManager
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.MutableCreationExtras
import com.example.frogreader.BuildConfig
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Readers opened before anyone asked: the book in the library's bar, those whose covers are in view, and the one a
 * finger has just touched. The reader that is opened takes the ready one over, so the first frame already has the text.
 *
 * Main thread only. Under memory pressure everything here goes; the pages kept on disk are the way back.
 */
internal class ReaderWarmup(private val app: FrogReaderApp) {
    private class Slot(
        val bookId: String, val viewport: ReaderViewport, val store: ViewModelStore, val reader: ReaderViewModel, val layout: Job,
    )

    private val marks = WarmupMarks(File(app.noBackupFilesDir, "warmup/${BuildConfig.VERSION_CODE}"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val held = LinkedHashMap<String, Slot>()
    private var touched: Slot? = null
    private var keeping: Job? = null
    private var touching: Job? = null

    /** The screen books open on. A change makes the pages laid out for the old one useless. */
    var viewport: ReaderViewport? = null

    /** Holds [bookIds] ready, the most likely first, and lets go of all others. A phone with little memory holds fewer. */
    fun hold(bookIds: List<String>) {
        keeping?.cancel()
        val books = bookIds.distinct().mapNotNull(app.bookRepository::bookById).filter(::canPrepare).take(capacity)
        held.values.filter { slot -> books.none { slot.fits(it) } }.forEach {
            it.release()
            held -= it.bookId
        }
        keeping = scope.launch {
            for (book in books) {
                if (lowOnMemory()) return@launch
                if (book.id in held) continue
                marks.guard(book.id) {
                    app.bookRepository.prepareContentCache(book)
                    val slot = touched?.takeIf { it.fits(book) }?.also { touched = null } ?: warm(book.id) ?: return@guard
                    held[book.id] = slot
                    slot.layout.join()
                }
            }
        }
    }

    /** A finger is on [bookId]. It may still turn out to be a scroll, so nothing starts in the first moment. */
    fun touch(bookId: String) {
        touching?.cancel()
        touching = scope.launch {
            delay(TouchDelayMillis)
            val book = app.bookRepository.bookById(bookId)?.takeIf(::canPrepare) ?: return@launch
            if (held[bookId]?.fits(book) == true || touched?.fits(book) == true || !marks.allows(bookId)) return@launch
            touched = touched?.release()
            touched = warm(bookId)
        }
    }

    /** The finger went on to scroll or select. */
    fun untouch() {
        touching?.cancel()
        touched = touched?.release()
    }

    /** [bookId] stands open on the screen with all of its text. */
    fun opened(bookId: String) {
        scope.launch { marks.forgive(bookId) }
    }

    /** Hands the ready reader over to the screen that shows it, which owns it from here on. */
    fun take(bookId: String): ReaderViewModel? {
        touching?.cancel()
        keeping?.cancel()
        val book = app.bookRepository.bookById(bookId)
        val slot = listOfNotNull(touched, held[bookId]).firstOrNull { book != null && it.fits(book) }
        if (slot === touched) touched = null else if (slot != null) held -= bookId
        // The rest gives its memory to the book being read.
        releaseHeld()
        return slot?.reader
    }

    fun release() {
        keeping?.cancel()
        touching?.cancel()
        releaseHeld()
    }

    private fun releaseHeld() {
        touched = touched?.release()
        held.values.forEach { it.release() }
        held.clear()
    }

    /**
     * Reads the most recent books into the content cache one by one, so that their first opening is not the slow
     * one. The caller stops it as soon as someone needs the phone.
     */
    suspend fun prepareRecent(books: List<Book>) {
        for (book in books.filter { canPrepare(it) }.sortedByDescending { maxOf(it.lastOpenedAtMillis ?: 0L, it.addedAtMillis) }.take(RecentBooks)) {
            if (lowOnMemory()) return
            marks.guard(book.id) { app.bookRepository.prepareContentCache(book) }
            delay(RecentPauseMillis)
        }
    }

    private fun canPrepare(book: Book) = book.format != BookFormat.PDF && book.fileName != null && !book.isMarkdownBundle

    private fun warm(bookId: String): Slot? {
        val screen = viewport ?: return null
        val store = ViewModelStore()
        val extras = MutableCreationExtras().apply { set(APPLICATION_KEY, app) }
        val reader = ViewModelProvider.create(store, ReaderViewModel.freshFactory(bookId), extras)[ReaderViewModel::class]
        val layout = reader.viewModelScope.launch {
            try {
                reader.layOutOpening(app, screen)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // The reader lays the page out itself.
            }
        }
        return Slot(bookId, screen, store, reader, layout)
    }

    private fun Slot.fits(book: Book) = bookId == book.id && viewport == this@ReaderWarmup.viewport && reader.isPreparedFor(book)

    private fun Slot.release(): Slot? {
        store.clear()
        return null
    }

    private val capacity by lazy {
        val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (manager.isLowRamDevice || manager.memoryClass < RoomyMemoryClass) 2 else 7
    }

    private fun lowOnMemory(): Boolean {
        val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also(manager::getMemoryInfo).lowMemory
    }

    private companion object {
        const val TouchDelayMillis = 24L
        const val RoomyMemoryClass = 256
        const val RecentBooks = 12
        const val RecentPauseMillis = 250L
    }
}
