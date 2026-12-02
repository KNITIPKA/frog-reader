package com.example.frogreader.reader

import android.content.Context
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.viewModelScope
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.StatsRepository
import com.example.frogreader.data.StoreFixture
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import androidx.compose.ui.text.font.FontFamily
import com.example.frogreader.ui.reader.ReaderNavigationPolicy
import com.example.frogreader.ui.reader.ReaderProgressLayout
import com.example.frogreader.ui.reader.ReaderScrollCompletionState
import com.example.frogreader.ui.reader.ReaderState
import com.example.frogreader.ui.reader.ReaderViewModel
import com.example.frogreader.ui.reader.buildReaderReady
import com.example.frogreader.ui.reader.readerProgressSeekReached
import com.example.frogreader.ui.reader.scrollCompletionState
import com.example.frogreader.ui.reader.scrollProgressItemPosition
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

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderScrollProgressTest {
    private data class VisibleItem(val index: Int, val offset: Int, val size: Int)

    private fun positionOf(
        visible: List<VisibleItem>,
        contentItemCount: Int,
        itemSpacing: Int = 0,
    ): Float? = scrollProgressItemPosition(
        visibleCount = visible.size,
        indexAt = { visible[it].index },
        offsetAt = { visible[it].offset },
        sizeAt = { visible[it].size },
        contentItemCount = contentItemCount,
        itemSpacing = itemSpacing,
    )

    /** Builds the exact visibleItemsInfo window a LazyColumn produces at [scrollPx]. */
    private fun simulateVisibleItems(
        itemHeights: List<Int>,
        scrollPx: Int,
        beforeContentPaddingPx: Int,
        viewportHeightPx: Int,
    ): List<VisibleItem> {
        val minOffset = -beforeContentPaddingPx
        val maxOffset = viewportHeightPx - beforeContentPaddingPx
        val result = mutableListOf<VisibleItem>()
        var y = -scrollPx
        itemHeights.forEachIndexed { index, height ->
            if (y + height > minOffset && y < maxOffset) {
                result += VisibleItem(index = index, offset = y, size = height)
            }
            y += height
        }
        return result
    }

    @Test
    fun `scroll progress advances smoothly on every pixel across short and tall items with top content padding`() {
        // Realistic mix: short heading, tall paragraph, short dialogue lines (< topPadding), tall paragraph, completion page.
        val bookHeights = listOf(60, 720, 60, 55, 70, 65, 900, 120)
        val viewportHeightPx = 2200
        val topPaddingPx = 180
        val allHeights = bookHeights + viewportHeightPx // trailing completion item
        val totalBookScroll = bookHeights.sum()

        var previous = -1f
        for (scroll in 0 until totalBookScroll) {
            val visible = simulateVisibleItems(allHeights, scroll, topPaddingPx, viewportHeightPx)
            val position = requireNotNull(positionOf(visible, contentItemCount = bookHeights.size))
            if (previous >= 0f) {
                val maxContentIndex = (bookHeights.size - 1).toFloat()
                if (previous < maxContentIndex) {
                    assertTrue(
                        "progress froze or moved backwards at scroll=$scroll: prev=$previous cur=$position",
                        position > previous,
                    )
                } else {
                    assertEquals(maxContentIndex, position, 0f)
                }
            }
            // No sudden multi-pixel jump across short items or item boundaries.
            if (previous >= 0f) {
                assertTrue(
                    "unexpected jump at scroll=$scroll: prev=$previous cur=$position",
                    position - previous <= 1f / 55f + 0.0001f,
                )
            }
            previous = position
        }
    }

    @Test
    fun `reversing scroll direction updates progress immediately with zero top-padding delay`() {
        val bookHeights = listOf(80, 90, 75, 100, 600, 120)
        val viewportHeightPx = 2000
        val topPaddingPx = 180
        val allHeights = bookHeights + viewportHeightPx

        // Scroll past several short items so earlier items sit inside beforeContentPadding.
        val startScroll = 420
        val atStart = requireNotNull(
            positionOf(simulateVisibleItems(allHeights, startScroll, topPaddingPx, viewportHeightPx), bookHeights.size),
        )
        val onePxUp = requireNotNull(
            positionOf(simulateVisibleItems(allHeights, startScroll - 1, topPaddingPx, viewportHeightPx), bookHeights.size),
        )
        val tenPxUp = requireNotNull(
            positionOf(simulateVisibleItems(allHeights, startScroll - 10, topPaddingPx, viewportHeightPx), bookHeights.size),
        )
        assertTrue("expected immediate reverse response after 1px: $atStart -> $onePxUp", onePxUp < atStart)
        assertTrue("expected monotonic reverse response: $onePxUp -> $tenPxUp", tenPxUp < onePxUp)
    }

    @Test
    fun `scrubber seek landing at offset zero matches target immediately despite items in top padding`() {
        val itemCount = 100
        val target = 50
        // LazyColumn.scrollToItem(50, 0) leaves items 47..49 visible in beforeContentPadding (offset + size <= 0).
        val visible = listOf(
            VisibleItem(index = 47, offset = -190, size = 60),
            VisibleItem(index = 48, offset = -130, size = 70),
            VisibleItem(index = 49, offset = -60, size = 60),
            VisibleItem(index = 50, offset = 0, size = 140),
            VisibleItem(index = 51, offset = 140, size = 200),
        )
        val position = requireNotNull(positionOf(visible, contentItemCount = itemCount))
        assertEquals(target.toFloat(), position, 0f)
        val targetFraction = target.toFloat() / (itemCount - 1)
        val actualFraction = position / (itemCount - 1)
        assertTrue(readerProgressSeekReached(actualFraction, targetFraction, itemCount))
    }

    @Test
    fun `suppressed zero-height items, overscroll, spacing, and completion footer behave cleanly`() {
        // Zero-height suppressed items never stall or return null.
        val withSuppressed = listOf(
            VisibleItem(index = 4, offset = -100, size = 100),
            VisibleItem(index = 5, offset = 0, size = 0),
            VisibleItem(index = 6, offset = 0, size = 200),
        )
        assertEquals(6f, requireNotNull(positionOf(withSuppressed, contentItemCount = 20)), 0f)

        // Top overscroll (positive offset on item 0) stays clamped at 0.
        val overscrolled = listOf(VisibleItem(index = 0, offset = 45, size = 180))
        assertEquals(0f, requireNotNull(positionOf(overscrolled, contentItemCount = 20)), 0f)

        // Item spacing is included in the interpolation step.
        val spaced = listOf(VisibleItem(index = 3, offset = -50, size = 80))
        assertEquals(3.5f, requireNotNull(positionOf(spaced, contentItemCount = 20, itemSpacing = 20)), 0.0001f)

        // Once scrolled onto the completion footer (index == contentItemCount), progress stays at lastContentIndex.
        val onCompletion = listOf(
            VisibleItem(index = 19, offset = -240, size = 100),
            VisibleItem(index = 20, offset = -140, size = 2200),
        )
        assertEquals(19f, requireNotNull(positionOf(onCompletion, contentItemCount = 20)), 0f)

        // Single-item book and empty inputs.
        assertEquals(0f, requireNotNull(positionOf(listOf(VisibleItem(0, -10, 100)), contentItemCount = 1)), 0f)
        assertNull(positionOf(emptyList(), contentItemCount = 10))
        assertNull(positionOf(listOf(VisibleItem(0, 0, 100)), contentItemCount = 0))
    }

    @Test
    fun `segmented chapter plaques stay continuous and strictly monotonic across chapter boundaries`() {
        val lastItem = 1000
        val lastWishVolumes = listOf(1565, 52588, 10252, 52673, 8504, 68713, 8156, 73682, 11809, 73725, 11696, 96014, 15406)
        val lastWishTotal = lastWishVolumes.sum().toFloat()
        val cases = listOf(
            // 3, 5, and 10 chapters plus uneven chapters with short interludes (Last Wish shape), aligned to item starts.
            listOf(0, 333, 667).map { it.toFloat() / lastItem } to listOf(240f, 305f, 720f),
            List(5) { (it * 200).toFloat() / lastItem } to listOf(240f, 305f, 720f),
            List(10) { (it * 100).toFloat() / lastItem } to listOf(240f, 305f, 720f),
            lastWishVolumes.runningFold(0, Int::plus).dropLast(1)
                .map { ((it / lastWishTotal) * lastItem).toInt().toFloat() / lastItem } to listOf(305f, 720f),
        )
        for ((stops, widths) in cases) {
            for (width in widths) {
                val base = ReaderProgressLayout(stops, width, positionCount = lastItem + 1)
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
                    // Preserve 6 dp clearance inside the focused capsule outline and exact page round-trip.
                    val index = layout.chapters.indexAt(fraction)
                    val segment = layout.segment(index)
                    assertTrue((x - segment.start) * width >= 6f - 0.001f)
                    assertTrue((segment.end - x) * width >= 6f - 0.001f)
                    assertEquals(
                        step,
                        ReaderNavigationPolicy.progressTargetIndex(layout.bookFraction(x), 0, lastItem),
                    )
                    previousX = x
                }
            }
        }
    }

    @Test
    fun `scrolling across tall chapter headings, dividers, and chapter plaques never stalls or steps backward`() {
        // 3 chapters, each opening with a tall heading (320px), divider (100px), spacer (60px), then body paragraphs.
        val chapterItems = listOf(320, 100, 60, 110, 95, 130, 85, 120)
        val bookHeights = chapterItems + chapterItems + chapterItems
        val chapterStarts = listOf(0, chapterItems.size, chapterItems.size * 2)
        val stops = chapterStarts.map { it.toFloat() / (bookHeights.size - 1) }
        val base = ReaderProgressLayout(stops, trackWidthDp = 305f, positionCount = bookHeights.size)
        assertTrue(base.segmented)

        val viewportHeightPx = 2200
        val topPaddingPx = 180
        val allHeights = bookHeights + viewportHeightPx
        val totalBookScroll = bookHeights.sum() - bookHeights.last()

        var previousCursor = -1f
        for (scroll in 0..totalBookScroll step 5) {
            val visible = simulateVisibleItems(allHeights, scroll, topPaddingPx, viewportHeightPx)
            val position = requireNotNull(positionOf(visible, contentItemCount = bookHeights.size))
            val fraction = (position / (bookHeights.size - 1)).coerceIn(0f, 1f)
            val cursor = base.restingFocused(fraction).trackFraction(fraction)
            if (previousCursor >= 0f) {
                assertTrue(
                    "slider cursor stalled or reversed at scroll=$scroll (pos=$position): $previousCursor -> $cursor",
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
        // Before global coordinates are ready, neither flag is active.
        assertEquals(
            ReaderScrollCompletionState(lastPage = false, completion = false),
            scrollCompletionState(firstVisibleItemIndex = 10, contentItemCount = 10, globalCoordinatesReady = false),
        )
        // Normal reading earlier in book.
        assertEquals(
            ReaderScrollCompletionState(lastPage = false, completion = false),
            scrollCompletionState(firstVisibleItemIndex = 8, contentItemCount = 10, globalCoordinatesReady = true),
        )
        // Reached last item.
        assertEquals(
            ReaderScrollCompletionState(lastPage = true, completion = false),
            scrollCompletionState(firstVisibleItemIndex = 9, contentItemCount = 10, globalCoordinatesReady = true),
        )
        // Reached trailing completion item.
        assertEquals(
            ReaderScrollCompletionState(lastPage = false, completion = true),
            scrollCompletionState(firstVisibleItemIndex = 10, contentItemCount = 10, globalCoordinatesReady = true),
        )
        // Scrolling back up into the last paragraph clears completion immediately.
        assertEquals(
            ReaderScrollCompletionState(lastPage = true, completion = false),
            scrollCompletionState(firstVisibleItemIndex = 9, contentItemCount = 10, globalCoordinatesReady = true),
        )
        // Scrolling further up clears lastPage too.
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

        // Scroll onto completion item (index == items.size).
        val entered = scrollCompletionState(ready.items.size, ready.items.size, ready.globalCoordinatesReady)
        model.observeCompletionPosition(entered.lastPage, entered.completion)
        assertTrue(model.completionVisible.value)
        assertFalse(model.lastPageVisible.value)
        model.finishSaved.first { it }

        // Draft a rating/review, then scroll back up into the book.
        model.setCompletionRating(8)
        model.setCompletionReview("Great ending")
        val left = scrollCompletionState(ready.items.size - 1, ready.items.size, ready.globalCoordinatesReady)
        model.observeCompletionPosition(left.lastPage, left.completion)
        assertFalse(model.completionVisible.value)
        assertTrue(model.lastPageVisible.value)

        // Scroll back down onto completion item: draft persists and log has only one entry.
        val reentered = scrollCompletionState(ready.items.size, ready.items.size, ready.globalCoordinatesReady)
        model.observeCompletionPosition(reentered.lastPage, reentered.completion)
        assertTrue(model.completionVisible.value)
        assertEquals(8, model.completionReview.value.draft.ratingHalfStars)
        assertEquals("Great ending", model.completionReview.value.draft.review)
        assertEquals(1, repo.readingLog.value.size)

        // Saving review after leaving and re-entering persists cleanly.
        val exited = CompletableDeferred<Unit>()
        model.saveCompletionReview { exited.complete(Unit) }
        exited.await()
        val reopened = BookRepository(context)
        assertEquals(8, reopened.bookById(book.id)?.effectiveRatingHalfStars)
        assertEquals("Great ending", reopened.bookById(book.id)?.review)
        assertEquals(1, reopened.readingLog.value.size)
    }
}
