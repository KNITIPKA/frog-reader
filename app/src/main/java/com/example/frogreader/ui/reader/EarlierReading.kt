package com.example.frogreader.ui.reader

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.frogreader.R
import com.example.frogreader.data.ReadingRestart
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.showMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A book that was finished or abandoned before it was opened. It opens like any other and asks nothing: looking
 * something up changes nothing in the Log. What the reader does next tells the rest.
 *
 * - An abandoned book that is being read goes on with the same reading by itself.
 * - A finished one keeps its reading. "Read again" is always within reach, and when it is plainly being read from the
 *   beginning, the reader is offered to count it, with the time already spent.
 */
internal class EarlierReading {
    enum class Kind { FINISHED, ABANDONED }

    enum class Verdict {
        /** Looking something up: the time does not count. */
        LOOKING,
        /** Too early to say. The time is kept for now. */
        MAYBE,
        READING,
    }

    private val _kind = MutableStateFlow<Kind?>(null)
    /** Null for a book that is simply being read. */
    val kind = _kind.asStateFlow()
    private val _readAnew = MutableStateFlow(false)
    /** The finished book is being read from the beginning. */
    val readAnew = _readAnew.asStateFlow()
    private val _restart = MutableStateFlow<ReadingRestart?>(null)
    /** A reading that has just begun and can still be taken back. */
    val restart = _restart.asStateFlow()
    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()

    private var startedAt: Float? = null
    private var lastAt = 0f

    val isEarlier: Boolean get() = _kind.value != null

    fun opened(book: Book, restarted: ReadingRestart?) {
        _kind.value = when {
            book.hasFinishedReading -> Kind.FINISHED
            book.status == ReadingStatus.ABANDONED -> Kind.ABANDONED
            else -> null
        }
        _restart.value = restarted
        _readAnew.value = false
        startedAt = null
    }

    /** The reading that is open now is the current one. */
    fun goesOn(restarted: ReadingRestart? = null) {
        _kind.value = null
        _restart.value = restarted
        _readAnew.value = false
        startedAt = null
    }

    fun failed(now: Boolean) { _failed.value = now }

    fun forgetRestart() { _restart.value = null }

    /** [fraction] is the place in the book, [seconds] the time at it that has not been counted or put aside yet. */
    fun watch(fraction: Float?, seconds: Long): Verdict {
        val kind = _kind.value ?: return Verdict.READING
        if (fraction == null || !fraction.isFinite()) return Verdict.MAYBE
        val from = startedAt
        val jumped = kind == Kind.FINISHED && from != null && (fraction < from || fraction - lastAt > Leap)
        lastAt = fraction
        if (from == null || jumped) {
            startedAt = fraction.takeIf { kind == Kind.ABANDONED || it <= Beginning }
            _readAnew.value = false
            return if (kind == Kind.FINISHED) Verdict.LOOKING else Verdict.MAYBE
        }
        if (seconds < EnoughSeconds || fraction == from) return Verdict.MAYBE
        if (kind == Kind.FINISHED) _readAnew.value = true
        return Verdict.READING
    }

    companion object {
        const val EnoughSeconds = 60L
        const val Beginning = .05f
        /** More of the book than is read between two looks at the place. */
        const val Leap = .1f
    }
}

/** Tells what has happened after it has happened, and takes it back on request. */
@Composable
internal fun EarlierReadingMessages(
    earlier: EarlierReading, snackbar: SnackbarHostState, visible: Boolean, onCount: () -> Unit, onUndo: (ReadingRestart) -> Unit,
) {
    val restart by earlier.restart.collectAsStateWithLifecycle()
    val readAnew by earlier.readAnew.collectAsStateWithLifecycle()
    val failed by earlier.failed.collectAsStateWithLifecycle()
    val count by rememberUpdatedState(onCount)
    val undo by rememberUpdatedState(onUndo)
    val started = stringResource(R.string.reader_again_started)
    val takeBack = stringResource(R.string.quotes_bookmarks_undo)
    val question = stringResource(R.string.reader_again_noticed)
    val yes = stringResource(R.string.reader_again_count)
    val problem = stringResource(R.string.reading_log_reader_reread_error)
    LaunchedEffect(restart, visible) {
        val begun = restart ?: return@LaunchedEffect
        if (!visible) return@LaunchedEffect
        snackbar.currentSnackbarData?.dismiss()
        val taken = snackbar.showMessage(started, MessageTone.READING, takeBack)
        earlier.forgetRestart()
        if (taken) undo(begun)
    }
    LaunchedEffect(readAnew, visible) {
        if (readAnew && visible && snackbar.showMessage(question, MessageTone.READING, yes)) count()
    }
    LaunchedEffect(failed) {
        if (failed) {
            snackbar.showMessage(problem, MessageTone.PROBLEM)
            earlier.failed(false)
        }
    }
}

/** What the button over the bar says while an earlier reading is open, when there is nothing more urgent. */
@Composable
internal fun earlierReadingLabel(kind: EarlierReading.Kind): String =
    stringResource(if (kind == EarlierReading.Kind.ABANDONED) R.string.reader_again_start_over else R.string.library_read_again)
