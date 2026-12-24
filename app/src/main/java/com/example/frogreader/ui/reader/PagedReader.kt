package com.example.frogreader.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.PageTurnAnimation
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.PageProgression
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.reader.selection.QuoteHighlight
import com.example.frogreader.ui.reader.selection.ReaderHighlights
import com.example.frogreader.ui.reader.selection.SelectionAutoAdvance
import com.example.frogreader.ui.reader.selection.SelectionController
import com.example.frogreader.ui.reader.selection.SelectionHandles
import com.example.frogreader.ui.reader.selection.range
import com.example.frogreader.ui.reader.selection.rememberReaderHighlights
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal fun sourcePaginationSuffix(generation: Int): String =
    if (generation == 0) "" else "|source=$generation"

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PagedReader(
    ready: ReaderState.Ready,
    settings: ReaderSettings,
    appSettings: AppSettings,
    colors: ReaderColors,
    viewModel: ReaderViewModel,
    displayedIndex: MutableIntState,
    pagePosition: androidx.compose.runtime.MutableState<Pair<Int, Int>?>,
    renderedPageIndex: androidx.compose.runtime.MutableState<ReaderPageIndex?>,
    livePagedProgress: androidx.compose.runtime.MutableState<ReaderPagedProgress?>,
    seekTarget: Int?,
    onSeekConsumed: () -> Unit,
    seekFraction: Float?,
    onSeekFractionConsumed: () -> Unit,
    seekPosition: ReaderReturnLocation.Main?,
    animateSeekPosition: Boolean,
    onSeekPositionConsumed: (ReaderReturnLocation.Main) -> Unit,
    onChapterSeekInterrupted: (ReaderReturnLocation.Main, Boolean) -> Unit,
    onToggleChrome: () -> Unit,
    pinchHandlers: PinchHandlers,
    brightnessHandlers: BrightnessHandlers?,
    turnEvents: SharedFlow<Boolean>,
    footnotes: FootnoteHandler?,
    quoteRanges: List<QuoteHighlight>,
    searchHighlight: String?,
    selection: SelectionController,
    seekCompletion: Boolean,
    onSeekCompletionConsumed: () -> Unit,
    completionPadding: PaddingValues,
    onSaveReview: () -> Unit,
    onExitReview: () -> Unit,
    onContentReady: () -> Unit,
    toggledCollapsibleIds: Set<String> = emptySet(),
    onToggleCollapsible: (boxId: String, anchorItemIndex: Int) -> Unit = { _, _ -> },
) {
    val appContext = LocalContext.current.applicationContext
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val measurer = remember(appContext, density, layoutDirection) {
        createReaderTextMeasurer(createFontFamilyResolver(appContext), density, layoutDirection, cacheSize = 0)
    }
    val liveBook by viewModel.book.collectAsStateWithLifecycle()
    val completionVisible by viewModel.completionVisible.collectAsStateWithLifecycle()
    val reviewState by viewModel.completionReview.collectAsStateWithLifecycle()
    var pageFooterText by remember { mutableStateOf("") }
    var pageFooterVisible by remember { mutableStateOf(false) }
    // One turn is enough to express the intent to continue. It lives above
    // pager generations so an expanded preview or full layout can fulfil it.
    var pendingForwardTurn by remember(ready.book.id, settings, ready.sourceGeneration) {
        mutableStateOf<ReaderReturnLocation.Main?>(null)
    }
    var pendingBackwardTurn by remember(ready.book.id, settings, ready.sourceGeneration) {
        mutableStateOf<ReaderReturnLocation.Main?>(null)
    }
    var pendingExactTurn by remember(ready.book.id, settings, ready.sourceGeneration) {
        mutableStateOf<Pair<ReaderPageIndex, Int>?>(null)
    }
    val epubOpening = ready.epubOpening
    val sourceOrdinal = ready.epubDestination?.spineOrdinal
    val canTurnToPreviousSource = epubOpening?.documents?.firstOrNull()?.spineOrdinal?.let { sourceOrdinal != it } == true
    val canTurnToNextSource = epubOpening?.documents?.lastOrNull()?.spineOrdinal?.let { sourceOrdinal != it } == true
    val explicitSeek = seekTarget != null || seekFraction != null || seekPosition != null || seekCompletion
    val latestExplicitSeek by rememberUpdatedState(explicitSeek)
    LaunchedEffect(explicitSeek) {
        if (explicitSeek) {
            pendingForwardTurn = null
            pendingBackwardTurn = null
            pendingExactTurn = null
        }
    }
    val paperCurl = settings.pageTurnAnimation == PageTurnAnimation.PAGE_CURL
    val cascade = settings.pageTurnAnimation == PageTurnAnimation.CASCADE
    val noAnimation = settings.pageTurnAnimation == PageTurnAnimation.NONE
    val sheetPages = paperCurl || cascade

    // Element-based progress takes over again when paged mode leaves.
    DisposableEffect(viewModel) {
        onDispose {
            viewModel.cancelPageIndex()
            pagePosition.value = null
            renderedPageIndex.value = null
            livePagedProgress.value = null
        }
    }
    val uiLayoutIsRtl = layoutDirection == LayoutDirection.Rtl
    val workerCount = if (settings.startChaptersOnNewPage) {
        LocalReaderPageWorkerCount.current.coerceIn(1, MAX_CHAPTER_LAYOUT_WORKERS)
    } else 1
    val indexMeasurers = remember(appContext, density, layoutDirection, workerCount) {
        List(workerCount) {
            createReaderTextMeasurer(
                fontFamilyResolver = createFontFamilyResolver(appContext),
                density = density,
                layoutDirection = layoutDirection,
                cacheSize = 0,
            )
        }
    }
    val localeTags = androidx.compose.ui.platform.LocalConfiguration.current.locales.toLanguageTags()
    val layoutEnvironment = "rtl=$uiLayoutIsRtl|locale=$localeTags|${android.os.Build.FINGERPRINT}"
    val exactPageIndex by viewModel.exactPageIndex.collectAsStateWithLifecycle()
    val pageIndexCalculation by viewModel.pageIndexCalculation.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val stableInsets = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues()
        val topPadding = stableInsets.calculateTopPadding() + 16.dp
        val bottomPadding = stableInsets.calculateBottomPadding() + 40.dp

        val contentWidthPx = with(density) {
            (maxWidth - ReaderMetrics.horizontalPadding(settings) * 2).roundToPx()
        }
        val contentHeightPx = with(density) {
            (maxHeight - topPadding - bottomPadding).roundToPx()
        }

        val spec = remember(
            contentWidthPx,
            contentHeightPx,
            density.density,
            density.fontScale,
            settings,
            ready,
            toggledCollapsibleIds,
        ) {
            PaginationSpec(
                contentWidthPx, contentHeightPx, density, settings, settings.fontSizeSp,
                bookFonts = ready.bookFonts,
                embeddedFontSignature = ready.embeddedFontSignature,
                language = ready.language,
                toggledCollapsibleIds = toggledCollapsibleIds,
                showMarkdownProperties = settings.showMarkdownProperties,
            )
        }
        val indexedRange = ready.windowRange
        var activePagedNoteChapter by remember(ready.book.id) {
            mutableIntStateOf(
                if (ready.book.isMarkdownBundle && ready.chapterStarts.isNotEmpty()) {
                    ReaderNavigationPolicy.chapterIndexAt(
                        ready.chapterStarts,
                        viewModel.currentFlatIndex.coerceIn(0, ready.items.lastIndex.coerceAtLeast(0)),
                    )
                } else {
                    -1
                },
            )
        }
        val requestedPagedNoteChapter = (seekPosition?.flatItemIndex ?: seekTarget)
            ?.takeIf { ready.book.isMarkdownBundle && ready.chapterStarts.isNotEmpty() }
            ?.let { ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, it.coerceIn(0, ready.items.lastIndex)) }
        LaunchedEffect(requestedPagedNoteChapter) {
            if (requestedPagedNoteChapter != null && activePagedNoteChapter != requestedPagedNoteChapter) {
                activePagedNoteChapter = requestedPagedNoteChapter
            }
        }
        val effectivePagedNoteChapter = requestedPagedNoteChapter ?: activePagedNoteChapter
        val pagedNoteSlice = if (ready.book.isMarkdownBundle && ready.chapterStarts.isNotEmpty()) {
            val anchor = ready.chapterStarts.getOrElse(effectivePagedNoteChapter) {
                viewModel.currentFlatIndex.coerceIn(0, ready.items.lastIndex.coerceAtLeast(0))
            }
            resolveMarkdownNoteSlice(true, ready.chapterStarts, ready.items.size, anchor)
        } else {
            null
        }
        val provisionalRange = ready.items.indices.takeIf { epubOpening != null }
        val sourceSuffix = sourcePaginationSuffix(ready.sourceGeneration)
        val paginationKey = when {
            pagedNoteSlice != null -> "${spec.key}|note=${pagedNoteSlice.startIndex}:${pagedNoteSlice.lastIndex}"
            indexedRange != null -> "${spec.key}|window=${indexedRange.first}:${indexedRange.last}"
            ready.contentComplete -> spec.key
            else -> "${spec.key}|prefix=${ready.items.size}"
        } + "|environment=$layoutEnvironment" + sourceSuffix
        val needsGlobalIndex = pagedNoteSlice == null && indexedRange != null && !ready.contentComplete && epubOpening == null
        val layout = exactPageIndex?.takeIf {
            needsGlobalIndex && it.specKey == spec.key && it.environment == layoutEnvironment
        }
        val continuousLayout = layout?.takeIf { it.geometryKey != null }
        val exactWindowKey = "${spec.key}|continuous|environment=$layoutEnvironment$sourceSuffix"
        val requestedExactPage = continuousLayout?.index?.seekPage(
            ready.items.lastIndex, seekTarget, seekFraction, seekPosition, seekCompletion,
        )
        val holder by viewModel.pagination.collectAsStateWithLifecycle()
        LaunchedEffect(spec.key, needsGlobalIndex, layoutEnvironment, ready.book.id) {
            if (needsGlobalIndex) {
                val cover = ready.items.firstOrNull().takeIf { ready.chapterStarts.firstOrNull() == 1 }
                viewModel.ensureExactPageIndex(spec, layoutEnvironment, cover, indexMeasurers)
            } else viewModel.cancelPageIndex()
        }
        LaunchedEffect(continuousLayout, requestedExactPage, paginationKey) {
            val exact = continuousLayout ?: return@LaunchedEffect
            val visible = viewModel.pagination.value
            if (requestedExactPage == null && (visible?.key == paginationKey || visible?.exactIndex === exact.index)) {
                // A background layout can update the counter without replacing a visible local page.
                return@LaunchedEffect
            }
            val anchor = pendingBackwardTurn ?: pendingForwardTurn ?: ReaderReturnLocation.Main(
                viewModel.currentFlatIndex, viewModel.currentCharOffset,
            )
            val page = requestedExactPage ?: exact.index.pageAt(anchor.flatItemIndex, anchor.charOffset ?: 0)
            viewModel.requestExactPageWindow(exact, exactWindowKey, settings, page)
        }
        LaunchedEffect(paginationKey, ready, continuousLayout, pagedNoteSlice) {
            if (continuousLayout != null) return@LaunchedEffect
            if (pagedNoteSlice != null) {
                if (indexedRange != null && ready.items.isNotEmpty() &&
                    (pagedNoteSlice.startIndex !in indexedRange || pagedNoteSlice.lastIndex !in indexedRange)
                ) {
                    viewModel.requestWindow(pagedNoteSlice.startIndex)
                    return@LaunchedEffect
                }
                val from = pagedNoteSlice.startIndex
                val to = pagedNoteSlice.endIndexExclusive
                viewModel.ensurePagination(
                    key = paginationKey,
                    settings = settings,
                    items = ready.items,
                    quick = null,
                    quickRange = from until to,
                    awaitPreviewPresentation = false,
                    contentComplete = true,
                    preparedRange = pagedNoteSlice.range,
                ) {
                    paginateBook(ready.items, measurer, spec, from, to)
                }
                return@LaunchedEffect
            }
            if (needsGlobalIndex && !settings.startChaptersOnNewPage &&
                viewModel.hasCachedPageLayout(spec.key, layoutEnvironment)
            ) return@LaunchedEffect
            val previewAnchor = resolvePreviewAnchorForSeek(
                itemCount = ready.items.size,
                globalCoordinatesReady = ready.globalCoordinatesReady,
                seekPosition = seekPosition,
                seekTarget = seekTarget,
                seekFraction = seekFraction,
                seekCompletion = seekCompletion,
                pendingBackwardTurn = pendingBackwardTurn,
                pendingForwardTurn = pendingForwardTurn,
                currentFlatIndex = viewModel.currentFlatIndex,
                currentCharOffset = viewModel.currentCharOffset,
            )
            if (indexedRange != null && ready.items.isNotEmpty() &&
                previewAnchor.flatItemIndex.coerceIn(ready.items.indices) !in indexedRange
            ) {
                viewModel.requestWindow(previewAnchor.flatItemIndex)
                return@LaunchedEffect
            }
            // A chapter start is an exact restart boundary. Continuous and
            // single-chapter books instead start at zero; the preview stops
            // after a few closed pages past the actual saved text.
            val nearby = openingPaginationRange(
                ready.chapterStarts, ready.items.size, previewAnchor.flatItemIndex,
                settings.startChaptersOnNewPage,
            )
            val quickRange = indexedRange?.let { range ->
                if (previewAnchor.flatItemIndex in range && nearby != null) {
                    ReaderPaginationRange(maxOf(range.first, nearby.fromIndex), minOf(range.last + 1, nearby.toIndex))
                } else ReaderPaginationRange(range.first, range.last + 1)
            } ?: nearby ?: ReaderPaginationRange(0, ready.items.size)
            val effectiveQuickRange = if (settings.startChaptersOnNewPage && indexedRange != null) {
                val quickStart = resolveExactQuickPaginationStart(
                    exactIndex = layout?.index,
                    items = ready.items,
                    quickRange = quickRange,
                    target = previewAnchor,
                )
                ReaderPaginationRange(quickStart, quickRange.toIndex)
            } else {
                quickRange
            }
            val quick: (suspend () -> List<BookPage>)? =
                effectiveQuickRange.let { range ->
                    { paginateBook(ready.items, measurer, spec, range.fromIndex, range.toIndex,
                        stopAfterLocation = previewAnchor) }
                }
            viewModel.ensurePagination(
                paginationKey, settings, ready.items, quick,
                quickRange = effectiveQuickRange.fromIndex until effectiveQuickRange.toIndex,
                awaitPreviewPresentation = true,
                contentComplete = ready.contentComplete,
                preparedRange = indexedRange ?: provisionalRange,
                onWholeBookLayout = { viewModel.cacheExactPageIndex(ready, spec, layoutEnvironment, it) },
            ) {
                if (indexedRange == null) paginateBook(ready.items, measurer, spec)
                else paginateBook(ready.items, measurer, spec, indexedRange.first, indexedRange.last + 1)
            }
        }

        val current = holder
        if (current == null || current.pages.isEmpty()) {
            SideEffect {
                pagePosition.value = null
                renderedPageIndex.value = null
                livePagedProgress.value = null
                pageFooterVisible = false
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
            return@BoxWithConstraints
        }
        // Stale pages stay on screen while the new layout computes in the
        // background. They render with the settings they were MEASURED with,
        // so nothing shifts twice: the text changes exactly once, when the
        // new page layout lands (the corner spinner shows the wait).
        val matchesLocalWindow = current.key == paginationKey
        val activeContinuousLayout = continuousLayout?.takeIf {
            current.key == exactWindowKey && current.exactIndex === it.index
        }
        val matchesLayout = matchesLocalWindow || activeContinuousLayout != null
        val sameSpecLocalWindow = indexedRange != null && isSameSpecWindowKey(
            holderKey = current.key,
            specKey = spec.key,
            layoutEnvironment = layoutEnvironment,
            sourceSuffix = sourceSuffix,
        )
        val sourceCoordinatesMatch = current.key.endsWith(sourceSuffix)
        val recomputing = !matchesLayout || current.partial
        val exactStartPage = current.exactStartPage
        val candidate = layout?.index.takeIf { matchesLayout || sameSpecLocalWindow }
        val globalPageOffset = remember(candidate, current, activeContinuousLayout) {
            if (activeContinuousLayout != null) exactStartPage
            else if (candidate != null && continuousLayout == null) {
                current.itemRange?.first?.let { candidate.offsetOf(current.pages, it) }
            } else null
        }
        val visiblePageIndex = candidate.takeIf {
            globalPageOffset != null || continuousLayout != null && (matchesLocalWindow || sameSpecLocalWindow)
        }
        val pageNumbersReady = !recomputing || visiblePageIndex != null
        val renderSettings = if (matchesLayout) settings else current.settings
        val renderContentWidth = maxWidth - ReaderMetrics.horizontalPadding(renderSettings) * 2

        key(current) {
            // A fresh layout generation per pager rebuild: a settings change
            // disposes this whole subtree and composes a new one, and for a
            // frame both are registered.
            val pages = current.pages
            val realPageCount = pages.size
            // Land on the page holding the exact CHARACTER the reader was at:
            // element granularity alone jumps back to the paragraph start
            // when a page began mid-paragraph and the book is re-paginated.
            val restoredPage = ReaderNavigationPolicy.pageIndexForLocation(
                pages,
                ReaderReturnLocation.Main(viewModel.currentFlatIndex, viewModel.currentCharOffset),
            ) ?: 0
            val preparedRange = current.itemRange ?: indexedRange
            val indexedWindow = if (pagedNoteSlice != null) false else indexedRange != null
            val completeAtBookEnd = if (pagedNoteSlice != null || !ready.globalCoordinatesReady) false
            else if (exactStartPage != null && current.exactIndex != null) {
                exactStartPage + realPageCount == current.exactIndex.size
            } else !current.partial || indexedWindow && current.rangeComplete && preparedRange?.last == ready.items.lastIndex
            val pageWindow = ReaderPagerWindow(
                realPageCount = realPageCount,
                loadingBefore = if (pagedNoteSlice != null) false else {
                    canTurnToPreviousSource ||
                        (exactStartPage ?: if (indexedWindow) preparedRange?.first ?: 0 else 0) > 0
                },
                completionAfter = completeAtBookEnd,
                hasAfterPage = pagedNoteSlice == null,
            )
            val pendingTurn = pendingForwardTurn.takeUnless { explicitSeek || exactStartPage != null }
            val pendingBack = pendingBackwardTurn.takeUnless { explicitSeek || exactStartPage != null }
            val continuedPage = pendingTurn?.let { anchor ->
                if (preparedPagesContainLocation(pages, anchor, preparedRange, current.rangeComplete)) {
                    ReaderNavigationPolicy.pageIndexForLocation(pages, anchor)
                } else ReaderNavigationPolicy.pageForPreparedContinuation(
                    pages, anchor, partialPagination = !completeAtBookEnd,
                )
            }
            val backwardPage = pendingBack?.takeIf {
                preparedPagesContainLocation(pages, it, preparedRange, current.rangeComplete)
            }?.let { ReaderNavigationPolicy.pageIndexForLocation(pages, it) }
            val pendingOrdinal = pendingExactTurn?.takeIf { !explicitSeek && it.first === current.exactIndex }?.second
            val pendingSourceTurn = (pendingBackwardTurn ?: pendingForwardTurn).takeUnless { explicitSeek }
            val exactInitialPage = (requestedExactPage ?: pendingOrdinal ?: pendingSourceTurn?.let {
                activeContinuousLayout?.index?.pageAt(it.flatItemIndex, it.charOffset ?: 0)
            })?.let(current::exactPageOffset)
            val seekInitialPage = resolveSeekInitialPagerPage(
                matchesLayout = matchesLayout,
                usesContinuousLayout = continuousLayout != null,
                pages = pages,
                pageWindow = pageWindow,
                preparedRange = preparedRange,
                partial = current.partial,
                rangeComplete = current.rangeComplete,
                indexedWindow = indexedWindow,
                globalCoordinatesReady = ready.globalCoordinatesReady,
                completeAtBookEnd = completeAtBookEnd,
                itemCount = ready.items.size,
                seekPosition = seekPosition,
                seekTarget = seekTarget,
                seekFraction = seekFraction,
                seekCompletion = seekCompletion,
            )
            val initialPage = pageWindow.clampPagerPage(
                when {
                    exactInitialPage != null -> pageWindow.pagerPage(exactInitialPage)
                    seekInitialPage != null -> seekInitialPage
                    backwardPage != null -> pageWindow.pagerPage(backwardPage)
                    pendingBack != null && pageWindow.loadingBefore -> 0
                    continuedPage == realPageCount -> pageWindow.afterPage
                    continuedPage != null -> pageWindow.pagerPage(continuedPage)
                    pendingTurn != null && current.partial -> pageWindow.afterPage
                    else -> pageWindow.pagerPage(restoredPage)
                },
            )
            // Virtual loading destinations at both boundaries let swipes,
            // curl, accessibility and hardware keys request adjacent windows.
            val pagerState = rememberPagerState(initialPage = initialPage) { pageWindow.pageCount }
            var reportedPage by remember(pagerState) { mutableIntStateOf(-1) }
            val prefetchPages = remember(pages, pageWindow.firstContentPage) {
                if (!pageWindow.loadingBefore) pages
                else listOf(BookPage(emptyList(), preparedRange?.first ?: 0)) + pages
            }
            ReaderPagedImagePrefetchEffect(
                pages = prefetchPages,
                pagerState = pagerState,
                settings = renderSettings,
                contentWidth = renderContentWidth,
                viewportHeightPx = contentHeightPx,
            )
            val curlTouch = remember(pagerState) { PageCurlTouch() }
            val instantPagePosition = remember(pagerState) { mutableStateOf<Float?>(null) }
            LaunchedEffect(pagerState, curlTouch) {
                snapshotFlow {
                    Triple(
                        pagerState.currentPage,
                        pagerState.currentPageOffsetFraction,
                        pagerState.isScrollInProgress || curlTouch.pressed,
                    )
                }.collect { (page, offset, moving) ->
                    curlTouch.onPagerState(page, offset, moving)
                }
            }
            val pageTurnSpec = remember(paperCurl, cascade, noAnimation) {
                when {
                    paperCurl -> paperPageTurnSpec()
                    cascade -> cascadePageTurnSpec()
                    noAnimation -> snap<Float>()
                    else -> spring<Float>()
                }
            }
            val cascadeSnapSpec = remember(pagerState) {
                CascadePageSnapSpec { pagerState.layoutInfo.pageSize }
            }
            val selectionTurnSpec = remember { selectionPageTurnSpec() }
            LaunchedEffect(pagerState, noAnimation) {
                if (noAnimation) {
                    curlTouch.reset(pagerState.currentPage)
                    pagerState.scrollToPage(pagerState.currentPage)
                }
            }
            LaunchedEffect(pagerState, matchesLayout) {
                if (!matchesLayout) return@LaunchedEffect
                snapshotFlow {
                    pagerState.layoutInfo.visiblePagesInfo.any { it.index == pagerState.currentPage }
                }.first { it }
                withFrameNanos { }
                viewModel.onPaginationPresented(current)
                onContentReady()
            }

            // Last page of the chapter each page belongs to (for the footer).
            val chapterLastPage = remember(current, ready.chapterStarts) {
                val chapterOf = IntArray(realPageCount) { ready.chapterAt(pages[it].firstItemIndex) }
                val last = IntArray(realPageCount)
                for (i in realPageCount - 1 downTo 0) {
                    last[i] = if (i == realPageCount - 1 || chapterOf[i + 1] != chapterOf[i]) {
                        i
                    } else {
                        last[i + 1]
                    }
                }
                last
            }

            fun ordinalAt(contentPage: Int, anchor: ReaderReturnLocation.Main? = null): Int = when {
                globalPageOffset != null -> globalPageOffset + contentPage
                visiblePageIndex != null -> {
                    val page = pages[contentPage]
                    val location = anchor ?: if (reportedPage == contentPage) {
                        ReaderReturnLocation.Main(viewModel.currentFlatIndex, viewModel.currentCharOffset).takeIf {
                            paginationContainsLocation(pages.subList(contentPage, contentPage + 1), it)
                        }
                    } else null
                    visiblePageIndex.pageAt(
                        location?.flatItemIndex ?: page.firstItemIndex,
                        location?.charOffset ?: page.firstCharOffset,
                    )
                }
                else -> contentPage
            }

            fun counterAt(contentPage: Int, anchor: ReaderReturnLocation.Main? = null): PageCounterInfo? {
                if (visiblePageIndex != null) return visiblePageIndex.counter(ordinalAt(contentPage, anchor), ready.chapterStarts)
                if (recomputing) return null
                return PageCounterInfo(contentPage + 1, realPageCount, chapterLastPage[contentPage] - contentPage)
            }

            val preparedThrough = (preparedRange?.last ?: ready.items.lastIndex)
                .takeIf { current.rangeComplete }
            val previousOrdinal = globalPageOffset?.minus(1)?.takeIf { it >= 0 }
            val nextOrdinal = globalPageOffset?.plus(realPageCount)?.takeIf {
                visiblePageIndex != null && it < visiblePageIndex.size
            }
            val previousItem = previousOrdinal?.let { visiblePageIndex?.itemAt(it)?.toFloat() }
                ?: (preparedRange?.first?.minus(1)?.takeIf { it >= 0 })?.toFloat()
            val nextItem = (nextOrdinal?.let { visiblePageIndex?.itemAt(it)?.toFloat() }
                ?: preparedThrough?.plus(1)?.takeIf { it < ready.items.size || canTurnToNextSource }?.toFloat())
                ?.coerceAtLeast(pages.last().progressItemPosition())

            fun progressAt(position: Float): ReaderPagedProgress {
                val contentPage = position.roundToInt().coerceIn(pages.indices)
                val itemIndex = pages[contentPage].firstItemIndex
                val chapter = ready.chapterAt(itemIndex)
                val chapterEnd = ready.chapterStarts.getOrNull(chapter + 1)
                    ?: ready.items.size.takeIf { ready.globalCoordinatesReady || epubOpening != null }
                val ordinal = if (pageNumbersReady) interpolatePagePosition(position) { page ->
                    when {
                        page < 0 && previousOrdinal != null -> previousOrdinal
                        page >= realPageCount && nextOrdinal != null -> nextOrdinal
                        else -> ordinalAt(page.coerceIn(pages.indices))
                    }.toFloat()
                } else null
                val itemPosition = interpolatePagePosition(position) { page ->
                    when {
                        page < 0 -> previousItem ?: pages.first().progressItemPosition()
                        page >= realPageCount -> nextItem ?: pages.last().progressItemPosition()
                        else -> pages[page].progressItemPosition()
                    }
                }
                val pagesLeft = counterAt(contentPage)?.pagesLeftInChapter ?: pagesLeftInPreparedChapter(
                    contentPage, chapterLastPage[contentPage], pages.lastIndex, preparedThrough, chapterEnd,
                )
                return ReaderPagedProgress(ordinal, itemPosition, itemIndex, pagesLeft)
            }

            fun showSeekPosition(page: Int) {
                instantPagePosition.value = null
                livePagedProgress.value = progressAt(page.toFloat())
            }

            fun requestContinuation(location: ReaderReturnLocation.Main) {
                val exact = continuousLayout
                if (exact == null) viewModel.requestWindow(location.flatItemIndex.coerceIn(ready.items.indices))
                else viewModel.requestExactPageWindow(
                    exact, exactWindowKey, settings, exact.index.pageAt(location.flatItemIndex, location.charOffset ?: 0),
                )
            }

            LaunchedEffect(pagerState, ready, matchesLayout, sourceCoordinatesMatch, globalPageOffset, visiblePageIndex) {
                snapshotFlow {
                    if (!sourceCoordinatesMatch) null else {
                        val page = curlTouch.visualPosition ?: instantPagePosition.value
                            ?: (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                        progressAt(page - pageWindow.firstContentPage)
                    }
                }.collect { livePagedProgress.value = it }
            }
            LaunchedEffect(pagerState, explicitSeek, visiblePageIndex, globalPageOffset, continuousLayout, matchesLocalWindow) {
                if (continuedPage != null && pendingForwardTurn == pendingTurn) pendingForwardTurn = null
                if (backwardPage != null && pendingBackwardTurn == pendingBack) pendingBackwardTurn = null
                snapshotFlow { pagerState.settledPage }.collect { settled ->
                    if (latestExplicitSeek) return@collect
                    if (!matchesLocalWindow && activeContinuousLayout == null) return@collect
                    val contentPage = pageWindow.contentPage(settled)
                    viewModel.observeCompletionPosition(
                        lastPage = completeAtBookEnd && contentPage == realPageCount - 1,
                        completion = completeAtBookEnd && settled == pageWindow.afterPage,
                    )
                    if (activeContinuousLayout != null && exactStartPage != null) {
                        val adjacentPage = when {
                            settled < pageWindow.firstContentPage -> exactStartPage - 1
                            settled == pageWindow.afterPage && !completeAtBookEnd -> exactStartPage + realPageCount
                            else -> null
                        }
                        if (adjacentPage != null) {
                            pendingExactTurn = activeContinuousLayout.index to adjacentPage
                            viewModel.requestExactPageWindow(activeContinuousLayout, exactWindowKey, settings, adjacentPage)
                            return@collect
                        }
                        if (contentPage != null && pendingExactTurn != null) {
                            pendingExactTurn = null
                            // Returning to an already displayed page supersedes a pending edge turn.
                            viewModel.requestExactPageWindow(
                                activeContinuousLayout, exactWindowKey, settings, exactStartPage + contentPage,
                            )
                        }
                    }
                    if (settled < pageWindow.firstContentPage) {
                        if (canTurnToPreviousSource) {
                            viewModel.advanceEpubOpening(forward = false)
                            return@collect
                        }
                        if (!latestExplicitSeek && pendingBackwardTurn == null) {
                            val target = ((preparedRange?.first ?: pages.first().firstItemIndex) - 1).coerceAtLeast(0)
                            val location = ReaderReturnLocation.Main(target, Int.MAX_VALUE)
                            pendingBackwardTurn = location
                            pendingForwardTurn = null
                            requestContinuation(location)
                        }
                        return@collect
                    }
                    if (settled == pageWindow.afterPage) {
                        if (epubOpening != null && current.rangeComplete) {
                            if (canTurnToNextSource) viewModel.advanceEpubOpening(forward = true)
                            return@collect
                        }
                        if (!completeAtBookEnd && !latestExplicitSeek) {
                            if (pendingForwardTurn == null) {
                                pendingForwardTurn = if (indexedWindow && current.rangeComplete && preparedRange != null) {
                                    ReaderReturnLocation.Main(preparedRange.last + 1)
                                } else ReaderNavigationPolicy.continuationAfter(pages.last())
                                pendingBackwardTurn = null
                            }
                            if (indexedWindow) pendingForwardTurn?.let(::requestContinuation)
                        } else if (completeAtBookEnd) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        }
                        return@collect
                    }
                    if (contentPage == null) return@collect
                    pendingForwardTurn = null
                    pendingBackwardTurn = null
                    val anchor = ReaderReturnLocation.Main(viewModel.currentFlatIndex, viewModel.currentCharOffset)
                    val keepRestoredAnchor = (reportedPage < 0 || reportedPage == contentPage) && indexedWindow && exactStartPage == null &&
                        !current.settings.startChaptersOnNewPage && pendingTurn == null && pendingBack == null &&
                        paginationContainsLocation(pages.subList(contentPage, contentPage + 1), anchor)
                    reportedPage = contentPage
                    val chapterPagesLeft = progressAt(contentPage.toFloat()).pagesLeftInChapter
                    if (keepRestoredAnchor) {
                        // The locally cut page can start before the saved text. Keep its exact
                        // source anchor until the canonical page or an actual turn is presented.
                        displayedIndex.intValue = anchor.flatItemIndex
                        val count = counterAt(contentPage, anchor)
                        if (count != null || chapterPagesLeft != null) viewModel.saveProgress(
                            anchor.flatItemIndex, 0, anchor.charOffset ?: 0, count,
                            sourceGeneration = ready.sourceGeneration,
                            chapterPagesLeft = chapterPagesLeft,
                        )
                        return@collect
                    }
                    val flatIndex = pages[contentPage].firstItemIndex
                    displayedIndex.intValue = flatIndex
                    viewModel.saveProgress(
                        flatIndex, 0, pages[contentPage].firstCharOffset, counterAt(contentPage),
                        sourceGeneration = ready.sourceGeneration,
                        chapterPagesLeft = chapterPagesLeft,
                    )
                    if (indexedWindow && settings.startChaptersOnNewPage) viewModel.requestWindow(flatIndex)
                }
            }

            /**
             * The chapter tick belongs to the gesture, not to the animation
             * that follows it: `settledPage` only arrives once the page has
             * finished gliding into place, which is felt as a late buzz.
             * `targetPage` is known the moment the turn is committed.
             */
            LaunchedEffect(pagerState, pages) {
                var initialChapter = -1
                var gestureTickedChapter = -1
                var lastTargetPage = -1
                snapshotFlow {
                    Triple(
                        curlTouch.releasePage ?: pagerState.targetPage,
                        pagerState.isScrollInProgress || curlTouch.gesture != null,
                        pagerState.currentPage,
                    )
                }.collect { (target, inProgress, current) ->
                    if (!inProgress) {
                        initialChapter = -1
                        gestureTickedChapter = -1
                        lastTargetPage = -1
                        return@collect
                    }

                    if (initialChapter == -1) {
                        initialChapter = pageWindow.contentPage(current)?.let(pages::getOrNull)?.let {
                            ready.chapterAt(it.firstItemIndex)
                        } ?: -1
                        lastTargetPage = target
                    }

                    val page = pageWindow.contentPage(target)?.let(pages::getOrNull) ?: return@collect
                    val chapter = ready.chapterAt(page.firstItemIndex)

                    // Only page turns (swipes/taps) tick; jumps from the TOC or
                    // search carry their own feedback and must not buzz twice.
                    // We also gate by the chapter we've already ticked for in
                    // this gesture to avoid "triple vibrations" from pager
                    // flicker at the chapter boundary.
                    val isStep = lastTargetPage != -1 && abs(target - lastTargetPage) <= 1
                    if (isStep && chapter != initialChapter && chapter != gestureTickedChapter) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        gestureTickedChapter = chapter
                    }

                    lastTargetPage = target
                }
            }
            LaunchedEffect(seekTarget, matchesLayout, requestedExactPage) {
                val target = seekTarget ?: return@LaunchedEffect
                if (continuousLayout == null && indexedRange != null && ready.items.isNotEmpty() &&
                    target.coerceIn(ready.items.indices) !in indexedRange
                ) {
                    viewModel.requestWindow(target)
                    return@LaunchedEffect
                }
                if (!matchesLayout || continuousLayout != null && activeContinuousLayout == null) return@LaunchedEffect
                val location = ReaderReturnLocation.Main(target, Int.MAX_VALUE)
                if (activeContinuousLayout == null && current.partial && !preparedPagesContainLocation(
                        pages, location, preparedRange, current.rangeComplete,
                    )
                ) {
                    if (indexedWindow) viewModel.requestWindow(target)
                    return@LaunchedEffect
                }
                val page = if (activeContinuousLayout != null) {
                    requestedExactPage?.let(current::exactPageOffset) ?: return@LaunchedEffect
                } else ReaderNavigationPolicy.pageIndexForLocation(pages, location) ?: 0
                val targetPage = pageWindow.pagerPage(page)
                curlTouch.reset(pagerState.currentPage)
                showSeekPosition(page)
                if (pagerState.currentPage != targetPage) {
                    pagerState.scrollToPage(targetPage)
                }
                displayedIndex.intValue = pages[page].firstItemIndex
                onSeekConsumed()
            }
            LaunchedEffect(seekCompletion, completeAtBookEnd, matchesLayout, requestedExactPage) {
                if (!seekCompletion) return@LaunchedEffect
                if (continuousLayout == null && indexedRange != null && ready.globalCoordinatesReady &&
                    ready.items.isNotEmpty() && ready.items.lastIndex !in indexedRange
                ) {
                    viewModel.requestWindow(ready.items.lastIndex)
                    return@LaunchedEffect
                }
                if (!matchesLayout || continuousLayout != null && activeContinuousLayout == null) return@LaunchedEffect
                if (!completeAtBookEnd) {
                    if (indexedWindow && activeContinuousLayout == null) viewModel.requestWindow(ready.items.lastIndex)
                    return@LaunchedEffect
                }
                try {
                    curlTouch.reset(pagerState.currentPage)
                    if (pagerState.currentPage != pageWindow.afterPage) {
                        pagerState.turnReaderPage(pageWindow.afterPage, settings.pageTurnAnimation, readerChapterSwitchSpec())
                    }
                    onSeekCompletionConsumed()
                } catch (cancelled: CancellationException) {
                    if (viewModel.pagination.value === current) onSeekCompletionConsumed()
                    throw cancelled
                }
            }
            LaunchedEffect(seekFraction, matchesLayout, requestedExactPage, ready.globalCoordinatesReady) {
                val fraction = seekFraction ?: return@LaunchedEffect
                if (continuousLayout == null && indexedRange != null && ready.globalCoordinatesReady &&
                    ready.items.isNotEmpty()
                ) {
                    val target = ReaderNavigationPolicy.progressTargetIndex(fraction, 0, ready.items.lastIndex)
                    if (target !in indexedRange) {
                        viewModel.requestWindow(target)
                        return@LaunchedEffect
                    }
                }
                if (!matchesLayout || continuousLayout != null && activeContinuousLayout == null) return@LaunchedEffect
                val page = if (activeContinuousLayout != null) {
                    requestedExactPage?.let(current::exactPageOffset) ?: return@LaunchedEffect
                } else if (indexedWindow && ready.globalCoordinatesReady) {
                    val target = ReaderNavigationPolicy.progressTargetIndex(fraction, 0, ready.items.lastIndex)
                    val location = ReaderReturnLocation.Main(target)
                    if (!preparedPagesContainLocation(pages, location, preparedRange, current.rangeComplete)) {
                        viewModel.requestWindow(target)
                        return@LaunchedEffect
                    }
                    ReaderNavigationPolicy.pageIndexForLocation(pages, location) ?: return@LaunchedEffect
                } else {
                    if (!ReaderNavigationPolicy.canConsumeBookFractionSeek(current.partial)) return@LaunchedEffect
                    ReaderNavigationPolicy.progressTargetIndex(fraction, 0, realPageCount - 1)
                }
                val targetPage = pageWindow.pagerPage(page)
                curlTouch.reset(pagerState.currentPage)
                showSeekPosition(page)
                if (pagerState.currentPage != targetPage) {
                    pagerState.scrollToPage(targetPage)
                }
                displayedIndex.intValue = pages[page].firstItemIndex
                onSeekFractionConsumed()
            }
            LaunchedEffect(seekPosition, matchesLayout, requestedExactPage) {
                val position = seekPosition ?: return@LaunchedEffect
                val item = position.flatItemIndex
                if (continuousLayout == null && indexedRange != null && ready.items.isNotEmpty() &&
                    item.coerceIn(ready.items.indices) !in indexedRange
                ) {
                    viewModel.requestWindow(item)
                    return@LaunchedEffect
                }
                if (!matchesLayout || continuousLayout != null && activeContinuousLayout == null) return@LaunchedEffect
                if (activeContinuousLayout == null && current.partial && !preparedPagesContainLocation(
                        pages, position, preparedRange, current.rangeComplete,
                    )
                ) {
                    if (indexedWindow) viewModel.requestWindow(item)
                    return@LaunchedEffect
                }
                val page = if (activeContinuousLayout != null) {
                    requestedExactPage?.let(current::exactPageOffset) ?: return@LaunchedEffect
                } else ReaderNavigationPolicy.pageIndexForLocation(pages, position) ?: return@LaunchedEffect
                val targetPage = pageWindow.pagerPage(page)
                curlTouch.reset(pagerState.currentPage)
                if (pagerState.currentPage == targetPage) {
                    showSeekPosition(page)
                } else if (animateSeekPosition) {
                    try {
                        pagerState.turnReaderPage(targetPage, settings.pageTurnAnimation, readerChapterSwitchSpec())
                    } catch (cancelled: CancellationException) {
                        onChapterSeekInterrupted(position, viewModel.pagination.value !== current)
                        throw cancelled
                    }
                } else {
                    showSeekPosition(page)
                    pagerState.scrollToPage(targetPage)
                }
                if (!animateSeekPosition) displayedIndex.intValue = pages[page].firstItemIndex
                onSeekPositionConsumed(position)
            }
            LaunchedEffect(pagerState, pageTurnSpec, sourceCoordinatesMatch) {
                turnEvents.collect { forward ->
                    if (!sourceCoordinatesMatch) return@collect
                    instantPagePosition.value = null
                    curlTouch.reset(pagerState.currentPage)
                    val delta = if (forward) 1 else -1
                    pagerState.turnReaderPage(
                        pageWindow.clampPagerPage(pagerState.currentPage + delta),
                        animation = settings.pageTurnAnimation,
                        animationSpec = pageTurnSpec,
                    )
                }
            }

            // A selection drag held at the left or right edge turns pages.
            // Clamped to the real pages: auto-turning onto the completion
            // screen would mark the book finished and buzz for it.
            DisposableEffect(selection, pagerState, realPageCount, pageTurnSpec, selectionTurnSpec) {
                val mine = SelectionAutoAdvance(
                    paged = true,
                    step = { direction, _ ->
                        curlTouch.reset(pagerState.currentPage)
                        val logicalDirection = ReaderProgression.selectionPageDelta(
                            direction,
                            ready.pageProgression,
                        )
                        pagerState.turnReaderPage(
                            (pagerState.currentPage + logicalDirection).coerceIn(
                                if (indexedWindow) 0 else pageWindow.firstContentPage,
                                if (indexedWindow && !completeAtBookEnd) pageWindow.afterPage
                                else pageWindow.pagerPage(realPageCount - 1),
                            ),
                            animation = settings.pageTurnAnimation,
                            animationSpec = selectionTurnSpec,
                        )
                    },
                    settle = {
                        curlTouch.reset(pagerState.currentPage)
                        pagerState.turnReaderPage(pagerState.currentPage, settings.pageTurnAnimation, pageTurnSpec)
                    },
                )
                selection.advance = mine
                selection.surfaceMoving = { pagerState.isScrollInProgress || curlTouch.gesture != null }
                onDispose {
                    if (selection.advance === mine) {
                        selection.advance = null
                        selection.surfaceMoving = { false }
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = sourceCoordinatesMatch && !paperCurl && !noAnimation,
                beyondViewportPageCount = 1,
                flingBehavior = when {
                    paperCurl -> PagerDefaults.flingBehavior(
                        pagerState,
                        snapAnimationSpec = tween(280, easing = FastOutSlowInEasing),
                    )
                    cascade -> PagerDefaults.flingBehavior(
                        pagerState,
                        snapAnimationSpec = cascadeSnapSpec,
                    )
                    else -> PagerDefaults.flingBehavior(pagerState)
                },
                overscrollEffect = if (sheetPages || noAnimation) null else androidx.compose.foundation.rememberOverscrollEffect(),
                reverseLayout = ReaderProgression.usesReversePagerLayout(
                    ready.pageProgression,
                    uiLayoutIsRtl = uiLayoutIsRtl,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (!sourceCoordinatesMatch) {
                        Modifier
                    } else if (paperCurl) {
                        Modifier
                            .pageCurlGestures(curlTouch, pagerState, ready.pageProgression == PageProgression.RTL)
                            .paperPageSemantics(pagerState, curlTouch, ready.pageProgression == PageProgression.RTL, scope)
                    } else if (noAnimation) {
                        Modifier
                            .instantPageGestures(pagerState, ready.pageProgression == PageProgression.RTL, instantPagePosition)
                            .instantPageSemantics(pagerState, ready.pageProgression == PageProgression.RTL)
                    } else Modifier)
                    .readerGestures(
                        enabled = sourceCoordinatesMatch && !completionVisible,
                        tapGestureKey = pageTurnSpec,
                        onTapLeft = {
                            scope.launch {
                                val delta = ReaderProgression.horizontalTapDelta(
                                    leftEdge = true,
                                    progression = ready.pageProgression,
                                )
                                pagerState.turnReaderPage(
                                    pageWindow.clampPagerPage(pagerState.currentPage + delta),
                                    animation = settings.pageTurnAnimation,
                                    animationSpec = pageTurnSpec,
                                )
                            }
                        },
                        onTapRight = {
                            scope.launch {
                                val delta = ReaderProgression.horizontalTapDelta(
                                    leftEdge = false,
                                    progression = ready.pageProgression,
                                )
                                pagerState.turnReaderPage(
                                    pageWindow.clampPagerPage(pagerState.currentPage + delta),
                                    animation = settings.pageTurnAnimation,
                                    animationSpec = pageTurnSpec,
                                )
                            }
                        },
                        onTapCenter = onToggleChrome,
                        pinchHandlers = pinchHandlers,
                        brightnessHandlers = brightnessHandlers,
                    ),
            ) { pageIndex ->
                val contentPageIndex = pageWindow.contentPage(pageIndex)
                val pageContent: @Composable () -> Unit = {
                    if (contentPageIndex != null) {
                        // Both the text and its handles are captured into the
                        // same sheet, including Stack parallax and Curl folds.
                        val highlights = rememberReaderHighlights(
                            controller = selection,
                            quotes = quoteRanges,
                            quoteColors = remember(colors) { QuoteColor.entries.associateWith(colors::quoteHighlight) },
                            selectionColor = colors.selection,
                        )
                        Box(Modifier.fillMaxSize()) {
                            PageView(
                                page = pages[contentPageIndex],
                                settings = renderSettings,
                                appSettings = appSettings,
                                colors = colors,
                                topPadding = topPadding,
                                bottomPadding = bottomPadding,
                                contentWidth = renderContentWidth,
                                viewportHeight = with(density) { contentHeightPx.toDp() },
                                bookFonts = ready.bookFonts,
                                language = ready.language,
                                bookId = ready.book.id,
                                footnotes = footnotes.takeIf { sourceCoordinatesMatch },
                                searchHighlight = searchHighlight,
                                highlights = highlights,
                                toggledCollapsibleIds = toggledCollapsibleIds,
                                onToggleCollapsible = onToggleCollapsible,
                            )
                            SelectionHandles(selection, colors.accent, pageEpoch = highlights.epoch)
                            val counter = if (sheetPages && settings.showPageCounter) counterAt(contentPageIndex) else null
                            if (counter != null) {
                                // The footer belongs to this particular sheet,
                                // so it follows the turn together with the text.
                                Text(
                                    text = readerPageFooterText(
                                        counter, settings.showChapterPagesLeft, settings.showTotalPageCount,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.pageCounterText,
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                        .padding(bottom = stableInsets.calculateBottomPadding() + 10.dp),
                                )
                            }
                        }
                    } else if (pageIndex < pageWindow.firstContentPage || !completeAtBookEnd) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            ReaderLoadingNextPages(colors)
                        }
                    } else {
                        CompletionPage(
                            book = liveBook,
                            colors = colors,
                            cover = liveBook?.let(viewModel::coverFileFor),
                            readingLogEntry = viewModel.readingLogEntry.collectAsStateWithLifecycle().value,
                            saved = viewModel.finishSaved.collectAsStateWithLifecycle().value,
                            reviewState = reviewState,
                            onRatingChange = viewModel::setCompletionRating,
                            onReviewChange = viewModel::setCompletionReview,
                            onSaveReview = onSaveReview,
                            onExit = onExitReview,
                            contentPadding = completionPadding,
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .imePadding(),
                        )
                    }
                }
                if (paperCurl) {
                    PaperPage(
                        pager = pagerState,
                        pageIndex = pageIndex,
                        rtl = ready.pageProgression == PageProgression.RTL,
                        touch = curlTouch,
                        colors = colors,
                        content = pageContent,
                    )
                } else if (cascade) {
                    CascadePage(
                        pager = pagerState,
                        pageIndex = pageIndex,
                        rtl = ready.pageProgression == PageProgression.RTL,
                        touch = curlTouch,
                        colors = colors,
                        content = pageContent,
                    )
                } else {
                    pageContent()
                }
            }

            val shownPage = pageWindow.contentPage(pagerState.currentPage)
            val settledPage = pageWindow.contentPage(pagerState.settledPage)
            val counter = if (settings.showPageCounter && shownPage != null) counterAt(shownPage) else null
            val footerText = if (counter != null) {
                readerPageFooterText(counter, settings.showChapterPagesLeft, settings.showTotalPageCount)
            } else null
            SideEffect {
                // Old complete pages and quick chapter pages remain renderable,
                // but publish counts only for the complete requested layout.
                renderedPageIndex.value = visiblePageIndex
                val settledCounter = counterAt(
                    settledPage ?: if (pagerState.settledPage < pageWindow.firstContentPage) 0 else realPageCount - 1,
                )
                pagePosition.value = settledCounter?.let { (it.currentPage - 1) to it.totalPages }
                pageFooterVisible = !sheetPages && footerText != null
                if (footerText != null) pageFooterText = footerText
            }
        }

        // Keep this outside the pager's layout key so a quick/full holder swap
        // cannot interrupt the counter's exit or flash a chapter-only total.
        if (!sheetPages) AnimatedVisibility(
            visible = pageFooterVisible,
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = stableInsets.calculateBottomPadding() + 10.dp),
            enter = if (noAnimation) EnterTransition.None else fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 },
            exit = if (noAnimation) ExitTransition.None else fadeOut(tween(120)) + slideOutVertically(tween(120)) { it / 3 },
        ) {
            Text(
                text = pageFooterText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.pageCounterText,
                modifier = if (pageFooterVisible) Modifier else Modifier.clearAndSetSemantics {},
            )
        }

        val calculatingPageCount = visiblePageIndex == null && pageIndexCalculation == (spec.key to layoutEnvironment)
        if (rememberDelayedReaderLoading(!matchesLayout || calculatingPageCount)) {
            LoadingIndicator(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = topPadding, end = 20.dp)
                    .size(28.dp),
            )
        }
    }
}

@Composable
private fun readerPageFooterText(
    counter: PageCounterInfo,
    showChapterPagesLeft: Boolean,
    showTotalPageCount: Boolean,
): String {
    if (!showChapterPagesLeft) return if (showTotalPageCount) {
        stringResource(R.string.reader_page_number_total, counter.currentPage, counter.totalPages)
    } else {
        stringResource(R.string.reader_page_number, counter.currentPage)
    }
    val left = counter.pagesLeftInChapter
    return if (left == 0) {
        stringResource(R.string.reader_chapter_last_page)
    } else {
        pluralStringResource(R.plurals.reader_chapter_pages_left, left, left)
    }
}

@Composable
private fun PageView(
    page: BookPage,
    settings: ReaderSettings,
    appSettings: AppSettings,
    colors: ReaderColors,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    contentWidth: androidx.compose.ui.unit.Dp,
    viewportHeight: androidx.compose.ui.unit.Dp,
    bookFonts: Map<String, androidx.compose.ui.text.font.FontFamily>,
    language: String?,
    bookId: String,
    footnotes: FootnoteHandler?,
    searchHighlight: String?,
    highlights: ReaderHighlights,
    toggledCollapsibleIds: Set<String> = emptySet(),
    onToggleCollapsible: (boxId: String, anchorItemIndex: Int) -> Unit = { _, _ -> },
) {
    val allowsVerticalScroll = page.parts.any(PagePart::allowsVerticalScroll)
    val overflowScroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topPadding, bottom = bottomPadding)
            .then(
                if (allowsVerticalScroll) {
                    // A single table row may be taller than the viewport and
                    // cannot be split without corrupting rowspan semantics.
                    // Keep every cell reachable instead of clipping it away.
                    Modifier.verticalScroll(overflowScroll)
                } else {
                    // While settings repaginate, old splits can briefly draw
                    // with new metrics; contain them to the page boundary.
                    Modifier.clipToBounds()
                },
            ),
    ) {
        page.parts.forEach { part ->
            RenderPart(
                element = part.element,
                textOverride = part.text,
                isParagraphStart = part.isParagraphStart,
                imageHeightPx = part.imageHeightPx,
                settings = settings,
                appSettings = appSettings,
                fontSize = settings.fontSizeSp,
                colors = colors,
                contentWidth = contentWidth,
                viewportHeight = viewportHeight,
                bookFonts = bookFonts,
                language = language,
                footnotes = footnotes,
                searchHighlight = searchHighlight,
                tableLayout = part.tableLayout,
                tableRowStart = part.rowStart,
                tableRowEnd = part.rowEnd,
                tableHeaderRepeated = part.headerRepeated,
                sideBox = part.sideBox,
                floatImagePath = part.floatImagePath,
                highlights = highlights,
                itemIndex = part.itemIndex,
                // charStart is only a character offset for text parts — a
                // table part stores its row range in the very same fields.
                charStart = if (part.text != null) part.charStart.coerceAtLeast(0) else 0,
                publisherBoxes = part.publisherBoxes,
                publisherStartsElement = part.publisherStartsElement,
                publisherEndsElement = part.publisherEndsElement,
                toggledCollapsibleIds = toggledCollapsibleIds,
                onToggleCollapsible = onToggleCollapsible,
                collapsedBoxId = part.collapsedBoxId,
            )
        }
    }
}

// -------------------------------------------------------------------- shared
