package com.example.frogreader.reader

import android.content.Context
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.viewModelScope
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BookChapterWindow
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.StatsRepository
import com.example.frogreader.data.StoreFixture
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookChapterIndex
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookIndex
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import com.example.frogreader.data.model.PageProgression
import com.example.frogreader.data.model.PublisherBoxSpan
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.data.model.TableCell
import com.example.frogreader.data.model.TableRow
import com.example.frogreader.ui.reader.ReaderNavigationPolicy
import com.example.frogreader.ui.reader.ReaderProgressLayout
import com.example.frogreader.ui.reader.ReaderScrollCompletionState
import com.example.frogreader.ui.reader.ReaderState
import com.example.frogreader.ui.reader.ReaderViewModel
import com.example.frogreader.ui.reader.ScrollProgressModel
import com.example.frogreader.ui.reader.buildReaderReady
import com.example.frogreader.ui.reader.estimateElementScrollWeight
import com.example.frogreader.ui.reader.readerProgressDraftAction
import com.example.frogreader.ui.reader.ReaderProgressDraftAction
import com.example.frogreader.ui.reader.isScrollViewportAllLoading
import com.example.frogreader.ui.reader.readerProgressSeekReached
import com.example.frogreader.ui.reader.scrollCompletionState
import com.example.frogreader.ui.reader.shouldHoldScrollReadySnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderScrollProgressTest {
    private data class VisibleItem(val index: Int, val offset: Int, val size: Int)

    /** Builds the exact visibleItemsInfo window a LazyColumn produces at [scrollPx]. */
    private fun simulateVisibleItems(
        itemHeights: List<Int>,
        scrollPx: Int,
        beforeContentPaddingPx: Int,
        viewportHeightPx: Int,
        itemSpacingPx: Int = 0,
    ): List<VisibleItem> {
        val minOffset = -beforeContentPaddingPx
        val maxOffset = viewportHeightPx - beforeContentPaddingPx
        val result = mutableListOf<VisibleItem>()
        var y = -scrollPx
        itemHeights.forEachIndexed { index, height ->
            if (y + height > minOffset && y < maxOffset) {
                result += VisibleItem(index = index, offset = y, size = height)
            }
            y += height + if (index < itemHeights.lastIndex) itemSpacingPx else 0
        }
        return result
    }

    private fun ScrollProgressModel.measure(
        visible: List<VisibleItem>,
        viewportHeightPx: Int = 2200,
        beforeContentPaddingPx: Int = 180,
        afterContentPaddingPx: Int = 0,
        itemSpacingPx: Int = 0,
        isLoadingAt: (Int) -> Boolean = { false },
    ) = measureProgress(
        visibleCount = visible.size,
        indexAt = { visible[it].index },
        offsetAt = { visible[it].offset },
        sizeAt = { visible[it].size },
        viewportEndOffset = viewportHeightPx - beforeContentPaddingPx,
        afterContentPadding = afterContentPaddingPx,
        itemSpacing = itemSpacingPx,
        isLoadingAt = isLoadingAt,
    )

    @Test
    fun `content-weighted scroll progress advances smoothly and evenly across mixed heights with top content padding`() {
        // Realistic mix: short heading, tall paragraph, short dialogue lines (< topPadding), tall paragraph, completion page.
        val bookHeights = listOf(60, 720, 60, 55, 70, 65, 900, 120)
        // Weights proportional to rendered heights (in ~30px line units) — what ScrollProgressModel computes.
        val weights = FloatArray(bookHeights.size) { bookHeights[it] / 30f }
        val model = ScrollProgressModel.fromItemWeights(
            sliceStart = 0,
            weights = weights,
            hasTrailingCompletion = true,
        )
        val viewportHeightPx = 2200
        val topPaddingPx = 180
        val allHeights = bookHeights + viewportHeightPx
        // Stop at the start of the last short paragraph (topEndWeight == cumWeights[last]).
        val scrollablePx = bookHeights.dropLast(1).sum()

        var previous = -1f
        var minStep = Float.MAX_VALUE
        var maxStep = 0f
        for (scroll in 0..scrollablePx) {
            val visible = simulateVisibleItems(allHeights, scroll, topPaddingPx, viewportHeightPx)
            val sample = requireNotNull(model.measure(visible, viewportHeightPx, topPaddingPx))
            val fraction = sample.fraction
            if (previous >= 0f) {
                assertTrue(
                    "progress froze or moved backwards at scroll=$scroll: prev=$previous cur=$fraction",
                    fraction > previous,
                )
                val delta = fraction - previous
                if (delta < minStep) minStep = delta
                if (delta > maxStep) maxStep = delta
            }
            previous = fraction
        }
        assertEquals(1f, previous, 0.0001f)
        // Nearly uniform pixel velocity across both 55px dialogues and 900px paragraphs!
        assertTrue("expected uniform scroll velocity, got min=$minStep max=$maxStep", maxStep / minStep < 1.05f)
    }

    @Test
    fun `reversing scroll direction updates progress immediately with zero top-padding delay`() {
        val bookHeights = listOf(80, 90, 75, 100, 600, 120)
        val weights = FloatArray(bookHeights.size) { bookHeights[it] / 30f }
        val model = ScrollProgressModel.fromItemWeights(0, weights, hasTrailingCompletion = true)
        val viewportHeightPx = 2000
        val topPaddingPx = 180
        val allHeights = bookHeights + viewportHeightPx

        val startScroll = 420
        val atStart = requireNotNull(
            model.measure(simulateVisibleItems(allHeights, startScroll, topPaddingPx, viewportHeightPx), viewportHeightPx, topPaddingPx),
        ).fraction
        val onePxUp = requireNotNull(
            model.measure(simulateVisibleItems(allHeights, startScroll - 1, topPaddingPx, viewportHeightPx), viewportHeightPx, topPaddingPx),
        ).fraction
        val tenPxUp = requireNotNull(
            model.measure(simulateVisibleItems(allHeights, startScroll - 10, topPaddingPx, viewportHeightPx), viewportHeightPx, topPaddingPx),
        ).fraction
        assertTrue("expected immediate reverse response after 1px: $atStart -> $onePxUp", onePxUp < atStart)
        assertTrue("expected monotonic reverse response: $onePxUp -> $tenPxUp", tenPxUp < onePxUp)
    }

    @Test
    fun `element weight estimation scales realistically across spacers, dialogues, prose, code blocks, tables, and images`() {
        val spacer = estimateElementScrollWeight(ContentElement.Spacer(1f))
        val divider = estimateElementScrollWeight(ContentElement.Divider)
        val shortDialogue = estimateElementScrollWeight(ContentElement.Paragraph(AnnotatedString("— Да.")))
        val longProse = estimateElementScrollWeight(
            ContentElement.Paragraph(AnnotatedString("Слово ".repeat(180))), // ~1080 chars (~20 lines)
        )
        val codeBlock = estimateElementScrollWeight(
            ContentElement.Paragraph(AnnotatedString((1..40).joinToString("\n") { "val line$it = $it" })),
        )
        val largeTable = estimateElementScrollWeight(
            ContentElement.Table(
                rows = List(25) { r ->
                    TableRow(listOf(TableCell(AnnotatedString("Cell $r A")), TableCell(AnnotatedString("Cell $r B"))), isHeader = r == 0)
                },
            ),
        )
        val fullImage = estimateElementScrollWeight(ContentElement.Image("/tmp/cover.jpg"))
        val tinyOrnament = estimateElementScrollWeight(ContentElement.Image("/tmp/ornament.png", heightEm = 1.2f))

        assertTrue("spacer ($spacer) < dialogue ($shortDialogue)", spacer < shortDialogue)
        assertTrue("divider ($divider) <= shortDialogue ($shortDialogue)", divider <= shortDialogue)
        assertTrue("long prose ($longProse) >> short dialogue ($shortDialogue)", longProse > shortDialogue * 8f)
        assertTrue("40-line code block ($codeBlock) >> short dialogue ($shortDialogue)", codeBlock > shortDialogue * 15f)
        assertTrue("25-row table ($largeTable) >> short dialogue ($shortDialogue)", largeTable > shortDialogue * 15f)
        assertTrue("full image ($fullImage) >> tiny ornament ($tinyOrnament)", fullImage > tinyOrnament * 5f)
    }

    @Test
    fun `collapsed Markdown blocks and hidden properties produce zero scroll teleport and are never seek targets`() {
        val book = Book("md-fold", "Markdown Fold", format = BookFormat.MD, addedAtMillis = 1)
        val elements = buildList {
            // 0..2: PROPERTIES frontmatter
            add(ContentElement.Paragraph(AnnotatedString("title: Test")))
            add(ContentElement.Paragraph(AnnotatedString("author: Frog")))
            add(ContentElement.Paragraph(AnnotatedString("tags: [a, b]")))
            // 3: intro paragraph
            add(ContentElement.Paragraph(AnnotatedString("Intro paragraph before collapsible callout.")))
            // 4..18: collapsed CALLOUT (header at 4, body at 5..18)
            add(ContentElement.Paragraph(AnnotatedString("Callout Header")))
            repeat(14) { add(ContentElement.Paragraph(AnnotatedString("Hidden callout body paragraph $it with text."))) }
            // 19..21: visible paragraphs after callout
            add(ContentElement.Paragraph(AnnotatedString("Visible paragraph after callout.")))
            add(ContentElement.Paragraph(AnnotatedString("Second visible paragraph after callout.")))
            add(ContentElement.Paragraph(AnnotatedString("Final paragraph.")))
        }
        val boxes = listOf(
            PublisherBoxSpan(
                id = "props",
                startElement = 0,
                endElementExclusive = 3,
                boxMeta = MarkdownBoxMeta(kind = MarkdownBoxKind.PROPERTIES, collapsible = true, defaultFolded = true),
            ),
            PublisherBoxSpan(
                id = "callout-1",
                startElement = 4,
                endElementExclusive = 19,
                boxMeta = MarkdownBoxMeta(kind = MarkdownBoxKind.CALLOUT, collapsible = true, defaultFolded = true),
            ),
        )
        val content = BookContent(listOf(Chapter("Doc", elements, publisherBoxes = boxes)))
        val ready = buildReaderReady(book, content, cover = null, hideFootnotes = false, initialFlatIndex = 0, contentComplete = true)
            as ReaderState.Ready
        val model = ScrollProgressModel.forReader(
            ready = ready,
            sliceStart = 0,
            sliceEnd = ready.items.size,
            hasTrailingCompletion = true,
            bookStyles = true,
            showMarkdownProperties = false,
            toggledCollapsibleIds = emptySet(),
        )

        // All hidden properties (0..2) and collapsed body items (5..18) have zero weight.
        for (i in 0..2) assertEquals(0.0, model.weightAt(i), 0.0)
        for (i in 5..18) assertEquals(0.0, model.weightAt(i), 0.0)
        assertTrue(model.weightAt(3) > 0.0)
        assertTrue(model.weightAt(4) > 0.0)
        assertTrue(model.weightAt(19) > 0.0)

        // Scrolling 1px across the end of header 4 directly onto item 19 (skipping 14 zero-height items) has ZERO jump!
        val beforeBoundary = listOf(
            VisibleItem(index = 4, offset = -99, size = 100),
            VisibleItem(index = 19, offset = 1, size = 100),
        )
        val afterBoundary = listOf(
            VisibleItem(index = 4, offset = -100, size = 100),
            VisibleItem(index = 19, offset = 0, size = 100),
        )
        val fBefore = requireNotNull(model.measure(beforeBoundary)).fraction
        val fAfter = requireNotNull(model.measure(afterBoundary)).fraction
        assertTrue("expected seamless transition across collapsed callout: $fBefore -> $fAfter", fAfter - fBefore in 0f..0.01f)

        // Seeking across the entire 0..1 rail NEVER resolves to a hidden item.
        for (step in 0..200) {
            val target = model.resolvePosition(step / 200f)
            assertTrue(
                "seek at ${step / 200f} landed on hidden item ${target.globalItemIndex}",
                target.globalItemIndex !in 0..2 && target.globalItemIndex !in 5..18,
            )
        }
    }

    @Test
    fun `non-completion Markdown Vault note reaches exact 0 and 100 percent monotonically and seeks without snap-back`() {
        // Uneven heights: short heading, tall code block, tiny lines, huge table, final short line.
        val noteHeights = listOf(80, 1400, 55, 55, 60, 1800, 90, 120)
        val weights = FloatArray(noteHeights.size) { noteHeights[it] / 30f }
        val model = ScrollProgressModel.fromItemWeights(
            sliceStart = 10,
            weights = weights,
            hasTrailingCompletion = false,
        )
        val viewportHeightPx = 1600
        val topPaddingPx = 140
        val bottomPaddingPx = 100
        val spacingPx = 12
        val yBottom = viewportHeightPx - topPaddingPx - bottomPaddingPx
        val totalContentPx = noteHeights.sum() + spacingPx * (noteHeights.size - 1)
        val maxScrollPx = totalContentPx - yBottom
        assertTrue(maxScrollPx > 500)

        var previous = -1f
        for (scroll in 0..maxScrollPx step 3) {
            val visible = simulateVisibleItems(noteHeights, scroll, topPaddingPx, viewportHeightPx, spacingPx)
            val sample = requireNotNull(
                model.measure(visible, viewportHeightPx, topPaddingPx, bottomPaddingPx, spacingPx),
            )
            if (scroll == 0) assertEquals(0f, sample.fraction, 0.0001f)
            if (previous >= 0f) {
                assertTrue(
                    "non-completion progress moved backwards or froze at scroll=$scroll: $previous -> ${sample.fraction}",
                    sample.fraction > previous,
                )
            }
            previous = sample.fraction
        }
        val atExactBottom = requireNotNull(
            model.measure(
                simulateVisibleItems(noteHeights, maxScrollPx, topPaddingPx, viewportHeightPx, spacingPx),
                viewportHeightPx,
                topPaddingPx,
                bottomPaddingPx,
                spacingPx,
            ),
        )
        assertEquals(1f, atExactBottom.fraction, 0.0001f)
        assertTrue(atExactBottom.reachedEnd)

        // Verify fixed-point seek placement: placing W(f) at y = f * yBottom lands on exact f!
        val itemStartsPx = IntArray(noteHeights.size)
        var acc = 0
        for (i in noteHeights.indices) {
            itemStartsPx[i] = acc
            acc += noteHeights[i] + spacingPx
        }
        for (targetF in listOf(0f, 0.15f, 0.35f, 0.5f, 0.72f, 0.9f, 1f)) {
            val seek = model.resolvePosition(targetF)
            val stepPx = if (seek.localItemIndex == model.lastPositiveLocal) {
                noteHeights[seek.localItemIndex]
            } else {
                noteHeights[seek.localItemIndex] + spacingPx
            }
            val targetDocY = itemStartsPx[seek.localItemIndex] + seek.intraItemFraction * stepPx
            var scrollPx = (targetDocY - targetF * yBottom).toInt().coerceIn(0, maxScrollPx)
            repeat(2) {
                val measured = requireNotNull(
                    model.measure(
                        simulateVisibleItems(noteHeights, scrollPx, topPaddingPx, viewportHeightPx, spacingPx),
                        viewportHeightPx,
                        topPaddingPx,
                        bottomPaddingPx,
                        spacingPx,
                    ),
                )
                val deltaPx = measured.correctionPxToward(targetF, maxStepPx = yBottom * 2f)
                if (abs(deltaPx) > 1f) {
                    scrollPx = (scrollPx + deltaPx.toInt()).coerceIn(0, maxScrollPx)
                }
            }
            val visible = simulateVisibleItems(noteHeights, scrollPx, topPaddingPx, viewportHeightPx, spacingPx)
            val landed = requireNotNull(
                model.measure(visible, viewportHeightPx, topPaddingPx, bottomPaddingPx, spacingPx),
            )
            assertTrue(
                "seek to $targetF snapped to ${landed.fraction} (diff=${abs(landed.fraction - targetF)})",
                readerProgressSeekReached(landed.fraction, targetF, positionCount = null),
            )
        }
    }

    @Test
    fun `single-item giant TXT file and book ending in tall code block scroll and scrub smoothly to 100 percent`() {
        // 1-item 5-screen giant paragraph.
        val singleModel = ScrollProgressModel.fromItemWeights(0, floatArrayOf(150f), hasTrailingCompletion = true)
        val atTop = requireNotNull(singleModel.measure(listOf(VisibleItem(0, 0, 4500))))
        val atMid = requireNotNull(singleModel.measure(listOf(VisibleItem(0, -2250, 4500))))
        val atEnd = requireNotNull(singleModel.measure(listOf(VisibleItem(0, -4500, 4500))))
        assertEquals(0f, atTop.fraction, 0.0001f)
        assertEquals(0.5f, atMid.fraction, 0.0001f)
        assertEquals(1f, atEnd.fraction, 0.0001f)
        val midSeek = singleModel.resolvePosition(0.5f)
        assertEquals(0, midSeek.localItemIndex)
        assertEquals(0.5f, midSeek.intraItemFraction, 0.001f)

        // Book ending with a 70-line code block (> 28-line tailHoldWeight).
        val tailModel = ScrollProgressModel.fromItemWeights(0, floatArrayOf(20f, 20f, 70f), hasTrailingCompletion = true)
        val topOfCode = requireNotNull(tailModel.measure(listOf(VisibleItem(2, 0, 2100))))
        val midOfCode = requireNotNull(tailModel.measure(listOf(VisibleItem(2, -630, 2100))))
        val endOfCode = requireNotNull(tailModel.measure(listOf(VisibleItem(2, -1260, 2100))))
        assertTrue("top of tall code block should be well below 100%: ${topOfCode.fraction}", topOfCode.fraction < 0.6f)
        assertTrue("mid of tall code block should advance smoothly: ${topOfCode.fraction} -> ${midOfCode.fraction}", midOfCode.fraction > topOfCode.fraction + 0.2f)
        assertEquals(1f, endOfCode.fraction, 0.01f)
    }

    @Test
    fun `indexed windowed book preserves bit-for-bit chapter stops across window slides and ignores loading placeholders`() {
        // Chapter 0: 40 tiny dialogue lines (small byte weight). Chapter 1: 10 long paragraphs (large byte weight). Chapter 2: 20 medium.
        val ch0 = Chapter("Dialogues", List(40) { ContentElement.Paragraph(AnnotatedString("— Да.")) })
        val ch1 = Chapter("Prose", List(10) { ContentElement.Paragraph(AnnotatedString("Длинный текст ".repeat(80))) })
        val ch2 = Chapter("Ending", List(20) { ContentElement.Paragraph(AnnotatedString("Средний абзац ".repeat(15))) })
        val chapters = listOf(ch0, ch1, ch2)
        val descriptors = listOf(
            BookChapterIndex(ch0.title, 0, ch0.elements.size, 0),
            BookChapterIndex(ch1.title, 0, ch1.elements.size, 40),
            BookChapterIndex(ch2.title, 0, ch2.elements.size, 50),
        )
        val index = BookIndex(
            chapters = descriptors,
            navigation = emptyList(),
            linkTargets = emptyMap(),
            linkedDocumentTargets = emptyMap(),
            fonts = emptyList(),
            language = "ru",
            pageProgression = PageProgression.LTR,
            totalElements = 70,
            resourcePaths = emptyList(),
        )
        val decodedBytes = longArrayOf(2_000L, 20_000L, 8_000L)
        val book = Book("idx", "Indexed", format = BookFormat.EPUB, addedAtMillis = 1)
        val summary = BookContent(emptyList())

        fun modelForWindow(firstChapter: Int, lastChapter: Int): ScrollProgressModel {
            val window = BookChapterWindow(
                firstChapterIndex = firstChapter,
                chapters = chapters.subList(firstChapter, lastChapter + 1),
                firstElement = descriptors[firstChapter].startElement,
                totalElements = index.totalElements,
            )
            val ready = buildReaderReady(
                book = book,
                content = summary,
                cover = null,
                hideFootnotes = false,
                initialFlatIndex = descriptors[firstChapter].startElement,
                contentComplete = false,
                index = index,
                window = window,
                chapterDecodedBytes = decodedBytes,
            ) as ReaderState.Ready
            return ScrollProgressModel.forReader(
                ready = ready,
                sliceStart = 0,
                sliceEnd = ready.items.size,
                hasTrailingCompletion = true,
                bookStyles = true,
                showMarkdownProperties = true,
                toggledCollapsibleIds = emptySet(),
            )
        }

        val winStart = modelForWindow(0, 1)
        val winEnd = modelForWindow(1, 2)

        // Chapter 0 (2KB) gets much less rail than Chapter 1 (20KB) despite having 4x more elements!
        val stop1 = winStart.fractionForGlobalItem(40)
        val stop2 = winStart.fractionForGlobalItem(50)
        assertTrue("chapter 0 stop ($stop1) should reflect byte volume (~8.5%), not element count (57%)", stop1 < 0.15f)
        assertTrue("chapter 1 should own the bulk of the rail: $stop1..$stop2", (stop2 - stop1) > 0.55f)

        // Sliding window from [0,1] to [1,2] preserves chapter boundaries cleanly!
        assertEquals(stop1, winEnd.fractionForGlobalItem(40), 0.005f)
        assertEquals(stop2, winEnd.fractionForGlobalItem(50), 0.01f)

        // Scrolling over an unloaded placeholder returns null instead of fake placeholder progress.
        val loadingSample = winStart.measure(
            visible = listOf(VisibleItem(index = 55, offset = -10, size = 500)),
            isLoadingAt = { it >= 50 },
        )
        assertNull(loadingSample)
    }

    @Test
    fun `scrubber seek landing at offset zero matches target immediately despite items in top padding`() {
        val weights = FloatArray(100) { 4f }
        val model = ScrollProgressModel.fromItemWeights(0, weights, hasTrailingCompletion = true)
        val targetFraction = model.fractionForGlobalItem(50)
        val visible = listOf(
            VisibleItem(index = 47, offset = -190, size = 60),
            VisibleItem(index = 48, offset = -130, size = 70),
            VisibleItem(index = 49, offset = -60, size = 60),
            VisibleItem(index = 50, offset = 0, size = 140),
            VisibleItem(index = 51, offset = 140, size = 200),
        )
        val sample = requireNotNull(model.measure(visible))
        assertEquals(targetFraction, sample.fraction, 0.0001f)
        assertEquals(50, sample.anchorGlobalIndex)
        assertTrue(readerProgressSeekReached(sample.fraction, targetFraction, positionCount = null))
    }

    @Test
    fun `continuous segmented slider right-edge padding never oscillates into the next chapter`() {
        val stops = listOf(0f, 0.25f, 0.55f, 0.85f)
        val base = ReaderProgressLayout(stops, trackWidthDp = 300f, positionCount = null)
        assertTrue(base.segmented)
        for (chapterIndex in 0 until base.chapters.size - 1) {
            val focused = base.focused(base.chapters[chapterIndex].start, expanded = false)
            val seg = focused.segment(chapterIndex)
            // Touch inside the right 6dp inset padding of chapterIndex (just before boundary).
            val rightEdge = Math.nextDown(seg.end)
            val book = focused.bookFraction(rightEdge)
            assertEquals(
                "right edge of chapter $chapterIndex must remain in chapter $chapterIndex",
                chapterIndex,
                base.chapters.indexAt(book),
            )
        }
        // Final chapter right edge still reaches exact 1f.
        val lastFocused = base.focused(1f, expanded = false)
        assertEquals(1f, lastFocused.bookFraction(1f), 0f)
    }

    @Test
    fun `active user scroll clears lingering post-seek draft immediately`() {
        assertEquals(
            ReaderProgressDraftAction.CLEAR_IMMEDIATELY,
            readerProgressDraftAction(
                adjusting = false,
                hasDraft = true,
                seekPending = false,
                externalSeekActive = false,
                seekReached = false,
                userScrollActive = true,
            ),
        )
        assertEquals(
            ReaderProgressDraftAction.CLEAR_AFTER_GRACE,
            readerProgressDraftAction(
                adjusting = false,
                hasDraft = true,
                seekPending = false,
                externalSeekActive = false,
                seekReached = false,
                userScrollActive = false,
            ),
        )
    }

    @Test
    fun `segmented chapter plaques stay continuous and strictly monotonic across chapter boundaries`() {
        val lastItem = 1000
        val lastWishVolumes = listOf(1565, 52588, 10252, 52673, 8504, 68713, 8156, 73682, 11809, 73725, 11696, 96014, 15406)
        val lastWishTotal = lastWishVolumes.sum().toFloat()
        val cases = listOf(
            listOf(0, 333, 667).map { it.toFloat() / lastItem } to listOf(240f, 305f, 720f),
            List(5) { (it * 200).toFloat() / lastItem } to listOf(240f, 305f, 720f),
            List(10) { (it * 100).toFloat() / lastItem } to listOf(240f, 305f, 720f),
            lastWishVolumes.runningFold(0, Int::plus).dropLast(1)
                .map { ((it / lastWishTotal) * lastItem).toInt().toFloat() / lastItem } to listOf(305f, 720f),
        )
        for ((stops, widths) in cases) {
            for (width in widths) {
                val base = ReaderProgressLayout(stops, width, positionCount = null)
                assertTrue(base.segmented)
                var previousX = -1f
                for (step in 0..lastItem) {
                    val fraction = step.toFloat() / lastItem
                    val layout = base.restingFocused(fraction)
                    val x = layout.trackFraction(fraction)
                    if (previousX >= 0f) {
                        assertTrue(
                            "cursor jumped backwards across chapter plaque at step=$step width=$width: $previousX -> $x",
                            x >= previousX - 0.00001f,
                        )
                    }
                    val index = layout.chapters.indexAt(fraction)
                    val segment = layout.segment(index)
                    assertTrue((x - segment.start) * width >= 6f - 0.001f)
                    assertTrue((segment.end - x) * width >= 6f - 0.001f)
                    assertEquals(fraction, layout.bookFraction(x), 0.0001f)
                    previousX = x
                }
            }
        }
    }

    @Test
    fun `scrolling across tall chapter headings, dividers, and chapter plaques never stalls or steps backward`() {
        val chapterItems = listOf(320, 100, 60, 110, 95, 130, 85, 120)
        val bookHeights = chapterItems + chapterItems + chapterItems
        val weights = FloatArray(bookHeights.size) { bookHeights[it] / 30f }
        val model = ScrollProgressModel.fromItemWeights(0, weights, hasTrailingCompletion = true)
        val chapterStarts = listOf(0, chapterItems.size, chapterItems.size * 2)
        val stops = chapterStarts.map { model.fractionForGlobalItem(it) }
        val base = ReaderProgressLayout(stops, trackWidthDp = 305f, positionCount = null)
        assertTrue(base.segmented)

        val viewportHeightPx = 2200
        val topPaddingPx = 180
        val allHeights = bookHeights + viewportHeightPx
        val totalBookScroll = bookHeights.sum() - bookHeights.last()

        var previousCursor = -1f
        for (scroll in 0..totalBookScroll step 5) {
            val visible = simulateVisibleItems(allHeights, scroll, topPaddingPx, viewportHeightPx)
            val fraction = requireNotNull(model.measure(visible, viewportHeightPx, topPaddingPx)).fraction
            val cursor = base.restingFocused(fraction).trackFraction(fraction)
            if (previousCursor >= 0f) {
                assertTrue(
                    "slider cursor stalled or reversed at scroll=$scroll (fraction=$fraction): $previousCursor -> $cursor",
                    cursor > previousCursor,
                )
            }
            previousCursor = cursor
        }
    }

    @Test
    fun `buildReaderReady reuses loaded book fonts across chapter window slides when signature matches`() {
        val book = Book(
            id = "font-reuse-book",
            title = "Font Reuse",
            author = "Author",
            format = BookFormat.EPUB,
            addedAtMillis = 1,
        )
        val content = BookContent(
            listOf(Chapter("Chapter 1", listOf(ContentElement.Paragraph(AnnotatedString("Hello"))))),
        )
        val first = buildReaderReady(
            book = book,
            content = content,
            cover = null,
            hideFootnotes = false,
            initialFlatIndex = 0,
            contentComplete = true,
        ) as ReaderState.Ready
        val sentinelFonts = mapOf("Custom" to FontFamily.Serif)
        val second = buildReaderReady(
            book = book,
            content = content,
            cover = null,
            hideFootnotes = false,
            initialFlatIndex = 0,
            contentComplete = true,
            existingBookFonts = sentinelFonts,
            existingFontSignature = first.embeddedFontSignature,
        ) as ReaderState.Ready
        assertSame(sentinelFonts, second.bookFonts)
    }

    @Test
    fun `scroll completion state enters on completion item and clears immediately when scrolling back up`() {
        assertEquals(
            ReaderScrollCompletionState(lastPage = false, completion = false),
            scrollCompletionState(firstVisibleItemIndex = 10, contentItemCount = 10, globalCoordinatesReady = false),
        )
        assertEquals(
            ReaderScrollCompletionState(lastPage = false, completion = false),
            scrollCompletionState(firstVisibleItemIndex = 8, contentItemCount = 10, globalCoordinatesReady = true),
        )
        assertEquals(
            ReaderScrollCompletionState(lastPage = true, completion = false),
            scrollCompletionState(firstVisibleItemIndex = 9, contentItemCount = 10, globalCoordinatesReady = true),
        )
        assertEquals(
            ReaderScrollCompletionState(lastPage = false, completion = true),
            scrollCompletionState(firstVisibleItemIndex = 10, contentItemCount = 10, globalCoordinatesReady = true),
        )
        assertEquals(
            ReaderScrollCompletionState(lastPage = true, completion = false),
            scrollCompletionState(firstVisibleItemIndex = 9, contentItemCount = 10, globalCoordinatesReady = true),
        )
        assertEquals(
            ReaderScrollCompletionState(lastPage = false, completion = false),
            scrollCompletionState(firstVisibleItemIndex = 7, contentItemCount = 10, globalCoordinatesReady = true),
        )
    }

    @get:Rule val temporary = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    private val models = mutableListOf<ReaderViewModel>()
    private lateinit var context: Context
    private lateinit var settings: SettingsRepository

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        context = mock(Context::class.java)
        given(context.filesDir).willReturn(temporary.root)
        given(context.cacheDir).willReturn(temporary.root)
        settings = mock(SettingsRepository::class.java)
        given(settings.settings).willReturn(MutableStateFlow(ReaderSettings()))
        given(settings.appSettings).willReturn(MutableStateFlow(AppSettings()))
    }

    @After fun cleanup() = runTest(dispatcher) {
        try {
            val jobs = models.mapNotNull { it.viewModelScope.coroutineContext[Job] }
            jobs.forEach { it.cancel() }
            jobs.joinAll()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `leaving and re-entering completion in scroll mode keeps review draft and avoids duplicate finishes`() = runTest(dispatcher) {
        val book = Book(
            id = "scroll-book",
            title = "Scroll Test Book",
            author = "Author",
            format = BookFormat.EPUB,
            addedAtMillis = 1,
            status = ReadingStatus.READING,
            startedAtMillis = 1,
            progress = ReadingProgress(elementIndex = 2, fraction = 0.6f),
        )
        StoreFixture.seed(temporary.root, listOf(book))
        val repo = object : BookRepository(context) {
            override suspend fun loadContent(book: Book) = BookContent(
                listOf(
                    Chapter(
                        "Chapter 1",
                        List(4) { ContentElement.Paragraph(AnnotatedString("Paragraph $it")) },
                    ),
                ),
            )
            override fun noteOpened(bookId: String) = Unit
        }
        val model = ReaderViewModel(repo, settings, StatsRepository(context), book.id, temporary.root)
        models += model
        val ready = model.state.first { it is ReaderState.Ready } as ReaderState.Ready

        val entered = scrollCompletionState(ready.items.size, ready.items.size, ready.globalCoordinatesReady)
        model.observeCompletionPosition(entered.lastPage, entered.completion)
        assertTrue(model.completionVisible.value)
        assertFalse(model.lastPageVisible.value)
        model.finishSaved.first { it }

        model.setCompletionRating(8)
        model.setCompletionReview("Great ending")
        val left = scrollCompletionState(ready.items.size - 1, ready.items.size, ready.globalCoordinatesReady)
        model.observeCompletionPosition(left.lastPage, left.completion)
        assertFalse(model.completionVisible.value)
        assertTrue(model.lastPageVisible.value)

        val reentered = scrollCompletionState(ready.items.size, ready.items.size, ready.globalCoordinatesReady)
        model.observeCompletionPosition(reentered.lastPage, reentered.completion)
        assertTrue(model.completionVisible.value)
        assertEquals(8, model.completionReview.value.draft.ratingHalfStars)
        assertEquals("Great ending", model.completionReview.value.draft.review)
        assertEquals(1, repo.readingLog.value.size)

        val exited = CompletableDeferred<Unit>()
        model.saveCompletionReview { exited.complete(Unit) }
        exited.await()
        val reopened = BookRepository(context)
        assertEquals(8, reopened.bookById(book.id)?.effectiveRatingHalfStars)
        assertEquals("Great ending", reopened.bookById(book.id)?.review)
        assertEquals(1, reopened.readingLog.value.size)
    }

    @Test
    fun `shouldHoldScrollReadySnapshot holds loaded viewport across disjoint window swap and adopts overlapping or changed coordinates`() {
        val book = Book(
            id = "indexed-window-book",
            title = "A Tangled Tale",
            author = "Lewis Carroll",
            format = BookFormat.EPUB,
            addedAtMillis = 1,
        )
        val chapters = List(8) { chapterIndex ->
            Chapter(
                title = "Chapter ${chapterIndex + 1}",
                elements = List(5) { elementIndex ->
                    ContentElement.Paragraph(AnnotatedString("Ch $chapterIndex para $elementIndex"))
                },
            )
        }
        val index = BookIndex(
            chapters = chapters.mapIndexed { chapterIndex, chapter ->
                BookChapterIndex(
                    title = chapter.title,
                    depth = 0,
                    startElement = chapterIndex * 5,
                    elementCount = chapter.elements.size,
                )
            },
            navigation = emptyList(),
            linkTargets = emptyMap(),
            linkedDocumentTargets = emptyMap(),
            fonts = emptyList(),
            language = "en",
            pageProgression = PageProgression.LTR,
            totalElements = chapters.size * 5,
            resourcePaths = emptyList(),
        )
        fun indexedReady(firstChapter: Int, sourceGeneration: Int = 0): ReaderState.Ready {
            val windowChapters = chapters.subList(firstChapter, (firstChapter + 3).coerceAtMost(chapters.size))
            return buildReaderReady(
                book = book,
                content = BookContent(emptyList()),
                cover = null,
                hideFootnotes = false,
                initialFlatIndex = firstChapter * 5,
                contentComplete = false,
                index = index,
                window = BookChapterWindow(
                    firstChapterIndex = firstChapter,
                    chapters = windowChapters,
                    firstElement = firstChapter * 5,
                    totalElements = index.totalElements,
                ),
                sourceGeneration = sourceGeneration,
            ) as ReaderState.Ready
        }

        val ch0to2 = indexedReady(firstChapter = 0)
        val ch1to3 = indexedReady(firstChapter = 1)
        val ch5to7 = indexedReady(firstChapter = 5)
        val ch5to7NewGen = indexedReady(firstChapter = 5, sourceGeneration = 1)

        // Disjoint slider jump: ch0to2 has item 5 loaded, ch5to7 evicted it -> hold until scrollToItem swaps atomically.
        assertTrue(shouldHoldScrollReadySnapshot(presented = ch0to2, incoming = ch5to7, currentGlobalIndex = 5))
        // Overlapping scroll slide: item 10 is still loaded in ch1to3 -> adopt immediately.
        assertFalse(shouldHoldScrollReadySnapshot(presented = ch0to2, incoming = ch1to3, currentGlobalIndex = 10))
        // Viewport already showing unloaded placeholders at item 30 (e.g. after fast fling) -> adopt ch5to7 immediately.
        assertFalse(shouldHoldScrollReadySnapshot(presented = ch0to2, incoming = ch5to7, currentGlobalIndex = 30))
        // Coordinate space changed -> adopt immediately.
        assertFalse(shouldHoldScrollReadySnapshot(presented = ch0to2, incoming = ch5to7NewGen, currentGlobalIndex = 5))
        // Same snapshot -> no hold needed.
        assertFalse(shouldHoldScrollReadySnapshot(presented = ch0to2, incoming = ch0to2, currentGlobalIndex = 5))
    }

    @Test
    fun `isScrollViewportAllLoading only triggers when every visible book item is unloaded`() {
        val book = Book(
            id = "viewport-loading-book",
            title = "Viewport Test",
            author = "Author",
            format = BookFormat.EPUB,
            addedAtMillis = 1,
        )
        val chapters = List(5) { chapterIndex ->
            Chapter(
                title = "Chapter ${chapterIndex + 1}",
                elements = List(4) { elementIndex ->
                    ContentElement.Paragraph(AnnotatedString("Ch $chapterIndex para $elementIndex"))
                },
            )
        }
        val index = BookIndex(
            chapters = chapters.mapIndexed { chapterIndex, chapter ->
                BookChapterIndex(
                    title = chapter.title,
                    depth = 0,
                    startElement = chapterIndex * 4,
                    elementCount = chapter.elements.size,
                )
            },
            navigation = emptyList(),
            linkTargets = emptyMap(),
            linkedDocumentTargets = emptyMap(),
            fonts = emptyList(),
            language = "en",
            pageProgression = PageProgression.LTR,
            totalElements = chapters.size * 4,
            resourcePaths = emptyList(),
        )
        val ready = buildReaderReady(
            book = book,
            content = BookContent(emptyList()),
            cover = null,
            hideFootnotes = false,
            initialFlatIndex = 0,
            contentComplete = false,
            index = index,
            window = BookChapterWindow(
                firstChapterIndex = 0,
                chapters = chapters.subList(0, 2),
                firstElement = 0,
                totalElements = index.totalElements,
            ),
        ) as ReaderState.Ready

        // Loaded items 0..7, unloaded items 8..19.
        assertFalse(isScrollViewportAllLoading(emptyList(), sliceStart = 0, items = ready.items))
        assertFalse(isScrollViewportAllLoading(listOf(0, 1, 2), sliceStart = 0, items = ready.items))
        // Short chapter with unloaded items peeking at the bottom -> NOT all loading.
        assertFalse(isScrollViewportAllLoading(listOf(6, 7, 8, 9), sliceStart = 0, items = ready.items))
        // Entire viewport sitting on unloaded placeholders -> all loading.
        assertTrue(isScrollViewportAllLoading(listOf(10, 11, 12), sliceStart = 0, items = ready.items))
        // Only trailing completion item (out of book item bounds) visible -> NOT all loading.
        assertFalse(isScrollViewportAllLoading(listOf(ready.items.size), sliceStart = 0, items = ready.items))
    }
}
