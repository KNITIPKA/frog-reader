package com.example.frogreader.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/** A fragment of one element placed on a page. */
class PagePart(
    val itemIndex: Int,
    val element: ContentElement,
    /** For text elements: the exact (sub)text this part draws. */
    val text: AnnotatedString? = null,
    /** False for continuations of a paragraph split across pages. */
    val isParagraphStart: Boolean = true,
    /** For images: the display height in px chosen during measurement. */
    val imageHeightPx: Int? = null,
    /** Character range of [text] inside the element (for the disk cache). */
    val charStart: Int = -1,
    val charEnd: Int = -1,
    /** For tables: the row range this part draws and its measured layout. */
    val rowStart: Int = -1,
    val rowEnd: Int = -1,
    val tableLayout: TableLayout? = null,
    /** True when the header row is repeated above a table continuation. */
    val headerRepeated: Boolean = false,
    /** Drop cap / floated image composite at a paragraph's start. */
    val sideBox: SideBoxSpec? = null,
    /** A float rendered as a plain block image (publisher formatting off). */
    val floatImagePath: String? = null,
    /** Nested structural boxes that own this fragment's decoration/geometry. */
    val publisherBoxes: List<ReaderPublisherBox> = emptyList(),
    /** Whether this page fragment contains the semantic element's outer edges. */
    val publisherStartsElement: Boolean = true,
    val publisherEndsElement: Boolean = true,
    /** Oversized indivisible content remains reachable via page-local vertical scroll. */
    val allowsVerticalScroll: Boolean = false,
    /** Non-null when this part is the visible header of a currently collapsed Markdown box. */
    val collapsedBoxId: String? = null,
)

class BookPage(
    val parts: List<PagePart>,
    /** Flat item index the page starts at — used for progress mapping. */
    val firstItemIndex: Int,
    /**
     * Character offset inside [firstItemIndex]'s text where the page starts
     * (0 unless a paragraph is split across pages). Anchoring the reading
     * position to the character keeps the same text on screen when settings
     * change and the book is re-paginated with different page breaks.
     */
    val firstCharOffset: Int = 0,
)

/**
 * Bumped whenever pagination decisions or parser output that affects layout
 * change — stale disk caches then miss on the key and are recomputed.
 */
const val LAYOUT_ENGINE_VERSION = 36
internal const val HEADING_LOOKAHEAD_ITEMS = 3

class PaginationSpec(
    val contentWidthPx: Int,
    val contentHeightPx: Int,
    val density: Density,
    val settings: ReaderSettings,
    val fontSize: Float,
    /** The book's embedded font families (publisher's formatting mode). */
    val bookFonts: Map<String, androidx.compose.ui.text.font.FontFamily> = emptyMap(),
    /** Content identity of embedded font faces; paths and FontFamily strings are insufficient. */
    val embeddedFontSignature: String = "",
    /** The book's language tag — it changes hyphenation, hence line breaks. */
    val language: String? = null,
    /** Box IDs whose Markdown collapsible fold state has been toggled from default. */
    val toggledCollapsibleIds: Set<String> = emptySet(),
    /** Whether YAML frontmatter Properties cards are rendered in this layout. */
    val showMarkdownProperties: Boolean = settings.showMarkdownProperties,
) {
    /** Cache key: anything that changes layout must be part of it. */
    val key: String =
        "e$LAYOUT_ENGINE_VERSION | $contentWidthPx x $contentHeightPx | " +
            "$fontSize | ${settings.lineHeight} | " +
            "density=${density.density.toBits()}/${density.fontScale.toBits()} | " +
            "${settings.font} | ${settings.customFontPath} | " +
            "fontAxes=${com.example.frogreader.data.fontVariationKey(settings.customFontAxes)} | " +
            "fontAuto=${settings.customFontAuto} | " +
            "fontFamily=${settings.customFontFamilyPaths.distinct().sorted().joinToString { "${it.length}:$it" }} | " +
            "${settings.justify} | ${settings.hyphenation} | " +
            "${settings.startChaptersOnNewPage} | ${settings.hideFootnotes} | " +
            "${settings.bookStyles} | ${settings.dropCaps} | lang=$language | " +
            "embeddedFonts=$embeddedFontSignature | " +
            // Only a changed gap enters the key, so pages counted before the setting existed stay valid.
            (if (settings.paragraphGapDp == ReaderSettings().paragraphGapDp) "" else "paragraphGap=${settings.paragraphGapDp} | ") +
            (if (settings.changedBookChoices.isEmpty()) "" else "own=${settings.changedBookChoices.map { it.name }.sorted().joinToString(",")} | ") +
            "mdProps=$showMarkdownProperties | " +
            "mdFold=${toggledCollapsibleIds.sorted().joinToString(",")}"
}

/** Resolves whether a collapsible Markdown box is currently folded. */
fun isMarkdownBoxCollapsed(
    boxId: String,
    meta: MarkdownBoxMeta?,
    toggledCollapsibleIds: Set<String>,
): Boolean = meta != null && meta.collapsible && (meta.defaultFolded xor (boxId in toggledCollapsibleIds))

/**
 * Computes chapter-local element indices hidden by Markdown Properties visibility
 * or collapsed `PROPERTIES` / `CALLOUT` / `DETAILS` boxes.
 *
 * Convention: `span.startElement` is the dedicated header slot and
 * `(span.startElement + 1) until span.endElementExclusive` are the body elements.
 */
fun computeHiddenMarkdownElementIndices(
    chapter: Chapter,
    toggledCollapsibleIds: Set<String>,
    showMarkdownProperties: Boolean,
): Set<Int> {
    if (chapter.publisherBoxes.isEmpty() || chapter.elements.isEmpty()) return emptySet()
    var hidden: MutableSet<Int>? = null
    val elementCount = chapter.elements.size
    for (span in chapter.publisherBoxes) {
        val meta = span.boxMeta ?: continue
        val start = span.startElement.coerceAtLeast(0)
        val end = span.endElementExclusive.coerceAtMost(elementCount)
        if (start >= end) continue
        if (meta.kind == MarkdownBoxKind.PROPERTIES && !showMarkdownProperties) {
            val target = hidden ?: HashSet<Int>().also { hidden = it }
            for (idx in start until end) target.add(idx)
        } else if (isMarkdownBoxCollapsed(span.id, meta, toggledCollapsibleIds)) {
            val bodyStart = if (span.drawStart) start + 1 else start
            if (bodyStart < end) {
                val target = hidden ?: HashSet<Int>().also { hidden = it }
                for (idx in bodyStart until end) target.add(idx)
            }
        }
    }
    return hidden ?: emptySet()
}

/**
 * Returns the box ID when [publisherBoxes] begins a currently collapsed Markdown
 * box on this element fragment, or null otherwise.
 */
internal fun resolveCollapsedMarkdownBoxId(
    publisherBoxes: List<ReaderPublisherBox>,
    publisherStartsElement: Boolean,
    toggledCollapsibleIds: Set<String>,
): String? {
    if (!publisherStartsElement || publisherBoxes.isEmpty()) return null
    for (box in publisherBoxes) {
        if (box.startsAtElement && isMarkdownBoxCollapsed(box.id, box.boxMeta, toggledCollapsibleIds)) {
            return box.id
        }
    }
    return null
}

/** Restores transient [PagePart.collapsedBoxId] flags onto pages loaded from disk cache. */
internal fun rehydrateCollapsedBoxIds(
    pages: List<BookPage>,
    toggledCollapsibleIds: Set<String>,
): List<BookPage> {
    var anyChanged = false
    val updated = pages.map { page ->
        var pageChanged = false
        val newParts = page.parts.map { part ->
            val resolved = resolveCollapsedMarkdownBoxId(
                part.publisherBoxes,
                part.publisherStartsElement,
                toggledCollapsibleIds,
            )
            if (resolved == part.collapsedBoxId) {
                part
            } else {
                pageChanged = true
                anyChanged = true
                PagePart(
                    itemIndex = part.itemIndex,
                    element = part.element,
                    text = part.text,
                    isParagraphStart = part.isParagraphStart,
                    imageHeightPx = part.imageHeightPx,
                    charStart = part.charStart,
                    charEnd = part.charEnd,
                    rowStart = part.rowStart,
                    rowEnd = part.rowEnd,
                    tableLayout = part.tableLayout,
                    headerRepeated = part.headerRepeated,
                    sideBox = part.sideBox,
                    floatImagePath = part.floatImagePath,
                    publisherBoxes = part.publisherBoxes,
                    publisherStartsElement = part.publisherStartsElement,
                    publisherEndsElement = part.publisherEndsElement,
                    allowsVerticalScroll = part.allowsVerticalScroll,
                    collapsedBoxId = resolved,
                )
            }
        }
        if (pageChanged) BookPage(newParts, page.firstItemIndex, page.firstCharOffset) else page
    }
    return if (anyChanged) updated else pages
}

internal data class MarkdownBoxChrome(
    val topExtraPx: Int = 0,
    val bottomExtraPx: Int = 0,
    val minHeightPx: Int = 0,
) {
    val hasChrome: Boolean get() = topExtraPx > 0 || bottomExtraPx > 0 || minHeightPx > 0
}

/**
 * Extra vertical padding / header chrome height reserved in paged mode for
 * semantic Markdown boxes (`PROPERTIES`, `CALLOUT`, `DETAILS`, `CODE_BLOCK`,
 * `EMBED_CARD`) so cards and collapsible headers do not clip at page edges.
 */
internal fun Density.markdownBoxChrome(
    boxes: List<ReaderPublisherBox>,
    toggledCollapsibleIds: Set<String>,
): MarkdownBoxChrome {
    if (boxes.isEmpty()) return MarkdownBoxChrome()
    var topExtraPx = 0
    var bottomExtraPx = 0
    var minHeightPx = 0
    for (box in boxes) {
        val meta = box.boxMeta ?: continue
        val collapsed = isMarkdownBoxCollapsed(box.id, meta, toggledCollapsibleIds)
        when (meta.kind) {
            MarkdownBoxKind.PROPERTIES -> {
                if (box.startsAtElement) {
                    val headerPx = 54.dp.roundToPx()
                    val bodyPx = if (collapsed || meta.properties.isEmpty()) {
                        0
                    } else {
                        val rowCount = meta.properties.size
                        (21 + rowCount * 30 + (rowCount - 1).coerceAtLeast(0) * 8).dp.roundToPx()
                    }
                    topExtraPx += 12.dp.roundToPx()
                    bottomExtraPx += 12.dp.roundToPx()
                    minHeightPx = maxOf(minHeightPx, headerPx + bodyPx)
                } else if (box.endsAtElement) {
                    bottomExtraPx += 12.dp.roundToPx()
                }
            }

            MarkdownBoxKind.EMBED_CARD -> {
                if (box.startsAtElement) {
                    topExtraPx += 12.dp.roundToPx()
                    bottomExtraPx += 12.dp.roundToPx()
                    minHeightPx = maxOf(minHeightPx, 84.dp.roundToPx())
                } else if (box.endsAtElement) {
                    bottomExtraPx += 12.dp.roundToPx()
                }
            }

            MarkdownBoxKind.CALLOUT,
            MarkdownBoxKind.DETAILS,
            -> {
                if (box.startsAtElement) {
                    topExtraPx += 16.dp.roundToPx()
                    bottomExtraPx += if (collapsed || box.endsAtElement) 14.dp.roundToPx() else 6.dp.roundToPx()
                    minHeightPx = maxOf(minHeightPx, 44.dp.roundToPx())
                } else if (box.endsAtElement) {
                    bottomExtraPx += 14.dp.roundToPx()
                }
            }

            MarkdownBoxKind.CODE_BLOCK -> {
                if (box.startsAtElement) {
                    topExtraPx += 36.dp.roundToPx()
                    minHeightPx = maxOf(minHeightPx, 48.dp.roundToPx())
                }
                if (box.endsAtElement) {
                    bottomExtraPx += MARKDOWN_CODE_FRAME_GAP_DP.roundToPx()
                }
            }
        }
    }
    return MarkdownBoxChrome(
        topExtraPx = topExtraPx,
        bottomExtraPx = bottomExtraPx,
        minHeightPx = minHeightPx,
    )
}

/**
 * Splits the book into fixed pages. Runs off the main thread; text is
 * measured once per element and long paragraphs are cut at line boundaries
 * (never mid-word — the cut retreats to the previous space).
 *
 * [fromIndex]/[toIndex] limit the pass to a slice of the book (the quick
 * current-chapter pass after a settings change). Page splits are computed
 * sequentially from a fresh page, so a slice that starts where the full pass
 * also starts a page (a chapter start, with chapters-on-new-page enabled)
 * produces byte-identical pages — swapping the full result in later is
 * invisible.
 *
 * [stopAfterLocation] requests only a readable prefix around a source anchor.
 * It returns after [previewPageCount] closed pages from the anchor's page;
 * an unfinished trailing page is discarded so every returned cut agrees with
 * a complete pass. A shorter source range simply returns all of its pages.
 */
suspend fun paginateBook(
    items: List<ReaderItem>,
    measurer: TextMeasurer,
    spec: PaginationSpec,
    fromIndex: Int = 0,
    toIndex: Int = items.size,
    stopAfterLocation: ReaderReturnLocation.Main? = null,
    previewPageCount: Int = 3,
): List<BookPage> = paginateLayout(items, measurer, spec, fromIndex, toIndex, stopAfterLocation, previewPageCount)

/** Emits each closed page's source coordinates and releases its render parts. */
internal suspend fun emitPaginationAnchors(
    items: List<ReaderItem>,
    measurer: TextMeasurer,
    spec: PaginationSpec,
    emit: (itemIndex: Int, charOffset: Int) -> Unit,
) {
    paginateLayout(
        items = items,
        measurer = measurer,
        spec = spec,
        fromIndex = 0,
        toIndex = items.size,
        stopAfterLocation = null,
        previewPageCount = 0,
        anchorsOnly = true,
    ) { _, item, char -> emit(item, char) }
}

/** Emits an exact whole-book page sequence from a bounded prepared source. */
internal suspend fun emitPaginationPages(
    items: StreamingPaginationItems,
    measurer: TextMeasurer,
    spec: PaginationSpec,
    emit: (BookPage) -> Unit,
) {
    paginateLayout(items, measurer, spec, 0, items.size, null, 0) { parts, item, char ->
        emit(BookPage(parts, item, char))
    }
}

private suspend fun paginateLayout(
    items: List<ReaderItem>,
    measurer: TextMeasurer,
    spec: PaginationSpec,
    fromIndex: Int,
    toIndex: Int,
    stopAfterLocation: ReaderReturnLocation.Main?,
    previewPageCount: Int,
    anchorsOnly: Boolean = false,
    emitPage: ((List<PagePart>, Int, Int) -> Unit)? = null,
): List<BookPage> {
    val indexedItems = items as? IndexedReaderItems
    val streamingItems = items as? StreamingPaginationItems
    if (indexedItems != null) {
        require(fromIndex >= indexedItems.loadedRange.first && toIndex <= indexedItems.loadedRange.last + 1 &&
            fromIndex <= toIndex) { "Pagination requires a loaded chapter window" }
    }
    val coroutineContext = currentCoroutineContext()
    val pages = mutableListOf<BookPage>()
    var parts: MutableList<PagePart>? = if (anchorsOnly) null else mutableListOf()
    var pageHasParts = false
    var usedPx = 0
    var pageFirstIndex = 0
    var pageFirstChar = 0

    fun previewReady(): Boolean = stopAfterLocation?.let { target ->
        paginationPreviewReady(pages, target, previewPageCount)
    } == true

    fun closePage() {
        if (pageHasParts) {
            if (anchorsOnly) {
                emitPage?.invoke(emptyList(), pageFirstIndex, pageFirstChar)
            } else {
                val currentParts = parts!!
                if (emitPage == null) {
                    pages += BookPage(currentParts.toList(), pageFirstIndex, pageFirstChar)
                } else {
                    emitPage(currentParts, pageFirstIndex, pageFirstChar)
                }
                parts = mutableListOf()
            }
            pageHasParts = false
        }
        usedPx = 0
    }

    fun recordPart(heightPx: Int, index: Int, charStart: Int = 0) {
        if (!pageHasParts) {
            pageFirstIndex = index
            pageFirstChar = charStart
            pageHasParts = true
        }
        usedPx += heightPx
    }

    fun addPart(part: PagePart, heightPx: Int, index: Int, charStart: Int = 0) {
        recordPart(heightPx, index, charStart)
        parts!! += part
    }

    with(spec.density) {
        val fastMeasurer = fastParagraphMeasurerFor(measurer)
        fun measureParagraph(
            text: AnnotatedString,
            style: TextStyle,
            widthPx: Int,
        ): MeasuredParagraph {
            val boundedWidth = widthPx.coerceAtLeast(1)
            return fastMeasurer?.measure(
                text = text,
                style = style,
                maxWidthPx = boundedWidth,
                density = spec.density,
                bookFonts = spec.bookFonts,
                publisherStyles = spec.settings.bookStyles,
                viewportHeightPx = spec.contentHeightPx,
            ) ?: measurer.measureReader(
                text = text,
                style = style,
                constraints = Constraints(maxWidth = boundedWidth),
                density = spec.density,
                bookFonts = spec.bookFonts,
                publisherStyles = spec.settings.bookStyles,
                viewportHeightPx = spec.contentHeightPx,
            ).toMeasuredParagraph()
        }
        val maxImageHeightPx = ReaderMetrics.maxImageHeight.roundToPx()
        val fontSizePx = spec.fontSize.sp.toPx()
        val textStyleCache = ReaderTextStyleCache(
            settings = spec.settings,
            bookFonts = spec.bookFonts,
            defaultLanguage = spec.language,
        )
        val inlineWidths = PublisherInlineWidthResolver(
            measurer, spec.density, spec.settings, spec.fontSize, spec.bookFonts, spec.language,
        )
        val publisherSideBoxPlans = HashMap<Int, SideBoxSpec?>()

        fun floatRunPlan(run: ReaderFloatRun): FloatRunPlan? = run.plan(
            measurer, spec.density, spec.settings, spec.fontSize, spec.bookFonts, spec.language, spec.contentWidthPx, spec.contentHeightPx,
        )

        fun publisherSideBoxPlan(targetIndex: Int): SideBoxSpec? {
            if (publisherSideBoxPlans.containsKey(targetIndex)) {
                return publisherSideBoxPlans[targetIndex]
            }
            val target = items.getOrNull(targetIndex)
            val paragraph = target?.element as? ContentElement.Paragraph
            val publisherFloat = target?.publisherFloat
            val plan = if (!spec.settings.bookStyles || target == null || paragraph == null ||
                publisherFloat == null
            ) {
                null
            } else if (target.floatRun != null) {
                floatRunPlan(target.floatRun)?.boxes?.get(targetIndex)
            } else {
                val geometry = publisherBoxGeometry(
                    boxes = ReaderMetrics.publisherBoxes(target.publisherBoxes, target.element, spec.settings),
                    columnWidthPx = spec.contentWidthPx,
                    fontSizePx = fontSizePx,
                    partStartsElement = true,
                    partEndsElement = true,
                    enabled = true,
                    inlineWidths = inlineWidths,
                    viewportHeightPx = spec.contentHeightPx,
                )
                val contentWidthDp = geometry.contentWidthPx.toDp()
                val (startInset, endInset) = ReaderMetrics.horizontalInsets(
                    paragraph,
                    contentWidthDp,
                    spec.fontSize,
                )
                val widthPx = (geometry.contentWidthPx -
                    startInset.roundToPx() - endInset.roundToPx()).coerceAtLeast(1)
                planSideBox(
                    paragraph = paragraph,
                    measurer = measurer,
                    density = spec.density,
                    settings = spec.settings,
                    fontSize = spec.fontSize,
                    bookFonts = spec.bookFonts,
                    language = spec.language,
                    widthPx = widthPx,
                    publisherFloat = publisherFloat,
                    viewportHeightPx = spec.contentHeightPx,
                )
            }
            publisherSideBoxPlans[targetIndex] = plan
            return plan
        }

        // A paged composite is intentionally indivisible. If it cannot be
        // planned or is taller than a page, retain its source leaves in normal
        // flow rather than suppressing and clipping real book content.
        val normalFlowFloatTargets = mutableSetOf<Int>()
        val normalFlowFloatSources = mutableSetOf<Int>()
        val checkedFloatTargets = mutableSetOf<Int>()
        val floatTargetBySource = mutableMapOf<Int, Int>()
        fun ensurePublisherFloatFlow(targetIndex: Int) {
            if (!spec.settings.bookStyles || !checkedFloatTargets.add(targetIndex)) return
            val target = items[targetIndex]
            val publisherFloat = target.publisherFloat ?: return
            publisherFloat.contents.forEach { content ->
                floatTargetBySource[content.sourceItemIndex] = targetIndex
            }
            val plan = publisherSideBoxPlan(targetIndex)
            val runHeightPx = target.floatRun?.let(::floatRunPlan)?.heightPx ?: 0
            val geometry = publisherBoxGeometry(
                boxes = ReaderMetrics.publisherBoxes(target.publisherBoxes, target.element, spec.settings),
                columnWidthPx = spec.contentWidthPx,
                fontSizePx = fontSizePx,
                partStartsElement = true,
                partEndsElement = true,
                enabled = true,
                inlineWidths = inlineWidths,
                viewportHeightPx = spec.contentHeightPx,
            )
            val (top, bottom) = ReaderMetrics.verticalPaddings(
                target.element,
                spec.fontSize,
                spec.settings, // publisher formatting is on here
            )
            val verticalInsets = top.roundToPx() + bottom.roundToPx() +
                geometry.topInsetPx + geometry.bottomInsetPx
            if (publisherFloatNeedsNormalFlow(
                    compositeHeightPx = plan?.compositeHeightPx,
                    verticalInsetsPx = verticalInsets,
                    pageHeightPx = spec.contentHeightPx,
                ) || runHeightPx > spec.contentHeightPx
            ) {
                normalFlowFloatTargets += targetIndex
                publisherFloat.contents.forEach { content ->
                    normalFlowFloatSources += content.sourceItemIndex
                }
            }
        }

        fun ensureSuppressedSourceFlow(sourceIndex: Int) {
            val targetIndex = floatTargetBySource[sourceIndex]
                ?: if (indexedItems != null) {
                    indexedItems.publisherFloatTargetForSource(sourceIndex)
                } else if (streamingItems != null) {
                    streamingItems.publisherFloatTargetForSource(sourceIndex)
                } else if (items is ReaderChapterItems) {
                    items.publisherFloatTargetForSource(sourceIndex)
                } else {
                    // Plain lists are used by linked documents and test fixtures.
                    // A source's owning float follows it in the same chapter;
                    // cache all siblings when first encountered instead of
                    // rescanning this range for each caption/image leaf.
                    val chapter = items[sourceIndex].chapterIndex
                    var target: Int? = null
                    var candidate = sourceIndex + 1
                    while (candidate < items.size) {
                        val item = items[candidate]
                        if (item.chapterIndex != chapter) break
                        if (item.publisherFloat?.contents?.any { it.sourceItemIndex == sourceIndex } == true) {
                            target = candidate
                            break
                        }
                        candidate++
                    }
                    target
                }
            targetIndex?.let(::ensurePublisherFloatFlow)
        }

        /**
         * Height of the content a heading must keep on its page (the first
         * lines of the following block), or 0 when nothing constrains it.
         * Reads only the shared [items] list — identical in both passes.
         */
        fun keepWithNextPx(headingIndex: Int): Int {
            var interPx = 0
            var j = headingIndex + 1
            val end = indexedItems?.loadedRange?.last?.plus(1) ?: items.size
            val limit = j + minOf(HEADING_LOOKAHEAD_ITEMS, end - j)
            while (j < limit) {
                val next = items[j]
                if (isItemHiddenByMarkdownFold(next, spec.toggledCollapsibleIds, spec.showMarkdownProperties)) {
                    j++
                    continue
                }
                if (next.suppressedByPublisherFloat && spec.settings.bookStyles) {
                    ensureSuppressedSourceFlow(j)
                    if (j !in normalFlowFloatSources) {
                        j++
                        continue
                    }
                }
                if (spec.settings.startChaptersOnNewPage &&
                    next.chapterIndex != items[headingIndex].chapterIndex
                ) {
                    return 0 // a forced chapter break follows anyway
                }
                ReaderMetrics.blankLinesBefore(next.element, spec.settings)?.let {
                    interPx += ReaderMetrics.spacerHeight(it, spec.fontSize).roundToPx()
                }
                val (nTop, nBottom) = ReaderMetrics.verticalPaddings(
                    next.element,
                    spec.fontSize,
                    spec.settings,
                )
                val nextSemanticFrames = next.publisherBoxes.markdownSemanticFrameBoxes()
                val nextBoxes = publisherBoxGeometry(
                    boxes = ReaderMetrics.publisherBoxes(next.publisherBoxes, next.element, spec.settings),
                    columnWidthPx = spec.contentWidthPx,
                    fontSizePx = fontSizePx,
                    partStartsElement = true,
                    partEndsElement = true,
                    enabled = spec.settings.bookStyles,
                    inlineWidths = inlineWidths,
                    viewportHeightPx = spec.contentHeightPx,
                ).withMarkdownFrameInsets(markdownFrameContentInsets(nextSemanticFrames, spec.language), spec.contentWidthPx)
                when (val el = next.element) {
                    is ContentElement.Table -> {
                        // A table after a heading: keep two text lines' worth.
                        return interPx + nextBoxes.topInsetPx + nTop.roundToPx() +
                            (spec.fontSize * spec.settings.lineHeight * 2).dp.roundToPx()
                    }

                    is ContentElement.Spacer ->
                        interPx += ReaderMetrics.spacerHeight(el, spec.fontSize).roundToPx()

                    ContentElement.Divider ->
                        interPx += ReaderMetrics.dividerHeight.roundToPx() +
                            nTop.roundToPx() + nBottom.roundToPx()

                    is ContentElement.Image -> {
                        val imageTotal = imageHeightPx(
                            element = el,
                            contentWidthPx = nextBoxes.contentWidthPx,
                            fontSizePx = fontSizePx,
                            maxHeightPx = maxImageHeightPx,
                            viewportHeightPx = spec.contentHeightPx.takeIf { spec.settings.bookStyles },
                            publisherOwnsWidth = publisherBoxesOwnImageWidth(
                                next.publisherBoxes,
                                spec.settings.bookStyles,
                            ),
                        ) + nextBoxes.topInsetPx + nTop.roundToPx()
                        // A sliver of the image counts — a full-page picture
                        // must not permanently exile the heading.
                        val twoLines =
                            (spec.fontSize * spec.settings.lineHeight * 2).dp.roundToPx()
                        return interPx + min(imageTotal, twoLines)
                    }

                    is ContentElement.Paragraph, is ContentElement.Heading -> {
                        val text = when (el) {
                            is ContentElement.Paragraph -> el.text
                            is ContentElement.Heading -> el.styledText
                        }
                        if (text.text.isBlank()) {
                            j++
                            continue
                        }
                        val boxWidthDp = nextBoxes.contentWidthPx.toDp()
                        val (sInset, eInset) =
                            ReaderMetrics.horizontalInsets(el, boxWidthDp, spec.fontSize)
                        val w = (nextBoxes.contentWidthPx -
                            sInset.roundToPx() - eInset.roundToPx())
                            .coerceAtLeast(1)
                        val bidiText = BidiLayoutText.of(text)
                        val nextLayout = measureParagraph(
                            text = bidiText.display,
                            style = textStyleCache.textStyle(el, spec.fontSize)
                                .withMarkdownCalloutBodyIndent(el, nextSemanticFrames),
                            widthPx = w,
                        )
                        // A following heading moves whole; a paragraph must
                        // contribute at least its first two lines.
                        val keepLines = if (el is ContentElement.Heading) {
                            nextLayout.lineCount - 1
                        } else {
                            min(BreakRules.MIN_ORPHAN_LINES - 1, nextLayout.lineCount - 1)
                        }
                        return interPx + nextBoxes.topInsetPx + nTop.roundToPx() +
                            ceil(nextLayout.getLineBottom(keepLines)).toInt()
                    }
                }
                j++
            }
            return 0
        }

        for (index in fromIndex.coerceAtLeast(0) until toIndex.coerceAtMost(items.size)) {
            if (previewReady()) return pages
            streamingItems?.prepare(index)?.let { first ->
                publisherSideBoxPlans.keys.removeAll { it < first }
                normalFlowFloatTargets.removeAll { it < first }
                normalFlowFloatSources.removeAll { it < first }
                checkedFloatTargets.removeAll { it < first }
                floatTargetBySource.keys.removeAll { it < first }
            }
            val item = items[index]
            val itemFontSize = inlineWidths.fittedFontSize(item.publisherBoxes, spec.contentWidthPx)
            val itemFontSizePx = itemFontSize.sp.toPx()
            val itemInlineWidths = inlineWidths.atFontSize(itemFontSize)
            if (index % 128 == 0) {
                yield()
            } else if (index % 32 == 0) {
                coroutineContext.ensureActive()
            }

            // Optionally start every chapter on a fresh page.
            if (spec.settings.startChaptersOnNewPage &&
                index > 0 &&
                item.chapterIndex != items[index - 1].chapterIndex &&
                pageHasParts
            ) {
                closePage()
            }

            // Collapsed Markdown bodies and hidden Properties cards stay in the
            // flat item stream (preserving stable itemIndex coordinates) but are
            // omitted from rendered pages.
            if (isItemHiddenByMarkdownFold(item, spec.toggledCollapsibleIds, spec.showMarkdownProperties)) {
                continue
            }

            // The cover already opens the book, on a page of its own.
            if (item.repeatsCover) {
                if (pageHasParts) closePage()
                continue
            }

            // The semantic leaves remain addressable, but a supported CSS
            // float subtree is drawn inside its following paragraph.
            if (spec.settings.bookStyles) {
                if (item.publisherFloat != null) ensurePublisherFloatFlow(index)
                if (item.suppressedByPublisherFloat) {
                    ensureSuppressedSourceFlow(index)
                    if (index !in normalFlowFloatSources) continue
                }
            }

            // Give a multi-leaf `break-inside:avoid` container the maximum
            // available page before laying out its first child. If it is taller
            // than one page it still degrades to ordinary continuations.
            if (pageHasParts && item.publisherBoxes.any { box ->
                    box.startsAtElement && !box.endsAtElement &&
                        box.style.breakInsideAvoid
                }
            ) {
                closePage()
            }

            // Paragraphs beside a figure stay on its page, where room for all of them is kept.
            val floatRunPlan = item.floatRun?.takeIf {
                spec.settings.bookStyles && it.targetIndex >= fromIndex && it.targetIndex !in normalFlowFloatTargets
            }?.let(::floatRunPlan)
            val followsFloat = floatRunPlan != null && item.publisherFloat == null && index in floatRunPlan.boxes

            val element = item.element
            val forcedBoxBreakBefore = item.publisherBoxes.any { box ->
                box.startsAtElement && box.style.pageBreakBefore
            }
            val forcedBoxBreakAfterPrevious = items.getOrNull(index - 1)
                ?.publisherBoxes?.any { box ->
                    box.endsAtElement && box.style.pageBreakAfter
                } == true
            if (pageHasParts && (forcedBoxBreakBefore || forcedBoxBreakAfterPrevious)) {
                closePage()
            }
            // The book's own forced break (CSS page-break-before: always).
            val elementBlock = when (element) {
                is ContentElement.Paragraph -> element.block
                is ContentElement.Heading -> element.block
                is ContentElement.Table -> element.block
                else -> null
            }
            val startsFile = elementBlock?.startsFile == true || (element as? ContentElement.Image)?.startsFile == true
            val breaksPage = elementBlock?.pageBreakBefore == true ||
                startsFile && spec.settings.startChaptersOnNewPage
            if (breaksPage && pageHasParts) closePage()
            // Drawn by [BlankLinesBefore] under the same condition: something stands above on this page.
            if (pageHasParts) ReaderMetrics.blankLinesBefore(element, spec.settings)?.let {
                usedPx += ReaderMetrics.spacerHeight(it, spec.fontSize).roundToPx()
            }

            val semanticFrames = item.publisherBoxes.markdownSemanticFrameBoxes()
            val boxGeometry = publisherBoxGeometry(
                boxes = ReaderMetrics.publisherBoxes(item.publisherBoxes, element, spec.settings),
                columnWidthPx = spec.contentWidthPx,
                fontSizePx = itemFontSizePx,
                partStartsElement = true,
                partEndsElement = true,
                enabled = spec.settings.bookStyles,
                inlineWidths = itemInlineWidths,
                viewportHeightPx = spec.contentHeightPx,
            ).withMarkdownFrameInsets(markdownFrameContentInsets(semanticFrames, spec.language), spec.contentWidthPx)
            // Short authored full-viewport flex pages begin as one group.
            // Oversized contents receive no centering spare and retain flow.
            if (pageHasParts && spec.settings.bookStyles &&
                item.publisherBoxes.any { it.startsAtElement &&
                    it.style.centerContentVertically && it.inlineContent != null } &&
                boxGeometry.topInsetPx > 0
            ) closePage()
            val boxContentWidthDp = boxGeometry.contentWidthPx.toDp()
            val (vTop, vBottom) = ReaderMetrics.verticalPaddings(
                element,
                itemFontSize,
                spec.settings,
            )
            val baseVPaddingPx = if (item.publisherBoxes.markdownCodeBlockBox() != null) {
                MARKDOWN_CODE_BODY_PADDING_DP.roundToPx() * 2
            } else {
                vTop.roundToPx() + vBottom.roundToPx()
            }
            // A paragraph that goes on below its drop cap or figure has no gap there.
            fun besidePaddingPx(endsElement: Boolean) = if (endsElement) baseVPaddingPx else baseVPaddingPx - vBottom.roundToPx()
            val markdownChrome = markdownBoxChrome(item.publisherBoxes, spec.toggledCollapsibleIds)
            val itemCollapsedBoxId = resolveCollapsedMarkdownBoxId(
                publisherBoxes = item.publisherBoxes,
                publisherStartsElement = true,
                toggledCollapsibleIds = spec.toggledCollapsibleIds,
            )

            when (element) {
                is ContentElement.Paragraph, is ContentElement.Heading -> {
                    val fullText = when (element) {
                        is ContentElement.Paragraph -> element.text
                        is ContentElement.Heading -> element.styledText
                    }
                    if (fullText.text.isBlank()) {
                        if (itemCollapsedBoxId != null || markdownChrome.hasChrome) {
                            val total = maxOf(
                                baseVPaddingPx + boxGeometry.topInsetPx + boxGeometry.bottomInsetPx +
                                    markdownChrome.topExtraPx + markdownChrome.bottomExtraPx,
                                markdownChrome.minHeightPx,
                            ).coerceAtLeast(1)
                            if (total > spec.contentHeightPx - usedPx && pageHasParts) closePage()
                            if (anchorsOnly) {
                                recordPart(heightPx = total, index = index, charStart = 0)
                            } else {
                                addPart(
                                    PagePart(
                                        itemIndex = index,
                                        element = element,
                                        text = fullText,
                                        isParagraphStart = true,
                                        charStart = 0,
                                        charEnd = 0,
                                        publisherBoxes = item.publisherBoxes,
                                        publisherStartsElement = true,
                                        publisherEndsElement = true,
                                        allowsVerticalScroll = total > spec.contentHeightPx,
                                        collapsedBoxId = itemCollapsedBoxId,
                                    ),
                                    heightPx = total,
                                    index = index,
                                    charStart = 0,
                                )
                            }
                        }
                        continue
                    }

                    val (startInset, endInset) =
                        ReaderMetrics.horizontalInsets(element, boxContentWidthDp, itemFontSize)
                    val widthPx =
                        boxGeometry.contentWidthPx -
                            startInset.roundToPx() - endInset.roundToPx()
                    val fullBidi = BidiLayoutText.of(fullText)
                    val layout = measureParagraph(
                        text = fullBidi.display,
                        style = textStyleCache.textStyle(element, itemFontSize)
                            .withMarkdownCalloutBodyIndent(element, semanticFrames)
                            .withPublisherHangingIndent(boxGeometry, spec.density, true)
                            .fittingTitle(element, widthPx, measurer, spec.density, spec.bookFonts, spec.settings.bookStyles),
                        widthPx = widthPx,
                    )

                    // Headings: never split across pages, and never strand at
                    // a page bottom without the first lines of what follows.
                    if (element is ContentElement.Heading && pageHasParts) {
                        val vPaddingPx = baseVPaddingPx + boxGeometry.topInsetPx +
                            boxGeometry.bottomInsetPx + markdownChrome.topExtraPx +
                            markdownChrome.bottomExtraPx
                        val ownHeight = ceil(layout.getLineBottom(layout.lineCount - 1)).toInt()
                        val totalHeadingHeight = maxOf(ownHeight + vPaddingPx, markdownChrome.minHeightPx)
                        val fitsSomePage = totalHeadingHeight <= spec.contentHeightPx
                        val remainingHere = spec.contentHeightPx - usedPx
                        if (fitsSomePage &&
                            (
                                totalHeadingHeight > remainingHere ||
                                    !BreakRules.headingFits(
                                        remainingAfterHeadingPx = remainingHere - totalHeadingHeight,
                                        requiredNextPx = keepWithNextPx(index),
                                        pageHasOtherContent = true,
                                    )
                                )
                        ) {
                            closePage()
                        }
                    }

                    if (element is ContentElement.Paragraph) {
                        val avoidsBreak = spec.settings.bookStyles &&
                            item.publisherBoxes.any { box ->
                                box.startsAtElement && box.endsAtElement &&
                                    box.style.breakInsideAvoid
                            }
                        val wholeHeight = maxOf(
                            layout.height + baseVPaddingPx +
                                boxGeometry.topInsetPx + boxGeometry.bottomInsetPx +
                                markdownChrome.topExtraPx + markdownChrome.bottomExtraPx,
                            markdownChrome.minHeightPx,
                        )
                        if (!followsFloat && shouldMoveAvoidBlockToFreshPage(
                                breakInsideAvoid = avoidsBreak,
                                pageHasOtherContent = pageHasParts,
                                wholeHeightPx = wholeHeight,
                                remainingHeightPx = spec.contentHeightPx - usedPx,
                                pageHeightPx = spec.contentHeightPx,
                            )
                        ) {
                            closePage()
                        }
                    }

                    // Side-box composites (drop caps, floated images) consume
                    // the paragraph's first characters; the loop below then
                    // packs the remainder from a fresh full-width layout.
                    var packedText = fullText
                    var packedBidi = fullBidi
                    var packLayout = layout
                    var packBase = 0
                    var firstPart = true

                    if (element is ContentElement.Paragraph) {
                        val floatImage = element.block?.floatImage
                        fun addFloatImageAsBlock() {
                            val image = floatImage ?: return
                            val aspect = imageAspectRatio(image.path) ?: 1.4f
                            val wantedHeight = min(
                                (boxGeometry.contentWidthPx * aspect).roundToInt(),
                                maxImageHeightPx,
                            )
                            val imagePadPx = 12.dp.roundToPx() * 2
                            val storedHeight = min(
                                wantedHeight,
                                (spec.contentHeightPx - imagePadPx).coerceAtLeast(1),
                            )
                            val total = storedHeight + imagePadPx
                            if (total > spec.contentHeightPx - usedPx && pageHasParts) {
                                closePage()
                            }
                            if (anchorsOnly) {
                                recordPart(heightPx = total, index = index, charStart = 0)
                            } else {
                                addPart(
                                    PagePart(
                                        itemIndex = index,
                                        element = element,
                                        imageHeightPx = storedHeight,
                                        floatImagePath = image.path,
                                        // This synthesized fallback is the image,
                                        // not another fragment of the paragraph's
                                        // retained container box.
                                        publisherBoxes = emptyList(),
                                        publisherStartsElement = true,
                                        publisherEndsElement = true,
                                    ),
                                    heightPx = total,
                                    index = index,
                                    charStart = 0,
                                )
                            }
                        }
                        if (floatImage != null && !spec.settings.bookStyles) {
                            // Publisher formatting off: the float is a plain
                            // block image above its paragraph.
                            addFloatImageAsBlock()
                        }
                        var sideBox = when {
                            followsFloat -> floatRunPlan?.boxes?.get(index)
                            item.publisherFloat == null -> planSideBox(
                                element, measurer, spec.density, spec.settings,
                                itemFontSize, spec.bookFonts, spec.language, widthPx,
                            )

                            index in normalFlowFloatTargets -> null
                            else -> publisherSideBoxPlan(index)
                        }
                        if (sideBox != null) {
                            val compositePadding = besidePaddingPx(sideBox.besideEndChar >= fullText.length) + boxGeometry.topInsetPx +
                                if (sideBox.besideEndChar >= fullText.length) {
                                    boxGeometry.bottomInsetPx
                                } else {
                                    0
                                }
                            if (sideBox.compositeHeightPx.toLong() + compositePadding >
                                spec.contentHeightPx
                            ) {
                                // A legacy float/drop cap is not allowed to
                                // consume characters inside an indivisible
                                // clipped page part. Preserve the image as a
                                // bounded block and paginate the full paragraph.
                                if (floatImage != null && spec.settings.bookStyles) {
                                    addFloatImageAsBlock()
                                }
                                sideBox = null
                            }
                        }
                        if (sideBox != null) {
                            val compositeAnchorIndex = item.publisherFloat
                                ?.contents
                                ?.minOfOrNull(ReaderPublisherFloatContent::sourceItemIndex)
                                ?: index
                            val sideBoxEndsElement = sideBox.besideEndChar >= fullText.length
                            val compositePadding = besidePaddingPx(sideBoxEndsElement) + boxGeometry.topInsetPx +
                                markdownChrome.topExtraPx +
                                if (sideBoxEndsElement) boxGeometry.bottomInsetPx + markdownChrome.bottomExtraPx else 0
                            val compositeTotal = maxOf(
                                sideBox.compositeHeightPx + compositePadding,
                                markdownChrome.minHeightPx,
                            )
                            val wantedHeight = if (item.publisherFloat != null) maxOf(compositeTotal, floatRunPlan?.heightPx ?: 0) else compositeTotal
                            if (wantedHeight > spec.contentHeightPx - usedPx &&
                                pageHasParts && !followsFloat
                            ) {
                                closePage()
                            }
                            if (anchorsOnly) {
                                recordPart(
                                    heightPx = compositeTotal,
                                    index = compositeAnchorIndex,
                                    charStart = 0,
                                )
                            } else {
                                val capLen = sideBox.capText?.length ?: 0
                                addPart(
                                    PagePart(
                                        itemIndex = index,
                                        element = element,
                                        text = fullText.subSequence(
                                            capLen, sideBox.besideEndChar,
                                        ),
                                        isParagraphStart = true,
                                        charStart = capLen,
                                        charEnd = sideBox.besideEndChar,
                                        sideBox = sideBox,
                                        publisherBoxes = item.publisherBoxes,
                                        publisherStartsElement = true,
                                        publisherEndsElement = sideBoxEndsElement,
                                        collapsedBoxId = itemCollapsedBoxId,
                                    ),
                                    heightPx = compositeTotal,
                                    index = compositeAnchorIndex,
                                    charStart = 0,
                                )
                            }
                            if (sideBox.besideEndChar >= fullText.length) continue
                            packBase = sideBox.besideEndChar
                            firstPart = false
                            packedText = fullText.subSequence(packBase, fullText.length)
                            packedBidi = BidiLayoutText.of(packedText)
                            packLayout = measureParagraph(
                                text = packedBidi.display,
                                style = textStyleCache.textStyle(
                                    element, itemFontSize, isParagraphStart = false,
                                ).withMarkdownCalloutBodyIndent(element, semanticFrames)
                                    .withPublisherHangingIndent(boxGeometry, spec.density, false),
                                widthPx = widthPx,
                            )
                        }
                    }

                    val raw = packedText.text
                    var cursor = 0
                    while (cursor < raw.length) {
                        if (previewReady()) return pages
                        // Skip whitespace a previous cut left behind.
                        while (cursor < raw.length && raw[cursor].isWhitespace()) cursor++
                        if (cursor >= raw.length) break

                        val elementCharStart = packBase + cursor
                        val publisherStartsElement = elementCharStart == 0
                        val belowSideBox = packBase > 0 && cursor == 0 && pageHasParts
                        val leadingPadding = baseVPaddingPx - (if (belowSideBox) vTop.roundToPx() else 0) +
                            if (publisherStartsElement) boxGeometry.topInsetPx + markdownChrome.topExtraPx else 0
                        val remaining = spec.contentHeightPx - usedPx - leadingPadding

                        var cachedFragmentStyle: TextStyle? = null
                        fun resolveFragmentStyle(): TextStyle = cachedFragmentStyle
                            ?: textStyleCache.textStyle(
                                element, itemFontSize, isParagraphStart = firstPart,
                            ).withMarkdownCalloutBodyIndent(element, semanticFrames)
                                .withPublisherHangingIndent(boxGeometry, spec.density, firstPart)
                                .fittingTitle(element, widthPx, measurer, spec.density, spec.bookFonts, spec.settings.bookStyles)
                                .also { cachedFragmentStyle = it }
                        fun measureFragment(end: Int): MeasuredParagraph =
                            measureParagraph(BidiLayoutText.of(packedText.subSequence(cursor, end)).display, resolveFragmentStyle(), widthPx)

                        // The lines of the text from here on, the same ones that [ReaderText] draws.
                        // How many of them fit into the remaining page height?
                        var windowEnd = cursor
                        var lines: MeasuredParagraph
                        var linesBidi: BidiLayoutText
                        var endLine: Int
                        do {
                            windowEnd = continuedEnd(cursor, windowEnd, raw.length)
                            if (cursor == 0 && windowEnd == raw.length) {
                                lines = packLayout
                                linesBidi = packedBidi
                            } else {
                                linesBidi = BidiLayoutText.of(packedText.subSequence(cursor, windowEnd))
                                lines = measureParagraph(linesBidi.display, resolveFragmentStyle(), widthPx)
                            }
                            endLine = 0
                            while (endLine + 1 < lines.lineCount && lines.getLineBottom(endLine + 1) <= remaining) endLine++
                        } while (windowEnd < raw.length && endLine + BreakRules.MIN_WIDOW_LINES >= lines.lineCount - 1)
                        fun lineEnd(line: Int) = cursor + linesBidi.sourceOffset(lines.getLineEnd(line))
                        // A piece that ends inside a line draws as a text of its own.
                        fun heightUpTo(end: Int, line: Int): Int =
                            if (end == lineEnd(line)) ceil(lines.getLineBottom(line)).toInt() else measureFragment(end).height
                        var endChar: Int
                        var fragmentHeight: Int
                        while (true) {
                            val lastLine = windowEnd == raw.length && endLine >= lines.lineCount - 1
                            endChar = if (lastLine) {
                                raw.length
                            } else {
                                lineEnd(endLine)
                            }
                            if (!lastLine) {
                                // Never cut mid-word (auto-hyphenation breaks words).
                                endChar = retreatToWordBoundary(raw, cursor, endChar)
                                if (endChar <= cursor) {
                                    endChar = lineEnd(endLine)
                                }
                            }
                            endChar = readerAtomicBreakOffset(packedText, endChar, cursor)
                            fragmentHeight = heightUpTo(endChar, endLine)
                            if (fragmentHeight <= remaining || endLine == 0) break
                            endLine--
                        }

                        if (fragmentHeight > remaining && pageHasParts) {
                            // Doesn't fit on this page — retry on a fresh one.
                            closePage()
                            continue
                        }
                        if (endChar <= cursor) break // safety against stalls

                        // Widow/orphan control at a real cut: keep at least
                        // two lines on each side of the page break. Decisions
                        // read the big layout's line indices only, so both
                        // pagination passes agree by construction.
                        if (endLine < lines.lineCount - 1) {
                            val decision = BreakRules.splitDecision(
                                startLine = 0,
                                endLine = endLine,
                                lineCount = lines.lineCount,
                                isFirstFragment = firstPart,
                                pageHasOtherContent = pageHasParts,
                            )
                            when (decision) {
                                BreakRules.SplitDecision.MoveToNextPage -> {
                                    closePage()
                                    continue
                                }

                                is BreakRules.SplitDecision.PlaceFewer -> {
                                    endLine = decision.endLine
                                    endChar = lineEnd(endLine)
                                    retreatToWordBoundary(raw, cursor, endChar)
                                        .takeIf { it > cursor }
                                        ?.let { endChar = it }
                                    endChar = readerAtomicBreakOffset(packedText, endChar, cursor)
                                    // Fewer trailing lines only shrink the
                                    // fragment — it still fits the page.
                                    fragmentHeight = heightUpTo(endChar, endLine)
                                }

                                BreakRules.SplitDecision.Place -> Unit
                            }
                        }
                        if (endChar <= cursor) break // safety against stalls

                        // A piece on its own is broken anew, and may leave a word alone in a line more than
                        // there is room for: it opens the next page.
                        val linesHere = endLine + 1
                        if (endChar < raw.length && endChar != lineEnd(endLine) && linesHere > 1) {
                            val fragment = measureFragment(endChar)
                            if (fragment.lineCount == linesHere + 1) {
                                val source = BidiLayoutText.of(packedText.subSequence(cursor, endChar))
                                val fullLines = cursor + source.sourceOffset(fragment.getLineEnd(linesHere - 1))
                                val shorter = readerAtomicBreakOffset(packedText, retreatToWordBoundary(raw, cursor, fullLines), cursor)
                                if (shorter in (cursor + 1) until endChar) {
                                    endChar = shorter
                                    fragmentHeight = measureFragment(endChar).height
                                }
                            }
                        }

                        val elementCharEnd = packBase + endChar
                        val publisherEndsElement = elementCharEnd >= fullText.length
                        val fragmentPadding = leadingPadding +
                            if (publisherEndsElement) boxGeometry.bottomInsetPx + markdownChrome.bottomExtraPx else 0
                        val partHeight = maxOf(
                            fragmentHeight + fragmentPadding,
                            if (publisherStartsElement) markdownChrome.minHeightPx else 0,
                        )
                        if (partHeight > spec.contentHeightPx - usedPx && pageHasParts) {
                            closePage()
                            continue
                        }

                        if (anchorsOnly) {
                            recordPart(
                                heightPx = partHeight,
                                index = index,
                                charStart = packBase + cursor,
                            )
                        } else {
                            addPart(
                                PagePart(
                                    itemIndex = index,
                                    element = element,
                                    text = packedText.subSequence(cursor, endChar),
                                    isParagraphStart = firstPart,
                                    charStart = packBase + cursor,
                                    charEnd = packBase + endChar,
                                    publisherBoxes = item.publisherBoxes,
                                    publisherStartsElement = publisherStartsElement,
                                    publisherEndsElement = publisherEndsElement,
                                    allowsVerticalScroll = partHeight > spec.contentHeightPx,
                                    collapsedBoxId = if (publisherStartsElement) itemCollapsedBoxId else null,
                                ),
                                heightPx = partHeight,
                                index = index,
                                charStart = packBase + cursor,
                            )
                        }
                        firstPart = false
                        cursor = endChar

                        if (cursor < raw.length) closePage() // page filled mid-element
                    }
                }

                is ContentElement.Image -> {
                    val heightPx = imageHeightPx(
                        element = element,
                        contentWidthPx = boxGeometry.contentWidthPx,
                        fontSizePx = itemFontSizePx,
                        maxHeightPx = maxImageHeightPx,
                        viewportHeightPx = spec.contentHeightPx.takeIf { spec.settings.bookStyles },
                        publisherOwnsWidth = publisherBoxesOwnImageWidth(
                            item.publisherBoxes,
                            spec.settings.bookStyles,
                        ),
                    )
                    val vPaddingPx = baseVPaddingPx + boxGeometry.topInsetPx +
                        boxGeometry.bottomInsetPx + markdownChrome.topExtraPx +
                        markdownChrome.bottomExtraPx
                    val total = maxOf(heightPx + vPaddingPx, markdownChrome.minHeightPx)
                    if (total > spec.contentHeightPx - usedPx && pageHasParts) closePage()
                    val storedImageHeight = min(
                        heightPx,
                        (spec.contentHeightPx - vPaddingPx).coerceAtLeast(1),
                    )
                    val partHeight = maxOf(storedImageHeight + vPaddingPx, markdownChrome.minHeightPx)
                    if (anchorsOnly) {
                        recordPart(heightPx = partHeight, index = index)
                    } else {
                        addPart(
                            PagePart(
                                itemIndex = index,
                                element = element,
                                imageHeightPx = storedImageHeight,
                                publisherBoxes = item.publisherBoxes,
                                allowsVerticalScroll = partHeight > spec.contentHeightPx,
                                collapsedBoxId = itemCollapsedBoxId,
                            ),
                            heightPx = partHeight,
                            index = index,
                        )
                    }
                }

                ContentElement.Divider -> {
                    val vPaddingPx = baseVPaddingPx + boxGeometry.topInsetPx +
                        boxGeometry.bottomInsetPx + markdownChrome.topExtraPx +
                        markdownChrome.bottomExtraPx
                    val total = maxOf(ReaderMetrics.dividerHeight.roundToPx() + vPaddingPx, markdownChrome.minHeightPx)
                    if (total > spec.contentHeightPx - usedPx && pageHasParts) closePage()
                    if (anchorsOnly) {
                        recordPart(total, index)
                    } else {
                        addPart(
                            PagePart(
                                itemIndex = index,
                                element = element,
                                publisherBoxes = item.publisherBoxes,
                                collapsedBoxId = itemCollapsedBoxId,
                            ),
                            total,
                            index,
                        )
                    }
                }

                is ContentElement.Spacer -> {
                    // Blank lines vanish at page boundaries, like in print.
                    val hasPublisherSurface = spec.settings.bookStyles &&
                        item.publisherBoxes.any { box ->
                            box.style.backgroundColorArgb != null ||
                                box.style.borderTop != null || box.style.borderRight != null ||
                                box.style.borderBottom != null || box.style.borderLeft != null
                        }
                    val hasIntentionalPublisherGap = item.publisherBoxes.any { box ->
                        (spec.settings.bookStyles && (box.style.minHeightEm ?: 0f) > 0f) ||
                            box.style.pageBreakBefore || box.style.pageBreakAfter
                    }
                    val hasMarkdownCard = itemCollapsedBoxId != null || markdownChrome.hasChrome
                    if (pageHasParts || hasPublisherSurface || hasIntentionalPublisherGap || hasMarkdownCard) {
                        val total = maxOf(
                            ReaderMetrics.spacerHeight(element, itemFontSize).roundToPx() +
                                boxGeometry.topInsetPx + boxGeometry.bottomInsetPx +
                                markdownChrome.topExtraPx + markdownChrome.bottomExtraPx,
                            markdownChrome.minHeightPx,
                        )
                        if (total > spec.contentHeightPx - usedPx && pageHasParts) {
                            closePage()
                        }
                        // An ordinary blank line disappears after moving to a
                        // page boundary. A decorated spacer is real publisher
                        // content and must be retried on that fresh page.
                        if (pageHasParts || hasPublisherSurface || hasIntentionalPublisherGap || hasMarkdownCard) {
                            if (anchorsOnly) {
                                recordPart(total, index)
                            } else {
                                addPart(
                                    PagePart(
                                        itemIndex = index,
                                        element = element,
                                        publisherBoxes = item.publisherBoxes,
                                        allowsVerticalScroll = total > spec.contentHeightPx,
                                        collapsedBoxId = itemCollapsedBoxId,
                                    ),
                                    total,
                                    index,
                                )
                            }
                        }
                    }
                }

                is ContentElement.Table -> {
                    if (element.rows.isEmpty()) continue
                    val layout = measureTableLayout(
                        element, measurer, spec.density, spec.settings,
                        itemFontSize, boxGeometry.contentWidthPx,
                        spec.language, spec.bookFonts,
                    )
                    val avoidsBreak = spec.settings.bookStyles &&
                        item.publisherBoxes.any { box ->
                            box.startsAtElement && box.endsAtElement &&
                                box.style.breakInsideAvoid
                        }
                    val wholeTableHeight = maxOf(
                        layout.rowHeightsPx.sum() + baseVPaddingPx +
                            boxGeometry.topInsetPx + boxGeometry.bottomInsetPx +
                            markdownChrome.topExtraPx + markdownChrome.bottomExtraPx,
                        markdownChrome.minHeightPx,
                    )
                    if (shouldMoveAvoidBlockToFreshPage(
                            breakInsideAvoid = avoidsBreak,
                            pageHasOtherContent = pageHasParts,
                            wholeHeightPx = wholeTableHeight,
                            remainingHeightPx = spec.contentHeightPx - usedPx,
                            pageHeightPx = spec.contentHeightPx,
                        )
                    ) {
                        closePage()
                    }
                    val repeatHeader = element.rows.first().isHeader && element.rows.size > 1
                    var row = 0
                    while (row < element.rows.size) {
                        if (previewReady()) return pages
                        val headerPx = if (row > 0 && repeatHeader) layout.rowHeightsPx[0] else 0
                        val publisherStartsElement = row == 0
                        val leadingPadding = baseVPaddingPx +
                            if (publisherStartsElement) boxGeometry.topInsetPx + markdownChrome.topExtraPx else 0
                        val remaining =
                            spec.contentHeightPx - usedPx - leadingPadding - headerPx
                        var end = TableGrid.rowsThatFit(
                            layout.rowHeightsPx, layout.grid.noBreakAfterRow, row, remaining,
                        )
                        if (end == row) {
                            if (pageHasParts) {
                                // Retry on a fresh page.
                                closePage()
                                continue
                            }
                            // Even an empty page can't hold a safe break:
                            // rowspan barriers or a giant row. Keep the whole
                            // first unbreakable group together; an oversized
                            // part becomes page-locally scrollable below.
                            end = firstUnbreakableTableGroupEnd(
                                startRow = row,
                                rowCount = element.rows.size,
                                noBreakAfterRow = layout.grid.noBreakAfterRow,
                            )
                        }
                        val completionFit = fitTableCompletion(
                            startRow = row,
                            proposedEndExclusive = end,
                            rowHeightsPx = layout.rowHeightsPx,
                            noBreakAfterRow = layout.grid.noBreakAfterRow,
                            bottomInsetPx = boxGeometry.bottomInsetPx + markdownChrome.bottomExtraPx,
                            remainingHeightPx = remaining,
                            freshRemainingHeightPx = spec.contentHeightPx -
                                leadingPadding - headerPx,
                            pageHasOtherContent = pageHasParts,
                        )
                        if (completionFit.moveToFreshPage) {
                            // The rows fit here only because the authored
                            // bottom edge was forgotten. Retry the completing
                            // fragment intact on a fresh page.
                            closePage()
                            continue
                        }
                        end = completionFit.endExclusive
                        val publisherEndsElement = end >= element.rows.size
                        var partHeight = headerPx + leadingPadding +
                            if (publisherEndsElement) boxGeometry.bottomInsetPx + markdownChrome.bottomExtraPx else 0
                        for (r in row until end) partHeight += layout.rowHeightsPx[r]
                        if (publisherStartsElement) {
                            partHeight = maxOf(partHeight, markdownChrome.minHeightPx)
                        }
                        if (anchorsOnly) {
                            recordPart(heightPx = partHeight, index = index, charStart = row)
                        } else {
                            addPart(
                                PagePart(
                                    itemIndex = index,
                                    element = element,
                                    rowStart = row,
                                    rowEnd = end,
                                    tableLayout = layout,
                                    headerRepeated = row > 0 && repeatHeader,
                                    charStart = row,
                                    charEnd = end,
                                    publisherBoxes = item.publisherBoxes,
                                    publisherStartsElement = publisherStartsElement,
                                    publisherEndsElement = publisherEndsElement,
                                    allowsVerticalScroll = partHeight > spec.contentHeightPx,
                                    collapsedBoxId = if (publisherStartsElement) itemCollapsedBoxId else null,
                                ),
                                heightPx = partHeight,
                                index = index,
                                charStart = row,
                            )
                        }
                        row = end
                        if (row < element.rows.size) closePage()
                    }
                }
            }
        }
    }

    closePage()
    return pages
}

/**
 * CSS `break-inside: avoid` is honored only when the complete block fits on a
 * fresh page. Oversized content must remain splittable or pagination can
 * livelock forever trying to satisfy an impossible request.
 */
internal fun shouldMoveAvoidBlockToFreshPage(
    breakInsideAvoid: Boolean,
    pageHasOtherContent: Boolean,
    wholeHeightPx: Int,
    remainingHeightPx: Int,
    pageHeightPx: Int,
): Boolean = breakInsideAvoid && pageHasOtherContent &&
    wholeHeightPx <= pageHeightPx && wholeHeightPx > remainingHeightPx

/** An indivisible float may only suppress its normal-flow source when it fits. */
internal fun publisherFloatNeedsNormalFlow(
    compositeHeightPx: Int?,
    verticalInsetsPx: Int,
    pageHeightPx: Int,
): Boolean = compositeHeightPx == null ||
    compositeHeightPx.toLong() + verticalInsetsPx.coerceAtLeast(0) > pageHeightPx

internal data class TableCompletionFit(
    val endExclusive: Int,
    val moveToFreshPage: Boolean,
)

internal fun firstUnbreakableTableGroupEnd(
    startRow: Int,
    rowCount: Int,
    noBreakAfterRow: BooleanArray,
): Int {
    if (rowCount <= 0) return 0
    var end = (startRow.coerceIn(0, rowCount - 1) + 1).coerceAtMost(rowCount)
    while (end < rowCount && noBreakAfterRow.getOrElse(end - 1) { false }) end++
    return end
}

/** Reserve the authored bottom box edge when the current fragment completes a table. */
internal fun fitTableCompletion(
    startRow: Int,
    proposedEndExclusive: Int,
    rowHeightsPx: IntArray,
    noBreakAfterRow: BooleanArray,
    bottomInsetPx: Int,
    remainingHeightPx: Int,
    freshRemainingHeightPx: Int,
    pageHasOtherContent: Boolean,
): TableCompletionFit {
    val rowCount = rowHeightsPx.size
    if (proposedEndExclusive < rowCount || bottomInsetPx <= 0) {
        return TableCompletionFit(proposedEndExclusive, false)
    }
    var rowsHeight = 0L
    for (row in startRow.coerceAtLeast(0) until rowCount) rowsHeight += rowHeightsPx[row]
    val completedHeight = rowsHeight + bottomInsetPx
    if (completedHeight <= remainingHeightPx) {
        return TableCompletionFit(proposedEndExclusive, false)
    }
    if (pageHasOtherContent && completedHeight <= freshRemainingHeightPx) {
        return TableCompletionFit(proposedEndExclusive, true)
    }

    // The completing fragment is oversized even on an empty page. End at the
    // latest legal row boundary, so its continuation owns the bottom edge.
    var candidate = rowCount - 1
    while (candidate > startRow && noBreakAfterRow.getOrElse(candidate - 1) { false }) {
        candidate--
    }
    return TableCompletionFit(
        endExclusive = candidate.takeIf { it > startRow } ?: proposedEndExclusive,
        moveToFreshPage = false,
    )
}

/** height / width of the image file, or null when it cannot be decoded. */
/**
 * On-screen height of a book image. A size the book's CSS asks for wins:
 * ornaments marked `height: 1em` stay letter-sized instead of being blown
 * up to the full column. Measurement and rendering both go through here.
 */
internal fun imageHeightPx(
    element: ContentElement.Image,
    contentWidthPx: Int,
    fontSizePx: Float,
    maxHeightPx: Int,
    publisherOwnsWidth: Boolean = false,
    viewportHeightPx: Int? = null,
): Int {
    // A deferred Mermaid diagram keeps the same page coordinates before and
    // after rendering, including when it is shown as a scrollable code card.
    val aspect = if (element.mermaidSource != null) 0.75f else imageAspectRatio(element.path) ?: 1.4f
    val authoredViewportLimit = element.maxHeightViewportFrac
        ?.takeIf { it.isFinite() && it > 0f }
        ?.let { fraction -> viewportHeightPx?.let { (it * fraction).roundToInt() } }
    val authoredEmLimit = element.maxHeightEm
        ?.takeIf { it.isFinite() && it > 0f }
        ?.let { (it * fontSizePx).roundToInt() }
    val authoredLimit = authoredViewportLimit != null || authoredEmLimit != null
    val readerLimit = if (authoredLimit && viewportHeightPx != null) {
        viewportHeightPx
    } else maxHeightPx
    val heightLimit = minOf(
        readerLimit,
        authoredViewportLimit ?: Int.MAX_VALUE,
        authoredEmLimit ?: Int.MAX_VALUE,
    ).coerceAtLeast(1)
    element.heightEm?.let { heightEm ->
        val wanted = (heightEm * fontSizePx).roundToInt()
        // An explicit height must also respect authored width caps.
        val availableWidth = imageWidthPx(element, contentWidthPx, fontSizePx, publisherOwnsWidth)
        val widthAtWanted = wanted / aspect
        val fitted = if (widthAtWanted > availableWidth) {
            (availableWidth * aspect).roundToInt()
        } else {
            wanted
        }
        return fitted.coerceIn(1, heightLimit)
    }
    val width = imageWidthPx(element, contentWidthPx, fontSizePx, publisherOwnsWidth)
    return min((width * aspect).roundToInt(), heightLimit).coerceAtLeast(1)
}

/**
 * Width shared by pagination and Compose. HTML mapping retains an image's CSS
 * width both on the semantic image (for publisher formatting off) and on its
 * structural box (for the full box model). When that box is active, applying
 * the semantic width a second time would turn 90% into 81%.
 */
internal fun imageWidthPx(
    element: ContentElement.Image,
    contentWidthPx: Int,
    fontSizePx: Float,
    publisherOwnsWidth: Boolean = false,
): Int {
    val available = contentWidthPx.coerceAtLeast(1)
    if (publisherOwnsWidth) return available
    val requested = when {
        element.widthFrac != null -> available * element.widthFrac.coerceIn(0.01f, 1f)
        element.widthEm != null -> element.widthEm.coerceAtLeast(0.05f) * fontSizePx
        else -> available.toFloat()
    }
    val maximumWidth = listOfNotNull(
        element.maxWidthFrac?.takeIf { it.isFinite() && it > 0f }?.let { available * it },
        element.maxWidthEm?.takeIf { it.isFinite() && it > 0f }?.let { fontSizePx * it },
    ).minOrNull()
    return minOf(requested, maximumWidth ?: available.toFloat())
        .roundToInt().coerceIn(1, available)
}

internal fun publisherBoxesOwnImageWidth(
    boxes: List<ReaderPublisherBox>,
    enabled: Boolean,
): Boolean = enabled && boxes.any { box ->
    box.style.widthFrac != null || box.style.widthEm != null ||
        box.style.maxWidthFrac != null || box.style.maxWidthEm != null
}

/** Moves [end] back to the last whitespace so continuations start at a word. */
internal fun retreatToWordBoundary(text: String, start: Int, end: Int): Int {
    if (end >= text.length) return end
    if (text[end - 1].isWhitespace() || text[end].isWhitespace()) return end
    var i = end - 1
    while (i > start && !text[i].isWhitespace()) i--
    return if (i <= start) end else i + 1
}
