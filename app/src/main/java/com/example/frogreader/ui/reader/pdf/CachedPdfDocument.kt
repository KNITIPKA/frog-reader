@file:Suppress("RestrictedApi")
@file:OptIn(androidx.pdf.ExperimentalPdfApi::class)

package com.example.frogreader.ui.reader.pdf

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.Rect
import android.util.Size
import android.util.SparseArray
import androidx.pdf.PdfDocument
import androidx.pdf.annotation.content.KeyedPdfAnnotation
import androidx.pdf.annotation.content.KeyedPdfObject
import androidx.pdf.annotation.content.PdfObject
import androidx.pdf.content.PageMatchBounds
import androidx.pdf.content.PageSelection
import androidx.pdf.content.SelectionBoundary
import androidx.pdf.models.FormWidgetInfo
import androidx.pdf.view.PdfPageBitmapCache
import androidx.pdf.view.PdfSharedCacheDocument
import java.util.PriorityQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

/**
 * Session-wide dimensions and bitmaps shared by Scroll and every Pages sheet. AndroidX beta01
 * otherwise reopens the same native page for layout, fitting, saved positions and each viewer.
 * Native calls are serialized with priority: its metadata/text helpers can close a cached page
 * being rendered by another Binder request, and older Android renderers allow only one open page
 * at a time. Priority ordering ensures the currently visible page never waits behind offscreen
 * neighbor prefetches or background dimension scans.
 */
internal class CachedPdfDocument(
    private val delegate: PdfDocument,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PdfDocument by delegate, PdfSharedCacheDocument {
    private val dimensions = ConcurrentHashMap<Int, PdfDocument.PageInfo>()
    private val nativeCalls = PriorityNativeGate()
    private val closed = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val firstPicture = CompletableDeferred<Unit>()
    override val bitmapCache: PdfPageBitmapCache = PdfPageBitmapCache()

    /** Active source page prioritized ahead of offscreen prefetches; -1 disables prioritization. */
    @Volatile
    var priorityPage: Int = -1

    /** Pages on the screen in Scroll. The viewer knows them before the reader around it does. */
    @Volatile
    private var visiblePages = IntRange.EMPTY

    override fun onVisiblePagesChanged(pages: IntRange) { visiblePages = pages }

    override fun cachedPageInfo(localPageNum: Int): PdfDocument.PageInfo? =
        if (closed.get()) null else dimensions[localPageNum]

    /**
     * Returns exact cached dimensions for [pageIndex] when known, otherwise the nearest cached
     * page's dimensions so loading placeholders immediately match the document's aspect ratio.
     */
    fun nearestCachedPageInfo(pageIndex: Int): PdfDocument.PageInfo? {
        if (closed.get()) return null
        dimensions[pageIndex]?.let { return it }
        dimensions[pageIndex - 1]?.let { return it }
        dimensions[pageIndex + 1]?.let { return it }
        var best: PdfDocument.PageInfo? = null
        var bestDistance = Int.MAX_VALUE
        for ((index, info) in dimensions) {
            val distance = abs(index - pageIndex)
            if (distance < bestDistance) {
                bestDistance = distance
                best = info
            }
        }
        return best
    }

    /**
     * Takes the sizes of all pages from [read], which knows a cheaper way than opening every page.
     * Pages asked for in the meantime are measured one by one as before, and so are all of them if
     * [read] fails. Waits for the first page to be drawn, so as not to slow down the opening.
     */
    fun learnPageSizes(read: suspend () -> IntArray) {
        scope.launch {
            try {
                withTimeoutOrNull(FIRST_PICTURE_MILLIS) { firstPicture.await() }
                addPageSizes(read())
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { }
        }
    }

    /** [sizes] are width and height of page 0, of page 1 and so on; a page without a size is measured on demand. */
    fun addPageSizes(sizes: IntArray) {
        if (closed.get() || sizes.size != pageCount * 2) return
        for (page in 0 until pageCount) {
            val width = sizes[page * 2]
            val height = sizes[page * 2 + 1]
            if (width > 0 && height > 0) dimensions.putIfAbsent(page, PdfDocument.PageInfo(page, height, width))
        }
    }

    private fun checkOpen() {
        if (closed.get()) throw PdfDocument.DocumentClosedException()
    }

    private fun priorityForPage(pageNumber: Int, isMetadata: Boolean): Int {
        val active = priorityPage
        val visible = visiblePages
        if (active < 0 && visible.isEmpty()) return PRIORITY_NORMAL
        return when {
            pageNumber == active || pageNumber in visible -> PRIORITY_VISIBLE
            isMetadata && active >= 0 && abs(pageNumber - active) <= 1 -> PRIORITY_NORMAL
            else -> PRIORITY_PREFETCH
        }
    }

    private suspend fun <T> nativeCall(
        priority: Int = PRIORITY_NORMAL,
        block: suspend () -> T,
    ): T = withContext(dispatcher) {
        nativeCalls.withPermit(priority) {
            checkOpen()
            block()
        }
    }

    override suspend fun getPageInfo(pageNumber: Int): PdfDocument.PageInfo {
        checkOpen()
        dimensions[pageNumber]?.let { return it }
        return nativeCall(priorityForPage(pageNumber, isMetadata = true)) {
            dimensions[pageNumber] ?: delegate.getPageInfo(pageNumber).also {
                if (it.width > 0 && it.height > 0) dimensions[pageNumber] = it
            }
        }
    }

    override suspend fun getPageInfo(pageNumber: Int, pageInfoFlags: Long): PdfDocument.PageInfo =
        if (pageInfoFlags == PdfDocument.PAGE_INFO_EXCLUDE_FORM_WIDGETS) getPageInfo(pageNumber)
        // Form values can change; cache only immutable page dimensions.
        else nativeCall(priorityForPage(pageNumber, isMetadata = true)) {
            delegate.getPageInfo(pageNumber, pageInfoFlags)
        }

    override suspend fun getPageInfos(pageRange: IntRange): List<PdfDocument.PageInfo> =
        pageRange.map { getPageInfo(it) }

    override suspend fun getPageInfos(pageRange: IntRange, pageInfoFlags: Long): List<PdfDocument.PageInfo> =
        pageRange.map { getPageInfo(it, pageInfoFlags) }

    override suspend fun searchDocument(query: String, pageRange: IntRange): SparseArray<List<PageMatchBounds>> =
        nativeCall { delegate.searchDocument(query, pageRange) }

    override suspend fun getSelectionBounds(pageNumber: Int, start: PointF, stop: PointF): PageSelection? =
        nativeCall { delegate.getSelectionBounds(pageNumber, start, stop) }

    override suspend fun getSelectionBounds(pageNumber: Int, start: SelectionBoundary, stop: SelectionBoundary): PageSelection? =
        nativeCall { delegate.getSelectionBounds(pageNumber, start, stop) }

    override suspend fun getSelectAllSelectionBounds(pageNumber: Int): PageSelection? =
        nativeCall { delegate.getSelectAllSelectionBounds(pageNumber) }

    override suspend fun getPageContent(pageNumber: Int): PdfDocument.PdfPageContent? =
        nativeCall { delegate.getPageContent(pageNumber) }

    override suspend fun getPageLinks(pageNumber: Int): PdfDocument.PdfPageLinks =
        nativeCall { delegate.getPageLinks(pageNumber) }

    override suspend fun getAnnotationsForPage(pageNum: Int): List<KeyedPdfAnnotation> =
        nativeCall { delegate.getAnnotationsForPage(pageNum) }

    override suspend fun getPageObjects(pageNum: Int, types: Long): List<KeyedPdfObject> =
        nativeCall { delegate.getPageObjects(pageNum, types) }

    override suspend fun getTopPageObjectAtPosition(pageNum: Int, point: PointF): PdfObject? =
        nativeCall { delegate.getTopPageObjectAtPosition(pageNum, point) }

    override suspend fun getFormWidgetInfos(pageNum: Int, types: Long): List<FormWidgetInfo> =
        nativeCall { delegate.getFormWidgetInfos(pageNum, types) }

    override fun getPageBitmapSource(pageNumber: Int): PdfDocument.BitmapSource {
        checkOpen()
        val source = delegate.getPageBitmapSource(pageNumber)
        return object : PdfDocument.BitmapSource {
            private val released = AtomicBoolean(false)
            override val pageNumber: Int = pageNumber

            override suspend fun getBitmap(scaledPageSizePx: Size, tileRegion: Rect?): Bitmap {
                // BitmapSource.close in beta01 releases the native page asynchronously. An old
                // viewer's late release can race a new viewer of the same page even with our
                // request mutex. Retry that transient failure before AndroidX swallows it and
                // leaves a blank sheet; disposal/cancellation must still stop immediately.
                repeat(3) { attempt ->
                    coroutineContext.ensureActive()
                    check(!released.get()) { "PDF bitmap source is closed" }
                    var produced: Bitmap? = null
                    try {
                        return nativeCall(priorityForPage(pageNumber, isMetadata = false)) {
                            check(!released.get()) { "PDF bitmap source is closed" }
                            source.getBitmap(scaledPageSizePx, tileRegion).also { produced = it }
                        }.also { firstPicture.complete(Unit) }
                    } catch (cancelled: CancellationException) {
                        // withContext can discard a completed render when its caller is cancelled
                        // while dispatching back. Ownership has not reached AndroidX in that case.
                        produced?.recycle()
                        throw cancelled
                    } catch (failure: IllegalStateException) {
                        checkOpen()
                        coroutineContext.ensureActive()
                        if (released.get() || attempt == 2) throw failure
                        delay(16)
                    }
                }
                error("Unreachable PDF bitmap retry")
            }

            override fun close() {
                if (released.compareAndSet(false, true)) source.close()
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        scope.cancel()
        dimensions.clear()
        bitmapCache.clear()
        delegate.close()
    }

    private companion object {
        const val FIRST_PICTURE_MILLIS = 5_000L
        const val PRIORITY_VISIBLE = 0
        const val PRIORITY_NORMAL = 1
        const val PRIORITY_PREFETCH = 2
    }
}

/**
 * Single-permit mutex that dispatches waiters by priority (FIFO within the same priority).
 * Preserves cancellation while waiting without leaking permits.
 */
private class PriorityNativeGate {
    private class Waiter(val priority: Int, val sequence: Long) : Comparable<Waiter> {
        val permit = CompletableDeferred<Unit>()
        override fun compareTo(other: Waiter): Int =
            priority.compareTo(other.priority).takeIf { it != 0 } ?: sequence.compareTo(other.sequence)
    }

    private val lock = Any()
    private val sequence = AtomicLong(0L)
    private val waiters = PriorityQueue<Waiter>()
    private var held = false

    suspend fun <T> withPermit(priority: Int, block: suspend () -> T): T {
        val waiter: Waiter? = synchronized(lock) {
            if (!held) {
                held = true
                null
            } else {
                Waiter(priority, sequence.getAndIncrement()).also(waiters::add)
            }
        }
        if (waiter != null) {
            try {
                waiter.permit.await()
            } catch (cancelled: CancellationException) {
                val release = synchronized(lock) {
                    if (waiters.remove(waiter)) false else waiter.permit.isCompleted
                }
                if (release) releasePermit()
                throw cancelled
            }
        }
        try {
            return block()
        } finally {
            releasePermit()
        }
    }

    private fun releasePermit() {
        synchronized(lock) {
            while (true) {
                val next = waiters.poll()
                if (next == null) {
                    held = false
                    return
                }
                if (next.permit.complete(Unit)) return
            }
        }
    }
}

internal fun PdfDocument.unwrapCachedPdfDocument(): CachedPdfDocument? = when (this) {
    is CachedPdfDocument -> this
    is ReaderPdfDocument -> renderer.unwrapCachedPdfDocument()
    is SinglePagePdfDocument -> sourceDocument.unwrapCachedPdfDocument()
    else -> null
}

internal fun setPdfPriorityPage(document: PdfDocument, pageIndex: Int) {
    document.unwrapCachedPdfDocument()?.priorityPage = pageIndex
}
