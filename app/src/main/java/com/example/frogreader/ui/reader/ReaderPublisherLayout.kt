package com.example.frogreader.ui.reader

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import com.example.frogreader.data.model.PublisherBoxSpan
import com.example.frogreader.data.model.PublisherBoxStyle
import com.example.frogreader.data.model.PublisherClear
import com.example.frogreader.data.model.PublisherFloatSide
import com.example.frogreader.data.parser.LanguageTag

/**
 * One structural CSS box as it applies to a single semantic reader item.
 *
 * The source model stores half-open ranges so parsing can retain a real box
 * tree without changing search/progress coordinates.  Reader surfaces work a
 * leaf at a time, therefore this small fragment records which physical edges
 * belong to this leaf. Page-level splitting narrows those flags once more.
 */
data class ReaderPublisherBox(
    val id: String,
    val parentId: String?,
    val style: PublisherBoxStyle,
    val floatSide: PublisherFloatSide?,
    val startsAtElement: Boolean,
    val endsAtElement: Boolean,
    /** Shared source content for measuring an auto-width inline-block. */
    val inlineContent: PublisherInlineContent? = null,
    /** Optional semantic Markdown metadata (Properties, EmbedCard, Callout, Details, CodeBlock). */
    val boxMeta: MarkdownBoxMeta? = null,
)

/** A semantic item rendered inside a figure-like CSS float. */
data class ReaderPublisherFloatContent(
    val sourceItemIndex: Int,
    val element: ContentElement,
    val publisherBoxes: List<ReaderPublisherBox> = emptyList(),
)

/**
 * A bounded native representation of an arbitrary figure-like float subtree.
 *
 * Source items remain in the flat book stream (and therefore keep anchors,
 * search results, selection offsets and progress stable), but have zero
 * normal-flow height while this composite is active. Unsupported float
 * contents are deliberately left in normal flow instead of being discarded.
 */
data class ReaderPublisherFloat(
    val side: PublisherFloatSide,
    val style: PublisherBoxStyle,
    val contents: List<ReaderPublisherFloatContent>,
)

internal data class PlannedPublisherFloatContent(
    val sourceElementIndex: Int,
    val element: ContentElement,
    val publisherBoxes: List<ReaderPublisherBox> = emptyList(),
)

internal data class PlannedPublisherFloat(
    val side: PublisherFloatSide,
    val style: PublisherBoxStyle,
    val contents: List<PlannedPublisherFloatContent>,
)

internal class PublisherChapterPlan(
    val boxesByElement: List<List<ReaderPublisherBox>>,
    val clearBefore: List<PublisherClear>,
    val floatByTarget: Map<Int, PlannedPublisherFloat>,
    val suppressedElements: Set<Int>,
    /** By target: the end of the paragraphs that may flow around the float together with it. */
    val floatFollowersEnd: Map<Int, Int> = emptyMap(),
)

/**
 * Converts source spans into leaf fragments and safely recognises the common
 * EPUB textbook pattern `float { image; caption... } + paragraph`.
 *
 * This is intentionally structural: it never inspects class names or book
 * titles. A float is collapsed only when all of its leaves are renderable by
 * the native figure column and the immediately following leaf is a paragraph
 * in the same parent box. Everything else keeps the lossless block fallback.
 */
internal fun planPublisherChapter(
    elements: List<ContentElement>,
    spans: List<PublisherBoxSpan>,
): PublisherChapterPlan {
    if (elements.isEmpty()) {
        return PublisherChapterPlan(emptyList(), emptyList(), emptyMap(), emptySet())
    }

    val spanById = spans.associateBy(PublisherBoxSpan::id)
    val depthCache = HashMap<String, Int>()
    fun depth(span: PublisherBoxSpan): Int = depthCache.getOrPut(span.id) {
        var result = 0
        var parent = span.parentId
        val seen = HashSet<String>()
        while (parent != null && seen.add(parent)) {
            val parentSpan = spanById[parent] ?: break
            result++
            parent = parentSpan.parentId
            if (result >= MAX_PUBLISHER_BOX_DEPTH) break
        }
        result
    }

    // Sort once and sweep the half-open intervals. Scanning/sorting every
    // source span for every leaf made long books with verse/panels quadratic.
    val orderedSpans = spans.filter { it.startElement < it.endElementExclusive }
        .sortedWith(
            compareBy<PublisherBoxSpan> { depth(it) }
                .thenBy(PublisherBoxSpan::startElement)
                .thenByDescending(PublisherBoxSpan::endElementExclusive),
        )
    val starts = HashMap<Int, MutableList<Int>>()
    val ends = HashMap<Int, MutableList<Int>>()
    orderedSpans.forEachIndexed { order, span ->
        starts.getOrPut(span.startElement) { mutableListOf() }.add(order)
        ends.getOrPut(span.endElementExclusive) { mutableListOf() }.add(order)
    }
    val active = java.util.TreeMap<Int, PublisherBoxSpan>()
    val boxesByElement = List(elements.size) { elementIndex ->
        ends[elementIndex]?.forEach(active::remove)
        starts[elementIndex]?.forEach { order -> active[order] = orderedSpans[order] }
        active.values.map { span ->
                ReaderPublisherBox(
                    id = span.id,
                    parentId = span.parentId,
                    style = span.style,
                    floatSide = span.floatSide,
                    startsAtElement = span.drawStart && span.startElement == elementIndex,
                    endsAtElement = span.drawEnd &&
                        span.endElementExclusive == elementIndex + 1,
                    boxMeta = span.boxMeta,
                )
            }.toMutableList()
    }

    // Keep one shared group per inline-block; every line must use the width
    // of the entire stanza so its centering is stable across pages.
    for (span in spans.asReversed()) {
        if ((!span.style.shrinkToFit && !span.style.fitTextFlow && !span.style.centerContentVertically) ||
            span.startElement !in elements.indices ||
            span.endElementExclusive > elements.size ||
            span.endElementExclusive - span.startElement !in 1..MAX_INLINE_BLOCK_LEAVES
        ) continue
        if (span.style.centerContentVertically &&
            span.endElementExclusive - span.startElement > 64) continue
        val contents = (span.startElement until span.endElementExclusive).map { index ->
            val boxes = boxesByElement[index]
            val ownIndex = boxes.indexOfFirst { it.id == span.id }
            PublisherInlineLeaf(elements[index], boxes.drop(ownIndex + 1))
        }
        if (contents.any { it.element !is ContentElement.Paragraph && it.element !is ContentElement.Heading }) {
            continue
        }
        val group = PublisherInlineContent(contents)
        for (index in span.startElement until span.endElementExclusive) {
            val boxes = boxesByElement[index]
            val ownIndex = boxes.indexOfFirst { it.id == span.id }
            if (ownIndex >= 0) boxes[ownIndex] = boxes[ownIndex].copy(inlineContent = group)
        }
    }

    val clearBefore = MutableList(elements.size) { PublisherClear.NONE }
    for (span in spans) {
        if (span.clear == PublisherClear.NONE) continue
        val index = span.startElement
        if (index !in clearBefore.indices) continue
        clearBefore[index] = combineClear(clearBefore[index], span.clear)
    }

    val suppressed = linkedSetOf<Int>()
    val floats = linkedMapOf<Int, PlannedPublisherFloat>()
    val floatLimits = HashMap<Int, Int>()
    val candidates = spans.asSequence()
        .filter { it.floatSide != null && it.startElement < it.endElementExclusive }
        .sortedWith(
            compareBy<PublisherBoxSpan>(PublisherBoxSpan::startElement)
                .thenByDescending(PublisherBoxSpan::endElementExclusive),
        )
        .toList()
    for (span in candidates) {
        val side = span.floatSide ?: continue
        val sourceRange = span.startElement until span.endElementExclusive
        if (sourceRange.first !in elements.indices ||
            sourceRange.last !in elements.indices ||
            sourceRange.any(suppressed::contains)
        ) {
            continue
        }

        val target = span.endElementExclusive
        val targetParagraph = elements.getOrNull(target) as? ContentElement.Paragraph
        if (targetParagraph == null || targetParagraph.text.text.isBlank() || target in floats ||
            clearBefore[target].clears(side)
        ) {
            continue
        }

        // A float may not escape the structural parent that establishes its
        // containing block. Sliced orphan spans have parentId=null and remain
        // eligible within the local document.
        val parent = span.parentId?.let(spanById::get)
        if (parent != null && target !in parent.startElement until parent.endElementExclusive) {
            continue
        }

        val contents = sourceRange.map { source ->
            val sourceBoxes = boxesByElement[source]
            val floatIndex = sourceBoxes.indexOfFirst { it.id == span.id }
            PlannedPublisherFloatContent(
                sourceElementIndex = source,
                element = elements[source],
                // The float itself is drawn by the composite. Retain only
                // descendant boxes around its image/caption leaves.
                publisherBoxes = if (floatIndex >= 0) {
                    sourceBoxes.drop(floatIndex + 1)
                } else {
                    emptyList()
                },
            )
        }
        if (contents.none { it.element is ContentElement.Image } ||
            contents.any { !it.element.isSupportedFloatContent() }
        ) {
            continue
        }

        floats[target] = PlannedPublisherFloat(side, span.style, contents)
        floatLimits[target] = parent?.endElementExclusive ?: elements.size
        suppressed += sourceRange
    }
    val followersEnd = floats.mapValues { (target, float) ->
        floatFollowersEnd(target, floatLimits.getValue(target), float.side, elements, boxesByElement, clearBefore) {
            it in floats || it in suppressed
        }
    }

    return PublisherChapterPlan(
        boxesByElement = boxesByElement,
        clearBefore = clearBefore,
        floatByTarget = floats,
        suppressedElements = suppressed,
        floatFollowersEnd = followersEnd,
    )
}

private const val MAX_INLINE_BLOCK_LEAVES = 512

/**
 * A collapsed float's source leaves stay in document coordinates but their
 * visible composable is the following target paragraph. Navigation resolves
 * only the viewport index; selection/search continue using the source index.
 */
internal fun resolvePublisherFloatTarget(
    items: List<ReaderItem>,
    sourceIndex: Int,
): Int {
    if (items.isEmpty()) return 0
    val safeSource = sourceIndex.coerceIn(items.indices)
    // The book's own page with the cover is the cover that opens it.
    if (items[safeSource].repeatsCover) return 0
    if (items is ReaderChapterItems) {
        return items.publisherFloatTargetForSource(safeSource) ?: safeSource
    }
    if (items is IndexedReaderItems) {
        return items.publisherFloatTargetForSource(safeSource) ?: safeSource
    }
    if (!items[safeSource].suppressedByPublisherFloat) return safeSource
    val target = items.indexOfFirst { item ->
        item.publisherFloat?.contents?.any { it.sourceItemIndex == safeSource } == true
    }
    return target.takeIf { it >= 0 } ?: safeSource
}

private fun ContentElement.isSupportedFloatContent(): Boolean = when (this) {
    is ContentElement.Paragraph,
    is ContentElement.Heading,
    is ContentElement.Image,
    is ContentElement.Spacer,
    ContentElement.Divider,
    -> true

    is ContentElement.Table -> false
}

internal fun PublisherClear.clears(side: PublisherFloatSide): Boolean = when (this) {
    PublisherClear.BOTH -> true
    PublisherClear.LEFT -> side == PublisherFloatSide.LEFT
    PublisherClear.RIGHT -> side == PublisherFloatSide.RIGHT
    PublisherClear.NONE -> false
}

private fun combineClear(first: PublisherClear, second: PublisherClear): PublisherClear = when {
    first == PublisherClear.NONE -> second
    second == PublisherClear.NONE || first == second -> first
    else -> PublisherClear.BOTH
}

private const val MAX_PUBLISHER_BOX_DEPTH = 64

/**
 * Resolves whether a collapsible Markdown box (`CALLOUT`, `DETAILS`, or
 * `PROPERTIES`) is currently collapsed given [toggledCollapsibleIds].
 */
internal fun ReaderPublisherBox.isMarkdownCollapsed(
    toggledCollapsibleIds: Set<String>,
): Boolean {
    val meta = boxMeta ?: return false
    return meta.collapsible && (meta.defaultFolded xor (id in toggledCollapsibleIds))
}

/**
 * True when an element carrying this box chain should be hidden because an
 * enclosing collapsible Markdown box (`CALLOUT`, `DETAILS`, `PROPERTIES`) is
 * currently collapsed, or because YAML frontmatter properties are disabled.
 *
 * Follows the shared element convention: `startsAtElement` is the dedicated
 * header slot (which remains visible unless hidden by an outer collapsed box),
 * while body elements have `startsAtElement == false`.
 */
internal fun List<ReaderPublisherBox>.isHiddenByMarkdownCollapsible(
    toggledCollapsibleIds: Set<String>,
    showMarkdownProperties: Boolean = true,
): Boolean {
    for (box in this) {
        val meta = box.boxMeta ?: continue
        when (meta.kind) {
            MarkdownBoxKind.PROPERTIES -> {
                if (!showMarkdownProperties) return true
                if (!box.startsAtElement && box.isMarkdownCollapsed(toggledCollapsibleIds)) {
                    return true
                }
            }

            MarkdownBoxKind.CALLOUT,
            MarkdownBoxKind.DETAILS,
            -> {
                if (!box.startsAtElement && box.isMarkdownCollapsed(toggledCollapsibleIds)) {
                    return true
                }
            }

            MarkdownBoxKind.CODE_BLOCK,
            MarkdownBoxKind.EMBED_CARD,
            -> Unit
        }
    }
    return false
}

/** Enclosing Markdown `CALLOUT` and `DETAILS` frames in outer-to-inner order. */
internal fun List<ReaderPublisherBox>.markdownSemanticFrameBoxes(): List<ReaderPublisherBox> =
    filter { box ->
        val kind = box.boxMeta?.kind
        kind == MarkdownBoxKind.CALLOUT || kind == MarkdownBoxKind.DETAILS
    }

internal const val MAX_MARKDOWN_NESTED_INSET_DEPTH = 4
internal val MARKDOWN_NESTED_STEP_LEFT_DP = 10.dp
internal val MARKDOWN_NESTED_STEP_RIGHT_DP = 8.dp
internal val MARKDOWN_FRAME_CONTENT_LEFT_DP = 14.dp
internal val MARKDOWN_FRAME_CONTENT_RIGHT_DP = 12.dp
internal val MARKDOWN_CALLOUT_ICON_DP = 18.dp
internal val MARKDOWN_CALLOUT_ICON_GAP_DP = 8.dp
internal val MARKDOWN_CODE_BODY_PADDING_DP = 10.dp
internal val MARKDOWN_CODE_FRAME_GAP_DP = 6.dp
internal val MARKDOWN_CODE_SCROLLBAR_GAP_DP = 6.dp
internal val MARKDOWN_CODE_SCROLLBAR_HEIGHT_DP = 2.dp

/** Left and right insets. In a right-to-left book ([language]) the accent bar and the icon are on the right. */
internal fun Density.markdownFrameContentInsets(
    frames: List<ReaderPublisherBox>,
    language: String? = null,
): Pair<Int, Int> {
    if (frames.isEmpty()) return 0 to 0
    val depth = (frames.size - 1).coerceAtMost(MAX_MARKDOWN_NESTED_INSET_DEPTH)
    val frameLeft = (MARKDOWN_NESTED_STEP_LEFT_DP * depth).roundToPx()
    val frameRight = (MARKDOWN_NESTED_STEP_RIGHT_DP * depth).roundToPx()
    val titleInset = MARKDOWN_FRAME_CONTENT_LEFT_DP.roundToPx()
    val iconInset = if (frames.last().boxMeta?.kind == MarkdownBoxKind.CALLOUT) {
        MARKDOWN_CALLOUT_ICON_DP.roundToPx() + MARKDOWN_CALLOUT_ICON_GAP_DP.roundToPx()
    } else 0
    val start = frameLeft + titleInset + iconInset
    val end = frameRight + MARKDOWN_FRAME_CONTENT_RIGHT_DP.roundToPx()
    return if (LanguageTag.isRtl(language)) end to start else start to end
}

internal fun PublisherBoxGeometry.withMarkdownFrameInsets(
    insets: Pair<Int, Int>,
    columnWidthPx: Int,
): PublisherBoxGeometry {
    if (insets.first == 0 && insets.second == 0) return this
    val left = maxOf(contentLeftPx, insets.first).coerceAtMost((columnWidthPx - 1).coerceAtLeast(0))
    val right = minOf(contentRightPx, columnWidthPx - insets.second).coerceAtLeast(left + 1)
    return copy(contentLeftPx = left, contentRightPx = right)
}

internal fun TextStyle.withMarkdownCalloutBodyIndent(
    element: ContentElement,
    frames: List<ReaderPublisherBox>,
): TextStyle {
    if (frames.lastOrNull()?.boxMeta?.kind != MarkdownBoxKind.CALLOUT ||
        element !is ContentElement.Paragraph || element.block?.firstLineIndent != null ||
        element.block?.firstLineIndentEm != null
    ) return this
    return copy(textIndent = TextIndent.None)
}

/** Innermost enclosing `CODE_BLOCK` semantic box, if any. */
internal fun List<ReaderPublisherBox>.markdownCodeBlockBox(): ReaderPublisherBox? =
    lastOrNull { it.boxMeta?.kind == MarkdownBoxKind.CODE_BLOCK }

/**
 * Returns the innermost `CALLOUT` or `DETAILS` box whose dedicated header
 * element is this element (`startsAtElement && partStartsElement`), or `null`
 * for ordinary body elements.
 */
internal fun List<ReaderPublisherBox>.startingMarkdownHeaderBox(
    partStartsElement: Boolean,
): ReaderPublisherBox? {
    if (!partStartsElement) return null
    return lastOrNull { box ->
        val kind = box.boxMeta?.kind
        (kind == MarkdownBoxKind.CALLOUT || kind == MarkdownBoxKind.DETAILS) &&
            box.startsAtElement
    }
}

/** Computes nesting depth of [box] within [boxes] by walking `parentId` links. */
internal fun markdownBoxNestingDepth(
    box: ReaderPublisherBox,
    boxes: List<ReaderPublisherBox>,
): Int {
    if (boxes.size <= 1) return 0
    val byId = boxes.associateBy(ReaderPublisherBox::id)
    var depth = 0
    var parentId = box.parentId
    val seen = HashSet<String>()
    while (parentId != null && seen.add(parentId)) {
        val parent = byId[parentId] ?: break
        depth++
        parentId = parent.parentId
        if (depth >= MAX_PUBLISHER_BOX_DEPTH) break
    }
    return depth
}
