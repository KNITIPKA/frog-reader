package com.example.frogreader.data.pdf.compat

import android.graphics.PointF
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.pdf.selection.text.PageGlyphs
import io.legere.pdfiumandroid.PdfDocument
import io.legere.pdfiumandroid.PdfPage
import io.legere.pdfiumandroid.PdfTextPage
import io.legere.pdfiumandroid.PdfiumCore
import io.legere.pdfiumandroid.api.PdfWriteCallback
import com.example.frogreader.data.model.PdfAnnotationPayload
import com.example.frogreader.data.pdf.annotations.pdfAnnotationColor
import io.legere.pdfiumandroid.core.jni.NativeCoreContract
import io.legere.pdfiumandroid.core.jni.NativeFactory
import io.legere.pdfiumandroid.core.jni.defaultNativeFactory
import io.legere.pdfiumandroid.core.unlocked.PdfiumCoreU
import java.io.Closeable
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Import metadata/covers and text-layer fallback for systems without PDF text APIs.
 *
 * Construct and use this only inside [PdfTextService]'s isolated process. Rendering stays in
 * AndroidX's separate renderer; only import covers are rendered here. No OCR, network operation,
 * or writes to the source are performed.
 * All entry points serialize native lifetime and work, including close versus an in-flight call.
 */
internal class PdfiumTextEngine(
    private val source: ParcelFileDescriptor,
    password: String?,
    private val isCancelled: () -> Boolean = { false },
) : Closeable {
    private val outlineAccess = PdfiumOutlineAccess()
    private val document: PdfDocument = try {
        val nativeCore = PdfiumCoreU(nativeFactory = outlineAccess.factory)
        PdfiumCore(config = nativeCore.config, coreInternal = nativeCore).newDocument(source, password)
    } catch (error: Throwable) {
        runCatching { source.close() }
        throw error
    }
    val pageCount: Int = try { document.getPageCount() } catch (error: Throwable) {
        runCatching { document.close() }
        runCatching { source.close() }
        throw error
    }
    private var closed = false
    private var deadlineNanos = Long.MAX_VALUE
    private var lastGlyphs: Pair<Int, PageGlyphs>? = null
    private val pages = LinkedHashMap<Int, TextPage>(8, 0.75f, true)

    /** Opening a page means reading all of it, so only those with highlights, now or before, are opened. */
    private fun annotatedPages(payload: PdfAnnotationPayload): Iterable<Int> {
        val before = payload.writtenPages ?: return 0 until pageCount
        return (before + payload.quotes.flatMap { quote -> quote.pdfSelection.map { it.pageIndex } })
            .filter { it in 0 until pageCount }.toSortedSet()
    }

    private fun annotationWorkNanos(payload: PdfAnnotationPayload): Long =
        (MAX_ANNOTATION_WORK_NANOS + annotatedPages(payload).count() * ANNOTATION_PAGE_NANOS).coerceAtMost(MAX_LONG_ANNOTATION_WORK_NANOS)

    /** Edits and saves the same PDFium document, through a descriptor-owned staging file only. */
    @Synchronized
    fun writeAnnotations(target: ParcelFileDescriptor, payload: PdfAnnotationPayload): Unit = boundedWork(annotationWorkNanos(payload)) {
        checkOpen()
        require(payload.bookId.isNotBlank() && payload.bookId.length <= 200)
        require(payload.quotes.size <= 10_000 && payload.quotes.sumOf { it.pdfSelection.size.toLong() } <= 200_000)
        val grouped = payload.quotes.flatMap { quote ->
            require(quote.id.isNotBlank() && quote.id.length <= 200)
            require(quote.text.length <= 1_000_000 && (quote.note?.length ?: 0) <= 20_000)
            quote.pdfSelection.groupBy { it.pageIndex }.map { (page, rects) ->
                require(page in 0 until pageCount && rects.size <= 8_192)
                Triple(page, quote, rects)
            }
        }.groupBy { it.first }
        val prefix = "FrogReader/${payload.bookId}/"
        PdfiumCoreU.lock.withLockBlocking {
            for (pageNumber in annotatedPages(payload)) {
                checkWork()
                val here = grouped[pageNumber]
                if (here == null) {
                    // A page nothing is drawn on may be damaged, and stays so.
                    outlineAccess.withNativePage(pageNumber, required = false) { PdfiumAnnotationNative.removeOwned(it, prefix) }
                    continue
                }
                document.openPage(pageNumber)?.use { page ->
                    val width = page.getPageWidthPoint()
                    val height = page.getPageHeightPoint()
                    val mapper = PageMapper(page, width, height)
                    outlineAccess.withNativePage(pageNumber) { pointer ->
                        PdfiumAnnotationNative.removeOwned(pointer, prefix)
                        here.forEach { (_, quote, rects) ->
                            checkWork()
                            val quads = rects.flatMap { rect ->
                                if (!rect.left.isFinite() || !rect.top.isFinite() || !rect.right.isFinite() || !rect.bottom.isFinite()) {
                                    throw IOException("Invalid PDF annotation bounds")
                                }
                                // Tall letters at the edge of a cropped page reach beyond it.
                                val left = rect.left.coerceIn(0f, width.toFloat())
                                val right = rect.right.coerceIn(0f, width.toFloat())
                                val top = rect.top.coerceIn(0f, height.toFloat())
                                val bottom = rect.bottom.coerceIn(0f, height.toFloat())
                                if (right <= left || bottom <= top) return@flatMap emptyList()
                                listOf(left to top, right to top, left to bottom, right to bottom)
                                    .flatMap { (x, y) -> mapper.toNative(x, y).let { listOf(it.x, it.y) } }
                            }.toFloatArray()
                            if (quads.isEmpty()) return@forEach
                            PdfiumAnnotationNative.addHighlight(pointer, "$prefix${quote.id}/$pageNumber",
                                quote.note?.takeIf { it.isNotBlank() } ?: quote.text, pdfAnnotationColor(quote.color), quads)
                        }
                    }
                } ?: throw IOException("Cannot open PDF annotation page")
            }
            val limit = maxOf(source.statSize.coerceAtLeast(0) * 2, 32L * 1024 * 1024).coerceAtMost(2L * 1024 * 1024 * 1024)
            ParcelFileDescriptor.AutoCloseOutputStream(target).use { output ->
                var written = 0L
                var failure: Throwable? = null
                val callback = object : PdfWriteCallback {
                    override fun WriteBlock(data: ByteArray?): Int = try {
                        checkWork()
                        if (data == null) throw IOException("Missing PDF output block")
                        written += data.size
                        if (written > limit) throw IOException("PDF annotation output is too large")
                        output.write(data)
                        1
                    } catch (error: Throwable) { failure = error; 0 }
                }
                val saved = document.saveAsCopy(callback, PdfDocument.FPDF_NO_INCREMENTAL)
                failure?.let { throw IOException("Could not save PDF annotations", it) }
                if (!saved) throw IOException("PDFium could not save PDF annotations")
                output.flush()
                output.fd.sync()
            }
        }
    }

    @Synchronized
    fun request(request: Bundle): Bundle = boundedWork { when (request.getInt(PdfTextProtocol.KEY_OPERATION, -1)) {
        PdfTextProtocol.OP_INFO -> {
            checkOpen()
            Bundle().apply { putInt(PdfTextProtocol.KEY_PAGE_COUNT, pageCount) }
        }
        PdfTextProtocol.OP_IMPORT_METADATA -> importMetadata()
        PdfTextProtocol.OP_OUTLINE -> {
            checkOpen()
            val outline = PdfiumCoreU.lock.withLockBlocking { readPdfOutline(outlineAccess, pageCount, ::checkWork) }
            PdfOutlineProtocol.encode(outline, pageCount)
        }
        PdfTextProtocol.OP_PAGE_SIZES -> Bundle().apply {
            putIntArray(PdfTextProtocol.KEY_SIZES, pageSizes(request.getInt(PdfTextProtocol.KEY_PAGE)))
        }
        PdfTextProtocol.OP_CONTENT -> PdfTextProtocol.encodePage(pageContent(
            request.getInt(PdfTextProtocol.KEY_PAGE),
            request.getInt(PdfTextProtocol.KEY_WIDTH),
            request.getInt(PdfTextProtocol.KEY_HEIGHT),
        ))
        PdfTextProtocol.OP_GLYPHS -> PdfTextProtocol.encodeGlyphs(
            glyphs(
                request.getInt(PdfTextProtocol.KEY_PAGE),
                request.getInt(PdfTextProtocol.KEY_WIDTH),
                request.getInt(PdfTextProtocol.KEY_HEIGHT),
            ),
            request.getInt(PdfTextProtocol.KEY_FIRST),
        )
        PdfTextProtocol.OP_SEARCH -> PdfTextProtocol.encodeMatches(search(
            request.getInt(PdfTextProtocol.KEY_PAGE),
            request.getInt(PdfTextProtocol.KEY_WIDTH),
            request.getInt(PdfTextProtocol.KEY_HEIGHT),
            request.getString(PdfTextProtocol.KEY_QUERY).orEmpty(),
        ))
        else -> throw IOException("Unknown PDF text request")
    } }

    /** Metadata and first-page art are available before the library record is committed. */
    private fun importMetadata(): Bundle {
        checkOpen()
        val properties = runCatching {
            val info = document.getDocumentMeta()
            mapOf(
                "Title" to info.title, "Author" to info.author,
                "Subject" to info.subject, "Keywords" to info.keywords,
                "Creator" to info.creator, "Producer" to info.producer,
                "CreationDate" to info.creationDate, "ModDate" to info.modDate,
            )
        }.getOrDefault(emptyMap())
        checkWork()
        // Cover failure must not discard successfully extracted metadata.
        val cover = runCatching {
            document.openPage(0)?.use { page ->
                val width = page.getPageWidthPoint()
                val height = page.getPageHeightPoint()
                if (width <= 0 || height <= 0) return@use null
                val scale = minOf(360f / width, 540f / height)
                val w = (width * scale).roundToInt().coerceIn(1, 360)
                val h = (height * scale).roundToInt().coerceIn(1, 540)
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.renderPageBitmap(bitmap, 0, 0, w, h, renderAnnot = false)
                    ByteArrayOutputStream().use { output ->
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) return@use null
                        output.toByteArray().takeIf { it.size <= PdfImportMetadata.MAX_COVER_BYTES }
                    }
                } finally { bitmap.recycle() }
            }
        }.getOrNull()
        return PdfImportMetadata.encode(properties, cover)
    }

    /**
     * Sizes from page [first] on, as many as one message may carry. PDFium takes them from the page
     * dictionaries: a page of pictures costs microseconds here and tens of milliseconds to open.
     */
    private fun pageSizes(first: Int): IntArray {
        checkOpen()
        if (first !in 0 until pageCount) throw IOException("Invalid PDF page number")
        val sizes = IntArray(minOf(pageCount - first, PdfTextProtocol.MAX_PAGE_SIZES_PER_MESSAGE) * 2)
        for (index in 0 until sizes.size / 2) {
            checkWork()
            val size = document.getPageSize(first + index, POINTS_PER_INCH)
            sizes[index * 2] = size.width
            sizes[index * 2 + 1] = size.height
        }
        return sizes
    }

    @Synchronized
    fun pageContent(page: Int, targetWidth: Int, targetHeight: Int): PdfTextPageData = boundedWork {
        val entry = getPage(page)
        val mapper = PageMapper(entry.page, targetWidth, targetHeight)
        if (entry.count == 0) return@boundedWork PdfTextPageData("", emptyList())
        val text = extractText(entry, 0, entry.count)
        PdfTextPageData(text, rangeRects(entry, mapper, 0, entry.count))
    }

    /** Every character with its box, in points of a page that is [width] by [height]. */
    @Synchronized
    fun glyphs(page: Int, width: Int, height: Int): PageGlyphs = boundedWork {
        checkOpen()
        if (page !in 0 until pageCount) throw IOException("Invalid PDF page number")
        if (width !in 1..MAX_PAGE_DIMENSION || height !in 1..MAX_PAGE_DIMENSION) throw IOException("Invalid PDF page dimensions")
        // A long page is asked for in parts, one after another.
        lastGlyphs?.takeIf { it.first == page && it.second.width == width.toFloat() && it.second.height == height.toFloat() }
            ?.let { return@boundedWork it.second }
        lateinit var values: FloatArray
        PdfiumCoreU.lock.withLockBlocking {
            outlineAccess.withNativePage(page) { pointer ->
                values = PdfiumTextNative.readCharacters(pointer, width, height, PdfTextProtocol.MAX_GLYPHS)
            }
        }
        val fields = PdfiumTextNative.FIELDS
        val count = values.size / fields
        PageGlyphs(
            width.toFloat(), height.toFloat(),
            codes = IntArray(count) { values[it * fields].toInt() },
            flags = ByteArray(count) { if (values[it * fields + 1] != 0f) PageGlyphs.GENERATED else 0 },
            boxes = FloatArray(count * 4) { values[it / 4 * fields + 2 + it % 4] },
        ).also { lastGlyphs = page to it }
    }

    @Synchronized
    fun search(page: Int, targetWidth: Int, targetHeight: Int, query: String): List<PdfTextMatchData> = boundedWork {
        val entry = getPage(page)
        val mapper = PageMapper(entry.page, targetWidth, targetHeight)
        if (query.isBlank() || entry.count == 0) return@boundedWork emptyList()
        if (query.length > PdfTextProtocol.MAX_QUERY_CHARS) throw IOException("PDF search query is too long")
        val matches = ArrayList<PdfTextMatchData>()
        var totalRects = 0
        // Empty flags means a case-insensitive native text search, including Unicode scripts.
        entry.text.findStart(query, emptySet(), 0)?.use { find ->
            while (matches.size < PdfTextProtocol.MAX_MATCHES && find.findNext()) {
                checkWork()
                val start = find.getSchResultIndex()
                val count = find.getSchCount()
                if (start < 0 || count <= 0 || start.toLong() + count > entry.count) {
                    throw IOException("Invalid native PDF text match")
                }
                val bounds = rangeRects(entry, mapper, start, count)
                if (bounds.isEmpty()) continue
                totalRects += bounds.size
                if (totalRects > PdfTextProtocol.MAX_SEARCH_RECTS) throw IOException("PDF search results are too large")
                matches.add(PdfTextMatchData(start, bounds))
            }
        }
        matches
    }

    private fun extractText(entry: TextPage, first: Int, count: Int): String {
        if (count > PdfTextProtocol.MAX_TEXT_CHARS) throw IOException("PDF text selection is too large")
        val text = entry.text.textPageGetText(first, count) ?: throw IOException("Cannot extract PDF text")
        checkWork()
        if (text.length > PdfTextProtocol.MAX_TEXT_CHARS) throw IOException("PDF text selection is too large")
        return text
    }

    private fun rangeRects(entry: TextPage, mapper: PageMapper, first: Int, count: Int): List<PdfTextRect> {
        val rectCount = entry.text.textPageCountRects(first, count)
        if (rectCount < 0) throw IOException("Cannot read PDF text bounds")
        if (rectCount > PdfTextProtocol.MAX_RECTS) throw IOException("PDF text has too many rectangles")
        return (0 until rectCount).mapNotNull { index ->
            checkWork()
            val nativeRect = entry.text.textPageGetRect(index) ?: throw IOException("Cannot read PDF text rectangle")
            mapper.rect(nativeRect)
        }
    }

    private fun getPage(page: Int): TextPage {
        checkOpen()
        checkWork()
        if (page !in 0 until pageCount) throw IOException("Invalid PDF page number")
        pages[page]?.let { return it }
        val opened = document.openPage(page) ?: throw IOException("Cannot open PDF text page")
        var text: PdfTextPage? = null
        val result = try {
            val openedText = opened.openTextPage()
            text = openedText
            val count = openedText.textPageCountChars()
            if (count !in 0..PdfTextProtocol.MAX_NATIVE_CHARS) {
                throw IOException("PDF page text exceeds the supported size")
            }
            checkWork()
            TextPage(opened, openedText, count)
        } catch (error: Throwable) {
            runCatching { text?.close() }
            runCatching { opened.close() }
            throw error
        }
        pages[page] = result
        if (pages.size > MAX_CACHED_PAGES) {
            val oldest = pages.entries.iterator().next()
            pages.remove(oldest.key)
            runCatching { oldest.value.close() }
        }
        return result
    }

    private fun checkOpen() {
        if (closed) throw IOException("PDF text document is closed")
    }

    private inline fun <T> boundedWork(maxWorkNanos: Long = MAX_WORK_NANOS, action: () -> T): T {
        val previousDeadline = deadlineNanos
        deadlineNanos = minOf(previousDeadline, System.nanoTime() + maxWorkNanos)
        try {
            checkWork()
            return action().also { checkWork() }
        } finally {
            deadlineNanos = previousDeadline
        }
    }

    /** A native call finishes before cancellation is observed; its handle is never freed mid-call. */
    private fun checkWork() {
        if (isCancelled() || Thread.currentThread().isInterrupted) throw IOException("PDF text operation cancelled")
        if (System.nanoTime() > deadlineNanos) throw IOException("PDF text operation exceeded its time limit")
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        pages.values.forEach { runCatching { it.close() } }
        pages.clear()
        lastGlyphs = null
        try { document.close() } finally { source.close() }
    }

    private class TextPage(val page: PdfPage, val text: PdfTextPage, val count: Int) : Closeable {
        override fun close() {
            try { text.close() } finally { page.close() }
        }
    }

    /** PDFium's own transform handles inherited page rotation, crop boxes, and nonzero origins. */
    private class PageMapper(private val page: PdfPage, val width: Int, val height: Int) {
        init {
            if (width !in 1..MAX_PAGE_DIMENSION || height !in 1..MAX_PAGE_DIMENSION) {
                throw IOException("Invalid PDF page dimensions")
            }
        }

        fun toNative(x: Float, y: Float): PointF = page.mapDeviceCoordsToPage(
            0, 0, width * MAPPING_SCALE, height * MAPPING_SCALE, 0,
            (x * MAPPING_SCALE).roundToInt(), (y * MAPPING_SCALE).roundToInt(),
        )

        fun rect(rect: RectF): PdfTextRect? {
            if (!rect.left.isFinite() || !rect.top.isFinite() ||
                !rect.right.isFinite() || !rect.bottom.isFinite()) throw IOException("Invalid native PDF text rectangle")
            val points = arrayOf(
                nativePoint(rect.left, rect.top), nativePoint(rect.right, rect.top),
                nativePoint(rect.right, rect.bottom), nativePoint(rect.left, rect.bottom),
            )
            val left = points.minOf { it.x }.coerceIn(0f, width.toFloat())
            val top = points.minOf { it.y }.coerceIn(0f, height.toFloat())
            val right = points.maxOf { it.x }.coerceIn(0f, width.toFloat())
            val bottom = points.maxOf { it.y }.coerceIn(0f, height.toFloat())
            return if (right > left && bottom > top) PdfTextRect(left, top, right, bottom) else null
        }

        private fun nativePoint(x: Float, y: Float): PointF {
            val point = page.mapPageCoordsToDevice(
                0, 0, width * MAPPING_SCALE, height * MAPPING_SCALE, 0, x.toDouble(), y.toDouble(),
            )
            return PointF(point.x.toFloat() / MAPPING_SCALE, point.y.toFloat() / MAPPING_SCALE)
        }
    }

    private companion object {
        const val MAX_CACHED_PAGES = 8
        const val POINTS_PER_INCH = 72
        const val MAX_PAGE_DIMENSION = 1_000_000
        const val MAPPING_SCALE = 8
        const val MAX_WORK_NANOS = 10_000_000_000L
        const val MAX_ANNOTATION_WORK_NANOS = 60_000_000_000L
        const val ANNOTATION_PAGE_NANOS = 200_000_000L
        const val MAX_LONG_ANNOTATION_WORK_NANOS = 600_000_000_000L
    }
}

/**
 * Version-pinned bridge for PDFiumAndroidKt 2.0.3's public injection contracts. Capturing the
 * descriptor-open result keeps the existing locked PdfDocument ownership for every other call;
 * no second document or reflection is needed. Its pointer never leaves this worker. Outline
 * calls require the same global wrapLock used by PdfDocument and this engine's lifetime monitor.
 */
private class PdfiumOutlineAccess : PdfOutlineSource {
    private var documentPointer = 0L
    private val nativeDocument = defaultNativeFactory.getNativeDocument()
    private val nativePage = defaultNativeFactory.getNativePage()
    val factory: NativeFactory = object : NativeFactory by defaultNativeFactory {
        override fun getNativeCore(): NativeCoreContract {
            val delegate = defaultNativeFactory.getNativeCore()
            return object : NativeCoreContract by delegate {
                override fun openDocument(fd: Int, password: String?): Long =
                    delegate.openDocument(fd, password).also { documentPointer = it }
            }
        }
    }

    override fun firstChild(bookmark: Long): Long =
        nativeDocument.getFirstChildBookmark(documentPointer, bookmark)

    override fun nextSibling(bookmark: Long): Long =
        nativeDocument.getSiblingBookmark(documentPointer, bookmark)

    override fun title(bookmark: Long): String = nativeDocument.getBookmarkTitle(bookmark)

    override fun pageIndex(bookmark: Long): Long = nativeDocument.getBookmarkDestIndex(documentPointer, bookmark)

    /** NativeDocument understands its own opaque document wrapper and returns a real FPDF_PAGE. */
    fun withNativePage(page: Int, required: Boolean = true, action: (Long) -> Unit) {
        val pointer = nativeDocument.loadPage(documentPointer, page)
        if (pointer == 0L && !required) return
        if (pointer == 0L) throw IOException("Cannot load PDF annotation page")
        try { action(pointer) } finally { nativePage.closePage(pointer) }
    }
}
