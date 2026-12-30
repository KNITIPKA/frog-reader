@file:Suppress("RestrictedApi")

package com.example.frogreader.ui.reader.pdf

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.graphics.RectF
import android.net.Uri
import android.util.SparseArray
import androidx.pdf.PdfDocument
import androidx.pdf.PdfFeature
import androidx.pdf.content.PageMatchBounds
import androidx.pdf.content.PdfPageTextContent
import androidx.pdf.selection.text.PageText
import androidx.pdf.selection.text.PageTextSource
import androidx.pdf.view.PdfPageBitmapCache
import androidx.pdf.view.PdfSharedCacheDocument
import com.example.frogreader.data.pdf.PdfCapabilities
import com.example.frogreader.data.pdf.compat.PdfTextBackend
import com.example.frogreader.data.pdf.PdfPageSizeCache
import com.example.frogreader.data.pdf.compat.PdfTextClient
import com.example.frogreader.data.pdf.compat.PdfTextRect
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The document the reader works with. Pages are drawn by [renderer], the system's PDF engine.
 *
 * The system can say what text lies between two points, but not where each letter is, and its order
 * of letters is the order of the file. So selection reads the letters through the app's own text
 * worker on every Android version, and [PageText] puts them in the order a person reads them.
 * Search and accessibility text come from the system too, except where it has neither
 * ([systemText] is false): there the same worker answers.
 */
@SuppressLint("RestrictedApi")
internal class ReaderPdfDocument(
    internal val renderer: PdfDocument,
    private val systemText: Boolean,
    connectedText: PdfTextBackend? = null,
    connectText: suspend () -> PdfTextBackend,
) : PdfDocument by renderer, PdfSharedCacheDocument, PageTextSource {
    private val closed = AtomicBoolean(false)
    private val text = TextWorker(renderer.pageCount, connectedText, connectText)

    private val failures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val selectionFailures = failures.asSharedFlow()

    override val bitmapCache: PdfPageBitmapCache
        get() = (renderer as? PdfSharedCacheDocument)?.bitmapCache ?: NoBitmapCache

    override fun cachePageIndex(localPageNum: Int): Int =
        (renderer as? PdfSharedCacheDocument)?.cachePageIndex(localPageNum) ?: localPageNum

    override fun cachedPageInfo(localPageNum: Int): PdfDocument.PageInfo? =
        (renderer as? PdfSharedCacheDocument)?.cachedPageInfo(localPageNum)

    override fun onVisiblePagesChanged(pages: IntRange) {
        (renderer as? PdfSharedCacheDocument)?.onVisiblePagesChanged(pages)
    }

    // -------------------------------------------------------------- selection

    private val pages = object : LinkedHashMap<Int, Page>(16, .75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Int, Page>) = size > MAX_KEPT_PAGES
    }
    private val reading = Mutex()

    /** [text] is null for a page without letters. */
    private class Page(val text: PageText?)

    override suspend fun pageText(page: Int): PageText? = reading.withLock {
        pages[page]?.let { return it.text }
        checkOpen()
        val info = renderer.getPageInfo(page)
        val glyphs = text.ask { it.glyphs(page, info.width, info.height) }
        withContext(Dispatchers.Default) { PageText.of(glyphs) }.also { pages[page] = Page(it) }
    }

    override fun onTextUnavailable() { failures.tryEmit(Unit) }

    // ----------------------------------------------- search and accessibility

    override fun isFeatureSupported(feature: PdfFeature): Boolean {
        if (closed.get()) return false
        return when (feature) {
            PdfFeature.TEXT_SELECTION, PdfFeature.SEARCH, PdfFeature.TEXT_EXTRACTION -> true
            else -> renderer.isFeatureSupported(feature)
        }
    }

    override suspend fun searchDocument(query: String, pageRange: IntRange): SparseArray<List<PageMatchBounds>> {
        if (systemText) return renderer.searchDocument(query, pageRange)
        checkOpen()
        val result = SparseArray<List<PageMatchBounds>>()
        for (page in pageRange) {
            val info = renderer.getPageInfo(page)
            val matches = text.ask { it.search(page, info.width, info.height, query) }
            if (matches.isNotEmpty()) result.put(page, matches.map { match ->
                PageMatchBounds(match.bounds.map(PdfTextRect::toRectF), match.textStartIndex)
            })
        }
        return result
    }

    override suspend fun getPageContent(pageNumber: Int): PdfDocument.PdfPageContent? {
        if (systemText) return renderer.getPageContent(pageNumber)
        return try {
            checkOpen()
            val info = renderer.getPageInfo(pageNumber)
            val content = text.ask { it.pageContent(pageNumber, info.width, info.height) }
            PdfDocument.PdfPageContent(
                textContents = if (content.text.isEmpty()) emptyList() else listOf(
                    PdfPageTextContent(content.bounds.map(PdfTextRect::toRectF), content.text),
                ),
                imageContents = emptyList(),
            )
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null } // Accessibility extraction must never terminate rendering.
    }

    private fun checkOpen() { if (closed.get()) throw IOException("PDF document is closed") }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try { text.close() } finally { renderer.close() }
    }

    private companion object {
        const val MAX_KEPT_PAGES = 12
    }
}

/**
 * The connection to the text worker, made when it is first needed. Android may end the worker's
 * process while the app is in the background, so a lost connection is made again once.
 */
private class TextWorker(
    private val pageCount: Int,
    private var current: PdfTextBackend?,
    private val connect: suspend () -> PdfTextBackend,
) {
    private val lock = Any()
    private val connecting = Mutex()
    private var closed = false

    suspend fun <T> ask(question: suspend (PdfTextBackend) -> T): T {
        val worker = connected()
        return try { question(worker) } catch (failure: IOException) {
            if (worker.isConnected) throw failure
            forget(worker)
            question(connected())
        }
    }

    private suspend fun connected(): PdfTextBackend = connecting.withLock {
        synchronized(lock) { current }?.let { return it }
        val opened = connect()
        val kept = synchronized(lock) {
            (!closed && opened.pageCount == pageCount).also { if (it) current = opened }
        }
        if (!kept) {
            runCatching { opened.close() }
            throw IOException("PDF text document is closed or has other pages")
        }
        opened
    }

    private fun forget(worker: PdfTextBackend) {
        synchronized(lock) { if (current === worker) current = null }
        runCatching { worker.close() }
    }

    fun close() {
        synchronized(lock) { closed = true; current.also { current = null } }?.close()
    }
}

internal suspend fun openReaderPdfDocument(
    context: Context,
    uri: Uri,
    password: String?,
    forceCompatibilityText: Boolean = false,
    currentUri: () -> Uri? = { null },
): PdfDocument = coroutineScope {
    // Where search needs the text worker too, it opens the file at the same time as the renderer.
    val connected = AtomicReference<PdfTextBackend?>(null)
    val connecting = if (forceCompatibilityText || !PdfCapabilities.canUseText()) {
        async { runCatching { connected.set(PdfTextClient.connect(context, uri, password)) } }
    } else null
    val savedSizes = PdfPageSizeCache(context)
    val sizesKey = uri.takeIf { it.scheme == ContentResolver.SCHEME_FILE }?.path?.let { savedSizes.keyOf(File(it)) }
    var renderer: CachedPdfDocument? = null
    try {
        val opened = CachedPdfDocument(openSandboxedPdfDocument(context, uri, password))
        renderer = opened
        val sizes = sizesKey?.let(savedSizes::read)?.takeIf { it.size == opened.pageCount * 2 }
        if (sizes != null) opened.addPageSizes(sizes)
        connecting?.await()?.getOrThrow()
        val text = connected.get()?.also { require(it.pageCount == opened.pageCount) { "PDF engines disagree about the page count" } }
        if (sizes == null) opened.learnPageSizes {
            (text?.pageSizes() ?: PdfTextClient.connect(context, uri, password).use { it.pageSizes() })
                .also { read -> sizesKey?.let { savedSizes.write(it, read) } }
        }
        ReaderPdfDocument(opened, systemText = !forceCompatibilityText && opened.supportsTextSearch(), text) {
            PdfTextClient.connect(context, currentUri() ?: uri, password)
        }
    } catch (failure: Throwable) {
        withContext(NonCancellable) { connecting?.cancelAndJoin() }
        runCatching { connected.get()?.close() }
        runCatching { renderer?.close() }
        throw failure
    }
}

private val NoBitmapCache = PdfPageBitmapCache(0L)

private fun PdfTextRect.toRectF() = RectF(left, top, right, bottom)
