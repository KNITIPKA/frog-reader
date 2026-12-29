/*
 * Copyright 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.pdf.view.layout

import android.graphics.Point
import android.graphics.PointF
import android.graphics.RectF
import android.os.RemoteException
import android.util.Range
import android.util.SparseArray
import androidx.pdf.PdfDocument
import androidx.pdf.PdfPoint
import androidx.pdf.PdfRect
import androidx.pdf.exceptions.RequestFailedException
import androidx.pdf.exceptions.RequestMetadata
import androidx.pdf.util.ExceptionUtils.isHandledRemoteException
import androidx.pdf.util.PAGE_INFO_REQUEST_NAME
import androidx.pdf.util.compatContentEquals
import androidx.pdf.view.PdfFormFillingState
import androidx.pdf.view.PdfSharedCacheDocument
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns and updates all pagination-related state, including the range of pages that are visible in
 * the viewport, the position of each page in the viewport, and the dimensions of each page in
 * content coordinates.
 *
 * Not thread safe
 */
internal class PageLayoutManager(
    private val pdfDocument: PdfDocument,
    private val backgroundScope: CoroutineScope,
    pagesPerRow: Int = SINGLE_PAGE,
    horizontalPageSpacingPx: Float = DEFAULT_PAGE_SPACING_PX,
    verticalPageSpacingPx: Float = DEFAULT_PAGE_SPACING_PX,
    internal val paginationModel: PaginationModel = PaginationModel(pdfDocument.pageCount),
    internal var layoutStrategy: LayoutStrategy =
        createLayoutStrategy(
            pdfDocument.pageCount,
            pagesPerRow,
            horizontalPageSpacingPx,
            verticalPageSpacingPx,
        ),
    internal val pdfFormFillingState: PdfFormFillingState =
        PdfFormFillingState(pdfDocument.pageCount),
    private val errorFlow: MutableSharedFlow<Throwable>,
    internal var isFormFillingEnabled: () -> Boolean = { false },
    initialPage: Int = 0,
    internal var onPageShiftedAboveViewport: ((Float) -> Unit)? = null,
) {
    /** The 0-indexed maximum page number whose dimensions are known to this model */
    val reach
        get() = paginationModel.reach

    private val _pageInfos = MutableSharedFlow<PdfDocument.PageInfo>(replay = pdfDocument.pageCount)

    /**
     * A [SharedFlow] of [PdfDocument.PageInfo], containing the page width, height and
     * formWidgetInfos.
     */
    val pageInfos: SharedFlow<PdfDocument.PageInfo>
        get() = _pageInfos

    /**
     * The [Range] of pages that are currently visible in the window.
     *
     * Values in the range are 0-indexed.
     */
    var visiblePages = Range<Int>(0, 0)
        private set

    /**
     * True if this manager is actively laying out pages to reach the current view position, and
     * [visiblePages] and other values represent best guesses while page dimensions are loading
     */
    var layingOutPages: Boolean = false
        private set

    /**
     * The range of pages that are current visible in the window
     *
     * Values in the range are 0-indexed.
     */
    var fullyVisiblePages = Range<Int>(0, 0)
        private set

    /** The portions of each visible page that are visible, in page coordinate space */
    var visiblePageAreas = SparseArray<RectF>(1)
        private set

    /** The locations of each visible page, in content coordinate space */
    var pageLocations = SparseArray<RectF>(1)
        private set

    /** The 0-indexed maximum page whose dimensions have been requested */
    private var requestedReach: Int = paginationModel.reach

    /** Tracks pages whose exact dimensions have been loaded (versus approximated gap pages). */
    private val exactLoaded = BooleanArray(pdfDocument.pageCount)

    /** Pages seeded synchronously from [PdfSharedCacheDocument] before collector startup. */
    private val seededPages = mutableListOf<PdfDocument.PageInfo>()

    private val loaderLock = Any()

    /** The page somebody asked to go to, with its neighbours. Loaded before everything else. */
    private var requestedPages = emptyList<Int>()

    /** Pages on the screen and next to it. A later viewport replaces them, so nothing waits for pages flown past. */
    private var pagesInView = emptyList<Int>()
    private var bgTargetReach: Int = paginationModel.reach
    private var bgCursor: Int = 0
    private var dimensionLoaderJob: Job? = null

    /** The maximum width of the PDF content. */
    val maxContentWidth: Float
        get() = layoutStrategy.maxWidth

    /** The total height of the PDF content. */
    val contentHeight: Float
        get() = layoutStrategy.totalHeight

    init {
        val safeInitial = initialPage.coerceIn(0, (pdfDocument.pageCount - 1).coerceAtLeast(0))
        // If we received a PaginationModel that already has some dimensions, emit those to the View
        // This is the restored instanceState case
        if (paginationModel.reach >= 0) {
            for (i in 0..paginationModel.reach) {
                exactLoaded[i] = true
                _pageInfos.tryEmit(
                    PdfDocument.PageInfo(
                        pageNum = i,
                        height = paginationModel.getPageSize(i).y,
                        width = paginationModel.getPageSize(i).x,
                        // TODO: b/410009335 Save and Restore formWidgetInfos across config changes
                        formWidgetInfos = pdfFormFillingState.getPageFormWidgetInfos(i),
                    )
                )
            }
            increaseReach(DEFAULT_PREFETCH_RADIUS)
        } else {
            val sharedCache = pdfDocument as? PdfSharedCacheDocument
            val canUseDimensionCache =
                sharedCache != null &&
                    !(isFormFillingEnabled() && pdfDocument.formType != PdfDocument.PDF_FORM_TYPE_NONE)
            if (canUseDimensionCache) {
                for (i in 0 until pdfDocument.pageCount) {
                    val cached = sharedCache.cachedPageInfo(i) ?: continue
                    val size = Point(cached.width, cached.height)
                    paginationModel.addPage(i, size)
                    layoutStrategy.setPagePositions(i, size)
                    pdfFormFillingState.addPageFormWidgetInfos(i, cached.formWidgetInfos)
                    exactLoaded[i] = true
                    seededPages += cached
                }
                requestedReach = paginationModel.reach
                bgTargetReach = paginationModel.reach
            }
            if (safeInitial > 0 && layoutStrategy is SinglePageLayoutStrategy) {
                requestPages(
                    listOf(
                        safeInitial,
                        safeInitial - 1,
                        safeInitial + 1,
                        safeInitial - 2,
                        safeInitial + 2,
                    )
                )
            } else {
                increaseReach(DEFAULT_PREFETCH_RADIUS)
            }
        }
    }

    internal fun consumeSeededPages(): List<PdfDocument.PageInfo> {
        if (seededPages.isEmpty()) return emptyList()
        val copy = seededPages.toList()
        seededPages.clear()
        return copy
    }

    internal fun isPageLoaded(pageNum: Int): Boolean = synchronized(loaderLock) {
        pageNum in exactLoaded.indices && exactLoaded[pageNum]
    }

    /** Updates the layout strategy with a new configuration. */
    fun updateLayoutStrategy(
        pagesPerRow: Int,
        horizontalPageSpacingPx: Float,
        verticalPageSpacingPx: Float,
    ) {
        layoutStrategy =
            createLayoutStrategy(
                pdfDocument.pageCount,
                pagesPerRow,
                horizontalPageSpacingPx,
                verticalPageSpacingPx,
            )

        for (pageNum in 0..paginationModel.reach) {
            layoutStrategy.setPagePositions(pageNum, paginationModel.getPageSize(pageNum))
        }
    }

    /** Calculates the content coordinate location for a 0-indexed [pageNum] */
    private fun calculatePageLocation(pageNum: Int, viewport: RectF): RectF {
        return layoutStrategy.getPageLocation(
            viewport,
            pageNum,
            paginationModel.getPageSize(pageNum),
        )
    }

    /** Returns the current content coordinate location of a 0-indexed [pageNum] */
    fun getPageLocation(pageNum: Int, viewport: RectF): RectF {
        return pageLocations.get(pageNum) ?: calculatePageLocation(pageNum, viewport)
    }

    /** Returns the pages currently visible within the given [viewport]. */
    fun getVisiblePages(viewport: RectF, includePartial: Boolean = true): PagesInViewport {
        return layoutStrategy.getVisiblePages(viewport, includePartial)
    }

    /** Returns the size of the page at [pageNum], or null if we don't know that page's size yet */
    fun getPageSize(pageNum: Int): Point? {
        val size = paginationModel.getPageSize(pageNum)
        if (size == PaginationModel.UNKNOWN_SIZE) return null
        return size
    }

    /**
     * Returns the [PdfPoint] that exists at ([contentX], [contentY]), or null if no page content is
     * laid out at that point.
     *
     * @param contentX the X content coordinate to check
     * @param contentY the Y content coordinate to check
     * @param viewport the current viewport in content coordinates
     * @param scanAllPages true to scan pages outside the viewport
     */
    fun getPdfPointAt(
        contentX: Float,
        contentY: Float,
        viewport: RectF,
        scanAllPages: Boolean = false,
    ): PdfPoint? {
        for (pageIndex in visiblePages.lower..visiblePages.upper) {
            findPointOnPage(pageIndex, viewport, contentX, contentY)?.let {
                return it
            }
        }
        if (!scanAllPages) return null
        for (pageIndex in 0..paginationModel.reach) {
            if (pageIndex in visiblePages.lower..visiblePages.upper) continue
            findPointOnPage(pageIndex, viewport, contentX, contentY)?.let {
                return it
            }
        }
        return null
    }

    /**
     * Returns the [PdfPoint] that exists at [contentCoordinates], or null if no page content is
     * laid out at [contentCoordinates].
     *
     * @param contentCoordinates the content coordinates to check (View coordinates that are scaled
     *   up or down by the current zoom level)
     * @param viewport the current viewport in content coordinates
     * @param scanAllPages true to scan pages outside the viewport for the [PdfPoint] at
     *   [contentCoordinates]
     */
    fun getPdfPointAt(
        contentCoordinates: PointF,
        viewport: RectF,
        scanAllPages: Boolean = false,
    ): PdfPoint? {
        for (pageIndex in visiblePages.lower..visiblePages.upper) {
            findPointOnPage(pageIndex, viewport, contentCoordinates.x, contentCoordinates.y)?.let {
                return it
            }
        }
        if (!scanAllPages) return null
        for (pageIndex in 0..paginationModel.reach) {
            if (pageIndex in visiblePages.lower..visiblePages.upper) continue
            findPointOnPage(pageIndex, viewport, contentCoordinates.x, contentCoordinates.y)?.let {
                return it
            }
        }
        return null
    }

    private fun findPointOnPage(
        pageNum: Int,
        viewport: RectF,
        contentX: Float,
        contentY: Float,
    ): PdfPoint? {
        if (pageNum > reach) return null
        val pageBounds = getPageLocation(pageNum, viewport)
        if (pageBounds.contains(contentX, contentY)) {
            return PdfPoint(pageNum, PointF(contentX - pageBounds.left, contentY - pageBounds.top))
        }
        return null
    }

    /**
     * Returns a View-relative [RectF] corresponding to a page-relative [PdfRect], or null if the
     * page hasn't been laid out
     */
    fun getContentViewRect(pdfRect: PdfRect, viewport: RectF): RectF? {
        if (pdfRect.pageNum > paginationModel.reach) return null
        val pageBounds = getPageLocation(pdfRect.pageNum, viewport)
        val out = RectF(pdfRect.left, pdfRect.top, pdfRect.right, pdfRect.bottom)
        out.offset(pageBounds.left, pageBounds.top)
        return out
    }

    /**
     * Updates properties on viewport changes, namely [visiblePages], [fullyVisiblePages],
     * [pageLocations], and [visiblePageAreas]
     *
     * @param viewport the visible region of [androidx.pdf.view.PdfView] in unscaled / content
     *   coordinates
     */
    fun onViewportChanged(viewport: RectF): Boolean {
        // Order of operations is important, each of these computations depends on the previous one
        val visiblePagesChanged = computeVisiblePages(viewport)
        val pageLocationsChanged = computePageLocationsInView(viewport)
        val pageAreasChanged = computeVisiblePageAreas(viewport)
        return visiblePagesChanged || pageLocationsChanged || pageAreasChanged
    }

    internal fun fetchAllPageDimensionsInBgGradually() {
        // TODO try to do this on a lower priority thread.
        // We try to fetch all page dimensions. We need not retry on failures because the
        // failed values are currently approximated by new known values.
        increaseReach(paginationModel.numPages - 1)
    }

    /**
     * Sequentially enqueues requests for any pages up to [untilPage] that we haven't requested
     * dimensions for
     */
    fun increaseReach(untilPage: Int) {
        val target = minOf(untilPage, paginationModel.numPages - 1)
        if (target < 0) return
        synchronized(loaderLock) {
            if (target > bgTargetReach) {
                bgTargetReach = target
                requestedReach = maxOf(requestedReach, target)
            }
        }
        ensureDimensionLoaderRunning()
    }

    /** Loads [pageNum] (and its immediate neighbours) ahead of sequential background layout. */
    fun requestPageUrgently(pageNum: Int) {
        if (layoutStrategy !is SinglePageLayoutStrategy) {
            increaseReach(pageNum)
            return
        }
        requestPages(listOf(pageNum, pageNum - 1, pageNum + 1))
    }

    private fun requestPages(pages: List<Int>) {
        synchronized(loaderLock) { requestedPages = pages.filter(::isUnknown) }
        ensureDimensionLoaderRunning()
    }

    /** Pages on the screen first, then the ones a finger is about to reach. */
    private fun requestPagesInView() {
        val visible = visiblePages.lower..visiblePages.upper
        val around = (1..2).flatMap { listOf(visible.last + it, visible.first - it) }
        synchronized(loaderLock) { pagesInView = (visible + around).filter(::isUnknown) }
        ensureDimensionLoaderRunning()
    }

    private fun isUnknown(page: Int) = page in exactLoaded.indices && !exactLoaded[page]

    /**
     * Updates [visiblePages] and [fullyVisiblePages] on viewport changes, and returns true if the
     * value of either one did change
     */
    private fun computeVisiblePages(viewport: RectF): Boolean {
        val prevVisible = visiblePages
        val prevFullyVisible = fullyVisiblePages
        val wasLayingOutPages = layingOutPages
        val newPagesInViewport = getVisiblePages(viewport)
        visiblePages = newPagesInViewport.pages
        layingOutPages = newPagesInViewport.layoutInProgress
        fullyVisiblePages = getVisiblePages(viewport, includePartial = false).pages
        if (prevVisible != visiblePages) {
            // Far ahead of the known pages, too: the gap is approximated and filled in later. Going
            // through it first would keep the reader waiting in front of an empty sheet.
            if (layoutStrategy is SinglePageLayoutStrategy) requestPagesInView()
            increaseReach(visiblePages.upper + DEFAULT_PREFETCH_RADIUS)
        }
        return prevVisible != visiblePages || prevFullyVisible != fullyVisiblePages ||
            wasLayingOutPages != layingOutPages
    }

    /**
     * Updates [pageLocations] on viewport changes, and returns true if the value did change
     *
     * [visiblePages] must be updated first
     */
    private fun computePageLocationsInView(viewport: RectF): Boolean {
        val prevLocations = pageLocations
        val pageLocations = SparseArray<RectF>(visiblePages.upper - visiblePages.lower + 1)
        for (i in visiblePages.lower..visiblePages.upper) {
            pageLocations.put(i, calculatePageLocation(i, viewport))
        }
        this.pageLocations = pageLocations
        return !prevLocations.compatContentEquals(this@PageLayoutManager.pageLocations)
    }

    /**
     * Updates [visiblePageAreas] on viewport changes, and returns true if the value did change
     *
     * [visiblePages] and [pageLocations] must be updated first
     */
    private fun computeVisiblePageAreas(viewport: RectF): Boolean {
        val prevAreas = visiblePageAreas
        val visibleAreas = SparseArray<RectF>(visiblePages.upper - visiblePages.lower + 1)
        for (i in visiblePages.lower..visiblePages.upper) {
            val pageLocation = pageLocations.get(i)
            val pageWidth = pageLocation.right - pageLocation.left
            val pageHeight = pageLocation.bottom - pageLocation.top
            val area =
                RectF(
                    maxOf(viewport.left - pageLocation.left, 0f),
                    maxOf(viewport.top - pageLocation.top, 0f),
                    minOf(viewport.right - pageLocation.left, pageWidth),
                    minOf(viewport.bottom - pageLocation.top, pageHeight),
                )
            visibleAreas.put(i, area)
        }
        visiblePageAreas = visibleAreas
        return !prevAreas.compatContentEquals(visiblePageAreas)
    }

    private fun nextPageToLoad(): Int? = synchronized(loaderLock) {
        requestedPages = requestedPages.filter(::isUnknown)
        requestedPages.firstOrNull()?.let { next -> requestedPages = requestedPages.drop(1); return next }
        pagesInView = pagesInView.filter(::isUnknown)
        pagesInView.firstOrNull()?.let { next -> pagesInView = pagesInView.drop(1); return next }
        while (bgCursor <= bgTargetReach && bgCursor < paginationModel.numPages) {
            val next = bgCursor++
            if (!exactLoaded[next]) return next
        }
        null
    }

    /**
     * Every page not laid out yet whose size the document can tell without opening it, nearest to
     * [wanted] and to the screen first; empty when [wanted] itself has to be opened.
     */
    private fun pagesOfKnownSize(wanted: Int): List<PdfDocument.PageInfo> {
        val document = pdfDocument as? PdfSharedCacheDocument ?: return emptyList()
        if (isFormFillingEnabled() && pdfDocument.formType != PdfDocument.PDF_FORM_TYPE_NONE) return emptyList()
        if (document.cachedPageInfo(wanted) == null) return emptyList()
        val shown = visiblePages.lower
        return synchronized(loaderLock) { exactLoaded.indices.filter(::isUnknown) }
            .mapNotNull(document::cachedPageInfo)
            .sortedBy { minOf(abs(it.pageNum - wanted), abs(it.pageNum - shown)) }
    }

    /** Gives [pages] their places, all in one step, and keeps the page on the screen where it is. */
    private suspend fun layOut(pages: List<PdfDocument.PageInfo>) = withContext(Dispatchers.Main) {
        val anchorPage = visiblePages.lower
        val anchored = (layoutStrategy as? SinglePageLayoutStrategy)?.takeIf {
            paginationModel.reach >= anchorPage && pages.any { page -> page.pageNum < anchorPage }
        }
        val oldAnchorTop = anchored?.pageTopY(anchorPage) ?: 0f
        for (page in pages.sortedBy { it.pageNum }) {
            val size = Point(page.width, page.height)
            paginationModel.addPage(page.pageNum, size)
            layoutStrategy.setPagePositions(page.pageNum, size)
            pdfFormFillingState.addPageFormWidgetInfos(page.pageNum, page.formWidgetInfos)
        }
        synchronized(loaderLock) { for (page in pages) exactLoaded[page.pageNum] = true }
        if (anchored != null) {
            val deltaY = anchored.pageTopY(anchorPage) - oldAnchorTop
            if (deltaY != 0f) onPageShiftedAboveViewport?.invoke(deltaY)
        }
    }

    private fun ensureDimensionLoaderRunning() {
        synchronized(loaderLock) {
            if (dimensionLoaderJob?.isActive == true) return
            dimensionLoaderJob = backgroundScope.launch {
                try {
                    while (true) {
                        val pageNum = nextPageToLoad() ?: break
                        try {
                            val known = pagesOfKnownSize(pageNum)
                            if (known.isNotEmpty()) {
                                layOut(known)
                                known.forEachIndexed { index, page ->
                                    _pageInfos.emit(page)
                                    // The viewer takes them on the main thread; let it draw in between.
                                    if (index % PAGES_PER_FRAME == PAGES_PER_FRAME - 1) delay(FRAME_MILLIS)
                                }
                                continue
                            }
                            val pageInfoFlags =
                                if (
                                    isFormFillingEnabled() and
                                        (pdfDocument.formType != PdfDocument.PDF_FORM_TYPE_NONE)
                                )
                                    PdfDocument.PAGE_INFO_INCLUDE_FORM_WIDGET
                                else PdfDocument.PAGE_INFO_EXCLUDE_FORM_WIDGETS
                            val pageMetadata = pdfDocument.getPageInfo(pageNum, pageInfoFlags)

                            layOut(listOf(pageMetadata))
                            _pageInfos.emit(pageMetadata)
                        } catch (e: RemoteException) {
                            if (!e.isHandledRemoteException) throw e
                            val exception =
                                RequestFailedException(
                                    requestMetadata =
                                        RequestMetadata(
                                            requestName = PAGE_INFO_REQUEST_NAME,
                                            pageRange = pageNum..pageNum,
                                        ),
                                    throwable = e,
                                )
                            errorFlow.emit(exception)
                        }
                    }
                } finally {
                    val hasMore = synchronized(loaderLock) {
                        dimensionLoaderJob = null
                        isActive &&
                            (requestedPages.isNotEmpty() || pagesInView.isNotEmpty() || (bgCursor <= bgTargetReach && bgCursor < paginationModel.numPages))
                    }
                    if (hasMore) ensureDimensionLoaderRunning()
                }
            }
        }
    }

    companion object {
        internal const val DEFAULT_PREFETCH_RADIUS = 4
        private const val DEFAULT_PAGE_SPACING_PX = 20f
        private const val SINGLE_PAGE = 1
        private const val PAGES_PER_FRAME = 64
        private const val FRAME_MILLIS = 8L
        private const val TWO_PAGE = 2

        private fun createLayoutStrategy(
            pageCount: Int,
            pagesPerRow: Int,
            horizontalPageSpacingPx: Float,
            verticalPageSpacingPx: Float,
        ): LayoutStrategy {
            return if (pagesPerRow == TWO_PAGE) {
                TwoPageLayoutStrategy(pageCount, verticalPageSpacingPx, horizontalPageSpacingPx)
            } else {
                SinglePageLayoutStrategy(pageCount, verticalPageSpacingPx)
            }
        }
    }
}
