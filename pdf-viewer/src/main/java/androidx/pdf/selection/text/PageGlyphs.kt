package androidx.pdf.selection.text

/**
 * Every character of a page as the document stores it: in the order it was written into the file,
 * which is often not the order it is read in, with the box each character is drawn in.
 *
 * Boxes are left, top, right, bottom in page points, the origin at the top left corner. They are
 * the full height of the font, so characters of one line share a top and a bottom.
 */
public class PageGlyphs(
    public val width: Float,
    public val height: Float,
    public val codes: IntArray,
    /** [GENERATED] marks spaces and line breaks the engine added, which have no real box. */
    public val flags: ByteArray,
    public val boxes: FloatArray,
) {
    init {
        require(flags.size == codes.size && boxes.size == codes.size * 4) { "Glyph arrays disagree" }
    }

    public val size: Int get() = codes.size

    public companion object {
        public const val GENERATED: Byte = 1
    }
}

/** Implemented by documents that can say where every character of a page is. */
public interface PageTextSource {
    /** Null when the page has no characters, such as a scan. Fails when they could not be read. */
    public suspend fun pageText(page: Int): PageText?

    /** Somebody tried to select on a page whose text could not be read. */
    public fun onTextUnavailable() {}
}

/** A half-open run of characters in reading order. */
public data class TextSpan(val start: Int, val end: Int) {
    val isEmpty: Boolean get() = end <= start

    public fun union(other: TextSpan): TextSpan = TextSpan(minOf(start, other.start), maxOf(end, other.end))
}

/** A plain rectangle: this package stays free of Android classes so that it runs in ordinary tests. */
public data class TextBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    internal fun union(o: TextBox) = TextBox(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))
}

internal fun overlap(a0: Float, a1: Float, b0: Float, b1: Float): Float = minOf(a1, b1) - maxOf(a0, b0)

/** How far [value] is outside of the range, 0 inside it. */
internal fun outside(value: Float, from: Float, to: Float): Float = when {
    value < from -> from - value
    value > to -> value - to
    else -> 0f
}

/**
 * Which way the letters of a line follow each other. Everything is laid out in upright
 * coordinates, where a line always runs along x and the next line is always below it.
 */
internal enum class Direction {
    ACROSS, DOWN, UP;

    fun upright(b: TextBox, pageWidth: Float, pageHeight: Float): TextBox = when (this) {
        ACROSS -> b
        DOWN -> TextBox(b.top, pageWidth - b.right, b.bottom, pageWidth - b.left)
        UP -> TextBox(pageHeight - b.bottom, b.left, pageHeight - b.top, b.right)
    }

    fun page(b: TextBox, pageWidth: Float, pageHeight: Float): TextBox = when (this) {
        ACROSS -> b
        DOWN -> TextBox(pageWidth - b.bottom, b.left, pageWidth - b.top, b.right)
        UP -> TextBox(b.top, pageHeight - b.right, b.bottom, pageHeight - b.left)
    }

    fun uprightX(x: Float, y: Float, pageHeight: Float): Float = when (this) {
        ACROSS -> x
        DOWN -> y
        UP -> pageHeight - y
    }

    fun uprightY(x: Float, y: Float, pageWidth: Float): Float = when (this) {
        ACROSS -> y
        DOWN -> pageWidth - x
        UP -> x
    }
}
