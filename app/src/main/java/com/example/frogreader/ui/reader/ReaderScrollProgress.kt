package com.example.frogreader.ui.reader

import com.example.frogreader.data.model.BookIndex
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.ParagraphStyle
import kotlin.math.max
import kotlin.math.min

/** Completion/last-item visibility derived from the scroll reader's viewport. */
internal data class ReaderScrollCompletionState(
    val lastPage: Boolean,
    val completion: Boolean,
)

/** Compact metadata for Markdown fold spans so hidden items never force chapter preparation. */
internal data class ScrollMarkdownFoldSpan(
    val id: String,
    val kind: MarkdownBoxKind,
    val collapsible: Boolean,
    val defaultFolded: Boolean,
    val globalStart: Int,
    val globalEndExclusive: Int,
)

/** Live scroll reading produced from one [ScrollProgressModel] layout measurement. */
internal data class ScrollProgressSample(
    val fraction: Float,
    val anchorLocalIndex: Int,
    val anchorGlobalIndex: Int,
    val reachedEnd: Boolean,
    /** Approximate vertical scroll pixels per 1.0 change in [fraction] at this viewport. */
    val pixelsPerFraction: Float = 0f,
) {
    /** Closed-loop pixel delta to converge from [fraction] onto [targetFraction]. */
    fun correctionPxToward(targetFraction: Float, maxStepPx: Float): Float {
        if (!targetFraction.isFinite() || !pixelsPerFraction.isFinite() || pixelsPerFraction <= 0f) return 0f
        val delta = (targetFraction.coerceIn(0f, 1f) - fraction) * pixelsPerFraction
        return if (delta.isFinite()) delta.coerceIn(-maxStepPx, maxStepPx) else 0f
    }
}

/** Resolved scroll seek destination, preserving intra-item fractional offset. */
internal data class ScrollSeekTarget(
    val globalItemIndex: Int,
    val localItemIndex: Int,
    val intraItemFraction: Float,
)

/** Approximate visual line-equivalents for one screenful of reading content. */
internal const val DEFAULT_SCROLL_SCREEN_LINES = 28.0

/** Default decoded-byte weight assigned to a leading cover item in an indexed FRB book. */
internal const val INDEXED_COVER_SCROLL_WEIGHT = 1000.0

/** Approximate decoded FRB bytes per rendered body line for window-invariant tail hold. */
private const val INDEXED_BYTES_PER_SCROLL_LINE = 70.0

/**
 * Estimates the relative vertical visual height of [element] in approximate
 * body-text line equivalents.
 *
 * Allocating zero objects per call keeps whole-book computation under ~2 ms on
 * Default even for very large novels while eliminating the 20x–100x velocity
 * spikes caused by treating spacers, short dialogue lines, long paragraphs,
 * code blocks, tables, and full-width images as equal `1.0` units.
 */
internal fun estimateElementScrollWeight(element: ContentElement): Float = when (element) {
    is ContentElement.Paragraph -> {
        val raw = element.text.text
        val scale = (element.block?.fontScale ?: 1f).coerceIn(0.65f, 2.2f)
        val baseCharsPerLine = if (element.style == ParagraphStyle.POEM) 40f else 54f
        val charsPerLine = (baseCharsPerLine / scale).coerceAtLeast(18f)
        val lines = estimateWrappedLines(raw, charsPerLine)
        val spacing = 0.65f +
            ((element.block?.spaceBeforeEm ?: 0f).coerceIn(0f, 6f) +
                (element.block?.spaceAfterEm ?: 0f).coerceIn(0f, 6f)) * 0.45f
        var weight = lines * scale + spacing
        if (element.block?.floatImage != null) {
            weight = max(weight, 6f)
        }
        weight.coerceAtLeast(1.2f)
    }

    is ContentElement.Heading -> {
        val levelScale = when (element.level) {
            1 -> 1.75f
            2 -> 1.5f
            3 -> 1.35f
            else -> 1.2f
        }
        val scale = (element.block?.fontScale ?: levelScale).coerceIn(0.85f, 2.5f)
        val charsPerLine = (54f / scale).coerceAtLeast(16f)
        val lines = estimateWrappedLines(element.text, charsPerLine)
        val padding = if (element.level <= 2) 1.6f else 1.2f
        (lines * scale + padding).coerceAtLeast(2.2f)
    }

    is ContentElement.Image -> {
        val heightEm = element.heightEm
        val widthFrac = element.widthFrac
        val widthEm = element.widthEm
        when {
            heightEm != null && heightEm.isFinite() && heightEm > 0f ->
                (heightEm * 0.75f + 0.8f).coerceIn(1.5f, 24f)
            widthFrac != null && widthFrac.isFinite() && widthFrac > 0f ->
                (widthFrac.coerceIn(0.1f, 1f) * 14f + 1.0f)
            widthEm != null && widthEm.isFinite() && widthEm > 0f ->
                ((widthEm / 24f).coerceIn(0.1f, 1f) * 14f + 1.0f)
            else -> 14f
        }
    }

    is ContentElement.Table -> {
        var rowsWeight = 0f
        for (row in element.rows) {
            var maxCellLines = 1f
            for (cell in row.cells) {
                val cellLines = estimateWrappedLines(cell.text.text, 26f)
                if (cellLines > maxCellLines) maxCellLines = cellLines
            }
            rowsWeight += maxCellLines + 0.65f
        }
        (rowsWeight + 1.2f).coerceAtLeast(2.5f)
    }

    ContentElement.Divider -> 1.2f

    is ContentElement.Spacer -> {
        val h = element.heightEm
        if (!h.isFinite() || h <= 0f) 0f else (h * 0.7f).coerceIn(0.3f, 12f)
    }
}

private fun estimateWrappedLines(text: String, charsPerLine: Float): Float {
    if (text.isEmpty()) return 1f
    var lines = 0f
    var run = 0
    for (i in 0 until text.length) {
        if (text[i] == '\n') {
            lines += max(1f, run / charsPerLine)
            run = 0
        } else {
            run++
        }
    }
    lines += max(1f, run / charsPerLine)
    return lines
}

/** Precomputes base per-element scroll weights for a full-memory book on Default. */
internal fun computeFullBookScrollItemWeights(
    chapters: List<Chapter>,
    coverElement: ContentElement?,
    totalItemCount: Int,
): FloatArray {
    val weights = FloatArray(totalItemCount)
    var cursor = 0
    if (coverElement != null && cursor < totalItemCount) {
        weights[cursor++] = estimateElementScrollWeight(coverElement)
    }
    for (chapter in chapters) {
        for (element in chapter.elements) {
            if (cursor >= totalItemCount) break
            weights[cursor++] = estimateElementScrollWeight(element)
        }
    }
    return weights
}

/** Precomputes immutable chapter budgets for an indexed book so window slides never shift chapter stops. */
internal fun computeIndexedChapterScrollWeights(
    index: BookIndex,
    chapterDecodedBytes: LongArray?,
): DoubleArray {
    val hasBytes = chapterDecodedBytes != null && chapterDecodedBytes.size == index.chapters.size
    return DoubleArray(index.chapters.size) { c ->
        val count = index.chapters[c].elementCount
        if (count <= 0) {
            0.0
        } else if (hasBytes) {
            max(chapterDecodedBytes[c].toDouble(), count * 64.0)
        } else {
            count.toDouble()
        }
    }
}

/** Precomputes compact Markdown fold spans from raw chapter metadata without preparing chapters. */
internal fun extractScrollMarkdownFoldSpans(
    chapters: List<Chapter>,
    chapterStarts: List<Int>,
): List<ScrollMarkdownFoldSpan> {
    var result: MutableList<ScrollMarkdownFoldSpan>? = null
    for (chapterIndex in chapters.indices) {
        val boxes = chapters[chapterIndex].publisherBoxes
        if (boxes.isEmpty()) continue
        val start = chapterStarts.getOrElse(chapterIndex) { continue }
        for (box in boxes) {
            val meta = box.boxMeta ?: continue
            val kind = meta.kind
            if (kind != MarkdownBoxKind.PROPERTIES &&
                kind != MarkdownBoxKind.CALLOUT &&
                kind != MarkdownBoxKind.DETAILS
            ) continue
            val globalStart = start + box.startElement
            val globalEnd = start + box.endElementExclusive
            if (globalEnd <= globalStart) continue
            val list = result ?: ArrayList<ScrollMarkdownFoldSpan>().also { result = it }
            list += ScrollMarkdownFoldSpan(
                id = box.id,
                kind = kind,
                collapsible = meta.collapsible,
                defaultFolded = meta.defaultFolded,
                globalStart = globalStart,
                globalEndExclusive = globalEnd,
            )
        }
    }
    return result ?: emptyList()
}

/**
 * Resolves a weighted local flat element index inside an opening EPUB spine document.
 */
internal fun weightedOpeningElementIndex(
    chapters: List<Chapter>,
    localFraction: Float,
): Int {
    val totalElements = chapters.sumOf { it.elements.size }
    if (totalElements <= 1) return 0
    val safeF = if (localFraction.isFinite()) localFraction.coerceIn(0f, 1f) else 0f
    val weights = computeFullBookScrollItemWeights(chapters, coverElement = null, totalItemCount = totalElements)
    val model = ScrollProgressModel.fromItemWeights(
        sliceStart = 0,
        weights = weights,
        hasTrailingCompletion = false,
    )
    return model.resolvePosition(safeF).localItemIndex.coerceIn(0, totalElements - 1)
}

/**
 * Content-weighted, strictly monotonic scroll coordinate space shared across
 * live scroll progress, chapter stops, scrubbing previews, and seek resolution.
 *
 * Two geometry modes cover every scrollable surface:
 * - [hasTrailingCompletion] == true (ordinary books with trailing `CompletionPage`):
 *   progress tracks the content-weighted top reading line (`y == 0`) from `0` to
 *   [topEndWeight], keeping chapter headings, `displayedIndex`, and chapter stops
 *   locked in exact pixel sync while still handling 1-item files and giant final
 *   elements cleanly.
 * - [hasTrailingCompletion] == false (Markdown Vault notes, `epubOpening`, previews
 *   without trailing `CompletionPage`):
 *   progress uses the provably monotonic viewport-span ratio `A / (A + B)` where
 *   `A = w(yTop)` and `B = totalWeight - w(yBottom)`. This guarantees exact `0%`
 *   at the top, exact `100%` at the hard scroll bottom, and zero snap-back when
 *   scrubbing anywhere in `0..1`.
 */
internal class ScrollProgressModel private constructor(
    val sliceStart: Int,
    val sliceCount: Int,
    val hasTrailingCompletion: Boolean,
    private val cumWeights: DoubleArray,
    private val tailHoldWeight: Double,
) {
    val totalWeight: Double = cumWeights.lastOrNull() ?: 0.0

    val firstPositiveLocal: Int = (0 until sliceCount).firstOrNull { weightAt(it) > 0.0 } ?: -1
    val lastPositiveLocal: Int = (sliceCount - 1 downTo 0).firstOrNull { weightAt(it) > 0.0 } ?: -1

    /**
     * Denominator for [hasTrailingCompletion] == true.
     *
     * For normal books ending with an ordinary paragraph (`lastWeight <= tailHoldWeight`),
     * `topEndWeight == cumWeights[lastPositiveLocal]`, so reaching the top of the final
     * paragraph hits 100% and scrubbing to 100% leaves the final paragraph fully readable.
     * For 1-item files or books ending with a multi-screen code block/table, it holds at
     * most one screenful so scrolling through that tall final item advances smoothly to 100%.
     */
    val topEndWeight: Double = when {
        totalWeight <= 0.0 || lastPositiveLocal < 0 -> 0.0
        lastPositiveLocal == firstPositiveLocal -> totalWeight
        else -> {
            val lastWeight = weightAt(lastPositiveLocal)
            val hold = min(lastWeight, tailHoldWeight)
            (totalWeight - hold).coerceAtLeast(cumWeights[lastPositiveLocal]).coerceAtLeast(1e-9)
        }
    }

    private val seekScale: Double
        get() = if (hasTrailingCompletion) topEndWeight else totalWeight

    fun weightAt(localIndex: Int): Double =
        if (localIndex in 0 until sliceCount) (cumWeights[localIndex + 1] - cumWeights[localIndex]).coerceAtLeast(0.0)
        else 0.0

    fun cumulativeStartAt(localIndex: Int): Double =
        cumWeights[localIndex.coerceIn(0, sliceCount)]

    /** Normalized progress fraction at the start of [globalIndex]. */
    fun fractionForGlobalItem(globalIndex: Int): Float {
        if (sliceCount <= 0 || seekScale <= 0.0) return 0f
        val local = (globalIndex - sliceStart).coerceIn(0, sliceCount)
        return (cumWeights[local] / seekScale).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Maps normalized progress [fraction] in `0..1` to a visible (non-zero weight)
     * item and intra-item fractional offset.
     */
    fun resolvePosition(fraction: Float): ScrollSeekTarget {
        if (sliceCount <= 0 || totalWeight <= 0.0 || firstPositiveLocal < 0) {
            return ScrollSeekTarget(sliceStart, 0, 0f)
        }
        val safeF = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        val targetWeight = (safeF.toDouble() * seekScale).coerceIn(0.0, totalWeight)
        if (targetWeight <= 0.0) {
            return ScrollSeekTarget(sliceStart + firstPositiveLocal, firstPositiveLocal, 0f)
        }
        if (hasTrailingCompletion && safeF >= 1f && topEndWeight <= cumWeights[lastPositiveLocal] + 1e-9) {
            return ScrollSeekTarget(sliceStart + lastPositiveLocal, lastPositiveLocal, 0f)
        }
        if (targetWeight >= totalWeight) {
            return ScrollSeekTarget(sliceStart + lastPositiveLocal, lastPositiveLocal, 1f)
        }
        // First local index with cumWeights[idx + 1] > targetWeight automatically skips
        // every zero-weight hidden/suppressed item and guarantees weightAt(low) > 0.
        var low = 0
        var high = sliceCount - 1
        while (low < high) {
            val mid = (low + high) ushr 1
            if (cumWeights[mid + 1] > targetWeight) high = mid else low = mid + 1
        }
        val itemWeight = weightAt(low)
        val intra = if (itemWeight > 0.0) {
            ((targetWeight - cumWeights[low]) / itemWeight).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        return ScrollSeekTarget(
            globalItemIndex = sliceStart + low,
            localItemIndex = low,
            intraItemFraction = intra,
        )
    }

    /**
     * Measures continuous scroll progress from the `LazyColumn`'s current visible items.
     *
     * Returns `null` when layout is empty or when the item at the reference line is an
     * unloaded `isLoading` placeholder so the bar holds steady instead of jittering across
     * placeholder boxes.
     */
    fun measureProgress(
        visibleCount: Int,
        indexAt: (Int) -> Int,
        offsetAt: (Int) -> Int,
        sizeAt: (Int) -> Int,
        viewportEndOffset: Int = 0,
        afterContentPadding: Int = 0,
        itemSpacing: Int = 0,
        isLoadingAt: (localIndex: Int) -> Boolean = { false },
    ): ScrollProgressSample? {
        if (visibleCount <= 0 || sliceCount <= 0 || totalWeight <= 0.0) return null
        val spacing = itemSpacing.coerceAtLeast(0)

        var sawFooterPastTop = false
        var lastScrolledContentIndex: Int? = null
        var topFound = false
        var wTop = 0.0
        var anchorLocal = firstPositiveLocal.coerceAtLeast(0)
        var topItemStepPx = 0

        for (i in 0 until visibleCount) {
            val index = indexAt(i)
            val size = sizeAt(i)
            if (size <= 0) continue
            val offset = offsetAt(i)
            val step = if (index == lastPositiveLocal) size.coerceAtLeast(1) else (size + spacing).coerceAtLeast(1)
            if (index >= sliceCount) {
                if (offset + step > 0) sawFooterPastTop = true
                continue
            }
            if (index < 0) continue
            if (offset + step > 0) {
                if (isLoadingAt(index)) return null
                val localFrac = ((-offset).toFloat() / step).coerceIn(0f, 1f)
                wTop = cumWeights[index] + localFrac.toDouble() * weightAt(index)
                anchorLocal = index
                topItemStepPx = step
                topFound = true
                break
            }
            lastScrolledContentIndex = index
        }

        if (!topFound) {
            when {
                sawFooterPastTop -> {
                    wTop = totalWeight
                    anchorLocal = lastPositiveLocal.coerceAtLeast(0)
                }
                lastScrolledContentIndex != null -> {
                    wTop = cumWeights[(lastScrolledContentIndex + 1).coerceAtMost(sliceCount)]
                    anchorLocal = lastScrolledContentIndex
                }
                else -> return null
            }
        }

        if (hasTrailingCompletion) {
            val fraction = if (topEndWeight > 0.0) (wTop / topEndWeight).toFloat().coerceIn(0f, 1f) else 0f
            val anchorWeight = weightAt(anchorLocal)
            val pxPerFraction = if (topItemStepPx > 0 && anchorWeight > 0.0 && topEndWeight > 0.0) {
                (topItemStepPx.toDouble() * (topEndWeight / anchorWeight)).toFloat()
            } else 0f
            return ScrollProgressSample(
                fraction = fraction,
                anchorLocalIndex = anchorLocal,
                anchorGlobalIndex = sliceStart + anchorLocal,
                reachedEnd = sawFooterPastTop || wTop >= topEndWeight - 1e-9,
                pixelsPerFraction = pxPerFraction,
            )
        }

        // Non-completion scroll surface: compute viewport-span ratio A / (A + B).
        val yBottom = (viewportEndOffset - afterContentPadding).coerceAtLeast(1)
        var wBottom = wTop
        var bottomFound = false
        var lastVisibleContentIndex = -1
        var lastVisibleContentEnd = Int.MIN_VALUE

        for (i in 0 until visibleCount) {
            val index = indexAt(i)
            val size = sizeAt(i)
            if (size <= 0 || index !in 0 until sliceCount) continue
            if (isLoadingAt(index)) return null
            val offset = offsetAt(i)
            val step = if (index == lastPositiveLocal) size.coerceAtLeast(1) else (size + spacing).coerceAtLeast(1)
            lastVisibleContentIndex = index
            lastVisibleContentEnd = offset + size
            if (offset < yBottom && offset + step >= yBottom) {
                val localFrac = ((yBottom - offset).toFloat() / step).coerceIn(0f, 1f)
                wBottom = cumWeights[index] + localFrac.toDouble() * weightAt(index)
                bottomFound = true
                break
            }
        }

        if (!bottomFound) {
            wBottom = when {
                lastVisibleContentIndex >= lastPositiveLocal && lastVisibleContentEnd <= yBottom -> totalWeight
                lastVisibleContentIndex >= 0 && lastVisibleContentEnd < yBottom ->
                    cumWeights[(lastVisibleContentIndex + 1).coerceAtMost(sliceCount)]
                else -> wTop
            }
        }
        wBottom = max(wBottom, wTop)

        val a = wTop.coerceIn(0.0, totalWeight)
        val b = (totalWeight - wBottom).coerceIn(0.0, totalWeight)
        val denom = a + b
        val fraction = if (denom > 1e-9) (a / denom).toFloat().coerceIn(0f, 1f) else 0f
        val visibleSpan = (wBottom - wTop).coerceAtLeast(0.0)
        val pxPerFraction = if (visibleSpan > 1e-9 && denom > 1e-9) {
            (yBottom.toDouble() * (denom / visibleSpan)).toFloat()
        } else 0f
        return ScrollProgressSample(
            fraction = fraction,
            anchorLocalIndex = anchorLocal,
            anchorGlobalIndex = sliceStart + anchorLocal,
            reachedEnd = b <= 1e-9,
            pixelsPerFraction = pxPerFraction,
        )
    }

    companion object {
        /** Builds a model directly from per-local-item weights (used by unit tests and simple surfaces). */
        fun fromItemWeights(
            sliceStart: Int,
            weights: FloatArray,
            hasTrailingCompletion: Boolean,
            tailHoldWeight: Double = DEFAULT_SCROLL_SCREEN_LINES,
        ): ScrollProgressModel {
            val cum = DoubleArray(weights.size + 1)
            var running = 0.0
            for (i in weights.indices) {
                val w = weights[i]
                if (w.isFinite() && w > 0f) running += w.toDouble()
                cum[i + 1] = running
            }
            return ScrollProgressModel(
                sliceStart = sliceStart,
                sliceCount = weights.size,
                hasTrailingCompletion = hasTrailingCompletion,
                cumWeights = cum,
                tailHoldWeight = tailHoldWeight.coerceAtLeast(0.0),
            )
        }

        /**
         * Builds a unified model for [ready] over `[sliceStart, sliceEnd)`.
         *
         * - Full-memory books use precomputed per-element weights with zero-weight masking
         *   for collapsed Markdown boxes and suppressed publisher floats.
         * - Indexed windowed books keep every chapter's immutable budget from
         *   [ReaderState.Ready.chapterScrollWeights] so chapter stops never shift across
         *   window slides, while distributing each loaded chapter's budget proportionally
         *   to its elements' visual heights.
         * - Markdown Vault slices (`sliceStart > 0 || sliceEnd < ready.items.size`) always
         *   use exact per-element weights for the active note.
         */
        fun forReader(
            ready: ReaderState.Ready,
            sliceStart: Int,
            sliceEnd: Int,
            hasTrailingCompletion: Boolean,
            bookStyles: Boolean,
            showMarkdownProperties: Boolean,
            toggledCollapsibleIds: Set<String>,
        ): ScrollProgressModel {
            val safeStart = sliceStart.coerceIn(0, ready.items.size)
            val safeEnd = sliceEnd.coerceIn(safeStart, ready.items.size)
            val count = safeEnd - safeStart
            if (count <= 0) {
                return ScrollProgressModel(safeStart, 0, hasTrailingCompletion, doubleArrayOf(0.0), 0.0)
            }

            val isWholeBook = safeStart == 0 && safeEnd == ready.items.size
            val indexedItems = ready.items as? IndexedReaderItems
            val chapterItems = ready.items as? ReaderChapterItems
            val fullWeights = ready.scrollItemWeights

            // Path 1: Full-memory book or slice where per-item weights exist.
            if (fullWeights != null && fullWeights.size == ready.items.size) {
                val hidden = BooleanArray(count)
                markHiddenMarkdownFoldItems(
                    spans = ready.markdownFoldSpans,
                    sliceStart = safeStart,
                    sliceCount = count,
                    toggledCollapsibleIds = toggledCollapsibleIds,
                    showMarkdownProperties = showMarkdownProperties,
                    hidden = hidden,
                )
                val cum = DoubleArray(count + 1)
                var running = 0.0
                for (local in 0 until count) {
                    val global = safeStart + local
                    val suppressedFloat = bookStyles && (
                        chapterItems?.isSuppressedFloatIfPrepared(global)
                            ?: (indexedItems?.isLoaded(global) == true && ready.items[global].suppressedByPublisherFloat)
                        )
                    val w = if (hidden[local] || suppressedFloat) {
                        0.0
                    } else {
                        fullWeights[global].toDouble().coerceAtLeast(0.0)
                    }
                    running += w
                    cum[local + 1] = running
                }
                return ScrollProgressModel(
                    sliceStart = safeStart,
                    sliceCount = count,
                    hasTrailingCompletion = hasTrailingCompletion,
                    cumWeights = cum,
                    tailHoldWeight = DEFAULT_SCROLL_SCREEN_LINES,
                )
            }

            // Path 2: Slice of an indexed book (e.g. a single Markdown Vault note) — exact element weights.
            if (!isWholeBook) {
                val cum = DoubleArray(count + 1)
                var running = 0.0
                for (local in 0 until count) {
                    val global = safeStart + local
                    val loaded = indexedItems == null || indexedItems.isLoaded(global)
                    val w = if (!loaded) {
                        4.0
                    } else {
                        visibleElementWeight(
                            item = ready.items[global],
                            bookStyles = bookStyles,
                            showMarkdownProperties = showMarkdownProperties,
                            toggledCollapsibleIds = toggledCollapsibleIds,
                        )
                    }
                    running += w
                    cum[local + 1] = running
                }
                return ScrollProgressModel(
                    sliceStart = safeStart,
                    sliceCount = count,
                    hasTrailingCompletion = hasTrailingCompletion,
                    cumWeights = cum,
                    tailHoldWeight = DEFAULT_SCROLL_SCREEN_LINES,
                )
            }

            // Path 3: Whole indexed/windowed book — immutable chapter budgets + exact intra-chapter weights.
            val chapterBudgets = ready.chapterScrollWeights
            val chapterStarts = ready.chapterStarts
            if (chapterBudgets != null && chapterBudgets.size == chapterStarts.size && chapterStarts.isNotEmpty()) {
                val cum = DoubleArray(count + 1)
                var running = 0.0
                val coverCount = chapterStarts.first().coerceIn(0, count)
                if (coverCount > 0) {
                    val coverShare = ready.coverScrollWeight.coerceAtLeast(0.0) / coverCount
                    for (i in 0 until coverCount) {
                        running += coverShare
                        cum[i + 1] = running
                    }
                }
                val usesByteScale = ready.coverScrollWeight >= 100.0 ||
                    chapterBudgets.any { it >= 1024.0 }
                for (c in chapterStarts.indices) {
                    val cStart = chapterStarts[c].coerceIn(0, count)
                    val cEnd = (chapterStarts.getOrNull(c + 1) ?: count).coerceIn(cStart, count)
                    val cCount = cEnd - cStart
                    val budget = chapterBudgets[c].coerceAtLeast(0.0)
                    if (cCount <= 0) continue
                    val chapterStartRunning = running
                    val chapterEndRunning = chapterStartRunning + budget
                    val chapterLoaded = indexedItems == null || indexedItems.isLoaded(cStart)
                    if (chapterLoaded) {
                        val raw = DoubleArray(cCount)
                        var rawSum = 0.0
                        for (j in 0 until cCount) {
                            val w = visibleElementWeight(
                                item = ready.items[cStart + j],
                                bookStyles = bookStyles,
                                showMarkdownProperties = showMarkdownProperties,
                                toggledCollapsibleIds = toggledCollapsibleIds,
                            )
                            raw[j] = w
                            rawSum += w
                        }
                        if (rawSum > 0.0) {
                            val scale = budget / rawSum
                            for (j in 0 until cCount) {
                                running += raw[j] * scale
                                cum[cStart + j + 1] = running
                            }
                        } else {
                            val share = budget / cCount
                            for (j in 0 until cCount) {
                                running += share
                                cum[cStart + j + 1] = running
                            }
                        }
                    } else {
                        val share = budget / cCount
                        for (j in 0 until cCount) {
                            running += share
                            cum[cStart + j + 1] = running
                        }
                    }
                    // Snap exact chapter end prefix sum so window slides never drift boundaries.
                    running = chapterEndRunning
                    cum[cEnd] = chapterEndRunning
                }
                val tailHold = if (usesByteScale) {
                    DEFAULT_SCROLL_SCREEN_LINES * INDEXED_BYTES_PER_SCROLL_LINE
                } else {
                    DEFAULT_SCROLL_SCREEN_LINES
                }
                return ScrollProgressModel(
                    sliceStart = 0,
                    sliceCount = count,
                    hasTrailingCompletion = hasTrailingCompletion,
                    cumWeights = cum,
                    tailHoldWeight = tailHold,
                )
            }

            // Fallback (tests constructing Ready directly without precomputed weights).
            val cum = DoubleArray(count + 1)
            var running = 0.0
            for (local in 0 until count) {
                val global = safeStart + local
                val w = if (indexedItems != null && !indexedItems.isLoaded(global)) {
                    4.0
                } else {
                    visibleElementWeight(
                        item = ready.items[global],
                        bookStyles = bookStyles,
                        showMarkdownProperties = showMarkdownProperties,
                        toggledCollapsibleIds = toggledCollapsibleIds,
                    )
                }
                running += w
                cum[local + 1] = running
            }
            return ScrollProgressModel(
                sliceStart = safeStart,
                sliceCount = count,
                hasTrailingCompletion = hasTrailingCompletion,
                cumWeights = cum,
                tailHoldWeight = DEFAULT_SCROLL_SCREEN_LINES,
            )
        }

        private fun visibleElementWeight(
            item: ReaderItem,
            bookStyles: Boolean,
            showMarkdownProperties: Boolean,
            toggledCollapsibleIds: Set<String>,
        ): Double {
            if (item.isLoading) return 4.0
            if (bookStyles && item.suppressedByPublisherFloat) return 0.0
            val propertiesBox = item.publisherBoxes.firstOrNull { it.boxMeta?.kind == MarkdownBoxKind.PROPERTIES }
            if (propertiesBox != null) {
                if (!showMarkdownProperties || !propertiesBox.startsAtElement) return 0.0
                val propCount = propertiesBox.boxMeta?.properties?.size ?: 0
                val collapsed = propertiesBox.isMarkdownCollapsed(toggledCollapsibleIds)
                return if (collapsed) 3.0 else (3.0 + propCount * 1.4).coerceAtMost(24.0)
            }
            if (item.publisherBoxes.isHiddenByMarkdownCollapsible(toggledCollapsibleIds, showMarkdownProperties)) {
                return 0.0
            }
            return estimateElementScrollWeight(item.element).toDouble()
        }

        private fun markHiddenMarkdownFoldItems(
            spans: List<ScrollMarkdownFoldSpan>,
            sliceStart: Int,
            sliceCount: Int,
            toggledCollapsibleIds: Set<String>,
            showMarkdownProperties: Boolean,
            hidden: BooleanArray,
        ) {
            if (spans.isEmpty()) return
            val sliceEnd = sliceStart + sliceCount
            for (span in spans) {
                val hideFrom: Int
                val hideUntil: Int
                when (span.kind) {
                    MarkdownBoxKind.PROPERTIES -> {
                        if (!showMarkdownProperties) {
                            hideFrom = span.globalStart
                            hideUntil = span.globalEndExclusive
                        } else {
                            // RenderPart renders MarkdownPropertiesCard only on startsAtElement.
                            hideFrom = span.globalStart + 1
                            hideUntil = span.globalEndExclusive
                        }
                    }
                    MarkdownBoxKind.CALLOUT,
                    MarkdownBoxKind.DETAILS,
                    -> {
                        val collapsed = span.collapsible && (span.defaultFolded xor (span.id in toggledCollapsibleIds))
                        if (!collapsed) continue
                        hideFrom = span.globalStart + 1
                        hideUntil = span.globalEndExclusive
                    }
                    else -> continue
                }
                val from = max(hideFrom, sliceStart)
                val until = min(hideUntil, sliceEnd)
                for (global in from until until) {
                    hidden[global - sliceStart] = true
                }
            }
        }
    }
}

/**
 * Derives whether the scroll reader is currently viewing the last book item or
 * the trailing completion screen. Leaving the completion item by scrolling back
 * up clears [ReaderScrollCompletionState.completion] immediately so the reader
 * is never trapped on the review screen.
 */
internal fun scrollCompletionState(
    firstVisibleItemIndex: Int,
    contentItemCount: Int,
    globalCoordinatesReady: Boolean,
): ReaderScrollCompletionState {
    if (!globalCoordinatesReady || contentItemCount <= 0) {
        return ReaderScrollCompletionState(lastPage = false, completion = false)
    }
    val completion = firstVisibleItemIndex >= contentItemCount
    val lastPage = !completion && firstVisibleItemIndex == contentItemCount - 1
    return ReaderScrollCompletionState(lastPage = lastPage, completion = completion)
}

/**
 * Keeps the previously rendered [ReaderState.Ready] snapshot on screen whenever
 * an incoming indexed window evicts the currently visible item (for example
 * while a slider, TOC or return jump is about to scroll the list to the new
 * window, or while an older window finishes behind a newer seek). The caller
 * adopts [incoming] atomically alongside the scroll jump so the viewport never
 * flashes unloaded placeholders.
 */
internal fun shouldHoldScrollReadySnapshot(
    presented: ReaderState.Ready,
    incoming: ReaderState.Ready,
    currentGlobalIndex: Int,
): Boolean {
    if (presented === incoming) return false
    if (incoming.sourceGeneration != presented.sourceGeneration) return false
    if (incoming.book.id != presented.book.id) return false
    if (incoming.items.size != presented.items.size) return false
    if (incoming.windowRange == null) return false
    if (currentGlobalIndex !in presented.items.indices) return false
    if (presented.items[currentGlobalIndex].isLoading) return false
    return incoming.items[currentGlobalIndex].isLoading
}

/**
 * True only when the scroll viewport has laid out book items and every visible
 * book item is an unloaded placeholder. Used to show a single delayed loading
 * indicator instead of stacking one indicator per placeholder item.
 */
internal fun isScrollViewportAllLoading(
    visibleLocalIndices: List<Int>,
    sliceStart: Int,
    items: List<ReaderItem>,
): Boolean {
    if (visibleLocalIndices.isEmpty()) return false
    var sawBookItem = false
    for (local in visibleLocalIndices) {
        val global = sliceStart + local
        if (global !in items.indices) continue
        sawBookItem = true
        if (!items[global].isLoading) return false
    }
    return sawBookItem
}
