package com.example.frogreader.ui.reader

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.PublisherClear
import com.example.frogreader.data.model.PublisherFloatSide
import kotlin.math.roundToInt

/** A paragraph that may stand beside a floated figure. */
class ReaderFloatRunMember(
    val itemIndex: Int,
    val paragraph: ContentElement.Paragraph,
    val boxes: List<ReaderPublisherBox>,
)

/**
 * A floated figure and the paragraphs that flow around it: the one it stands at and those after it, as many as the
 * book allows. How many of them really fit beside the figure depends on the page and is decided by [planFloatRun].
 *
 * Every paragraph stays an item of its own, with its own place in the book, and draws the part of the figure that is
 * beside it. So positions, selection and search know nothing of the figure, and in scrolling it does not disappear
 * together with its first paragraph.
 */
class ReaderFloatRun(val float: ReaderPublisherFloat, val members: List<ReaderFloatRunMember>) {
    val targetIndex: Int get() = members.first().itemIndex

    /** All paragraphs of a run ask for the same plan one after another. */
    @Volatile
    private var last: Pair<Key, FloatRunPlan?>? = null

    private data class Key(
        val columnWidthPx: Int, val viewportHeightPx: Int?, val density: Float, val fontScale: Float,
        val settings: ReaderSettings, val fontSize: Float, val language: String?, val bookFonts: Map<String, FontFamily>,
    )

    internal fun plan(
        measurer: TextMeasurer, density: Density, settings: ReaderSettings, fontSize: Float,
        bookFonts: Map<String, FontFamily>, language: String?, columnWidthPx: Int, viewportHeightPx: Int?,
    ): FloatRunPlan? {
        val key = Key(columnWidthPx, viewportHeightPx, density.density, density.fontScale, settings, fontSize, language, bookFonts)
        last?.let { (known, plan) -> if (known == key) return plan }
        return planFloatRun(this, measurer, density, settings, fontSize, bookFonts, language, columnWidthPx, viewportHeightPx)
            .also { last = key to it }
    }
}

/** What stands beside the figure, by item, and the [heightPx] of all of it with its paddings. */
internal class FloatRunPlan(val boxes: Map<Int, SideBoxSpec>, val heightPx: Int)

private const val MAX_FLOAT_FOLLOWERS = 40

/** How many paragraphs after [target] may flow around the float standing at it, as the end of their range. */
internal fun floatFollowersEnd(
    target: Int,
    /** The end of the box that contains the float: it does not reach out of it. */
    limit: Int,
    side: PublisherFloatSide,
    elements: List<ContentElement>,
    boxesByElement: List<List<ReaderPublisherBox>>,
    clearBefore: List<PublisherClear>,
    isTaken: (Int) -> Boolean,
): Int {
    if (!boxesByElement[target].allowFloatRun()) return target + 1
    var end = target + 1
    while (end < minOf(limit, elements.size, target + 1 + MAX_FLOAT_FOLLOWERS)) {
        val paragraph = elements[end] as? ContentElement.Paragraph ?: break
        val boxes = boxesByElement[end]
        val block = paragraph.block
        if (paragraph.text.text.isBlank() || isTaken(end) || clearBefore[end].clears(side) || !boxes.allowFloatRun() ||
            // A page may be forced to end here.
            boxes.any { it.startsAtElement && (it.style.pageBreakBefore || it.style.breakInsideAvoid && !it.endsAtElement) } ||
            boxesByElement[end - 1].any { it.endsAtElement && it.style.pageBreakAfter } ||
            block != null && (block.floatImage != null || block.firstLetter?.isDropCap == true || block.pageBreakBefore ||
                block.startsFile || block.blankLinesBefore > 0f)
        ) break
        end++
    }
    return end
}

/** Boxes that measure or frame their text in a way of their own do not share their line with a figure. */
private fun List<ReaderPublisherBox>.allowFloatRun() = none { box ->
    val style = box.style
    box.boxMeta != null || box.floatSide != null || style.shrinkToFit || style.fitTextFlow || style.centerContentVertically ||
        style.hangingIndentEm > 0f
}

/** Floats of a chapter whose first element is the item [itemOffset], by the element they stand at. */
internal fun PublisherChapterPlan.readerFloats(itemOffset: Int): Map<Int, ReaderPublisherFloat> = floatByTarget.mapValues { (_, float) ->
    ReaderPublisherFloat(
        side = float.side,
        style = float.style,
        contents = float.contents.map { content ->
            ReaderPublisherFloatContent(itemOffset + content.sourceElementIndex, content.element, content.publisherBoxes)
        },
    )
}

/** The run each paragraph beside a float belongs to. A float with a single paragraph needs none. */
internal fun PublisherChapterPlan.readerFloatRuns(
    elements: List<ContentElement>, floats: Map<Int, ReaderPublisherFloat>, itemOffset: Int,
): Map<Int, ReaderFloatRun> = buildMap {
    floatFollowersEnd.forEach { (target, end) ->
        if (end <= target + 1) return@forEach
        val members = (target until end).map {
            ReaderFloatRunMember(itemOffset + it, elements[it] as ContentElement.Paragraph, boxesByElement[it])
        }
        val run = ReaderFloatRun(floats.getValue(target), members)
        for (index in target until end) put(index, run)
    }
}

/** Where the text of a paragraph is in the column. */
private class MemberFrame(val left: Int, val width: Int, val top: Int, val bottom: Int)

private class Beside(
    val member: ReaderFloatRunMember, val frame: MemberFrame, val left: Int, val width: Int,
    val text: BesideText, val y: Int, var height: Int,
)

private fun planFloatRun(
    run: ReaderFloatRun, measurer: TextMeasurer, density: Density, settings: ReaderSettings, fontSize: Float,
    bookFonts: Map<String, FontFamily>, language: String?, columnWidthPx: Int, viewportHeightPx: Int?,
): FloatRunPlan? = with(density) {
    val fontPx = fontSize.sp.toPx()

    fun frame(member: ReaderFloatRunMember): MemberFrame {
        val element = member.paragraph
        val geometry = publisherBoxGeometry(
            boxes = ReaderMetrics.publisherBoxes(member.boxes, element, settings), columnWidthPx = columnWidthPx, fontSizePx = fontPx,
            partStartsElement = true, partEndsElement = true, enabled = settings.bookStyles, viewportHeightPx = viewportHeightPx,
        )
        val content = geometry.contentWidthPx.toDp()
        val (start, end) = ReaderMetrics.horizontalInsets(element, content, fontSize)
        val (left, _) = ReaderMetrics.physicalHorizontalInsets(element, content, fontSize)
        val (top, bottom) = ReaderMetrics.verticalPaddings(element, fontSize, settings)
        return MemberFrame(
            left = geometry.contentLeftPx + left.roundToPx(),
            width = (geometry.contentWidthPx - start.roundToPx() - end.roundToPx()).coerceAtLeast(1),
            top = top.roundToPx() + geometry.topInsetPx,
            bottom = bottom.roundToPx() + geometry.bottomInsetPx,
        )
    }

    val target = run.members.first()
    val targetFrame = frame(target)
    val first = planSideBox(
        target.paragraph, measurer, density, settings, fontSize, bookFonts, language, targetFrame.width,
        publisherFloat = run.float, viewportHeightPx = viewportHeightPx,
    ) ?: return null
    val wholeTarget = first.besideEndChar >= target.paragraph.text.length
    val alone = FloatRunPlan(
        mapOf(target.itemIndex to first), targetFrame.top + first.compositeHeightPx + if (wholeTarget) targetFrame.bottom else 0,
    )
    if (first.publisherStacked || !wholeTarget) return alone

    val floatHeight = first.boxHeightPx
    val gap = targetFrame.width - first.boxWidthPx - first.besideWidthPx
    val floatLeft = if (first.leftSide) targetFrame.left else targetFrame.left + targetFrame.width - first.boxWidthPx
    // From the top of the figure down.
    var y = first.besideHeightPx + targetFrame.bottom
    val followers = mutableListOf<Beside>()
    for (member in run.members.drop(1)) {
        val frame = frame(member)
        val top = y + frame.top
        if (top >= floatHeight) break
        val left = if (first.leftSide) maxOf(frame.left, floatLeft + first.boxWidthPx + gap) else frame.left
        val right = if (first.leftSide) frame.left + frame.width else minOf(frame.left + frame.width, floatLeft - gap)
        if (right - left < (fontPx * MIN_BESIDE_WIDTH_EM).roundToInt()) break
        val text = measureBeside(
            member.paragraph, 0, right - left, floatHeight - top, measurer, density, settings, fontSize, bookFonts, language,
        ) ?: break
        val whole = text.end >= member.paragraph.text.length
        val height = if (whole) text.heightPx else maxOf(text.heightPx, floatHeight - top)
        followers += Beside(member, frame, left, right - left, text, top, height)
        y = top + height + if (whole) frame.bottom else 0
        if (!whole) break
    }
    val end = followers.lastOrNull() ?: return alone
    // Nothing more to put beside the figure: what comes next begins below it.
    if (y < floatHeight) {
        end.height += floatHeight - y
        y = floatHeight
    }
    val boxes = buildMap {
        put(target.itemIndex, first.inRun(
            besideWidthPx = first.besideWidthPx, besideEndChar = first.besideEndChar, besideHeightPx = first.besideHeightPx,
            compositeHeightPx = first.besideHeightPx,
            slice = FloatSlice(
                boxLeftPx = floatLeft - targetFrame.left,
                besideLeftPx = if (first.leftSide) targetFrame.width - first.besideWidthPx else 0,
                passedPx = 0, abovePx = targetFrame.top, belowPx = targetFrame.bottom,
            ),
        ))
        followers.forEach { beside ->
            put(beside.member.itemIndex, first.inRun(
                besideWidthPx = beside.width, besideEndChar = beside.text.end, besideHeightPx = beside.text.heightPx,
                compositeHeightPx = beside.height,
                slice = FloatSlice(
                    boxLeftPx = floatLeft - beside.frame.left, besideLeftPx = beside.left - beside.frame.left, passedPx = beside.y,
                    abovePx = beside.frame.top,
                    belowPx = if (beside.text.end >= beside.member.paragraph.text.length) beside.frame.bottom else 0,
                ),
            ))
        }
    }
    FloatRunPlan(boxes, targetFrame.top + y)
}
