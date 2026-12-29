package com.example.frogreader.ui.reader

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.zIndex
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.parser.EpubSourceDestination
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.appColorSchemeFor
import com.example.frogreader.ui.theme.texturedBackground
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

private val BarSideGap = 8.dp
private val BarTopPadding = 4.dp
private val BarBottomPadding = 6.dp

/** The half-open panel leaves the page above it in sight. */
private const val PanelPeekShare = 0.62f

/** The panel opens to the end of the first group; a short screen stops at the last whole row that fits. */
internal fun readerPanelPeek(stops: List<Int>, room: Float, gap: Float, least: Float, estimate: Float): Float {
    val whole = stops.lastOrNull() ?: return minOf(estimate, room).coerceAtLeast(least)
    if (whole + gap <= room) return whole + gap
    return maxOf(stops.lastOrNull { it <= room }?.toFloat() ?: 0f, least)
}

/** What the pull-up panel of the bottom bar is currently showing. */
private enum class BarPanel { SETTINGS, CONTENTS }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderBottomBar(
    visible: Boolean,
    chromeMorph: State<Float>,
    showReturnButton: Boolean,
    returnOffer: ReaderReturnOffer,
    onReturn: () -> Unit,
    allowBackDismiss: Boolean,
    colors: ReaderColors,
    panelFraction: androidx.compose.runtime.MutableFloatState,
    pagination: ReaderViewModel.PaginationHolder?,
    fullPages: List<BookPage>?,
    displayedIndex: IntState,
    pagePosition: State<Pair<Int, Int>?>,
    livePagedProgress: State<ReaderPagedProgress?>,
    scrollProgressModel: ScrollProgressModel,
    liveScrollProgress: State<ScrollProgressSample?>,
    scrollUserActive: State<Boolean>,
    renderedPageIndex: State<ReaderPageIndex?>,
    /** The last complete count, for the time the pages are counted again. */
    heldPages: State<ReaderHeldPages?>,
    pendingChapter: ReaderReturnLocation.Main?,
    epubOpeningFraction: (Float) -> Float?,
    epubOpeningFractionForLocal: (Float) -> Float?,
    /** False while paged-mode page counts are still being computed. */
    progressValuesReady: Boolean,
    ready: ReaderState.Ready,
    book: Book?,
    modifier: Modifier = Modifier,
    seekPending: Boolean = false,
    externalSeekActive: Boolean = false,
    /** Returns true only when the committed value changes the discrete destination. */
    onSeekBook: (Float) -> Boolean,
    viewportBelowNoticePx: Int?,
    settings: ReaderSettings,
    appSettings: AppSettings,
    brightness: Float?,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onUpdateApp: ((AppSettings) -> AppSettings) -> Unit,
    onBrightnessChange: (Float?) -> Unit,
    onChapterClick: (ReaderNavigationTarget) -> Unit,
    onOpenBookmark: (Bookmark) -> Unit,
    onRemoveBookmark: (Bookmark) -> Unit,
    quoteActions: QuoteActions,
    /** Gets the bookmark of the page being read, or null when there is none yet. */
    onToggleBookmark: (Bookmark?) -> Unit,
) {
    val chromeStyle = appSettings.readerChromeStyle
    val floatingProgress = chromeMorph.value.coerceIn(0f, 1f)
    val panelScheme = appColorSchemeFor(appSettings.theme, appSettings.dynamicColor)
    val safeInsets = WindowInsets.systemBarsIgnoringVisibility.only(
        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
    ).asPaddingValues()
    val safeBottom = safeInsets.calculateBottomPadding()
    val safeLeft = safeInsets.calculateLeftPadding(LayoutDirection.Ltr)
    val safeRight = safeInsets.calculateRightPadding(LayoutDirection.Ltr)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // The panel pulls out of the bar itself (no modal sheet). Two stops:
    // half a screen by default (the page stays visible for live preview),
    // and fully open — the bar's top edge aligned with the top bar's pill.
    // The chrome around the panel is measured, not guessed, so the full
    // height is exact on any screen. The open panel always reaches the bottom
    // edge, so its stops are the same in both kinds of bars.
    val windowHeightPx = viewportBelowNoticePx?.toFloat() ?: LocalWindowInfo.current.containerSize.height.toFloat()
    val statusTopPx = if (viewportBelowNoticePx != null) 0f else with(density) {
        WindowInsets.systemBarsIgnoringVisibility.asPaddingValues().calculateTopPadding().toPx()
    }
    var footerPx by remember { mutableFloatStateOf(with(density) { 88.dp.toPx() }) }
    val restPx = with(density) { (BarTopPadding + ReaderPanelHandleHeight + BarBottomPadding + safeBottom).toPx() } + footerPx
    val fullPx = (windowHeightPx - statusTopPx - restPx).coerceAtLeast(0f)
    // Half-open height: starts as an estimate, then snaps to the measured end of the first group of settings.
    var peekStops by remember { mutableStateOf(emptyList<Int>()) }
    val halfPx = readerPanelPeek(
        peekStops, room = windowHeightPx * PanelPeekShare - restPx, gap = with(density) { 10.dp.toPx() },
        least = with(density) { 140.dp.toPx() }, estimate = windowHeightPx * 0.42f,
    ).coerceAtMost(fullPx)
    val panelMotion = remember(scope) { ReaderPanelMotion(scope) }
    val panelHeight = panelMotion.height.asState()
    val openness = remember(panelMotion, halfPx) { { (panelMotion.height.value / halfPx.coerceAtLeast(1f)).coerceIn(0f, 1f) } }
    var shownHalfPx by remember { mutableFloatStateOf(halfPx) }
    LaunchedEffect(halfPx) {
        panelMotion.updatePeek(shownHalfPx, halfPx)
        shownHalfPx = halfPx
    }
    val panelOpen by remember(panelMotion) { derivedStateOf { panelMotion.isOpen } }
    val panelMounted by remember(panelHeight) { derivedStateOf { panelHeight.value > 0.5f } }
    val expanded by remember(panelMotion, fullPx) {
        derivedStateOf { panelMotion.isOpen && panelMotion.targetHeight >= fullPx - 1f }
    }
    val returnThresholdPx = with(density) { 12.dp.toPx() }
    val panelClearedReturn by remember(panelHeight, returnThresholdPx) {
        derivedStateOf { panelHeight.value <= returnThresholdPx }
    }
    val showCollapsedHandle = appSettings.showCollapsedReaderHandle
    val handleRevealPx = with(density) { 48.dp.toPx() }
    val handleFullPx = with(density) { ReaderPanelHandleHeight.roundToPx() }
    val handleMounted by remember(panelHeight, showCollapsedHandle) {
        derivedStateOf { showCollapsedHandle || panelHeight.value > 0.5f }
    }
    var panelContent by remember { mutableStateOf(BarPanel.SETTINGS) }
    var contentsOpenRequest by remember { mutableIntStateOf(0) }

    // Wrapped metadata and rotation can reduce the room available to the drawer.
    LaunchedEffect(fullPx) {
        if (panelMotion.targetHeight > fullPx) panelMotion.animateTo(fullPx)
    }

    fun settlePanel(targetPx: Float) = panelMotion.animateTo(targetPx)

    // This panel is visually above the book, so Android Back must dismiss it
    // before leaving the reader. Its handler follows the reader-level
    // handler, which gives the topmost surface the expected priority.
    PredictiveBackHandler(enabled = allowBackDismiss && visible && panelOpen) { progress ->
        panelMotion.beginBack()
        try {
            progress.collect { event -> panelMotion.seekBack(event.progress) }
            panelMotion.finishBack(committed = true)
        } catch (cancelled: CancellationException) {
            panelMotion.finishBack(committed = false)
            throw cancelled
        }
    }

    fun settleWithVelocity(velocity: Float) {
        val position = panelMotion.targetHeight
        val anchors = listOf(0f, halfPx, fullPx)
        val target = when {
            // A long/strong fling skips straight to the end position.
            velocity < -2500f -> fullPx
            velocity > 2500f -> 0f
            velocity < -400f -> anchors.filter { it > position + 1f }.minOrNull() ?: fullPx
            velocity > 400f -> anchors.filter { it < position - 1f }.maxOrNull() ?: 0f
            else -> anchors.minByOrNull { abs(it - position) } ?: 0f
        }
        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        settlePanel(target)
    }

    // The bar remains draggable even when the collapsed handle is hidden.
    // Scrolling children consume their own gestures before this parent.
    val panelDrag = Modifier.draggable(
        orientation = Orientation.Vertical,
        onDragStarted = { panelMotion.startDrag() },
        state = rememberDraggableState { delta ->
            panelMotion.dragBy(delta, fullPx)
        },
        onDragStopped = { velocity -> settleWithVelocity(velocity) },
    )

    // Expand before scrolling; downward content drags shrink only at the top.
    val panelNestedScroll = remember(panelMotion, appSettings.expandReaderPanelsOnSwipe) {
        ReaderPanelNestedScrollConnection(panelMotion, fullPx, ::settleWithVelocity)
    }
    SideEffect { panelNestedScroll.update(fullPx, ::settleWithVelocity) }

    /** Opens [content], or closes the panel when its button is tapped again. */
    fun togglePanel(content: BarPanel) {
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        when {
            !panelMotion.isOpen -> {
                if (content == BarPanel.CONTENTS) contentsOpenRequest++
                panelContent = content
                settlePanel(halfPx)
            }

            panelContent != content -> {
                if (content == BarPanel.CONTENTS) contentsOpenRequest++
                panelContent = content
            }
            else -> settlePanel(0f)
        }
    }

    val visibilityState = remember { MutableTransitionState(visible) }
    visibilityState.targetState = visible

    // Hiding the chrome (center tap) puts the panel away only after the bar
    // has finished sliding off-screen so the open drawer exits intact.
    LaunchedEffect(visibilityState) {
        snapshotFlow {
            !visibilityState.currentState && !visibilityState.targetState && visibilityState.isIdle
        }.collect { hiddenAndIdle ->
            if (hiddenAndIdle) {
                panelMotion.snapTo(0f)
            }
        }
    }

    // Share the pull progress with the rest of the chrome (top bar).
    LaunchedEffect(halfPx) {
        snapshotFlow { (panelMotion.height.value / halfPx.coerceAtLeast(1f)).coerceIn(0f, 1f) }
            .collect { panelFraction.floatValue = it }
    }

    AnimatedVisibility(
        visibleState = visibilityState,
        modifier = modifier,
        enter = slideInVertically(FrogMotion.moveOffset) { it },
        exit = slideOutVertically(FrogMotion.moveOffset) { it },
    ) {
        val resources = LocalResources.current
        val epubOpening = ready.epubOpening
        val chapterContexts = remember(
            ready.navigation, ready.chapterStarts, ready.chapterTitles, ready.chapterDepths, ready.items.size,
        ) {
            ReaderChapterContexts(
                ready.navigation, ready.chapterStarts, ready.chapterTitles,
                ready.chapterDepths, ready.items.size,
            )
        }
        val sourceNavigation = epubOpening?.navigation.orEmpty()
        val sourceContents = remember(sourceNavigation) { ReaderContentsTree(sourceNavigation.map { it.depth }) }
        val sourceNavigationByDocument = remember(sourceNavigation) {
            sourceNavigation.indices.groupBy { sourceNavigation[it].destination.spineOrdinal }
        }
        val sourceDocumentNumbers = remember(epubOpening) {
            epubOpening?.documents.orEmpty().mapIndexed { index, document -> document.spineOrdinal to index + 1 }.toMap()
        }
        fun sourceNavigationIndex(destination: EpubSourceDestination, title: String? = null): Int? {
            val sameDocument = sourceNavigationByDocument[destination.spineOrdinal].orEmpty()
            return sameDocument.firstOrNull { title != null && sourceNavigation[it].title == title }
                ?: sameDocument.firstOrNull { sourceNavigation[it].destination == destination }
                ?: sameDocument.firstOrNull()
        }
        fun sourceParents(index: Int): List<String> = sourceContents.ancestorsOf(index).asReversed()
            .mapNotNull { sourceNavigation[it].title?.takeIf(String::isNotBlank) }
        val chapterUiState by remember(
            pendingChapter, settings.readingMode, livePagedProgress, displayedIndex,
            ready.chapterStarts, chapterContexts, ready.epubDestination, sourceNavigation, sourceContents,
        ) {
            derivedStateOf {
                val uiItem = pendingChapter?.flatItemIndex
                    ?: livePagedProgress.value?.itemIndex.takeIf { settings.readingMode == ReadingMode.PAGES }
                    ?: displayedIndex.intValue
                val chapter = ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, uiItem)
                val local = chapterContexts.at(uiItem, chapter)
                val sourceIndex = ready.epubDestination?.let { sourceNavigationIndex(it, local.title) }
                val context = if (sourceIndex == null) local else local.copy(
                    title = local.title ?: sourceNavigation[sourceIndex].title,
                    parents = sourceParents(sourceIndex),
                    navigationIndex = sourceIndex,
                )
                Triple(chapter, context, uiItem)
            }
        }
        val currentChapter = chapterUiState.first
        val chapterContext = chapterUiState.second
        val currentFlatItemIndex = chapterUiState.third
        // The page starts remain available to the expanded table of contents.
        val indexedPages = renderedPageIndex.value.takeIf { settings.readingMode == ReadingMode.PAGES }
        val chapterStartPages = remember(pagination, ready.chapterStarts, indexedPages, settings.startChaptersOnNewPage) {
            if (indexedPages != null) ready.chapterStarts.indices.map {
                if (settings.startChaptersOnNewPage) indexedPages.chapterStartPage(it, ready.chapterStarts) ?: -1
                else indexedPages.pageAt(ready.chapterStarts[it])
            }
            else pagination?.takeIf { !it.partial }?.pages?.takeIf { it.isNotEmpty() }?.let { pages ->
                ready.chapterStarts.map { start ->
                    ReaderNavigationPolicy.pageIndexForLocation(pages, ReaderReturnLocation.Main(start)) ?: 0
                }
            }
        }
        val totalPages by remember(pagePosition) { derivedStateOf { pagePosition.value?.second } }
        // Indexed seeks retain the source-element percentage throughout layout preparation.
        val usePages = totalPages != null && chapterStartPages != null && indexedPages == null &&
            settings.readingMode == ReadingMode.PAGES
        val namedStarts = remember(ready.navigation, ready.chapterStarts, ready.chapterTitles, ready.items.size) {
            readerNamedChapterStarts(ready.navigation, ready.chapterStarts, ready.chapterTitles, ready.items.size)
        }
        val levels = remember(ready.navigation, namedStarts) { readerChapterLevels(ready.navigation, namedStarts) }
        val levelOf = { item: Int -> levels[item] ?: Int.MAX_VALUE }
        // Notes of a vault keep the coordinates of the open note.
        val recounted by remember(heldPages, livePagedProgress, displayedIndex) {
            derivedStateOf {
                heldPages.value?.takeIf { (livePagedProgress.value?.place?.flatItemIndex ?: displayedIndex.intValue) in it.items }
            }
        }
        val held = recounted.takeIf {
            settings.readingMode == ReadingMode.PAGES && epubOpening == null && ready.globalCoordinatesReady && indexedPages == null && !usePages
        }
        val countedPages = indexedPages.takeUnless { ready.book.isMarkdownBundle || epubOpening != null } ?: held?.index
        val contentsPages = chapterStartPages ?: remember(held, ready.chapterStarts) {
            held?.takeUnless { ready.book.isMarkdownBundle }?.index?.let { index -> ready.chapterStarts.map(index::firstPageAtOrAfter) }
        }
        val bookChapters = remember(
            ready.book.isMarkdownBundle, namedStarts, levels, fullPages, usePages, countedPages,
            ready.items.size, epubOpening, settings.readingMode, scrollProgressModel,
        ) {
            if (ready.book.isMarkdownBundle) {
                ReaderBookChapters.ofFractions(emptyList()) { 0f }
            } else if (epubOpening != null) {
                val destinations = sourceNavigation.map { it.destination }
                    .filter { it.spineOrdinal in sourceDocumentNumbers }
                val fractions = destinations.ifEmpty { epubOpening.documents }.map { epubOpening.fraction(it, 0f) }
                ReaderBookChapters.ofFractions(fractions.indices.toList()) { fractions[it] }
            } else if (settings.readingMode == ReadingMode.SCROLL) {
                ReaderBookChapters.ofFractions(namedStarts, levelOf, scrollProgressModel::fractionForGlobalItem)
            } else if (countedPages != null) {
                ReaderBookChapters.ofPages(namedStarts, countedPages.size, levelOf, countedPages::firstPageAtOrAfter)
            } else if (usePages && fullPages != null) {
                ReaderBookChapters.ofPages(namedStarts, fullPages.size, levelOf) { item ->
                    fullPages.binarySearch { if (it.firstItemIndex < item) -1 else 1 }.let { -it - 1 }
                }
            } else ReaderBookChapters.ofFractions(namedStarts, levelOf) { it.toFloat() / (ready.items.size - 1).coerceAtLeast(1) }
        }
        val chapterAtFraction = remember(
            ready.book.title, ready.chapterStarts, ready.items.size, chapterContexts, usePages, totalPages, fullPages,
            chapterStartPages, resources, pendingChapter, chapterContext, currentChapter, epubOpening, sourceContents,
            settings.readingMode, scrollProgressModel, countedPages,
        ) {
            { f: Float ->
                if (epubOpening != null) {
                    val (destination, _) = epubOpening.locate(f)
                    val index = sourceNavigationIndex(destination)
                    val title = index?.let { sourceNavigation[it].title }?.takeIf(String::isNotBlank)
                    val number = sourceDocumentNumbers[destination.spineOrdinal] ?: 1
                    ReaderChapterPreview(
                        chapterId = index?.let { "nav_$it" } ?: destination.spineOrdinal,
                        label = title ?: resources.getString(R.string.reader_chapter_n, number),
                        parents = index?.let { readerVisibleChapterParents(ready.book.title, sourceParents(it)) }.orEmpty(),
                    )
                } else if (ready.book.isMarkdownBundle || pendingChapter != null) {
                    ReaderChapterPreview(
                        chapterId = chapterContext.navigationIndex?.let { "nav_$it" } ?: "chap_$currentChapter",
                        label = chapterContext.title
                            ?: resources.getString(R.string.reader_chapter_n, currentChapter + 1),
                        parents = if (ready.book.isMarkdownBundle) emptyList()
                        else readerVisibleChapterParents(ready.book.title, chapterContext.parents),
                    )
                } else if (settings.readingMode == ReadingMode.SCROLL || countedPages != null) {
                    val item = countedPages?.let { it.itemAt(ReaderNavigationPolicy.progressTargetIndex(f, 0, it.size - 1)) }
                        ?: scrollProgressModel.resolvePosition(f).globalItemIndex
                    val safeItem = item.coerceIn(0, (ready.items.size - 1).coerceAtLeast(0))
                    val chapter = ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, safeItem)
                    val ctx = chapterContexts.at(safeItem, chapter)
                    ReaderChapterPreview(
                        chapterId = ctx.navigationIndex?.let { "nav_$it" } ?: "chap_$chapter",
                        label = ctx.title?.takeIf(String::isNotBlank)
                            ?: resources.getString(R.string.reader_chapter_n, chapter + 1),
                        parents = readerVisibleChapterParents(ready.book.title, ctx.parents),
                    )
                } else resolveReaderChapterPreview(
                    fraction = f,
                    usePages = usePages,
                    pageCount = if (usePages) totalPages else null,
                    fullPages = fullPages,
                    chapterStartPages = chapterStartPages,
                    chapterStarts = ready.chapterStarts,
                    itemCount = ready.items.size,
                    chapterAtItem = { ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, it) },
                    chapterContexts = chapterContexts,
                    bookTitle = ready.book.title,
                    defaultChapterName = { chap -> resources.getString(R.string.reader_chapter_n, chap + 1) },
                )
            }
        }
        val bookmarkHere by remember(book, countedPages, displayedIndex, livePagedProgress) {
            derivedStateOf {
                val item = displayedIndex.intValue
                val place = livePagedProgress.value?.place?.takeIf { it.flatItemIndex == item }
                val seen = countedPages?.let { it.itemsOn(it.pageAt(item, place?.charOffset ?: 0)) } ?: item..item + ItemsNearby
                bookmarkOn(book?.bookmarks.orEmpty(), seen)
            }
        }
        val chapterParents = remember(ready.book.title, chapterContext.parents) {
            readerVisibleChapterParents(ready.book.title, chapterContext.parents)
        }
        val chapterLabel = chapterContext.title
            ?: stringResource(R.string.reader_chapter_n, currentChapter + 1)

        // Read while measuring: the bar and its panel follow the finger without recomposing.
        val barWidth = remember { intArrayOf(0) }
        val lineHint = rememberReaderLineHint(
            possible = visible && progressValuesReady && bookChapters.size > 1 && !panelMounted && !showReturnButton,
        )
        Column(readerBarFade().fillMaxWidth()) {
            ReaderLineHintBubble(lineHint, colors)
            // Share chrome motion, but cancel the panel's upward growth for
            // the exiting button. It fades at its original position while
            // settings open immediately underneath it.
            ReaderReturnButton(
                // Reveal as soon as the panel clears the button, without
                // waiting for the spring's almost invisible settling tail.
                visible = showReturnButton && !panelOpen && panelClearedReturn,
                makesWay = panelOpen || !panelClearedReturn,
                colors = colors,
                onClick = onReturn,
                offer = returnOffer,
                containerColor = if (appSettings.theme == AppTheme.SEPIA) colors.controlButton else colors.chrome,
                modifier = Modifier
                    .align(AbsoluteAlignment.Right)
                    .absolutePadding(
                        left = safeLeft + 16.dp, right = safeRight + 16.dp, bottom = 8.dp,
                    )
                    // Align the button face, excluding the shadow's invisible
                    // horizontal gutter from the width used by the Column.
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val gutter = 12.dp.roundToPx()
                        layout((placeable.width - gutter * 2).coerceAtLeast(0), placeable.height) {
                            placeable.place(-gutter, 0)
                        }
                    }
                    .zIndex(1f)
                    .graphicsLayer { translationY = panelHeight.value },
            )
            ReaderBarSurface(
                colors = colors,
                chromeStyle = chromeStyle,
                topBar = false,
                floatingProgress = floatingProgress,
                openness = openness,
                modifier = Modifier.drawBehind {
                    val afloat = floatingProgress * (1f - openness())
                    drawPageEdge(colors.background, top = false, safeBottom.coerceAtLeast(BarSideGap).toPx() * afloat, BarCorner.toPx())
                }.layout { measurable, constraints ->
                    // A floating bar comes up to the edges of the screen as its panel comes out.
                    val afloat = floatingProgress * (1f - openness())
                    val left = ((safeLeft + BarSideGap) * afloat).roundToPx()
                    val right = ((safeRight + BarSideGap) * afloat).roundToPx()
                    val bottom = (safeBottom.coerceAtLeast(BarSideGap) * afloat).roundToPx()
                    barWidth[0] = constraints.maxWidth
                    val placeable = measurable.measure(
                        Constraints.fixedWidth((constraints.maxWidth - left - right).coerceAtLeast(0))
                            .copy(maxHeight = constraints.maxHeight),
                    )
                    layout(constraints.maxWidth, placeable.height + bottom) { placeable.place(left, 0) }
                },
            ) {
                Column(
                    modifier = Modifier
                        .then(panelDrag)
                        .layout { measurable, constraints ->
                            val docked = 1f - floatingProgress * (1f - openness())
                            val left = (safeLeft * docked).roundToPx()
                            val right = (safeRight * docked).roundToPx()
                            val top = BarTopPadding.roundToPx()
                            val bottom = (BarBottomPadding + safeBottom * docked).roundToPx()
                            val placeable = measurable.measure(constraints.offset(-left - right, -top - bottom))
                            layout(constraints.maxWidth, placeable.height + top + bottom) { placeable.place(left, top) }
                        },
                ) {
                    // Follow the actual drawer height, including reversed drags and
                    // predictive Back, without recomposing on every animation frame.
                    if (handleMounted) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = if (showCollapsedHandle) 1f
                                        else (panelHeight.value / handleRevealPx).coerceIn(0f, 1f)
                                    clip = true
                                }
                                .layout { measurable, constraints ->
                                    val fraction = if (showCollapsedHandle) 1f
                                        else (panelHeight.value / handleRevealPx).coerceIn(0f, 1f)
                                    val visibleHandlePx = (handleFullPx * fraction).roundToInt().coerceAtLeast(0)
                                    val placeable = measurable.measure(
                                        constraints.copy(minHeight = handleFullPx, maxHeight = handleFullPx),
                                    )
                                    layout(placeable.width, visibleHandlePx) {
                                        placeable.place(0, 0)
                                    }
                                },
                        ) {
                            ReaderPanelHandle(
                                colors = colors,
                                expanded = expanded,
                                open = panelOpen,
                                onToggleExpand = {
                                    when {
                                        !panelOpen -> togglePanel(panelContent)
                                        else -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            settlePanel(
                                                if (!expanded) fullPx
                                                else if (halfPx < fullPx - 1f) halfPx
                                                else 0f,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                    // Panel revealed by the pull: settings or contents/bookmarks/
                    // quotes, depending on which button summoned it.
                    if (panelMounted) {
                        val panelMeasureState = remember { intArrayOf(0) }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clipToBounds()
                                .layout { measurable, constraints ->
                                    val visiblePx = panelHeight.value.roundToInt().coerceIn(0, constraints.maxHeight)
                                    val targetPx = panelMotion.targetHeight.roundToInt().coerceIn(0, constraints.maxHeight)
                                    val maxPx = fullPx.roundToInt().coerceIn(0, constraints.maxHeight)
                                    val peekPx = halfPx.roundToInt().coerceIn(0, maxPx)
                                    var measurePx = panelMeasureState[0].coerceAtMost(constraints.maxHeight)
                                    if (panelMotion.isDragging) {
                                        if (visiblePx > measurePx || measurePx == 0) {
                                            measurePx = if (visiblePx <= peekPx && peekPx > 0) peekPx else maxPx
                                        }
                                    } else if (targetPx > 0) {
                                        if (targetPx > measurePx || visiblePx <= targetPx) {
                                            measurePx = targetPx
                                        }
                                    } else if (measurePx == 0) {
                                        measurePx = peekPx.coerceAtLeast(visiblePx)
                                    }
                                    measurePx = measurePx.coerceIn(visiblePx, constraints.maxHeight)
                                    panelMeasureState[0] = measurePx
                                    // Laid out as wide as in the open sheet from the start, so no line wraps anew on the way.
                                    val width = (barWidth[0] - safeLeft.roundToPx() - safeRight.roundToPx())
                                        .coerceAtLeast(constraints.maxWidth)
                                    val placeable = measurable.measure(Constraints.fixed(width, measurePx))
                                    layout(constraints.maxWidth, visiblePx) {
                                        placeable.place((constraints.maxWidth - width) / 2, 0)
                                    }
                                },
                        ) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .texturedBackground(colors.chrome)
                                    .then(
                                        if (appSettings.expandReaderPanelsOnSwipe) {
                                            Modifier.nestedScroll(panelNestedScroll)
                                        } else Modifier,
                                    ),
                            ) {
                                when (panelContent) {
                                    BarPanel.SETTINGS -> {
                                        val pageCounterInfo by remember(
                                            pagePosition, livePagedProgress, indexedPages, pagination, usePages, ready, held,
                                        ) {
                                            derivedStateOf {
                                                val pageInfo = pagePosition.value
                                                if (held != null) {
                                                    held.counter(
                                                        livePagedProgress.value?.place ?: ReaderReturnLocation.Main(displayedIndex.intValue),
                                                        ready.chapterStarts,
                                                    )
                                                } else if (pageInfo != null && (usePages || indexedPages != null)) {
                                                    val currentPageIndex = (livePagedProgress.value?.ordinal ?: pageInfo.first.toFloat())
                                                        .roundToInt()
                                                        .coerceIn(0, (pageInfo.second - 1).coerceAtLeast(0))
                                                    if (indexedPages != null) {
                                                        indexedPages.counter(currentPageIndex, ready.chapterStarts)
                                                    } else {
                                                        pagination?.takeIf { !it.partial && it.pages.size == pageInfo.second }?.let {
                                                            pageCounterInfoForPage(it.pages, currentPageIndex, ready::chapterAt)
                                                        }
                                                    }
                                                } else null
                                            }
                                        }
                                        val bookParagraphs = remember(ready.items, currentFlatItemIndex, settings.bookStyles, settings.fontSizeSp) {
                                            if (settings.bookStyles) bookParagraphSpacing(ready.items, currentFlatItemIndex, settings.fontSizeSp) else null
                                        }
                                        ReaderSettingsPanel(
                                            settings = settings,
                                            appSettings = appSettings,
                                            colors = colors,
                                            modifier = Modifier.weight(1f),
                                            preserveScrollEnd = true,
                                            isMarkdown = ready.book.format == BookFormat.MD,
                                            publisherStyle = ready.publisherStyle,
                                                bookParagraphs = bookParagraphs,
                                            brightness = brightness,
                                            pageCounterInfo = pageCounterInfo,
                                            onUpdate = onUpdate,
                                            onUpdateApp = onUpdateApp,
                                            onBrightnessChange = onBrightnessChange,
                                            onPeekStops = { peekStops = it },
                                        )
                                    }

                                    BarPanel.CONTENTS -> ReaderPanelsContent(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        colorScheme = panelScheme,
                                        ready = ready,
                                        book = book,
                                        currentChapter = currentChapter,
                                        currentNavigationIndex = chapterContext.navigationIndex,
                                        currentFlatIndex = currentFlatItemIndex,
                                        openRequest = contentsOpenRequest,
                                        chapterStartPages = contentsPages,
                                        onChapterClick = onChapterClick,
                                        colors = colors,
                                        quoteActions = QuoteActions(
                                            onOpen = { quote ->
                                                settlePanel(0f)
                                                quoteActions.onOpen(quote)
                                            },
                                            onCopy = quoteActions.onCopy,
                                            onNote = quoteActions.onNote,
                                            onRecolor = quoteActions.onRecolor,
                                            onRemove = quoteActions.onRemove,
                                        ),
                                        quotesNewestFirst = appSettings.readerQuotesNewestFirst,
                                        onQuotesNewestFirst = { newest -> onUpdateApp { it.copy(readerQuotesNewestFirst = newest) } },
                                        bookmarks = ReaderBookmarks(
                                            here = bookmarkHere,
                                            chapterOf = { bookmark ->
                                                if (epubOpening != null || ready.book.isMarkdownBundle) ready.chapterTitles.getOrNull(bookmark.chapterIndex)
                                                else chapterContexts.at(
                                                    bookmark.flatIndex, ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, bookmark.flatIndex),
                                                ).title
                                            },
                                            numberOf = { bookmark ->
                                                val item = bookmark.flatIndex
                                                when {
                                                    epubOpening != null || ready.book.isMarkdownBundle || !ready.globalCoordinatesReady -> null
                                                    settings.readingMode == ReadingMode.SCROLL -> resources.getString(
                                                        R.string.reader_book_percent_position, (scrollProgressModel.fractionForGlobalItem(item) * 100).roundToInt(),
                                                    )
                                                    countedPages != null -> "${countedPages.pageAt(item) + 1}"
                                                    usePages && fullPages != null ->
                                                        ReaderNavigationPolicy.pageIndexForLocation(fullPages, ReaderReturnLocation.Main(item))?.let { "${it + 1}" }
                                                    else -> null
                                                }
                                            },
                                            onToggleHere = onToggleBookmark,
                                            onOpen = { bookmark ->
                                                settlePanel(0f)
                                                onOpenBookmark(bookmark)
                                            },
                                            onRemove = onRemoveBookmark,
                                            newestFirst = appSettings.readerBookmarksNewestFirst,
                                            onNewestFirst = { newest -> onUpdateApp { it.copy(readerBookmarksNewestFirst = newest) } },
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    ReaderFooterProgressHost(
                        ready = ready,
                        book = book,
                        settings = settings,
                        usePages = usePages,
                        displayedIndex = displayedIndex,
                        pagePosition = pagePosition,
                        livePagedProgress = livePagedProgress,
                        scrollProgressModel = scrollProgressModel,
                        liveScrollProgress = liveScrollProgress,
                        scrollUserActive = scrollUserActive,
                        epubOpeningFraction = epubOpeningFraction,
                        epubOpeningFractionForLocal = epubOpeningFractionForLocal,
                        chapterLabel = chapterLabel,
                        chapterParents = chapterParents,
                        bookPageCount = countedPages?.size ?: if (usePages) totalPages else null,
                        chapters = bookChapters,
                        countedPages = countedPages,
                        recounting = held != null,
                        pendingItem = pendingChapter?.flatItemIndex,
                        chapterAtFraction = chapterAtFraction,
                        progressValuesReady = progressValuesReady,
                        seekPending = seekPending,
                        externalSeekActive = externalSeekActive,
                        colors = colors,
                        contentsSelected = panelOpen && panelContent == BarPanel.CONTENTS,
                        settingsSelected = panelOpen && panelContent == BarPanel.SETTINGS,
                        onContents = { togglePanel(BarPanel.CONTENTS) },
                        onSettings = { togglePanel(BarPanel.SETTINGS) },
                        onSeekBook = onSeekBook,
                        onOpenChapter = { item ->
                            onChapterClick(ReaderNavigationTarget.ReadingOrder(item, ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, item)))
                        },
                        // The gear is geared to its panel, under the finger too.
                        settingsTurn = { if (panelContent == BarPanel.SETTINGS) openness() * 180f else 0f },
                        showsBook = appSettings.readerLineShowsBook,
                        onShowsBook = { book ->
                            lineHint.understood()
                            onUpdateApp { it.copy(readerLineShowsBook = book) }
                        },
                        onNumberPlaced = { lineHint.target = it },
                        modifier = Modifier.onSizeChanged { footerPx = it.height.toFloat() },
                    )
                }
            }
        }
    }
}
