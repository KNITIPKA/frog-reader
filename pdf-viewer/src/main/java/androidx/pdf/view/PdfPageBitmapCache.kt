/* Copyright 2026 FrogReader contributors. Licensed under the Apache License, Version 2.0. */
package androidx.pdf.view

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.annotation.RestrictTo
import androidx.pdf.PdfDocument
import kotlin.math.abs

/**
 * Bounded session-wide LRU cache of rendered full-page PDF bitmaps.
 *
 * Shared across Scroll and Pages viewports for the same opened [PdfDocument] so switching
 * reading modes or returning to a recently viewed page reuses existing pixels immediately
 * without another IPC render. Evicted entries simply drop references and are never recycled
 * underneath an active hardware render thread.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public class PdfPageBitmapCache(private val maxBytes: Long = DEFAULT_MAX_BYTES) {
    public data class Entry(val bitmap: Bitmap, val scale: Float)

    private data class Key(val pageIndex: Int, val width: Int, val height: Int)
    private data class Stored(val bitmap: Bitmap, val scale: Float, val bytes: Long)

    private val lock = Any()
    private val entries = LinkedHashMap<Key, Stored>(16, 0.75f, true)
    private var totalBytes = 0L

    public fun getExact(pageIndex: Int, width: Int, height: Int): Entry? = synchronized(lock) {
        if (maxBytes <= 0L || width <= 0 || height <= 0) return null
        val directKey = Key(pageIndex, width, height)
        entries[directKey]?.let { stored ->
            if (!stored.bitmap.isRecycled) return Entry(stored.bitmap, stored.scale)
            removeLocked(directKey)
        }
        // Allow ±2px rounding tolerance between Scroll and Pages fit calculations.
        val nearKey = entries.keys.firstOrNull { key ->
            key.pageIndex == pageIndex &&
                abs(key.width - width) <= 2 &&
                abs(key.height - height) <= 2
        } ?: return null
        val stored = entries[nearKey] ?: return null
        if (stored.bitmap.isRecycled) {
            removeLocked(nearKey)
            return null
        }
        Entry(stored.bitmap, stored.scale)
    }

    public fun getBest(pageIndex: Int): Entry? = synchronized(lock) {
        if (maxBytes <= 0L) return null
        var bestKey: Key? = null
        var bestPixels = -1L
        val stale = mutableListOf<Key>()
        for ((key, stored) in entries) {
            if (key.pageIndex != pageIndex) continue
            if (stored.bitmap.isRecycled) {
                stale += key
                continue
            }
            val pixels = key.width.toLong() * key.height
            if (pixels > bestPixels) {
                bestPixels = pixels
                bestKey = key
            }
        }
        stale.forEach(::removeLocked)
        val chosen = bestKey ?: return null
        val stored = entries[chosen] ?: return null
        Entry(stored.bitmap, stored.scale)
    }

    public fun put(pageIndex: Int, bitmap: Bitmap, scale: Float) {
        if (maxBytes <= 0L || pageIndex < 0 || !scale.isFinite() || scale <= 0f || bitmap.isRecycled) return
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return
        val bytes = maxOf(
            runCatching { bitmap.allocationByteCount.toLong() }.getOrDefault(0L),
            width.toLong() * height * 4L,
        )
        // Never let a single oversized raster evict the rest of the working set.
        if (bytes <= 0L || bytes > maxBytes / 2L) return
        val key = Key(pageIndex, width, height)
        synchronized(lock) {
            entries.remove(key)?.let { totalBytes -= it.bytes }
            entries[key] = Stored(bitmap, scale, bytes)
            totalBytes += bytes
            trimLocked()
        }
    }

    public fun invalidatePage(pageIndex: Int) {
        synchronized(lock) {
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key.pageIndex == pageIndex) {
                    totalBytes -= entry.value.bytes
                    iterator.remove()
                }
            }
        }
    }

    public fun clear() {
        synchronized(lock) {
            entries.clear()
            totalBytes = 0L
        }
    }

    public fun containsBitmap(bitmap: Bitmap): Boolean = synchronized(lock) {
        entries.values.any { it.bitmap === bitmap }
    }

    internal val currentBytes: Long
        get() = synchronized(lock) { totalBytes }

    private fun removeLocked(key: Key) {
        entries.remove(key)?.let { totalBytes -= it.bytes }
    }

    private fun trimLocked() {
        val iterator = entries.entries.iterator()
        while (totalBytes > maxBytes && iterator.hasNext()) {
            val eldest = iterator.next()
            totalBytes -= eldest.value.bytes
            iterator.remove()
        }
    }

    public companion object {
        public const val DEFAULT_MAX_BYTES: Long = 32L * 1024 * 1024
        internal val EMPTY: PdfPageBitmapCache = PdfPageBitmapCache(0L)
    }
}

/**
 * Optional session cache exposed by a [PdfDocument] wrapper so [PdfView], [PageLayoutManager],
 * and [BitmapFetcher] can synchronously seed cached dimensions and rendered full-page bitmaps.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public interface PdfSharedCacheDocument {
    public val bitmapCache: PdfPageBitmapCache
    public fun cachePageIndex(localPageNum: Int): Int = localPageNum
    public fun cachedPageInfo(localPageNum: Int): PdfDocument.PageInfo? = null

    /** Told before anything is asked for these pages, so that the document can serve them first. */
    public fun onVisiblePagesChanged(pages: IntRange) {}
}

/**
 * Initial viewport target supplied before [PdfView.pdfDocument] is attached so the viewer can
 * lay out and render the destination page directly instead of rendering page 0 first.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public data class PdfInitialViewport(
    val pageIndex: Int = 0,
    val x: Float? = null,
    val y: Float? = null,
    val zoom: Float? = null,
    val fitWholePage: Boolean = false,
    val fallbackPageWidth: Int = 0,
    val fallbackPageHeight: Int = 0,
)

/**
 * Computes the unscaled viewport-coordinate page rectangle for a loading placeholder before
 * the sheet's own [PdfDocument.PageInfo] arrives, preserving its aspect ratio.
 */
internal fun computeFallbackPageRect(
    viewportWidth: Float,
    viewportHeight: Float,
    pageWidth: Int,
    pageHeight: Int,
    fitWholePage: Boolean,
    out: RectF,
): Boolean {
    if (viewportWidth <= 0f || viewportHeight <= 0f || pageWidth <= 0 || pageHeight <= 0) {
        out.setEmpty()
        return false
    }
    val pw = pageWidth.toFloat()
    val ph = pageHeight.toFloat()
    if (fitWholePage) {
        val scale = minOf(viewportWidth / pw, viewportHeight / ph)
        val drawWidth = pw * scale
        val drawHeight = ph * scale
        val left = (viewportWidth - drawWidth) / 2f
        val top = (viewportHeight - drawHeight) / 2f
        out.set(left, top, left + drawWidth, top + drawHeight)
    } else {
        val scale = viewportWidth / pw
        val drawHeight = ph * scale
        val top = if (drawHeight < viewportHeight) (viewportHeight - drawHeight) / 2f else 0f
        out.set(0f, top, viewportWidth, top + drawHeight)
    }
    return true
}

/** Optional host hook provided by a themed [android.content.Context] wrapper around [PdfView]. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public interface PdfViewHostConfig {
    public fun initialViewport(): PdfInitialViewport? = null
    public fun pageColorStyle(): PdfPageColorStyle = PdfPageColorStyle.Default
    /** One finger then moves a zoomed page only up and down. Two fingers still move it anywhere. */
    public fun isSidewaysPanLocked(): Boolean = false
}
