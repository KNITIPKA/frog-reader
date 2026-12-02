package androidx.pdf.view

import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.RectF
import android.net.Uri
import android.view.AbsSavedState
import androidx.pdf.view.layout.PaginationModel
import androidx.pdf.view.layout.SinglePageLayoutStrategy
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfPageBitmapCacheTest {
    private fun bitmap(width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    @Test
    fun exactAndToleranceHitsReuseCachedBitmapsWithoutRecyclingOnEviction() {
        val cache = PdfPageBitmapCache(maxBytes = 8L * 1024 * 1024)
        val first = bitmap(400, 600)
        val second = bitmap(400, 600)
        cache.put(5, first, 1.5f)
        cache.put(6, second, 1.5f)

        assertSame(first, cache.getExact(5, 400, 600)?.bitmap)
        assertSame(first, cache.getExact(5, 402, 599)?.bitmap)
        assertNull(cache.getExact(5, 420, 600))
        assertSame(first, cache.getBest(5)?.bitmap)

        cache.invalidatePage(5)
        assertNull(cache.getBest(5))
        assertFalse("Invalidation drops references without recycling under hardware draw", first.isRecycled)
        assertSame(second, cache.getBest(6)?.bitmap)

        cache.clear()
        assertNull(cache.getBest(6))
        assertEquals(0L, cache.currentBytes)
        assertFalse(second.isRecycled)
    }

    @Test
    fun lruEvictionRespectsByteBudgetAndPrefersHighestResolutionForBestPreview() {
        // Each 200x200 ARGB_8888 bitmap is 160,000 bytes. Budget of 400,000 keeps 2 bitmaps.
        val cache = PdfPageBitmapCache(maxBytes = 400_000L)
        val lowRes = bitmap(100, 100) // 40,000 bytes
        val highRes = bitmap(200, 200) // 160,000 bytes
        val other = bitmap(200, 200) // 160,000 bytes
        val third = bitmap(200, 200) // 160,000 bytes -> should evict eldest

        cache.put(1, lowRes, 1f)
        cache.put(1, highRes, 2f)
        assertSame(highRes, cache.getBest(1)?.bitmap)

        cache.put(2, other, 2f)
        cache.put(3, third, 2f)
        assertTrue(cache.currentBytes <= 400_000L)
        assertNull("Eldest entry is evicted first", cache.getExact(1, 100, 100))
        assertFalse(lowRes.isRecycled)
    }

    @Test
    fun outOfOrderEarlierPageShiftsSubsequentPageTopExactly() {
        val strategy = SinglePageLayoutStrategy(pageCount = 100, verticalPageSpacingPx = 20f)
        // Load page 80 first (approximating pages 0..79 at height 500).
        strategy.setPagePositions(80, Point(300, 500))
        val before = strategy.pageTopY(80)
        assertEquals(80 * 520f, before, 0.01f)

        // Later, page 0 turns out to be 1200 tall (+700 taller than estimated).
        strategy.setPagePositions(0, Point(300, 1200))
        val after = strategy.pageTopY(80)
        assertEquals(700f, after - before, 0.01f)
    }

    @Test
    fun fallbackPlaceholderRectPreservesAspectRatioAndCentering() {
        val rect = RectF()
        // Portrait page (600x800, 3:4) inside taller phone viewport (1080x2400) fits width and centers vertically.
        assertTrue(computeFallbackPageRect(1080f, 2400f, 600, 800, fitWholePage = true, out = rect))
        assertEquals(0f, rect.left, 0.01f)
        assertEquals(1080f, rect.right, 0.01f)
        assertEquals(1440f, rect.height(), 0.01f)
        assertEquals(480f, rect.top, 0.01f)
        assertEquals(1920f, rect.bottom, 0.01f)

        // Very tall page (400x1600, 1:4) inside 1000x1200 viewport fits height and centers horizontally.
        assertTrue(computeFallbackPageRect(1000f, 1200f, 400, 1600, fitWholePage = true, out = rect))
        assertEquals(0f, rect.top, 0.01f)
        assertEquals(1200f, rect.bottom, 0.01f)
        assertEquals(300f, rect.width(), 0.01f)
        assertEquals(350f, rect.left, 0.01f)
        assertEquals(650f, rect.right, 0.01f)

        // Scroll mode (fitWholePage = false) fits full viewport width.
        assertTrue(computeFallbackPageRect(1000f, 1200f, 400, 1600, fitWholePage = false, out = rect))
        assertEquals(0f, rect.left, 0.01f)
        assertEquals(1000f, rect.right, 0.01f)
        assertEquals(0f, rect.top, 0.01f)
        assertEquals(4000f, rect.bottom, 0.01f)

        // Invalid dimensions produce an empty rect and false.
        assertFalse(computeFallbackPageRect(1080f, 2400f, 0, 800, fitWholePage = true, out = rect))
        assertTrue(rect.isEmpty)
    }

    @Test
    fun savedStateRejectsUnlaidOutOrCorruptedSnapshots() {
        fun baseState() = PdfViewSavedState(AbsSavedState.EMPTY_STATE).apply {
            documentUri = Uri.parse("content://example/book.pdf")
            paginationModel = PaginationModel(1).apply { addPage(0, Point(600, 800)) }
            layoutStrategy = SinglePageLayoutStrategy(1, 0f)
            viewWidth = 1080
            zoom = 1.8f
            contentCenterX = 300f
            contentCenterY = 400f
        }

        assertTrue(baseState().hasEnoughStateToRestore)

        // Unlaid-out prefetch view (viewWidth = 0) caused width / 0 = Infinity/NaN crash on restore.
        assertFalse(baseState().apply { viewWidth = 0 }.hasEnoughStateToRestore)
        // Empty pagination model (reach = -1) skipped pendingInitialViewport and rendered blank screen.
        assertFalse(baseState().apply { paginationModel = PaginationModel(1) }.hasEnoughStateToRestore)
        // Non-finite or non-positive zoom or center coordinates must never be restored.
        assertFalse(baseState().apply { zoom = Float.NaN }.hasEnoughStateToRestore)
        assertFalse(baseState().apply { zoom = 0f }.hasEnoughStateToRestore)
        assertFalse(baseState().apply { contentCenterX = Float.NaN }.hasEnoughStateToRestore)
        assertFalse(baseState().apply { contentCenterY = Float.POSITIVE_INFINITY }.hasEnoughStateToRestore)
    }
}
