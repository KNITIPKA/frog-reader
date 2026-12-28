package androidx.pdf.selection

import android.graphics.PointF
import android.util.SparseArray
import android.view.HapticFeedbackConstants
import androidx.annotation.MainThread
import androidx.pdf.PdfPoint
import androidx.pdf.PdfRect
import androidx.pdf.selection.model.TextSelection
import androidx.pdf.selection.text.PageText
import androidx.pdf.selection.text.PageTextSource
import androidx.pdf.selection.text.SelectionDrag
import androidx.pdf.selection.text.TextBox
import androidx.pdf.selection.text.TextPlace
import androidx.pdf.selection.text.TextRange
import androidx.pdf.selection.text.TextSpan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The text selection of [androidx.pdf.view.PdfView]: what is selected and how a finger changes it.
 *
 * The selection is two places in the text of the document, not two points on a page. Everything a
 * finger does is answered at once from [PageText], which is read ahead when the page is touched, so
 * the selection never runs behind the finger and never depends on the order the file stores its
 * characters in. All calls come from the main thread.
 */
@MainThread
internal class SelectionController(
    private val source: PageTextSource,
    private val pageCount: Int,
    private val scope: CoroutineScope,
    restored: SavedSelection? = null,
) {
    private val model = MutableStateFlow<SelectionModel?>(null)
    val selectionModel: StateFlow<SelectionModel?> = model.asStateFlow()

    /** Replays a few values for signals sent while the view is not collecting. */
    private val signals = MutableSharedFlow<SelectionUiSignal>(replay = 3, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val selectionUiSignalBus: SharedFlow<SelectionUiSignal> = signals.asSharedFlow()

    private val texts = HashMap<Int, PageText?>()
    private val loading = HashMap<Int, Job>()

    /** Pages that failed the last time. */
    private val unread = HashSet<Int>()
    private var range: TextRange? = null

    private var drag: SelectionDrag? = null
    private val carets = HashMap<Int, PageText.Caret>()
    private var finger: Pair<Int, PageText.Caret>? = null

    /** Work that waits for a page to be read; a newer gesture replaces it. */
    private var pending: Job? = null

    val isDragging: Boolean get() = drag != null

    init { restored?.let(::restore) }

    // ------------------------------------------------------------------ text

    /** Reads the text of a page before it is needed. */
    fun prepare(page: Int) {
        if (page !in 0 until pageCount || texts[page] != null || loading[page]?.isActive == true) return
        loading[page] = scope.launch {
            val answer = try { Result.success(source.pageText(page)) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { Result.failure(failure) }
            withContext(Dispatchers.Main) {
                // A page without text is asked for again when it is touched again.
                texts[page] = answer.getOrNull()
                if (answer.isFailure) unread += page else unread -= page
                loading -= page
            }
        }
    }

    private suspend fun read(pages: IntRange) {
        val missing = pages.filter { it !in texts }
        missing.forEach(::prepare)
        missing.forEach { loading[it]?.join() }
    }

    private fun whenRead(pages: IntRange, action: () -> Unit) {
        pending?.cancel()
        pending = null
        if (pages.all { it in texts && loading[it]?.isActive != true }) return action()
        pending = scope.launch(Dispatchers.Main) {
            read(pages)
            action()
        }
    }

    private fun forgetFarPages(keep: IntRange) {
        if (texts.size > MAX_KEPT_PAGES) texts.keys.retainAll { it in keep.first - 2..keep.last + 2 }
    }

    // -------------------------------------------------------------- gestures

    /**
     * A long press: selects the word at [point], no farther than [reach] from it. While
     * [stillPressed], moving the finger goes on to select more.
     */
    fun press(point: PdfPoint, reach: Float, stillPressed: () -> Boolean) {
        hideMenu()
        whenRead(point.pageNum..point.pageNum) {
            if (point.pageNum in unread) source.onTextUnavailable()
            val word = texts[point.pageNum]?.wordAt(point.x, point.y, reach) ?: return@whenRead
            val found = TextRange(TextPlace(point.pageNum, word.start), TextPlace(point.pageNum, word.end))
            haptic(HapticFeedbackConstants.LONG_PRESS)
            if (stillPressed()) begin(found, found)
            select(found)
            if (drag == null) showMenu()
        }
    }

    /** Takes hold of a handle. */
    fun grab(edge: SelectionEdge): Boolean {
        val selected = range ?: return false
        val fixed = if (edge == SelectionEdge.END) selected.start else selected.end
        begin(TextRange(fixed, fixed), selected)
        haptic(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
        hideMenu()
        return true
    }

    /** A mouse button held down selects from the letter it was pressed at. */
    fun pressMouse(point: PdfPoint, stillPressed: () -> Boolean) {
        clearCurrentSelection()
        whenRead(point.pageNum..point.pageNum) {
            if (!stillPressed()) return@whenRead
            val at = texts[point.pageNum]?.caretAt(point.x, point.y)?.position ?: return@whenRead
            val place = TextPlace(point.pageNum, at)
            begin(TextRange(place, place), TextRange(place, place))
        }
    }

    private fun begin(anchor: TextRange, current: TextRange) {
        carets.clear()
        finger = null
        drag = SelectionDrag(anchor, current)
    }

    /** [point] is where the edge should go: beside the finger, not under it, when a handle is held. */
    fun dragTo(point: PdfPoint) {
        val active = drag ?: return
        val from = range?.start?.page ?: point.pageNum
        val to = range?.end?.page ?: point.pageNum
        whenRead(minOf(from, point.pageNum)..maxOf(to, point.pageNum)) {
            if (drag !== active) return@whenRead
            val text = texts[point.pageNum] ?: return@whenRead
            val home = active.home.takeIf { it.page == point.pageNum }?.position
            val caret = text.caretAt(point.x, point.y, home, carets[point.pageNum])
            carets[point.pageNum] = caret
            finger = point.pageNum to caret
            val word = text.wordAround(caret.position)
            fun place(position: Int) = TextPlace(point.pageNum, position)
            val next = active.move(place(caret.position), TextRange(place(word.start), place(word.end)))
            if (next == range || next.isEmpty) return@whenRead
            select(next)
            haptic(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
        }
    }

    /** What is selected now, to come back to with [release]. */
    val selected: TextRange? get() = range

    /** Lets go, with [settled] selected when the finger only slipped away from it. True when something was being held. */
    fun release(settled: TextRange? = null): Boolean {
        if (drag == null) return false
        if (settled != null && settled != range && settled.run { start.page..end.page }.all { texts[it] != null }) select(settled)
        drag = null
        signals.tryEmit(SelectionUiSignal.Invalidate)
        if (range != null) showMenu()
        return true
    }

    /** The upright line at the letter the finger was last found at, for the magnifier. */
    fun fingerBox(): Pair<Int, TextBox>? = finger.takeIf { drag != null }?.let { (page, caret) ->
        texts[page]?.let { page to it.caretBox(caret) }
    }

    /** The line at the edge of the selection, on its page. */
    fun edgeBox(edge: SelectionEdge): Pair<Int, TextBox>? {
        val selected = range ?: return null
        val place = if (edge == SelectionEdge.END) selected.end else selected.start
        val box = texts[place.page]?.edge(place.position, edge == SelectionEdge.END) ?: return null
        return place.page to box
    }

    fun clearCurrentSelection() {
        pending?.cancel()
        pending = null
        drag = null
        range = null
        model.value = null
        hideMenu()
        signals.tryEmit(SelectionUiSignal.Invalidate)
    }

    /** All text on the pages the selection touches. */
    fun selectAllText() {
        val pages = range?.let { it.start.page..it.end.page } ?: return
        whenRead(pages) {
            val last = texts[pages.last] ?: return@whenRead
            select(TextRange(TextPlace(pages.first, 0), TextPlace(pages.last, last.length)))
            showMenu()
        }
    }

    fun maybeShowActionMode() { if (model.value != null && drag == null) showMenu() }

    fun maybeHideActionMode() = hideMenu()

    // ----------------------------------------------------------------- model

    private fun select(next: TextRange) {
        val pages = next.start.page..next.end.page
        val contents = SparseArray<TextSelection>()
        for (page in pages) {
            val text = texts[page] ?: continue // A picture between two pages of text.
            val span = TextSpan(if (page == next.start.page) next.start.position else 0,
                if (page == next.end.page) next.end.position else text.length)
            val boxes = text.boxes(span).map { PdfRect(page, it.left, it.top, it.right, it.bottom) }
            if (boxes.isNotEmpty()) contents.put(page, TextSelection(text.text(span), boxes))
        }
        if (contents.size() == 0) return
        range = next
        forgetFarPages(pages)
        val start = boundary(next.start, end = false) ?: return
        val end = boundary(next.end, end = true) ?: return
        model.value = SelectionModel(contents, start, end)
        signals.tryEmit(SelectionUiSignal.Invalidate)
    }

    private fun boundary(place: TextPlace, end: Boolean): UiSelectionBoundary? {
        val text = texts[place.page] ?: return null
        val box = text.edge(place.position, end)
        return UiSelectionBoundary(PdfPoint(place.page, PointF(if (end) box.left else box.right, box.bottom)),
            text.isRtl(if (end) place.position - 1 else place.position), maxOf(box.width, box.height))
    }

    /** Only the two points survive leaving the screen; the text is read again. */
    private fun restore(saved: SavedSelection) {
        val start = saved.start
        val end = saved.end
        if (start.pageNum !in 0 until pageCount || end.pageNum !in start.pageNum until pageCount) return
        whenRead(start.pageNum..end.pageNum) {
            val first = texts[start.pageNum]?.caretAt(start.x, start.y - 1f) ?: return@whenRead
            val last = texts[end.pageNum]?.caretAt(end.x, end.y - 1f) ?: return@whenRead
            val found = TextRange(TextPlace(start.pageNum, first.position), TextPlace(end.pageNum, last.position))
            if (!found.isEmpty) select(found)
            if (range != null) showMenu()
        }
    }

    private fun haptic(kind: Int) { signals.tryEmit(SelectionUiSignal.PlayHapticFeedback(kind)) }
    private fun showMenu() { signals.tryEmit(SelectionUiSignal.ToggleActionMode(show = true)) }
    private fun hideMenu() { signals.tryEmit(SelectionUiSignal.ToggleActionMode(show = false)) }

    private companion object {
        const val MAX_KEPT_PAGES = 12
    }
}

internal enum class SelectionEdge { START, END }

/** Signals to [androidx.pdf.view.PdfView] to update the UI in regards to a change in selection state */
internal sealed interface SelectionUiSignal {
    /** [androidx.pdf.view.PdfView] should invalidate itself to reflect a change in selection */
    object Invalidate : SelectionUiSignal

    /** @param level a value from [HapticFeedbackConstants] */
    class PlayHapticFeedback(val level: Int) : SelectionUiSignal

    /** [androidx.pdf.view.PdfView] should show or hide the selection action mode */
    class ToggleActionMode(val show: Boolean) : SelectionUiSignal
}
