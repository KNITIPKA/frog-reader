@file:kotlinx.serialization.UseSerializers(ParsedAnnotatedStringSerializer::class)

package com.example.frogreader.data.model

import androidx.compose.ui.text.AnnotatedString
import kotlinx.serialization.Serializable

/** Border patterns the native publisher-layout renderer can reproduce. */
@Serializable
enum class PublisherBorderStyle {
    NONE,
    SOLID,
    DASHED,
    DOTTED,
    DOUBLE,
}

/** One physical edge of a publisher-authored box. */
@Serializable
data class PublisherBorderSide(
    val widthEm: Float,
    val colorArgb: Int,
    val style: PublisherBorderStyle,
    /** Unspecified/currentColor border follows the effective reader ink. */
    val usesCurrentColor: Boolean = false,
)

/**
 * Native, deliberately bounded subset of the CSS box model.
 *
 * Every edge is physical. Logical CSS properties are resolved against the
 * element direction before this model is built, so pagination and painting
 * never have to repeat cascade or bidi decisions. Percent widths and
 * horizontal percentage insets remain fractions of the containing block;
 * other retained lengths are normalized to reader-root em after resolving
 * element-relative `em`/`ch`/`ex` against the element's computed font size.
 */
@Serializable
@InternedFrbStyle
data class PublisherBoxStyle(
    val marginTopEm: Float = 0f,
    val marginRightEm: Float = 0f,
    val marginRightFrac: Float = 0f,
    val marginBottomEm: Float = 0f,
    val marginLeftEm: Float = 0f,
    val marginLeftFrac: Float = 0f,
    val paddingTopEm: Float = 0f,
    val paddingRightEm: Float = 0f,
    val paddingRightFrac: Float = 0f,
    val paddingBottomEm: Float = 0f,
    val paddingLeftEm: Float = 0f,
    val paddingLeftFrac: Float = 0f,
    val backgroundColorArgb: Int? = null,
    val borderTop: PublisherBorderSide? = null,
    val borderRight: PublisherBorderSide? = null,
    val borderBottom: PublisherBorderSide? = null,
    val borderLeft: PublisherBorderSide? = null,
    val widthFrac: Float? = null,
    val widthEm: Float? = null,
    /** An auto-width inline-block uses its content width within the column. */
    val shrinkToFit: Boolean = false,
    /** First-line overhang lets verse padding use the full available width. */
    val hangingIndentEm: Float = 0f,
    /** A group of authored verse lines fits as a unit on a narrow column. */
    val fitTextFlow: Boolean = false,
    /** Alignment of this box itself, independent from its text alignment. */
    val horizontalAlign: PublisherBoxAlign = PublisherBoxAlign.START,
    val breakInsideAvoid: Boolean = false,
    /** Forced page boundaries apply to images and empty boxes as well as text. */
    val pageBreakBefore: Boolean = false,
    val pageBreakAfter: Boolean = false,
    /** Retained for intentionally empty spacing blocks. */
    val minHeightEm: Float? = null,
    /** Affine viewport height; kept separate from the reader's em scale. */
    val minHeightViewportFrac: Float? = null,
    val minHeightOffsetEm: Float = 0f,
    val centerContentVertically: Boolean = false,
    val borderBox: Boolean = false,
    /** Maximum inline size is a cap, independent of width and shrink-to-fit. */
    val maxWidthEm: Float? = null,
    val maxWidthFrac: Float? = null,
) {
    val isDefault: Boolean
        get() = this == DEFAULT

    /**
     * What a book may decide about its pages as a whole. The side margins belong to the reader, who
     * sets them in the panel: together with those of the book they leave a narrow strip of text. Only
     * a page with a color of its own needs some room between its edge and the text.
     */
    fun ofPage() = PublisherBoxStyle(
        backgroundColorArgb = backgroundColorArgb,
        paddingLeftEm = if (backgroundColorArgb != null) 1f else 0f,
        paddingRightEm = if (backgroundColorArgb != null) 1f else 0f,
        marginTopEm = marginTopEm,
        marginBottomEm = marginBottomEm,
        paddingTopEm = paddingTopEm,
        paddingBottomEm = paddingBottomEm,
        pageBreakBefore = pageBreakBefore,
        pageBreakAfter = pageBreakAfter,
        minHeightEm = minHeightEm,
        minHeightViewportFrac = minHeightViewportFrac,
        minHeightOffsetEm = minHeightOffsetEm,
        centerContentVertically = centerContentVertically,
    )

    companion object {
        val DEFAULT = PublisherBoxStyle()
    }
}

@Serializable
enum class PublisherBoxAlign { START, CENTER, END }

@Serializable
enum class PublisherFloatSide { LEFT, RIGHT }

@Serializable
enum class PublisherClear { NONE, LEFT, RIGHT, BOTH }

/** Semantic box variants carried by [PublisherBoxSpan.boxMeta] for Markdown content. */
@Serializable
enum class MarkdownBoxKind {
    PROPERTIES,
    CALLOUT,
    DETAILS,
    CODE_BLOCK,
    EMBED_CARD,
}

/** One YAML frontmatter key/value entry inside a [MarkdownBoxKind.PROPERTIES] card. */
@Serializable
data class MarkdownPropertyEntry(
    val key: String,
    val value: String,
    val valueType: String = "text",
)

/**
 * Semantic metadata for Markdown boxes (callouts, collapsible `<details>`,
 * YAML frontmatter properties, fenced code blocks, and deferred embed cards)
 * layered onto [PublisherBoxSpan] without introducing new [ContentElement]
 * coordinates.
 */
@Serializable
data class MarkdownBoxMeta(
    val kind: MarkdownBoxKind,
    val calloutType: String? = null,
    val title: AnnotatedString? = null,
    val collapsible: Boolean = false,
    val defaultFolded: Boolean = false,
    val codeLanguage: String? = null,
    val rawCopyText: String? = null,
    val embedTarget: String? = null,
    val embedKind: String? = null,
    val properties: List<MarkdownPropertyEntry> = emptyList(),
)

/**
 * One publisher box over a half-open range of semantic leaf elements.
 *
 * Spans do not consume an element index. Siblings must be disjoint and
 * descendants properly nested, which lets the reader derive a box tree while
 * progress, search, selection and anchors keep using the existing flat leaf
 * coordinates. [drawStart] and [drawEnd] distinguish a complete box from a
 * continuation created when an EPUB document is sliced at a navigation
 * boundary.
 */
@Serializable
data class PublisherBoxSpan(
    val id: String,
    val parentId: String? = null,
    val startElement: Int,
    val endElementExclusive: Int,
    val style: PublisherBoxStyle = PublisherBoxStyle.DEFAULT,
    val floatSide: PublisherFloatSide? = null,
    val clear: PublisherClear = PublisherClear.NONE,
    val drawStart: Boolean = true,
    val drawEnd: Boolean = true,
    val boxMeta: MarkdownBoxMeta? = null,
) {
    init {
        require(id.isNotBlank()) { "Publisher box id must not be blank" }
        require(parentId != id) { "Publisher box cannot parent itself" }
        require(startElement >= 0) { "Publisher box start must be non-negative" }
        require(endElementExclusive >= startElement) {
            "Publisher box end must not precede its start"
        }
        if (endElementExclusive == startElement) {
            require(clear != PublisherClear.NONE) {
                "Only a clear marker may have an empty leaf range"
            }
            require(style.isDefault && floatSide == null && boxMeta == null) {
                "An empty clear marker cannot carry decoration, float or metadata"
            }
        }
    }

    /** True when this box contains at least one leaf in [start, endExclusive). */
    fun intersects(start: Int, endExclusive: Int): Boolean {
        require(start >= 0) { "Slice start must be non-negative" }
        require(endExclusive >= start) { "Slice end must not precede its start" }
        return if (startElement == endElementExclusive) {
            startElement >= start && startElement < endExclusive
        } else {
            startElement < endExclusive && endElementExclusive > start
        }
    }

    /**
     * Intersects this box with [start, endExclusive) and rebases it to that
     * slice's zero-based leaf coordinates. Null means the two ranges do not
     * overlap. Original outer edges are painted only when the slice contains
     * them; continuation fragments retain side decoration through [style].
     */
    fun sliceTo(
        start: Int,
        endExclusive: Int,
        destinationOffset: Int = 0,
    ): PublisherBoxSpan? {
        require(start >= 0) { "Slice start must be non-negative" }
        require(endExclusive >= start) { "Slice end must not precede its start" }
        require(destinationOffset >= 0) { "Destination offset must be non-negative" }
        if (!intersects(start, endExclusive)) return null

        if (startElement == endElementExclusive) {
            val rebased = startElement - start + destinationOffset
            return copy(startElement = rebased, endElementExclusive = rebased)
        }

        val includesStart = start <= startElement
        val includesEnd = endExclusive >= endElementExclusive
        return copy(
            startElement = maxOf(startElement, start) - start + destinationOffset,
            endElementExclusive = minOf(endElementExclusive, endExclusive) - start +
                destinationOffset,
            clear = if (includesStart) clear else PublisherClear.NONE,
            drawStart = drawStart && includesStart,
            drawEnd = drawEnd && includesEnd,
        )
    }
}

/** Slice and rebase every publisher box that intersects the requested leaf range. */
fun List<PublisherBoxSpan>.slicePublisherBoxes(
    start: Int,
    endExclusive: Int,
): List<PublisherBoxSpan> = slicePublisherBoxSpans(this, start, endExclusive)

/**
 * Intersect publisher boxes with one source leaf range and place the clipped
 * result at [destinationOffset]. Parent links are retained only when that
 * parent also survives the slice, preventing dangling hierarchy references.
 */
fun slicePublisherBoxSpans(
    spans: List<PublisherBoxSpan>,
    startElement: Int,
    endElementExclusive: Int,
    destinationOffset: Int = 0,
): List<PublisherBoxSpan> {
    require(startElement >= 0) { "Slice start must be non-negative" }
    require(endElementExclusive >= startElement) {
        "Slice end must not precede its start"
    }
    require(destinationOffset >= 0) { "Destination offset must be non-negative" }
    val sliced = spans.mapNotNull {
        it.sliceTo(startElement, endElementExclusive, destinationOffset)
    }
    if (sliced.isEmpty()) return emptyList()
    val retainedIds = sliced.asSequence().map(PublisherBoxSpan::id).toHashSet()
    return sliced.map { span ->
        span.takeIf { it.parentId == null || it.parentId in retainedIds }
            ?: span.copy(parentId = null)
    }
}
