@file:Suppress("RestrictedApi")
@file:OptIn(androidx.pdf.ExperimentalPdfApi::class)

package com.example.frogreader.screens

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.util.Size
import android.util.SparseArray
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.pdf.PdfDocument
import androidx.pdf.PdfFeature
import androidx.pdf.RenderParams
import androidx.pdf.annotation.content.KeyedPdfAnnotation
import androidx.pdf.annotation.content.KeyedPdfObject
import androidx.pdf.annotation.content.PdfObject
import androidx.pdf.content.PageMatchBounds
import androidx.pdf.content.PageSelection
import androidx.pdf.content.SelectionBoundary
import androidx.pdf.models.FormWidgetInfo
import androidx.pdf.view.PdfInitialViewport
import androidx.pdf.view.PdfPageBitmapCache
import androidx.pdf.view.PdfSharedCacheDocument
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.PdfToolbarAppearance
import com.example.frogreader.ui.reader.pdf.PdfBottomBar
import com.example.frogreader.ui.reader.pdf.PdfPageViewer
import com.example.frogreader.ui.reader.pdf.PdfPageViewport
import com.example.frogreader.ui.reader.pdf.pdfClosedBarHeight
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme
import java.util.concurrent.Executor
import org.robolectric.annotation.Config

/**
 * The real viewer with a book of 150 pages: its handle is taken with a finger, held, moved and let go. The reader
 * around it changes as soon as the handle is taken, and the handle must stay the same one through that.
 */
internal fun AppDriver.pdfViewer(theme: AppTheme) {
    val viewport = PdfPageViewport(PrintedPdf(150), PdfInitialViewport(pageIndex = 60, fallbackPageWidth = 400, fallbackPageHeight = 600))
    var redraws by mutableIntStateOf(0)
    show {
        FrogReaderTheme(theme) {
            val context = LocalContext.current
            CompositionLocalProvider(LocalContext provides remember { OnScreen(context) }) {
                PdfPageViewer(viewport, readerColors(theme, MaterialTheme.colorScheme), IntSize.Zero, Modifier.fillMaxSize().testTag("viewer $redraws")) { true }
            }
        }
    }
    repeat(20) { if (viewport.nativeView == null) { settle(200); Thread.sleep(20) } }
    val native = checkNotNull(viewport.nativeView) { "The viewer did not open" }
    native.fastScrollVisibility = androidx.pdf.view.PdfView.FastScrollVisibility.ALWAYS_SHOW
    settle(1_000)
    shot("62_viewer_a_rest")
    val handle = native.fastScrollVerticalThumbDrawable
    val bounds = handle.bounds
    val x = 1 - 40f / native.width
    val y = bounds.exactCenterY() / native.height
    drag(x, y, y, steps = 1, lift = false)
    redraws++
    film("62_viewer_b_open", frames = 12, stepMillis = 32)
    repeat(20) { redraws++; moveFinger(x, y + it * .004f) }
    check(native.fastScrollVerticalThumbDrawable === handle) { "The handle was replaced in the hand" }
    check(android.R.attr.state_pressed in handle.state) { "The handle does not know that it is held" }
    shot("62_viewer_c_moved", settleMillis = 16)
    lift(x, y + .08f, settleMillis = 0)
    film("62_viewer_d_back", frames = 12, stepMillis = 32)
    handleBesideOffer(theme)
    restart()
}

/** At the end of a book the handle stands beside the offer to finish it. A finger on it must not pull the panel out. */
private fun AppDriver.handleBesideOffer(theme: AppTheme) {
    val viewport = PdfPageViewport(PrintedPdf(150), PdfInitialViewport(pageIndex = 149, fallbackPageWidth = 400, fallbackPageHeight = 600))
    var panelOpen = false
    var clearance = 0
    show {
        FrogReaderTheme(theme) {
            val context = LocalContext.current
            val colors = readerColors(theme, MaterialTheme.colorScheme)
            clearance = with(LocalDensity.current) { (pdfClosedBarHeight(false) + 4.dp).roundToPx() }
            CompositionLocalProvider(LocalContext provides remember { OnScreen(context) }) {
                Box(Modifier.fillMaxSize()) {
                    PdfPageViewer(viewport, colors, IntSize.Zero, Modifier.fillMaxSize()) { true }
                    PdfBottomBar(
                        colors, PdfToolbarAppearance.SOLID, 149, 150, showCollapsedHandle = false, expandOnSwipe = true,
                        offer = "Finish reading", onOffer = {}, onPageIndicator = {}, onSearch = {}, onPanelOpenChange = { panelOpen = it },
                        panelFraction = remember { mutableFloatStateOf(0f) }, modifier = Modifier.align(Alignment.BottomCenter),
                    ) { _, _ -> }
                }
            }
        }
    }
    repeat(20) { if (viewport.nativeView == null) { settle(200); Thread.sleep(20) } }
    val native = checkNotNull(viewport.nativeView) { "The viewer did not open" }
    native.fastScrollVisibility = androidx.pdf.view.PdfView.FastScrollVisibility.ALWAYS_SHOW
    native.setFastScrollTrackInsets(0, clearance)
    native.scrollBy(0, 100_000)
    settle(1_000)
    shot("62_viewer_e_offer")
    val handle = native.fastScrollVerticalThumbDrawable
    val x = 1 - 40f / native.width
    val y = handle.bounds.exactCenterY() / native.height
    drag(x, y, y - .15f, lift = false)
    check(android.R.attr.state_pressed in handle.state) { "The handle beside the offer was not taken" }
    shot("62_viewer_f_offer_held", settleMillis = 16)
    lift(x, y - .15f)
    check(!panelOpen) { "The panel came out instead of the handle" }
}

/** The viewer asks for the display, which an activity here does not have. */
private class OnScreen(base: Context) : ContextWrapper(base) {
    override fun getDisplay(): Display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
}

/** A document of [pageCount] pages of print with their numbers, without a file or the system renderer. */
private class PrintedPdf(override val pageCount: Int) : PdfDocument, PdfSharedCacheDocument {
    private val pageWidth = 400
    private val pageHeight = 600
    override val uri: Uri = Uri.parse("content://example/test.pdf")
    override val linearizationStatus: Int = PdfDocument.LINEARIZATION_STATUS_NOT_LINEARIZED
    override val formType: Int = PdfDocument.PDF_FORM_TYPE_NONE
    override val renderParams: RenderParams = RenderParams(RenderParams.RENDER_MODE_FOR_DISPLAY)
    override val bitmapCache: PdfPageBitmapCache = PdfPageBitmapCache()

    private fun info(page: Int) = PdfDocument.PageInfo(page, pageHeight, pageWidth)

    override fun cachedPageInfo(localPageNum: Int): PdfDocument.PageInfo? =
        info(localPageNum)

    override suspend fun getPageInfo(pageNumber: Int): PdfDocument.PageInfo {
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
                val tile = tileRegion ?: Rect(0, 0, scaledPageSizePx.width, scaledPageSizePx.height)
                val bitmap = Bitmap.createBitmap(tile.width().coerceAtLeast(1), tile.height().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                val scale = scaledPageSizePx.width / pageWidth.toFloat()
                Canvas(bitmap).apply {
                    drawColor(android.graphics.Color.WHITE)
                    translate(-tile.left.toFloat(), -tile.top.toFloat())
                    scale(scale, scale)
                    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 60f }
                    drawText("${pageNumber + 1}", 40f, 90f, ink)
                    ink.textSize = 13f
                    repeat(24) { drawText("Phrasal verbs do not always have a single verb equivalent.", 40f, 130f + it * 19, ink) }
                }
                return bitmap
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
