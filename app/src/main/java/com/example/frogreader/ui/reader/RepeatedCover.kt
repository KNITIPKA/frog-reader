package com.example.frogreader.ui.reader

import android.graphics.BitmapFactory
import com.example.frogreader.data.BookCoverOptimizer
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.parser.EpubArchiveImageRef
import java.io.File
import java.util.Base64
import kotlin.math.abs

/**
 * The reader opens a book with its cover, and most books begin with a page of their own that shows the same
 * picture. That picture keeps its place among the items, which saved places count, but is not shown again.
 */
internal fun repeatedCoverIndex(cover: ReaderItem?, elements: List<ContentElement>): Int? {
    val shown = (cover?.element as? ContentElement.Image)?.path ?: return null
    val first = elements.indexOfFirst { it !is ContentElement.Spacer }
    val image = elements.getOrNull(first) as? ContentElement.Image ?: return null
    return first.takeIf { image.mermaidSource == null && CoverComparison.same(shown, image.path) }
}

/** True for a source leaf that keeps its place in the book but is not drawn in it. */
internal fun ReaderItem.isLeftOut(bookStyles: Boolean): Boolean =
    repeatsCover || suppressedByPublisherFloat && bookStyles

/** The library keeps a smaller copy of the cover, so the pictures are compared and not only their files. */
private object CoverComparison {
    private const val SIDE = 16
    private const val CELL_PIXELS = 12
    private const val ASPECT_TOLERANCE = .02f
    /** Compressing a picture again changes it by one or two levels of 255. */
    private const val LEVEL_TOLERANCE = 8
    private const val MAX_ENTRIES = 16
    private const val DATA_MARK = ";base64,"
    private val DRAWN = Regex("<(?:\\w+:)?(?:path|text|rect|circle|ellipse|line|polygon|polyline|use)\\b", RegexOption.IGNORE_CASE)

    private data class Question(val cover: String, val image: String, val length: Long, val modified: Long)

    private val answers = object : LinkedHashMap<Question, Boolean>(MAX_ENTRIES, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Question, Boolean>?) = size > MAX_ENTRIES
    }

    fun same(cover: String, image: String): Boolean {
        val file = EpubArchiveImageRef.parse(image)?.epubFile ?: File(image)
        val key = Question(cover, image, file.length(), file.lastModified())
        synchronized(answers) { answers[key] }?.let { return it }
        val answer = runCatching { compare(cover, image) }.getOrDefault(false)
        synchronized(answers) { answers[key] = answer }
        return answer
    }

    private fun compare(cover: String, image: String): Boolean {
        val aspect = imageAspectRatio(cover)
        val other = imageAspectRatio(image)
        if (aspect != null && other != null && abs(aspect - other) > aspect * ASPECT_TOLERANCE) return false
        val coverBytes = wrappedPicture(File(cover).readBytes())
        val imageBytes = wrappedPicture(EpubArchiveImageRef.parse(image)?.let { EpubArchiveImageRef.readBytes(it) }
            ?: File(image).takeIf(File::isFile)?.readBytes() ?: return false)
        if (coverBytes.contentEquals(imageBytes)) return coverBytes.isNotEmpty()
        val a = sample(coverBytes) ?: return false
        val b = sample(imageBytes) ?: return false
        val difference = a.indices.sumOf { abs(a[it] - b[it]) }
        return difference <= LEVEL_TOLERANCE * a.size
    }

    /** Many cover pages are a drawing that holds nothing but the picture; then this is the picture. */
    private fun wrappedPicture(bytes: ByteArray): ByteArray {
        if (!BookCoverOptimizer.looksLikeSvg(bytes)) return bytes
        val markup = bytes.toString(Charsets.ISO_8859_1)
        val start = markup.indexOf(DATA_MARK).takeIf { it >= 0 && it == markup.lastIndexOf(DATA_MARK) } ?: return bytes
        val end = markup.indexOfAny(charArrayOf('"', '\''), start).takeIf { it > 0 } ?: return bytes
        val around = markup.substring(0, start) + markup.substring(end)
        if (DRAWN.containsMatchIn(around)) return bytes
        return runCatching { Base64.getMimeDecoder().decode(markup.substring(start + DATA_MARK.length, end)) }.getOrDefault(bytes)
    }

    /** The picture averaged down to a small square, three channels to a cell. */
    private fun sample(bytes: ByteArray): IntArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val shortest = minOf(bounds.outWidth, bounds.outHeight)
        if (shortest < SIDE) return null
        var step = 1
        while (shortest / (step * 2) >= SIDE * CELL_PIXELS) step *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = step }) ?: return null
        val width = bitmap.width
        val height = bitmap.height
        val sums = LongArray(SIDE * SIDE * 3)
        val counts = IntArray(SIDE * SIDE)
        val row = IntArray(width)
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                val cell = y * SIDE / height * SIDE + x * SIDE / width
                val color = row[x]
                counts[cell]++
                sums[cell * 3] += (color shr 16 and 0xFF).toLong()
                sums[cell * 3 + 1] += (color shr 8 and 0xFF).toLong()
                sums[cell * 3 + 2] += (color and 0xFF).toLong()
            }
        }
        bitmap.recycle()
        return IntArray(sums.size) { (sums[it] / counts[it / 3].coerceAtLeast(1)).toInt() }
    }
}
