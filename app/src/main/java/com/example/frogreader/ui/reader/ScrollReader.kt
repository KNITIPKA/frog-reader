package com.example.frogreader.ui.reader

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.reader.selection.BookAnchor
import com.example.frogreader.ui.reader.selection.QuoteHighlight
import com.example.frogreader.ui.reader.selection.SelectionAutoAdvance
import com.example.frogreader.ui.reader.selection.SelectionController
import com.example.frogreader.ui.reader.selection.rememberReaderHighlights
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ScrollReader(
    ready: ReaderState.Ready,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    viewModel: ReaderViewModel,
    displayedIndex: MutableIntState,
    noteSlice: MarkdownNoteSlice?,
    scrollProgressModel: ScrollProgressModel,
    liveProgress: androidx.compose.runtime.MutableState<ScrollProgressSample?>,
    userScrollActive: androidx.compose.runtime.MutableState<Boolean>,
    seekTarget: Int?,
    onSeekConsumed: () -> Unit,
    seekFraction: Float?,
    onSeekFractionConsumed: () -> Unit,
    seekPosition: ReaderReturnLocation.Main?,
    jump: ReaderJump,
    onSeekPositionConsumed: (ReaderReturnLocation.Main) -> Unit,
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
    bookEnd: ReaderBookEnd,
    completionActions: CompletionActions,
    onBookEndReached: () -> Unit,
    onContentReady: () -> Unit,
    toggledCollapsibleIds: Set<String> = emptySet(),
    onToggleCollapsible: (boxId: String, anchorItemIndex: Int) -> Unit = { _, _ -> },
) {
    val scope = rememberCoroutineScope()
    val readingGeneration = remember { viewModel.readingGeneration.value }
    val completionVisible by viewModel.completionVisible.collectAsStateWithLifecycle()
    val rawInitialIndex = viewModel.currentFlatIndex.coerceIn(0, ready.items.size - 1)
    val initialIndex = resolvePublisherFloatTarget(ready.items, rawInitialIndex)
    val requestedNoteAnchor = seekPosition?.flatItemIndex ?: seekTarget
    val sliceStart = noteSlice?.startIndex ?: 0
    val sliceEnd = noteSlice?.endIndexExclusive ?: ready.items.size
    val sliceCount = (sliceEnd - sliceStart).coerceAtLeast(0)
    val density = LocalDensity.current
    val stableInsets = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues()
    val topContentPadding = stableInsets.calculateTopPadding() + 20.dp
    val topContentPaddingPx = with(density) { topContentPadding.roundToPx() }
    val listState = key(ready.sourceGeneration, sliceStart) {
        val startGlobal = requestedNoteAnchor?.let {
            resolvePublisherFloatTarget(ready.items, it.coerceIn(0, ready.items.lastIndex))
        } ?: initialIndex
        val startLocal = (startGlobal - sliceStart).coerceIn(0, (sliceCount - 1).coerceAtLeast(0))
        val startOffset = if (requestedNoteAnchor == null && startGlobal == rawInitialIndex) {
            viewModel.currentScrollOffset
        } else {
            0
        }
        val startsAtEnd = seekCompletion && noteSlice == null && ready.globalCoordinatesReady
        // The ViewModel translated the visible source leaf before publishing
        // the new window. Reuse its pixel offset after moving that leaf.
        rememberLazyListState(
            initialFirstVisibleItemIndex = if (startsAtEnd) sliceCount else startLocal,
            initialFirstVisibleItemScrollOffset = if (startsAtEnd) topContentPaddingPx else startOffset,
        )
    }
    val presentedReadyState = remember(ready.sourceGeneration, sliceStart) { mutableStateOf(ready) }
    Snapshot.withoutReadObservation {
        val currentPresented = presentedReadyState.value
        if (currentPresented !== ready) {
            val currentVisibleGlobal = (sliceStart + listState.firstVisibleItemIndex)
                .coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
            if (!shouldHoldScrollReadySnapshot(
                    presented = currentPresented,
                    incoming = ready,
                    currentGlobalIndex = currentVisibleGlobal,
                )
            ) {
                presentedReadyState.value = ready
            }
        }
    }
    suspend fun scrollToReadyItem(localIndex: Int, scrollOffset: Int = 0) {
        if (listState.isScrollInProgress) {
            listState.scroll(MutatePriority.PreventUserInput) {}
        }
        if (presentedReadyState.value !== ready) {
            presentedReadyState.value = ready
            Snapshot.sendApplyNotifications()
        }
        listState.scrollToItem(localIndex, scrollOffset)
    }
    val readingTopReferencePx = with(density) { topContentPadding.toPx() }
    DisposableEffect(viewModel) {
        onDispose {
            liveProgress.value = null
            userScrollActive.value = false
        }
    }
    val tableScope = rememberCoroutineScope()
    val longTables = remember(listState) { LongTables(listState, tableScope) { sliceStart } }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { active -> userScrollActive.value = active }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.size > 0 } }
            .first { it }
        onContentReady()
    }
    fun currentScrollLocation(): ReaderReturnLocation.Main {
        val index = (sliceStart + listState.firstVisibleItemIndex)
            .coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
        val anchor = selection.spaceSize?.let { size ->
            selection.anchorAt(
                point = Offset(size.width / 2f, readingTopReferencePx),
                maxVerticalGap = with(density) { 96.dp.toPx() },
            )
        }?.takeIf { it.itemIndex == index }
        return ReaderReturnLocation.Main(
            flatItemIndex = index,
            charOffset = anchor?.charOffset,
            scrollOffset = listState.firstVisibleItemScrollOffset,
        )
    }

    val latestReady by rememberUpdatedState(ready)
    val latestScrollModel by rememberUpdatedState(scrollProgressModel)
    val latestSwitchingNote by rememberUpdatedState(seekTarget != null || seekPosition != null)

    fun measureCurrentScrollProgress(): ScrollProgressSample? {
        val layoutInfo = listState.layoutInfo
        val visible = layoutInfo.visibleItemsInfo
        val currentReady = presentedReadyState.value
        return latestScrollModel.measureProgress(
            visibleCount = visible.size,
            indexAt = { visible[it].index },
            offsetAt = { visible[it].offset },
            sizeAt = { visible[it].size },
            viewportEndOffset = layoutInfo.viewportEndOffset,
            afterContentPadding = layoutInfo.afterContentPadding,
            itemSpacing = layoutInfo.mainAxisItemSpacing,
            isLoadingAt = { local ->
                val global = sliceStart + local
                global in currentReady.items.indices && currentReady.items[global].isLoading
            },
        )
    }

    val scrollSeekPending = seekTarget != null || seekFraction != null || seekPosition != null
    FollowBookEnd(
        bookEnd, listState, sliceCount.takeIf { noteSlice == null && ready.globalCoordinatesReady },
        seeking = scrollSeekPending, onReached = onBookEndReached,
    )

    LaunchedEffect(ready, listState, sliceStart, sliceEnd, scrollSeekPending) {
        if (scrollSeekPending) return@LaunchedEffect
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val rawFlat = (sliceStart + index).coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
            if (ready.windowRange != null) viewModel.requestWindow(rawFlat)
            if (ready.items[rawFlat].isLoading) return@collect
            if (presentedReadyState.value !== ready) {
                presentedReadyState.value = ready
            }
            val sample = measureCurrentScrollProgress()
            val flat = sample?.anchorGlobalIndex
                ?.coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
                ?: rawFlat
            displayedIndex.intValue = flat
            val effectiveOffset = if (index < sliceCount) offset else 0
            viewModel.observeVisiblePosition(flat, effectiveOffset, sourceGeneration = ready.sourceGeneration)
            if (noteSlice != null) {
                viewModel.observeCompletionPosition(lastPage = false, completion = false)
            } else {
                val completionState = scrollCompletionState(
                    firstVisibleItemIndex = index,
                    contentItemCount = ready.items.size,
                    globalCoordinatesReady = ready.globalCoordinatesReady,
                )
                viewModel.observeCompletionPosition(
                    lastPage = completionState.lastPage,
                    completion = completionState.completion,
                )
            }
        }
    }
    // A single long fling can move several screens without using the TOC or
    // progress track. Offer the same safety net only after a genuinely large
    // physical displacement; ordinary reading, page-edge taps and volume-key
    // steps stay well below the threshold.
    LaunchedEffect(listState, ready.sourceGeneration) {
        var origin: ReaderReturnLocation.Main? = null
        // Whoever opened a finished book and leaves its last page is not looking for a way back to it.
        var leftLastPage = false
        var previousOffsets = emptyMap<Int, Int>()
        var travelledPx = 0f
        var viewportPx = 1
        snapshotFlow {
            Triple(
                listState.isScrollInProgress,
                listState.layoutInfo.visibleItemsInfo.map { it.index to it.offset },
                listState.layoutInfo.viewportSize.height.coerceAtLeast(1),
            )
        }.collect { (moving, visible, viewport) ->
            val currentOffsets = visible.toMap()
            viewportPx = viewport
            if (moving && origin == null) {
                origin = currentScrollLocation()
                leftLastPage = viewModel.earlier.isEarlier && viewModel.completionVisible.value
                travelledPx = 0f
            }
            if (moving) {
                val common = previousOffsets.keys.firstOrNull { it in currentOffsets }
                if (common != null) {
                    travelledPx += abs(
                        previousOffsets.getValue(common) - currentOffsets.getValue(common),
                    )
                }
            } else {
                val start = origin
                if (start != null && !leftLastPage && latestReady.epubOpening == null && !selection.active &&
                    ReaderNavigationPolicy.isLargeScrollJump(travelledPx, viewportPx)
                ) {
                    val end = currentScrollLocation()
                    if (end != start) viewModel.rememberNavigationOrigin(start, temporary = true, target = end)
                }
                origin = null
                travelledPx = 0f
            }
            previousOffsets = currentOffsets
        }
    }
    // Keep the last measured progress while any seek or window jump is in flight.
    LaunchedEffect(listState, scrollProgressModel, scrollSeekPending) {
        if (scrollSeekPending) return@LaunchedEffect
        snapshotFlow { measureCurrentScrollProgress() }
            .collect { sample -> if (sample != null) liveProgress.value = sample }
    }
    LaunchedEffect(listState, ready.sourceGeneration, sliceStart, sliceCount, scrollSeekPending) {
        if (scrollSeekPending) return@LaunchedEffect
        val itemCount = sliceCount
        val startOffset = sliceStart
        val sourceGen = ready.sourceGeneration
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collectLatest { (index, offset) ->
                delay(400.milliseconds)
                if (index < itemCount) {
                    val globalIndex = startOffset + index
                    val fraction = if (noteSlice == null) {
                        liveProgress.value?.fraction ?: latestScrollModel.fractionForGlobalItem(globalIndex)
                    } else {
                        null
                    }
                    viewModel.saveProgress(
                        globalIndex,
                        offset,
                        sourceGeneration = sourceGen,
                        scrollFraction = fraction,
                    )
                }
            }
    }
    LaunchedEffect(seekTarget, ready, sliceStart, scrollProgressModel) {
        val target = seekTarget ?: return@LaunchedEffect
        if (!ready.contentComplete && target !in ready.items.indices) return@LaunchedEffect
        val sourceItem = target.coerceIn(0, ready.items.size - 1)
        if (ready.items[sourceItem].isLoading) {
            viewModel.requestWindow(sourceItem)
            return@LaunchedEffect
        }
        val visibleItem = resolvePublisherFloatTarget(ready.items, sourceItem)
        val localItem = (visibleItem - sliceStart).coerceIn(0, (sliceCount - 1).coerceAtLeast(0))
        scrollToReadyItem(localItem)
        withFrameNanos { }
        val landedSample = measureCurrentScrollProgress()
        val landedGlobal = landedSample?.anchorGlobalIndex
            ?.coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
            ?: visibleItem
        displayedIndex.intValue = landedGlobal
        viewModel.observeVisiblePosition(landedGlobal, 0, sourceGeneration = ready.sourceGeneration)
        liveProgress.value = landedSample ?: ScrollProgressSample(
            fraction = scrollProgressModel.fractionForGlobalItem(landedGlobal),
            anchorLocalIndex = localItem,
            anchorGlobalIndex = landedGlobal,
            reachedEnd = false,
        )
        onSeekConsumed()
    }
    LaunchedEffect(seekCompletion, ready.globalCoordinatesReady, topContentPaddingPx, noteSlice) {
        if (seekCompletion && ready.globalCoordinatesReady) {
            try {
                if (noteSlice == null && listState.firstVisibleItemIndex < ready.items.size) {
                    presentedReadyState.value = ready
                    listState.animateScrollToItem(ready.items.size, topContentPaddingPx)
                }
            } finally {
                onSeekCompletionConsumed()
            }
        }
    }
    LaunchedEffect(seekFraction, ready, sliceStart, scrollProgressModel) {
        val fraction = seekFraction ?: return@LaunchedEffect
        if (!ready.globalCoordinatesReady) return@LaunchedEffect
        val resolved = scrollProgressModel.resolvePosition(fraction)
        val targetGlobal = resolved.globalItemIndex.coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
        if (ready.items[targetGlobal].isLoading) {
            viewModel.requestWindow(targetGlobal)
            return@LaunchedEffect
        }
        val visibleItem = resolvePublisherFloatTarget(ready.items, targetGlobal)
        val localItem = (visibleItem - sliceStart).coerceIn(0, (sliceCount - 1).coerceAtLeast(0))
        val intraFraction = if (visibleItem == targetGlobal) resolved.intraItemFraction else 0f

        if (scrollProgressModel.hasTrailingCompletion) {
            scrollToReadyItem(localItem, 0)
            if (intraFraction > 0.005f) {
                var layoutInfo = listState.layoutInfo
                var itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == localItem }
                if (itemInfo == null || itemInfo.size <= 0) {
                    withFrameNanos { }
                    layoutInfo = listState.layoutInfo
                    itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == localItem }
                }
                if (itemInfo != null && itemInfo.size > 0) {
                    val spacing = layoutInfo.mainAxisItemSpacing.coerceAtLeast(0)
                    val step = if (localItem == scrollProgressModel.lastPositiveLocal) {
                        itemInfo.size
                    } else {
                        itemInfo.size + spacing
                    }
                    val maxOffset = (itemInfo.size - 1).coerceAtLeast(0)
                    val pixelOffset = (intraFraction * step).roundToInt().coerceIn(0, maxOffset)
                    if (pixelOffset > 0) {
                        listState.scrollToItem(localItem, pixelOffset)
                    }
                }
            }
        } else {
            when {
                fraction <= 0f -> scrollToReadyItem(0, 0)
                fraction >= 1f -> {
                    val lastLocal = scrollProgressModel.lastPositiveLocal
                        .coerceIn(0, (sliceCount - 1).coerceAtLeast(0))
                    scrollToReadyItem(lastLocal, 0)
                    repeat(2) { pass ->
                        var layoutInfo = listState.layoutInfo
                        var lastInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == lastLocal }
                        if (lastInfo == null && pass == 0) {
                            withFrameNanos { }
                            layoutInfo = listState.layoutInfo
                            lastInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == lastLocal }
                        }
                        val yBottom = (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding).coerceAtLeast(1)
                        if (lastInfo != null) {
                            val overflow = (lastInfo.offset + lastInfo.size) - yBottom
                            if (overflow > 1) listState.scrollBy(overflow.toFloat()) else return@repeat
                        }
                    }
                }
                else -> {
                    scrollToReadyItem(localItem, 0)
                    var initialLayout = listState.layoutInfo
                    var itemInfo = initialLayout.visibleItemsInfo.firstOrNull { it.index == localItem }
                    if (itemInfo == null || itemInfo.size <= 0) {
                        withFrameNanos { }
                        initialLayout = listState.layoutInfo
                        itemInfo = initialLayout.visibleItemsInfo.firstOrNull { it.index == localItem }
                    }
                    val yBottom = (initialLayout.viewportEndOffset - initialLayout.afterContentPadding).coerceAtLeast(1)
                    if (itemInfo != null && itemInfo.size > 0) {
                        val spacing = initialLayout.mainAxisItemSpacing.coerceAtLeast(0)
                        val step = if (localItem == scrollProgressModel.lastPositiveLocal) {
                            itemInfo.size
                        } else {
                            itemInfo.size + spacing
                        }
                        val currentY = itemInfo.offset + intraFraction * step
                        val desiredY = fraction * yBottom
                        val correction = currentY - desiredY
                        if (abs(correction) > 1f) {
                            listState.scrollBy(correction)
                        }
                    }
                    // Closed-loop Newton refinement converges to sub-pixel accuracy even when
                    // measured item heights or spacing differ from estimated weights.
                    repeat(2) {
                        val measured = measureCurrentScrollProgress() ?: return@repeat
                        if (abs(measured.fraction - fraction) <= 0.001f) return@repeat
                        val deltaPx = measured.correctionPxToward(fraction, maxStepPx = yBottom * 2f)
                        if (abs(deltaPx) > 1f) {
                            listState.scrollBy(deltaPx)
                        } else {
                            return@repeat
                        }
                    }
                }
            }
        }

        withFrameNanos { }
        val landedSample = measureCurrentScrollProgress()
        val landedGlobal = landedSample?.anchorGlobalIndex
            ?.coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
            ?: (sliceStart + listState.firstVisibleItemIndex)
                .coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
        displayedIndex.intValue = landedGlobal
        viewModel.observeVisiblePosition(
            landedGlobal,
            listState.firstVisibleItemScrollOffset,
            sourceGeneration = ready.sourceGeneration,
        )
        liveProgress.value = landedSample ?: ScrollProgressSample(
            fraction = scrollProgressModel.fractionForGlobalItem(landedGlobal),
            anchorLocalIndex = (landedGlobal - sliceStart).coerceIn(0, (sliceCount - 1).coerceAtLeast(0)),
            anchorGlobalIndex = landedGlobal,
            reachedEnd = fraction >= 1f,
        )
        onSeekFractionConsumed()
    }
    LaunchedEffect(seekPosition, ready, sliceStart, scrollProgressModel) {
        val position = seekPosition ?: return@LaunchedEffect
        if (!ready.contentComplete && position.flatItemIndex !in ready.items.indices) return@LaunchedEffect
        val sourceTarget = position.flatItemIndex.coerceIn(0, ready.items.size - 1)
        if (ready.items[sourceTarget].isLoading) {
            viewModel.requestWindow(sourceTarget)
            return@LaunchedEffect
        }
        jump.gone()
        val visibleTarget = resolvePublisherFloatTarget(ready.items, sourceTarget)
        val localTarget = (visibleTarget - sliceStart).coerceIn(0, (sliceCount - 1).coerceAtLeast(0))
        val charOffset = position.charOffset
        if (charOffset == null) {
            scrollToReadyItem(localTarget, position.scrollOffset.coerceAtLeast(0))
        } else {
            // Source characters survive font, width, orientation and mode
            // changes; a stored pixel offset does not. Start at the saved pixel
            // offset when available so unchanged layouts land in one frame, then
            // align the bidi-aware source caret to the safe-top reference line.
            scrollToReadyItem(localTarget, position.scrollOffset.coerceAtLeast(0))
            var restored = false
            repeat(3) {
                withFrameNanos { }
                val caret = selection.caretAt(BookAnchor(sourceTarget, charOffset))
                if (caret != null) {
                    val correction = caret.top - readingTopReferencePx
                    if (abs(correction) > 0.5f) listState.scrollBy(correction)
                    restored = true
                } else {
                    // The row may be one that is not drawn yet.
                    (ready.items[sourceTarget].element as? ContentElement.Table)
                        ?.let {
                            longTables.settle(it)
                            withFrameNanos { }
                            withFrameNanos { }
                            longTables.rowTop(it, charOffset)
                        }
                        ?.let { listState.scrollToItem(localTarget, it) }
                }
            }
            if (!restored) {
                listState.scrollToItem(
                    localTarget,
                    position.scrollOffset.coerceAtLeast(0),
                )
            }
        }
        withFrameNanos { }
        val landedSample = measureCurrentScrollProgress()
        val landedGlobal = landedSample?.anchorGlobalIndex
            ?.coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
            ?: (sliceStart + listState.firstVisibleItemIndex)
                .coerceIn(sliceStart, (sliceEnd - 1).coerceAtLeast(sliceStart))
        displayedIndex.intValue = landedGlobal
        viewModel.observeVisiblePosition(
            landedGlobal,
            listState.firstVisibleItemScrollOffset,
            sourceGeneration = ready.sourceGeneration,
        )
        liveProgress.value = landedSample ?: ScrollProgressSample(
            fraction = scrollProgressModel.fractionForGlobalItem(landedGlobal),
            anchorLocalIndex = (landedGlobal - sliceStart).coerceIn(0, (sliceCount - 1).coerceAtLeast(0)),
            anchorGlobalIndex = landedGlobal,
            reachedEnd = false,
        )
        onSeekPositionConsumed(position)
    }
    LaunchedEffect(listState) {
        turnEvents.collect { forward ->
            val viewport = listState.layoutInfo.viewportSize.height * 0.88f
            listState.animateScrollBy(if (forward) viewport else -viewport)
        }
    }
    DisposableEffect(listState, ready.sourceGeneration, sliceStart) {
        onDispose {
            if (readingGeneration == viewModel.readingGeneration.value && !latestSwitchingNote) {
                val currentReady = latestReady
                val index = listState.firstVisibleItemIndex
                val globalIndex = sliceStart + index
                if (index < sliceCount && globalIndex < currentReady.items.size) {
                    val fraction = if (noteSlice == null) {
                        liveProgress.value?.fraction ?: latestScrollModel.fractionForGlobalItem(globalIndex)
                    } else {
                        null
                    }
                    viewModel.saveProgress(
                        globalIndex,
                        listState.firstVisibleItemScrollOffset,
                        sourceGeneration = currentReady.sourceGeneration,
                        scrollFraction = fraction,
                    )
                }
            }
        }
    }

    val highlights = rememberReaderHighlights(
        controller = selection,
        quotes = quoteRanges,
        quoteColors = remember(colors) { QuoteColor.entries.associateWith(colors::quoteHighlight) },
        selectionColor = colors.selection,
    )
    // A selection drag held at the top or bottom edge scrolls the list along.
    DisposableEffect(selection, listState) {
        val mine = SelectionAutoAdvance(
            paged = false,
            step = { _, pixels -> listState.scrollBy(pixels) },
        )
        selection.advance = mine
        selection.surfaceMoving = { listState.isScrollInProgress }
        // Only clear what is still ours: switching reading modes composes the
        // other one's effect around this one's disposal.
        onDispose {
            if (selection.advance === mine) {
                selection.advance = null
                selection.surfaceMoving = { false }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val presentedReady = presentedReadyState.value
        val contentWidth = maxWidth - ReaderMetrics.horizontalPadding(settings) * 2
        val viewportHeight = maxHeight - stableInsets.calculateTopPadding() -
            stableInsets.calculateBottomPadding()
        val prefetchItems = remember(presentedReady.items, sliceStart, sliceEnd, noteSlice) {
            if (noteSlice != null) presentedReady.items.subList(sliceStart, sliceEnd) else presentedReady.items
        }
        val viewportAllLoading by remember(listState, sliceStart) {
            derivedStateOf {
                isScrollViewportAllLoading(
                    visibleLocalIndices = listState.layoutInfo.visibleItemsInfo.map { it.index },
                    sliceStart = sliceStart,
                    items = presentedReadyState.value.items,
                )
            }
        }
        val showViewportLoading = rememberDelayedReaderLoading(viewportAllLoading && !scrollSeekPending)
        ReaderScrollImagePrefetchEffect(
            items = prefetchItems,
            listState = listState,
            settings = settings,
            fontSize = fontSize,
            contentWidth = contentWidth,
            viewportHeight = viewportHeight,
        )
        LazyColumn(
            state = listState,
            userScrollEnabled = true,
            modifier = Modifier
                .fillMaxSize()
                .then(bookEndKeyboard(bookEnd))
                .then(remember(jump) { jump.modifier(vertical = true) })
                .readerGestures(
                    enabled = !completionVisible,
                    onTapLeft = {
                        scope.launch {
                            val delta = ReaderProgression.horizontalTapDelta(
                                leftEdge = true,
                                progression = presentedReady.pageProgression,
                            )
                            listState.animateScrollBy(
                                delta * listState.layoutInfo.viewportSize.height * 0.88f,
                            )
                        }
                    },
                    onTapRight = {
                        scope.launch {
                            val delta = ReaderProgression.horizontalTapDelta(
                                leftEdge = false,
                                progression = presentedReady.pageProgression,
                            )
                            listState.animateScrollBy(
                                delta * listState.layoutInfo.viewportSize.height * 0.88f,
                            )
                        }
                    },
                    onTapCenter = onToggleChrome,
                    pinchHandlers = pinchHandlers,
                    brightnessHandlers = brightnessHandlers,
                ),
            contentPadding = PaddingValues(
                top = topContentPadding,
                bottom = if (noteSlice != null) {
                    stableInsets.calculateBottomPadding() + 64.dp
                } else if (presentedReady.globalCoordinatesReady) {
                    0.dp
                } else {
                    stableInsets.calculateBottomPadding() + 48.dp
                },
            ),
        ) {
            items(sliceCount, key = { local -> sliceStart + local }) { local ->
                val itemReady = presentedReadyState.value
                val index = sliceStart + local
                if (index !in itemReady.items.indices) return@items
                val readerItem = itemReady.items[index]
                if (readerItem.isLoading) {
                    Spacer(Modifier.fillMaxWidth().height(180.dp))
                    return@items
                }
                if (readerItem.isLeftOut(settings.bookStyles)) {
                    return@items
                }
                if (readerItem.publisherBoxes.isHiddenByMarkdownCollapsible(
                        toggledCollapsibleIds = toggledCollapsibleIds,
                        showMarkdownProperties = settings.showMarkdownProperties,
                    )
                ) {
                    return@items
                }
                if (index > 0) {
                    BlankLinesBefore(readerItem.element, readerItem.publisherBoxes, settings, appSettings, fontSize, colors, contentWidth)
                }
                RenderPart(
                    element = readerItem.element,
                    textOverride = null,
                    isParagraphStart = true,
                    imageHeightPx = null,
                    settings = settings,
                    appSettings = appSettings,
                    fontSize = fontSize,
                    colors = colors,
                    contentWidth = contentWidth,
                    bookFonts = itemReady.bookFonts,
                    viewportHeight = maxHeight - stableInsets.calculateTopPadding() -
                        stableInsets.calculateBottomPadding(),
                    language = itemReady.language,
                    footnotes = footnotes,
                    searchHighlight = searchHighlight,
                    highlights = highlights,
                    itemIndex = index,
                    longTables = longTables,
                    publisherBoxes = readerItem.publisherBoxes,
                    publisherFloat = readerItem.publisherFloat,
                    floatRun = readerItem.floatRun,
                    toggledCollapsibleIds = toggledCollapsibleIds,
                    onToggleCollapsible = onToggleCollapsible,
                )
            }
            if (noteSlice == null) {
                if (presentedReady.globalCoordinatesReady) item(key = "completion") {
                    // It comes up with the finger: the cover grows into its place, then the days rise one after another.
                    val share = { listState.shareOf(sliceCount) }
                    CompletionContent(
                        info = rememberCompletionInfo(viewModel, ready.book, settings),
                        actions = completionActions,
                        colors = colors,
                        screenHeight = maxHeight,
                        arrival = { smoothPart(share(), .1f, .8f) },
                        below = { listState.belowOf(sliceCount) },
                        drawn = { smoothPart(share(), .55f, .97f) },
                    )
                } else item(key = "loading-remainder") {
                    Box(Modifier.fillMaxWidth().heightIn(min = 180.dp), contentAlignment = Alignment.Center) {
                        ReaderLoadingNextPages(colors)
                    }
                }
            }
        }
        if (showViewportLoading) {
            LoadingIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = colors.accent,
            )
        }
    }
}

// -------------------------------------------------------------------- pages
