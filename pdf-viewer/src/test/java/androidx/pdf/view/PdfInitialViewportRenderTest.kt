package androidx.pdf.view

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.net.Uri
import android.util.Size
import android.util.SparseArray
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.View
import android.widget.FrameLayout
import androidx.pdf.PdfDocument
import androidx.pdf.PdfFeature
import androidx.pdf.PdfPoint
import androidx.pdf.RenderParams
import androidx.pdf.annotation.content.KeyedPdfAnnotation
import androidx.pdf.annotation.content.KeyedPdfObject
import androidx.pdf.annotation.content.PdfObject
import androidx.pdf.content.PageMatchBounds
import androidx.pdf.content.PageSelection
import androidx.pdf.content.SelectionBoundary
import androidx.pdf.models.FormWidgetInfo
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class PdfInitialViewportRenderTest {

    @Test
    fun rendersPageWhenExternalFitRunsBeforeInitialViewportMetadataArrives() {
        val gate = CompletableDeferred<Unit>()
        val document = FakeSinglePagePdfDocument(
            pageWidth = 400,
            pageHeight = 600,
            cachedInitially = false,
            infoGate = gate,
        )
        val initialViewport = PdfInitialViewport(
            pageIndex = 0,
            fitWholePage = true,
            fallbackPageWidth = 400,
            fallbackPageHeight = 600,
        )
        val (activity, pdfView) = createAttachedPdfView(initialViewport, width = 1080, height = 2400)
        pdfView.pdfDocument = document
        pdfView.dispatchWindowVisibilityChanged(View.VISIBLE)
        layoutView(pdfView, 1080, 2400)
        drainMain(pdfView)

        // Release getPageInfo(0) and wait until PageLayoutManager has applied the dimensions on
        // Main (exactLoaded[0] == true), but race an external zoomTo(fit) + scrollToPosition
        // (matching PdfPageViewer's LaunchedEffect) before layoutInfoCollector invokes
        // onPageMetaDataReceived.
        gate.complete(Unit)
        val deadline = System.currentTimeMillis() + 5_000L
        while (pdfView.pageLayoutManager?.isPageLoaded(0) != true && System.currentTimeMillis() < deadline) {
            shadowOf(activity.mainLooper).runOneTask()
            Thread.sleep(2)
        }
        assertTrue("Expected page 0 dimensions to load into PageLayoutManager",
            pdfView.pageLayoutManager?.isPageLoaded(0) == true)
        assertTrue("Expected pendingInitialViewport to still be pending before metadata collector runs",
            pdfView.hasPendingInitialViewport)

        val fit = minOf(1080f / 400f, 2400f / 600f)
        pdfView.zoom = fit
        pdfView.scrollToPosition(PdfPoint(0, 200f, 300f))

        waitUntil(activity, timeoutMs = 5_000L) {
            !pdfView.hasPendingInitialViewport &&
                document.bitmapRequests.get() > 0 &&
                pdfView.hasVisiblePageContent()
        }
        assertFalse("Expected pendingInitialViewport to clear after metadata arrived",
            pdfView.hasPendingInitialViewport)
        assertTrue(
            "Page got stuck on loading placeholder after external fit raced pendingInitialViewport " +
                "(attached=${pdfView.isAttachedToWindow}, winVis=${pdfView.windowVisibility}, " +
                "pending=${pdfView.hasPendingInitialViewport}, reach=${pdfView.pageLayoutManager?.reach}, " +
                "bitmaps=${document.bitmapRequests.get()}, hasContent=${pdfView.hasVisiblePageContent()}, " +
                "zoom=${pdfView.zoom})",
            document.bitmapRequests.get() > 0 && pdfView.hasVisiblePageContent(),
        )
        pdfView.pdfDocument = null
    }

    @Test
    fun zoomChangeWithUnchangedVisiblePageAreaTriggersResolutionUpdate() {
        val document = FakeSinglePagePdfDocument(
            pageWidth = 1080,
            pageHeight = 1620,
            cachedInitially = true,
        )
        val initialViewport = PdfInitialViewport(
            pageIndex = 0,
            fitWholePage = true,
            fallbackPageWidth = 1080,
            fallbackPageHeight = 1620,
        )
        val (activity, pdfView) = createAttachedPdfView(initialViewport, width = 1080, height = 2400)
        pdfView.pdfDocument = document
        pdfView.dispatchWindowVisibilityChanged(View.VISIBLE)
        layoutView(pdfView, 1080, 2400)

        waitUntil(activity, timeoutMs = 5_000L) {
            !pdfView.hasPendingInitialViewport && pdfView.arePagesFullyRendered()
        }
        val initialRequests = document.bitmapRequests.get()
        assertTrue(initialRequests > 0)

        // Zoom out slightly while keeping the full page visible at scrollY = 0; zoom still changed
        // and must not be swallowed by onViewportChanged().
        pdfView.zoom = 0.5f
        waitUntil(activity, timeoutMs = 5_000L) {
            document.bitmapRequests.get() > initialRequests
        }
        assertTrue(
            "Expected zoom change with unchanged visiblePageAreas to request an updated bitmap",
            document.bitmapRequests.get() > initialRequests,
        )
    }

    @Test
    fun rendersPageWhenCachedDimensionsMatchDefaultZoomBeforeLayout() {
        // 1080x1620 fits whole inside 1080x2400 at zoom = 1.0 (equal to DEFAULT_INIT_ZOOM).
        // When dimensions are seeded before layout, onSizeChanged computes identical visible
        // bounds while pendingInitialViewport still blocks maybeUpdatePageVisibility().
        val document = FakeSinglePagePdfDocument(
            pageWidth = 1080,
            pageHeight = 1620,
            cachedInitially = true,
        )
        val initialViewport = PdfInitialViewport(
            pageIndex = 0,
            fitWholePage = true,
            fallbackPageWidth = 1080,
            fallbackPageHeight = 1620,
        )
        val controller = Robolectric.buildActivity(Activity::class.java).create().start().resume()
        val activity = controller.get()
        val hostContext = HostConfigContext(activity, initialViewport)
        val pdfView = PdfView(hostContext)
        pdfView.pdfDocument = document

        val container = FrameLayout(activity)
        activity.setContentView(container)
        container.addView(pdfView, FrameLayout.LayoutParams(1080, 2400))
        controller.visible()
        layoutView(pdfView, 1080, 2400)

        waitUntil(activity, timeoutMs = 5_000L) {
            document.bitmapRequests.get() > 0 && pdfView.hasVisiblePageContent()
        }
        assertTrue(
            "Seeded page whose fit zoom equals DEFAULT_INIT_ZOOM got stuck on loading placeholder",
            document.bitmapRequests.get() > 0 && pdfView.hasVisiblePageContent(),
        )
    }

    @Test
    fun rendersSeededPageWhenDocumentIsSetAfterLayout() {
        val document = FakeSinglePagePdfDocument(
            pageWidth = 400,
            pageHeight = 600,
            cachedInitially = true,
        )
        val initialViewport = PdfInitialViewport(
            pageIndex = 0,
            fitWholePage = true,
            fallbackPageWidth = 400,
            fallbackPageHeight = 600,
        )
        // PdfView is already attached and laid out before pdfDocument is attached (no subsequent layout pass).
        val (activity, pdfView) = createAttachedPdfView(initialViewport, width = 1080, height = 2400)
        pdfView.pdfDocument = document
        pdfView.dispatchWindowVisibilityChanged(View.VISIBLE)

        waitUntil(activity, timeoutMs = 5_000L) {
            !pdfView.hasPendingInitialViewport &&
                document.bitmapRequests.get() > 0 &&
                pdfView.hasVisiblePageContent()
        }
        assertFalse(
            "Expected tryApplyPendingInitialViewport() in onDocumentSet() to apply immediately",
            pdfView.hasPendingInitialViewport,
        )
        assertTrue(
            "Seeded page attached after layout got stuck on loading placeholder",
            document.bitmapRequests.get() > 0 && pdfView.hasVisiblePageContent(),
        )
    }

    private fun createAttachedPdfView(
        initialViewport: PdfInitialViewport,
        width: Int,
        height: Int,
    ): Pair<Activity, PdfView> {
        val controller = Robolectric.buildActivity(Activity::class.java).create().start().resume()
        val activity = controller.get()
        val container = FrameLayout(activity)
        activity.setContentView(container)
        val pdfView = PdfView(HostConfigContext(activity, initialViewport))
        container.addView(pdfView, FrameLayout.LayoutParams(width, height))
        controller.visible()
        pdfView.dispatchWindowVisibilityChanged(View.VISIBLE)
        layoutView(pdfView, width, height)
        return activity to pdfView
    }

    private fun layoutView(view: View, width: Int, height: Int) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
    }

    private fun drainMain(view: View) {
        shadowOf(view.context.mainLooper).idle()
    }

    private fun waitUntil(activity: Activity, timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(activity.mainLooper).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        shadowOf(activity.mainLooper).idle()
    }

    internal class HostConfigContext(
        base: Context,
        private val initial: PdfInitialViewport,
        private val sidewaysLock: Boolean = false,
    ) : ContextThemeWrapper(base, com.google.android.material.R.style.Theme_Material3_Light), PdfViewHostConfig {
        override fun initialViewport(): PdfInitialViewport = initial
        override fun isSidewaysPanLocked(): Boolean = sidewaysLock
        override fun getDisplay(): Display =
            (getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
    }

    internal class FakeSinglePagePdfDocument(
        private val pageWidth: Int,
        private val pageHeight: Int,
        private val cachedInitially: Boolean,
        private val infoGate: CompletableDeferred<Unit>? = null,
        override val pageCount: Int = 1,
    ) : PdfDocument, PdfSharedCacheDocument {
        override val uri: Uri = Uri.parse("content://example/test.pdf")
        override val linearizationStatus: Int = PdfDocument.LINEARIZATION_STATUS_NOT_LINEARIZED
        override val formType: Int = PdfDocument.PDF_FORM_TYPE_NONE
        override val renderParams: RenderParams = RenderParams(RenderParams.RENDER_MODE_FOR_DISPLAY)
        override val bitmapCache: PdfPageBitmapCache = PdfPageBitmapCache()
        val bitmapRequests = AtomicInteger(0)

        private fun info(page: Int) = PdfDocument.PageInfo(page, pageHeight, pageWidth)

        override fun cachedPageInfo(localPageNum: Int): PdfDocument.PageInfo? =
            if (cachedInitially && localPageNum == 0) info(0) else null

        override suspend fun getPageInfo(pageNumber: Int): PdfDocument.PageInfo {
            infoGate?.await()
            return info(pageNumber)
        }

        override suspend fun getPageInfo(pageNumber: Int, pageInfoFlags: Long): PdfDocument.PageInfo =
            getPageInfo(pageNumber)

        override suspend fun getPageInfos(pageRange: IntRange): List<PdfDocument.PageInfo> =
            pageRange.map { getPageInfo(it) }

        override suspend fun getPageInfos(
            pageRange: IntRange,
            pageInfoFlags: Long,
        ): List<PdfDocument.PageInfo> = pageRange.map { getPageInfo(it, pageInfoFlags) }

        override suspend fun searchDocument(
            query: String,
            pageRange: IntRange,
        ): SparseArray<List<PageMatchBounds>> = SparseArray()

        override suspend fun getSelectionBounds(
            pageNumber: Int,
            start: android.graphics.PointF,
            stop: android.graphics.PointF,
        ): PageSelection? = null

        override suspend fun getSelectionBounds(
            pageNumber: Int,
            start: SelectionBoundary,
            stop: SelectionBoundary,
        ): PageSelection? = null

        override suspend fun getSelectAllSelectionBounds(pageNumber: Int): PageSelection? = null

        override suspend fun getPageContent(pageNumber: Int): PdfDocument.PdfPageContent? = null

        override suspend fun getPageLinks(pageNumber: Int): PdfDocument.PdfPageLinks =
            PdfDocument.PdfPageLinks(emptyList(), emptyList())

        override fun getPageBitmapSource(pageNumber: Int): PdfDocument.BitmapSource =
            object : PdfDocument.BitmapSource {
                override val pageNumber: Int = pageNumber
                override suspend fun getBitmap(scaledPageSizePx: Size, tileRegion: Rect?): Bitmap {
                    bitmapRequests.incrementAndGet()
                    val w = (tileRegion?.width() ?: scaledPageSizePx.width).coerceAtLeast(1)
                    val h = (tileRegion?.height() ?: scaledPageSizePx.height).coerceAtLeast(1)
                    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                }

                override fun close() {}
            }

        override suspend fun getFormWidgetInfos(pageNum: Int, types: Long): List<FormWidgetInfo> = emptyList()

        override suspend fun getAnnotationsForPage(pageNum: Int): List<KeyedPdfAnnotation> = emptyList()

        override suspend fun getPageObjects(pageNum: Int, types: Long): List<KeyedPdfObject> = emptyList()

        override suspend fun getTopPageObjectAtPosition(pageNum: Int, point: android.graphics.PointF): PdfObject? = null

        override fun isFeatureSupported(feature: PdfFeature): Boolean = false

        override fun addOnPdfContentInvalidatedListener(
            executor: Executor,
            listener: PdfDocument.OnPdfContentInvalidatedListener,
        ) {}

        override fun removeOnPdfContentInvalidatedListener(
            listener: PdfDocument.OnPdfContentInvalidatedListener,
        ) {}

        override fun close() {}
    }
}
